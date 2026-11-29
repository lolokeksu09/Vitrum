package app.rayclient

import android.content.Context
import androidx.work.*
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/** Avoid initializing the JNI bridge when a probe exited before spawning Xray. */
internal fun stopNativeProcessIfStarted(pid: Int, stop: (Int) -> Unit) {
    if (pid > 0) stop(pid)
}

object Pinger {
    /** Путь сокета служебного входа основного Xray (пусто, пока нет подключения). */
    @Volatile var probePath = ""
    private val lease = ProbeLease()
    private fun acquire(): Boolean = !AppState.frozen && !Demo.active && lease.acquire()
    private fun release() = lease.release()
    private fun current(sv: Server): Boolean = !AppState.frozen && AppState.servers.any { it.id == sv.id && it.link == sv.link }

    fun connector(path: String) = Connector { t -> LocalConn(path, t) }

    private fun resolve(host: String): String = InetAddress.getAllByName(host).let { a -> (a.firstOrNull { it is Inet4Address } ?: a.first()).hostAddress!! }

    /** «Через сам сервер» в фоновом потоке. */
    fun viaServers(list: List<Server> = AppState.servers.toList(), fast: Boolean = false, onDone: ((String?) -> Unit)? = null) {
        if (!acquire()) { onDone?.invoke(null); return }
        AppState.pingBusy = true
        try { Thread { runBatchAcquired(list, fast, onDone) }.start() }
        catch (_: Exception) { AppState.pingBusy = false; release(); onDone?.invoke(null) }
    }

    /**
     * Синхронный замер: временный Xray с отдельным сокетом на каждый сервер. Портов не открывается, подключение к VPN не нужно.
     * Каждый результат пишется в историю (рейтинг стабильности). onDone получает id лучшего сервера по рейтингу или null.
     */
    fun runBatch(list0: List<Server>, fast: Boolean, onDone: ((String?) -> Unit)? = null) {
        if (!acquire()) { onDone?.invoke(null); return }
        AppState.pingBusy = true
        runBatchAcquired(list0, fast, onDone)
    }

    private fun runBatchAcquired(list0: List<Server>, fast: Boolean, onDone: ((String?) -> Unit)?) {
        val list = list0.filter { current(it) }
        val ctx = AppState.context()
        val url = AppState.pingUrl
        val strategy = AppState.balancerStrategy
        try {
            list.forEach { AppState.pings[it.id] = -2; AppState.pingNotes.remove(it.id) }
            val (auto, ordinary) = list.partition { AutoSub.isAuto(it.link) }
            runOrdinaryBatch(ctx, ordinary, fast, url)
            // Bound native processes independently of the ordinary request pool.
            ProbeWorkers.forEach(auto, minOf(AppState.pingWorkers(2), 2)) { sv ->
                measureAuto(ctx, sv, fast, url, strategy)
            }
        } catch (_: Exception) {
            AppState.message = "Не удалось запустить проверку"
        } finally {
            runCatching { Health.save(ctx) }
            val best = list.filter { current(it) && (AppState.pings[it.id] ?: -1) > 0 }
                .maxByOrNull { Health.rank(it.link, AppState.pings[it.id]) }?.id
            list.filter { current(it) && AppState.pings[it.id] == -2 }.forEach { AppState.pings[it.id] = -1 }
            AppState.pingBusy = false; release()
            onDone?.invoke(best)
        }
    }

