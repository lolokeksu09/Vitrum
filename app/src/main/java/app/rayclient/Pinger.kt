package app.rayclient

import android.content.Context
import androidx.work.*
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
        val engine = ServerProbeEngine(ctx, AppState.balancerStrategy, ::current)
        val successful = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        try {
            list.forEach { AppState.pings[it.id] = -2; AppState.pingNotes.remove(it.id) }
            engine.run(list, AppState.pingWorkers(6), onFailure = { target, note ->
                AppState.pingNotes[target.server.id] = note
                AppState.pings[target.server.id] = -1
            }) { endpoint ->
                val r = HeadProbe.head(url, endpoint.connector, if (fast) 3500 else 8000, !fast)
                val target = endpoint.target
                if (engine.current(target)) {
                    val sv = target.server
                    AppState.pingNotes[sv.id] = if (endpoint.protocol == "hysteria2" && r.note == "таймаут") "таймаут: Hysteria2 идёт по UDP, сеть может его блокировать" else r.note
                    AppState.pings[sv.id] = r.ms
                    if (r.ms > 0) successful.add(sv.id)
                    if (r.note != HeadProbe.PROXY_UNAVAILABLE) Health.add(sv.link, r.ms >= 0, r.ms)
                }
            }
        } catch (_: Exception) {
            AppState.message = "Не удалось запустить проверку"
        } finally {
            runCatching { Health.save(ctx) }
            val best = list.filter { current(it) && it.id in successful && (AppState.pings[it.id] ?: -1) > 0 }
                .maxByOrNull { Health.rank(it.link, AppState.pings[it.id]) }?.id
            list.filter { current(it) && AppState.pings[it.id] == -2 }.forEach { AppState.pings[it.id] = -1 }
            AppState.pingBusy = false; release()
            onDone?.invoke(best)
        }
    }

    /** Candidates include JSON auto plans, with the same favorite/rating limit for both tests. */
    fun gameCandidates(): List<Server> {
        val favorites = AppState.favs.toSet()
        val pings = AppState.pings.toMap()
        return ProbeCandidateOrder.choose(AppState.servers.toList(), { it.link in favorites },
            { Health.rank(it.link, pings[it.id]?.takeIf { p -> p > 0 }) }, 10)
    }

    /** Shared isolated probe runtime; a failed setup is not a measured network loss. */
    fun gameTest(list: List<Server> = gameCandidates()) {
        if (AppState.gameBusy) return
        if (!acquire()) { AppState.message = "Подождите: идёт другой замер"; return }
        AppState.gameBusy = true; AppState.gameResults = emptyList()
        val target = GameStats.parseTarget(AppState.gameTarget) ?: Target("cp.cloudflare.com", 80, "/generate_204")
        val ctx = AppState.context()
        val engine = ServerProbeEngine(ctx, AppState.balancerStrategy, ::current)
        try {
            Thread {
                val rows = LinkedHashMap<String, GameRow>()
                fun publish(t: ServerProbeEngine.Target, row: GameRow) {
                    synchronized(rows) {
                        if (engine.current(t)) {
                            rows[t.server.id] = row
                            AppState.gameResults = rows.values.sortedBy { it.score }
                        }
                    }
                }
                try {
                    engine.run(list.take(10), 8, onFailure = { t, note ->
                        publish(t, GameStats.row(t.server.id, t.server.name, Series(-1, emptyList(), note)))
                    }) { endpoint ->
                        val t = endpoint.target
                        val row = GameStats.row(t.server.id, t.server.name, Series_.run(endpoint.connector, target, 12, 2500))
                        publish(t, row)
                        if (engine.current(t) && (row.note != "локальный прокси недоступен или таймаут" || row.avg >= 0))
                            Health.add(t.server.link, row.loss < 50 && row.avg >= 0, row.avg)
                    }
                } catch (_: Exception) {
                    AppState.message = "Не удалось запустить тест"
                } finally {
                    runCatching { Health.save(ctx) }
                    AppState.gameBusy = false; release()
                }
            }.start()
        } catch (_: Exception) { AppState.gameBusy = false; release() }
    }

    /** Sequential, with the existing explicit traffic/time cap for each candidate. */
    fun speedAll(url: String, list: List<Server> = gameCandidates()) {
        if (AppState.speedAllBusy) return
        if (!acquire()) { AppState.message = "Подождите: идёт другой замер"; return }
        AppState.speedAllBusy = true; AppState.speedResults.clear()
        val engine = ServerProbeEngine(AppState.context(), AppState.balancerStrategy, ::current)
        try {
            Thread {
                try {
                    engine.run(list.take(10), 1, onFailure = { t, note ->
                        if (engine.current(t)) AppState.speedResults[t.server.id] = SpeedResult(0L, 0L, 0L, note)
                    }) { endpoint ->
                        val result = SpeedTest.measure(endpoint.connector, url, SpeedTest.ALL_SECONDS, SpeedTest.ALL_MAX_BYTES)
                        if (engine.current(endpoint.target)) AppState.speedResults[endpoint.target.server.id] = result
                    }
                } catch (_: Exception) {
                    AppState.message = "Не удалось запустить проверку"
                } finally {
                    AppState.speedAllBusy = false; release()
                }
            }.start()
        } catch (_: Exception) { AppState.speedAllBusy = false; release() }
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