    private fun runOrdinaryBatch(ctx: Context, list: List<Server>, fast: Boolean, url: String) {
        if (list.isEmpty()) return
        var pid = 0
        val dir = File(ctx.filesDir, "probe-ping")
        val cfg = File(ctx.filesDir, "ping-config.json")
        val log = File(ctx.filesDir, "ping.log")
        try {
            dir.deleteRecursively(); dir.mkdirs()
            val items = list.mapNotNull { sv ->
                runCatching { val p = Links.parse(sv.link); Triple(sv.id, p, resolve(p.host)) }
                    .getOrNull().also { if (it == null && current(sv)) { AppState.pingNotes[sv.id] = "адрес не найден"; AppState.pings[sv.id] = -1 } }
            }
            if (items.isEmpty()) return
            cfg.writeText(ConfigBuilder.buildProbe(items.map { it.second to it.third }, dir.absolutePath))
            log.writeText("")
            pid = Native.start(xrayPath(ctx), cfg.absolutePath, ctx.filesDir.absolutePath, log.absolutePath, -1)
            val paths = items.indices.map { File(dir, "p$it.sock").absolutePath }
            if (!awaitProbeSocket(pid, File(paths[0]))) {
                list.filter { current(it) && AppState.pings[it.id] == -2 }.forEach {
                    AppState.pingNotes[it.id] = "проверка не запустилась"; AppState.pings[it.id] = -1
                }
                AppState.message = "Не удалось запустить проверку"; return
            }
            val byId = list.associateBy { it.id }
            HeadProbe.runAll(items.map { it.third }, paths.map { connector(it) }, url, AppState.pingWorkers(6), if (fast) 3500 else 8000, !fast) { i, r ->
                val measured = byId[items[i].first] ?: return@runAll
                if (!current(measured)) return@runAll
                AppState.pingNotes[items[i].first] = if (items[i].second.proto == "hysteria2" && r.note == "таймаут") "таймаут: Hysteria2 идёт по UDP, сеть может его блокировать" else r.note
                AppState.pings[items[i].first] = r.ms
                if (r.note != HeadProbe.PROXY_UNAVAILABLE) Health.add(measured.link, r.ms >= 0, r.ms)
            }
        } catch (_: Exception) {
            list.filter { current(it) && AppState.pings[it.id] == -2 }.forEach {
                AppState.pingNotes[it.id] = "проверка не запустилась"; AppState.pings[it.id] = -1
            }
        } finally {
            runCatching { stopNativeProcessIfStarted(pid) { Native.stop(it) } }
            runCatching { dir.deleteRecursively(); cfg.delete(); log.delete() }
        }
    }

    private fun awaitProbeSocket(handle: Int, socket: File): Boolean {
        if (handle <= 0) return false
        repeat(40) {
            if (!Native.isRunning(handle)) return false
            if (socket.exists()) return true
            Thread.sleep(150)
        }
        return false
    }

    private fun measureAuto(ctx: Context, sv: Server, fast: Boolean, url: String, strategy: Int) {
        if (!current(sv)) return
        val plan = AutoStore.get(ctx, sv.link)
        fun stillCurrent() = current(sv) && AutoStore.get(ctx, sv.link) === plan
        fun publish(r: HeadResult, measured: Boolean = false) {
            if (!stillCurrent()) return
            AppState.pingNotes[sv.id] = r.note
            AppState.pings[sv.id] = r.ms
            if (measured && r.note != HeadProbe.PROXY_UNAVAILABLE) Health.add(sv.link, r.ms >= 0, r.ms)
        }
        if (plan == null) { publish(HeadResult(-1, "конфигурация авто-сервера не найдена")); return }
        var dir: File? = null
        var pid = 0
        try {
            val ips = AutoSub.resolveAll(AutoSub.domains(plan), 8000) { host -> resolve(host) }
            val pinned = AutoSub.pinAddresses(plan) { ips[it] }
            if (pinned == null) { publish(HeadResult(-1, "адрес не найден")); return }
            if (!stillCurrent()) return
            val work = java.nio.file.Files.createTempDirectory(ctx.filesDir.toPath(), "pa-").toFile()
            dir = work
            val socket = File(work, "p.sock")
            val cfg = File(work, "config.json").apply {
                writeText(ConfigBuilder.buildAutoProbe(pinned, socket.absolutePath, strategy))
            }
            val log = File(work, "xray.log").apply { writeText("") }
            pid = Native.start(xrayPath(ctx), cfg.absolutePath, ctx.filesDir.absolutePath, log.absolutePath, -1)
            if (!awaitProbeSocket(pid, socket)) {
                publish(HeadResult(-1, "проверка не запустилась")); return
            }
            publish(HeadProbe.head(url, connector(socket.absolutePath), if (fast) 3500 else 8000, !fast), measured = true)
        } catch (_: Exception) {
            publish(HeadResult(-1, "проверка не запустилась"))
        } finally {
            runCatching { stopNativeProcessIfStarted(pid) { Native.stop(it) } }
            runCatching { dir?.deleteRecursively() }
        }
    }

    /** Серверы-кандидаты для игрового теста: избранные, затем лучшие по рейтингу, не больше 10. */
    fun gameCandidates(): List<Server> {
        val servers = AppState.servers.toList().filter { !AutoSub.isAuto(it.link) }
        val favorites = AppState.favs.toSet()
        val pings = AppState.pings.toMap()
        return ProbeCandidateOrder.choose(servers, { it.link in favorites },
            { Health.rank(it.link, pings[it.id]?.takeIf { p -> p > 0 }) }, 10)
    }

    /**
     * Игровой тест: по каждому серверу 12 замеров по уже открытому туннелю (задержка, джиттер, потери). Результаты появляются по мере готовности.
     * Портов не открывается: временный Xray со своим сокетом на сервер.
     */
    fun gameTest(list: List<Server> = gameCandidates()) {
        if (AppState.gameBusy) return
        if (!acquire()) { AppState.message = "Подождите: идёт другой замер"; return }
        AppState.gameBusy = true; AppState.gameResults = emptyList()
        val target = GameStats.parseTarget(AppState.gameTarget) ?: Target("cp.cloudflare.com", 80, "/generate_204")
        Thread {
            val ctx = AppState.context(); var pid = 0
            val dir = File(ctx.filesDir, "probe-game").apply { deleteRecursively(); mkdirs() }
            try {
                val items = list.mapNotNull { sv -> runCatching { val p = Links.parse(sv.link); Triple(sv, p, resolve(p.host)) }.getOrNull() }
                if (items.isEmpty()) return@Thread
                val cfg = File(ctx.filesDir, "game-config.json").apply { writeText(ConfigBuilder.buildProbe(items.map { it.second to it.third }, dir.absolutePath)) }
                val log = File(ctx.filesDir, "game.log").apply { writeText("") }
                pid = Native.start(xrayPath(ctx), cfg.absolutePath, ctx.filesDir.absolutePath, log.absolutePath, -1)
                val paths = items.indices.map { File(dir, "p$it.sock").absolutePath }
                var up = false
                repeat(40) { if (!up) { up = File(paths[0]).exists(); if (!up) Thread.sleep(150) } }
                if (!up) { AppState.message = "Не удалось запустить тест"; return@Thread }
                val rows = java.util.Collections.synchronizedList(mutableListOf<GameRow>())
                val pool = java.util.concurrent.Executors.newFixedThreadPool(8)
                try {
                    pool.invokeAll(items.mapIndexed { i, it -> java.util.concurrent.Callable {
                        val row = GameStats.row(it.first.id, it.first.name, Series_.run(connector(paths[i]), target, 12, 2500))
                        if (current(it.first)) {
                            synchronized(rows) { rows += row; AppState.gameResults = rows.sortedBy { r -> r.score } }
                            if (row.note != "локальный прокси недоступен или таймаут" || row.avg >= 0) Health.add(it.first.link, row.loss < 50, row.avg)
                        }
                    } })
                } finally { pool.shutdown() }
            } finally {
                runCatching { stopNativeProcessIfStarted(pid) { Native.stop(it) } }
                runCatching { dir.deleteRecursively() }; runCatching { Health.save(ctx) }
                runCatching { File(ctx.filesDir, "game-config.json").delete(); File(ctx.filesDir, "game.log").delete() }
                AppState.gameBusy = false; release()
            }
        }.start()
    }

    /**
     * Скорость загрузки по серверам (до 10: избранные и лучшие по рейтингу), по очереди, чтобы они не делили канал. На каждый сервер не больше
     * [SpeedTest.ALL_MAX_BYTES] за [SpeedTest.ALL_SECONDS] секунд. Портов не открывается: временный Xray со своим сокетом на сервер.
     */
    fun speedAll(url: String, list: List<Server> = gameCandidates()) {
        if (AppState.speedAllBusy) return
        if (!acquire()) { AppState.message = "Подождите: идёт другой замер"; return }
        AppState.speedAllBusy = true; AppState.speedResults.clear()
        Thread {
            val ctx = AppState.context(); var pid = 0
            val dir = File(ctx.filesDir, "probe-speed").apply { deleteRecursively(); mkdirs() }
            try {
                val items = list.mapNotNull { sv -> runCatching { val p = Links.parse(sv.link); Triple(sv, p, resolve(p.host)) }.getOrNull() }
                if (items.isEmpty()) { AppState.message = "Нет серверов для проверки"; return@Thread }
                val cfg = File(ctx.filesDir, "speed-config.json").apply { writeText(ConfigBuilder.buildProbe(items.map { it.second to it.third }, dir.absolutePath)) }
                val log = File(ctx.filesDir, "speed.log").apply { writeText("") }
                pid = Native.start(xrayPath(ctx), cfg.absolutePath, ctx.filesDir.absolutePath, log.absolutePath, -1)
                val paths = items.indices.map { File(dir, "p$it.sock").absolutePath }
                var up = false
                repeat(40) { if (!up) { up = File(paths[0]).exists(); if (!up) Thread.sleep(150) } }
                if (!up) { AppState.message = "Не удалось запустить проверку"; return@Thread }
                items.forEachIndexed { i, it ->
                    if (current(it.first)) {
                        val result = SpeedTest.measure(connector(paths[i]), url, SpeedTest.ALL_SECONDS, SpeedTest.ALL_MAX_BYTES)
                        if (current(it.first)) AppState.speedResults[it.first.id] = result
                    }
                }
            } finally {
                runCatching { stopNativeProcessIfStarted(pid) { Native.stop(it) } }
                runCatching { dir.deleteRecursively() }
                runCatching { File(ctx.filesDir, "speed-config.json").delete(); File(ctx.filesDir, "speed.log").delete() }
                AppState.speedAllBusy = false; release()
            }
        }.start()
    }

    /** «Через VPN»: замер идёт через уже работающий туннель, поэтому только для подключённого сервера. */
    fun viaVpn() {
        val path = probePath
        if (!RayVpnService.connected || path.isEmpty()) { AppState.message = "Этот способ работает только при подключении к серверу"; return }
        val id = AppState.selectedId ?: return
        val server = AppState.servers.firstOrNull { it.id == id } ?: return
        val since = RayVpnService.since
        val token = ConnectionEvidence.token
        val url = AppState.pingUrl
        if (!acquire()) return
        AppState.pingBusy = true
        AppState.servers.forEach { AppState.pings.remove(it.id) }
        AppState.pings[id] = -2
        try {
            Thread {
                try {
                    val r = HeadProbe.head(url, connector(path))
                    if (current(server) && AppState.selectedId == id && RayVpnService.connected &&
                        RayVpnService.since == since && ConnectionEvidence.token == token && probePath == path) {
                        AppState.pingNotes[id] = r.note; AppState.pings[id] = r.ms
                    }
                } finally {
                    if (current(server) && AppState.pings[id] == -2) AppState.pings[id] = -1
                    AppState.pingBusy = false; release()
                }
            }.start()
        } catch (_: Exception) { AppState.pings[id] = -1; AppState.pingBusy = false; release() }
    }

    fun directBatch(list: List<Server>, mode: Int, workers: Int, root: Boolean) {
        if (!acquire()) return
        AppState.pingBusy = true
        val targets = list.filter { !it.isAuto && current(it) }
        try {
            Thread {
                try {
                    val rootReady by lazy { root && RootShell.available() }
                    targets.forEach { AppState.pings[it.id] = -2; AppState.pingNotes.remove(it.id) }
                    ProbeWorkers.forEach(targets, workers) { sv ->
                        if (!current(sv)) return@forEach
                        val result = runCatching {
                            val parsed = Links.parse(sv.link)
                            val addr = InetAddress.getByName(parsed.host)
                            if (mode == 0) {
                                val t0 = System.nanoTime()
                                java.net.Socket().use { it.connect(java.net.InetSocketAddress(addr, parsed.port), 3000) }
                                ((System.nanoTime() - t0) / 1_000_000).toInt()
                            } else IcmpPing.ping(addr) { rootReady }.also { if (it < 0) error("нет ответа") }
                        }.getOrDefault(-1)
                        if (current(sv)) AppState.pings[sv.id] = result
                    }
                } finally {
                    targets.filter { current(it) && AppState.pings[it.id] == -2 }.forEach { AppState.pings[it.id] = -1 }
                    AppState.pingBusy = false; release()
                }
            }.start()
        } catch (_: Exception) { AppState.pingBusy = false; release() }
    }

}

class SubWorker(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    override fun doWork(): Result {
        AppState.init(applicationContext)
        if (!AppState.autoUpd || AppState.frozen) return Result.success()
        AppState.subs.toList().forEach { if (!isStopped && AppState.autoUpd && !AppState.frozen) AppState.fetchSub(it) }
        return Result.success()
    }
}

/** Фоновый мониторинг: быстрый замер всех серверов, результаты копятся в истории. */
class MonitorWorker(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    override fun doWork(): Result {
        AppState.init(applicationContext)
        if (isStopped || AppState.frozen || !AppState.monitor || AppState.servers.isEmpty()) return Result.success()
        Pinger.runBatch(AppState.servers.toList(), true)
        return Result.success()
    }
}

object Scheduler {
    fun apply(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        if (!AppState.autoUpd) { wm.cancelUniqueWork("subs"); return }
        val req = PeriodicWorkRequestBuilder<SubWorker>(AppState.updMinutes.coerceAtLeast(15).toLong(), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        wm.enqueueUniquePeriodicWork("subs", ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun applyMonitor(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        if (!AppState.monitor) { wm.cancelUniqueWork("monitor"); return }
        val req = PeriodicWorkRequestBuilder<MonitorWorker>(AppState.monitorMin.coerceAtLeast(15).toLong(), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (AppState.monitorWifi) NetworkType.UNMETERED else NetworkType.CONNECTED).build()).build()
        wm.enqueueUniquePeriodicWork("monitor", ExistingPeriodicWorkPolicy.UPDATE, req)
    }
}
