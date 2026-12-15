package app.rayclient

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
    private val tasks = ProbeTasks()
    internal val taskState = tasks.state
    internal fun cancelTask(id: Long) = tasks.cancel(id)
    private fun begin(kind: ProbeKind, list: List<Server>): Long? =
        if (AppState.frozen || Demo.active) null else tasks.begin(kind, list.map { it.id })
    private fun active(id: Long) = tasks.accepting(id) && !AppState.frozen
    private fun outcome(ok: Boolean) = if (ok) BatchProbeOutcome.SUCCESS else BatchProbeOutcome.FAILURE
    private fun current(sv: Server): Boolean = !AppState.frozen && AppState.servers.any { it.id == sv.id && it.link == sv.link }

    fun connector(path: String) = Connector { t -> LocalConn(path, t) }

    /** «Через сам сервер» в фоновом потоке. */
    fun viaServers(list: List<Server> = AppState.servers.toList(), fast: Boolean = false, onDone: ((String?) -> Unit)? = null) {
        launchHead(list, fast, onDone, null)
    }

    internal fun smartConnect(list: List<Server>, onDone: (SmartConnectResult?) -> Unit): Long? =
        launchHead(list, true, null, onDone)

    private fun launchHead(list: List<Server>, fast: Boolean, onDone: ((String?) -> Unit)?,
                           onSmart: ((SmartConnectResult?) -> Unit)?): Long? {
        val id = begin(if (fast) ProbeKind.QUICK else ProbeKind.HEAD, list) ?: run {
            onDone?.invoke(null); onSmart?.invoke(null); return null
        }
        AppState.pingBusy = true
        try {
            Thread { runBatchAcquired(id, list, fast, if (fast) HealthMethod.QUICK else HealthMethod.HEAD,
                onDone, onSmart = onSmart) }.start()
        } catch (_: Exception) {
            AppState.pingBusy = false; tasks.finish(id); onDone?.invoke(null); onSmart?.invoke(null)
            return null
        }
        return id
    }

    /**
     * Синхронный замер: временный Xray с отдельным сокетом на каждый сервер. Портов не открывается, подключение к VPN не нужно.
     * Каждый результат пишется в историю (рейтинг стабильности). onDone получает id лучшего сервера по рейтингу или null.
     */
    fun runBatch(list0: List<Server>, fast: Boolean, onDone: ((String?) -> Unit)? = null) {
        val id = begin(ProbeKind.MONITOR, list0) ?: run { onDone?.invoke(null); return }
        AppState.pingBusy = true
        runBatchAcquired(id, list0, fast, HealthMethod.MONITOR, onDone)
    }

    internal fun runMonitor(list: List<Server>, allowed: () -> Boolean): Map<String, Int>? {
        if (list.isEmpty() || !allowed()) return null
        val id = begin(ProbeKind.MONITOR, list) ?: return null
        var results: Map<String, Int>? = null
        AppState.pingBusy = true
        runBatchAcquired(id, list, true, HealthMethod.MONITOR, null, allowed,
            onMonitor = { results = it })
        return results
    }

    private fun runBatchAcquired(id: Long, list0: List<Server>, fast: Boolean, method: HealthMethod,
                                 onDone: ((String?) -> Unit)?, allowed: () -> Boolean = { true },
                                 onSmart: ((SmartConnectResult?) -> Unit)? = null,
                                 onMonitor: ((Map<String, Int>?) -> Unit)? = null) {
        val list = list0.filter { current(it) }
        val ctx = AppState.context()
        val url = AppState.pingUrl
        val strategy = AppState.balancerStrategy
        val engine = ServerProbeEngine(ctx, strategy, { allowed() && active(id) && current(it) })
        val successful = java.util.concurrent.ConcurrentHashMap<String, Triple<ServerProbeEngine.Target, Int, Long>>()
        try {
            engine.run(list, AppState.pingWorkers(6), onFailure = { target, note ->
                tasks.complete(id, target.server.id, BatchProbeOutcome.FAILURE) {
                    if (engine.current(target)) {
                        AppState.pingNotes[target.server.id] = note
                        AppState.pings[target.server.id] = -1
                    }
                }
            }) { endpoint ->
                val r = HeadProbe.head(url, endpoint.connector, if (fast) 3500 else 8000, !fast) { engine.current(endpoint.target) }
                val target = endpoint.target
                if (engine.current(target)) {
                    val sv = target.server
                    tasks.complete(id, sv.id, outcome(r.ms >= 0)) {
                        if (engine.current(target)) {
                            AppState.pingNotes[sv.id] = if (endpoint.protocol == "hysteria2" && r.note == "таймаут") "таймаут: Hysteria2 идёт по UDP, сеть может его блокировать" else r.note
                            AppState.pings[sv.id] = r.ms
                            if (r.ms > 0) successful[sv.id] = Triple(target, r.ms, android.os.SystemClock.elapsedRealtime())
                            if (r.note != HeadProbe.PROXY_UNAVAILABLE) Health.add(sv.link, r.ms >= 0, r.ms, method = method)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            AppState.message = "Не удалось запустить проверку"
        } finally {
            runCatching { Health.save(ctx) }
            if (!allowed()) tasks.cancel(id)
            // Rank only freshly measured targets. Do not read mutable catalog ping values for Smart Connect.
            val measured = list.mapNotNull { successful[it.id] }.filter { engine.current(it.first) }
            val best = if (onDone == null) null else {
                val now = System.currentTimeMillis()
                val elapsed = android.os.SystemClock.elapsedRealtime()
                measured.filter { (target, _, measuredAt) ->
                    AppState.pingUrl == url && SmartConnectPolicy.fresh(measuredAt, elapsed) &&
                        (!target.server.isAuto || AppState.balancerStrategy == strategy)
                }.maxByOrNull { (target, ms) ->
                    if (target.server.isAuto) ServerRatingPolicy.unknown.score(ms)
                    else Health.rank(target.server.link, ms, now)
                }?.first?.server?.id
            }
            val smart = if (onSmart == null) null else {
                val now = System.currentTimeMillis()
                val elapsed = android.os.SystemClock.elapsedRealtime()
                val choice = SmartConnectPolicy.choose(measured.mapNotNull { (target, ms, measuredAt) ->
                    if (AppState.pingUrl != url || Demo.active ||
                        !SmartConnectPolicy.fresh(measuredAt, elapsed) ||
                        (target.server.isAuto && AppState.balancerStrategy != strategy)) null
                    else SmartConnectPolicy.evaluate(target.server.id, ms,
                        if (target.server.isAuto) emptyList() else Health.smartSamples(target.server.link, now),
                        now, autoPlan = target.server.isAuto)
                })
                choice?.let { decision ->
                    successful[decision.serverId]?.let { (target, _, measuredAt) ->
                        SmartConnectResult(decision, target, strategy, SmartConnectEvidence(url, measuredAt))
                            .takeIf { engine.current(target) && it.evidence.matches(AppState.pingUrl,
                                android.os.SystemClock.elapsedRealtime()) }
                    }
                }
            }
            AppState.pingBusy = false
            val finished = tasks.finish(id)
            val accepted = finished?.cancelling == false && !AppState.frozen
            onDone?.invoke(best.takeIf { accepted })
            onSmart?.invoke(smart.takeIf { accepted })
            if (onMonitor != null) {
                val complete = accepted && finished?.completed == finished?.total && allowed()
                onMonitor(if (complete) measured.associate { (target, ms) -> target.server.id to ms } else null)
            }
        }
    }

    /** Candidates include JSON auto plans, with the same favorite/rating limit for both tests. */
    fun gameCandidates(): List<Server> {
        val favorites = AppState.favs.toSet()
        val now = System.currentTimeMillis()
        return ProbeCandidateOrder.choose(AppState.servers.toList(), { it.link in favorites },
            { if (it.isAuto) ServerRatingPolicy.unknown.score() else Health.rank(it.link, now = now) }, 10)
    }

    private var gamingBatch by androidx.compose.runtime.mutableStateOf<SmartGamingBatch?>(null)

    internal fun clearGamingRecommendation() { gamingBatch = null }

    internal fun gamingRecommendation(): GameRow? = gamingRecommendationSnapshot()?.row

    internal fun gamingRecommendationSnapshot(): CurrentGamingRecommendation? {
        val batch = gamingBatch ?: return null
        if (AppState.gameBusy || AppState.frozen || Demo.active ||
            !batch.isCurrent(AppState.gameTarget, AppState.balancerStrategy, ConnectionEvidence.token,
                android.os.SystemClock.elapsedRealtime())) return null
        val current = AppState.servers.associateBy { it.id }
        val visible = AppState.gameResults
        val valid = batch.measurements.filter { measured ->
            val server = current[measured.row.id]
            val plan = if (server?.isAuto == true) AutoStore.get(AppState.context(), server.link) else null
            measured.row in visible && measured.matches(server, plan)
        }
        return SmartGamingPolicy.choose(valid.map { it.row })?.let {
            CurrentGamingRecommendation(it, SmartGamingPolicy.expiresAt(batch.startedAt))
        }
    }

    /** Shared isolated probe runtime; a failed setup is not a measured network loss. */
    fun gameTest(list: List<Server> = gameCandidates()) {
        if (AppState.gameBusy) return
        val targetText = AppState.gameTarget
        val target = GameStats.parseTarget(targetText)?.takeIf { DiagnosticPresentation.validGameTarget(targetText) }
            ?: run { AppState.message = "Некорректный адрес или порт."; return }
        val id = begin(ProbeKind.GAME, list.take(10)) ?: run { AppState.message = "Подождите: идёт другой замер"; return }
        AppState.gameBusy = true; AppState.gameResults = emptyList(); clearGamingRecommendation()
        val strategy = AppState.balancerStrategy
        val token = ConnectionEvidence.token
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val ctx = AppState.context()
        val engine = ServerProbeEngine(ctx, strategy, { active(id) && current(it) &&
            AppState.gameTarget == targetText && AppState.balancerStrategy == strategy && ConnectionEvidence.token == token })
        try {
            Thread {
                val rows = LinkedHashMap<String, GameRow>()
                val measured = LinkedHashMap<String, SmartGamingMeasurement>()
                var completed = false
                fun publish(t: ServerProbeEngine.Target, row: GameRow) {
                    synchronized(rows) {
                        if (engine.current(t)) {
                            rows[t.server.id] = row
                            measured[t.server.id] = SmartGamingMeasurement(t, row)
                            AppState.gameResults = SmartGamingPolicy.order(rows.values)
                        }
                    }
                }
                try {
                    engine.run(list.take(10), 8, onFailure = { t, note ->
                        tasks.complete(id, t.server.id, BatchProbeOutcome.FAILURE) {
                            publish(t, GameStats.row(t.server.id, t.server.name, Series(-1, emptyList(), note)))
                        }
                    }) { endpoint ->
                        val t = endpoint.target
                        val row = GameStats.row(t.server.id, t.server.name, Series_.run(endpoint.connector, target, SmartGamingPolicy.SERIES_SIZE, 2500, allowed = { engine.current(t) }))
                        tasks.complete(id, t.server.id, outcome(SmartGamingPolicy.recordable(row) && row.avg >= 0)) {
                            publish(t, row)
                            if (engine.current(t) && SmartGamingPolicy.recordable(row))
                                Health.add(t.server.link, row.loss < 50 && row.avg >= 0, row.avg, method = HealthMethod.GAME)
                        }
                    }
                    completed = true
                } catch (_: Exception) {
                    AppState.message = "Не удалось запустить тест"
                } finally {
                    runCatching { Health.save(ctx) }
                    val valid = synchronized(rows) { measured.values.filter { engine.current(it.target) } }
                    val finished = tasks.finish(id)
                    if (completed && finished?.cancelling == false && finished.completed == finished.total && !AppState.frozen) {
                        gamingBatch = SmartGamingBatch(targetText, strategy, token, startedAt, valid)
                    }
                    AppState.gameBusy = false
                }
            }.start()
        } catch (_: Exception) { AppState.gameBusy = false; tasks.finish(id) }
    }

    /** Sequential, with the existing explicit traffic/time cap for each candidate. */
    fun speedAll(url: String, list: List<Server> = gameCandidates()) {
        if (AppState.speedAllBusy) return
        val id = begin(ProbeKind.SPEED, list.take(10)) ?: run { AppState.message = "Подождите: идёт другой замер"; return }
        AppState.speedAllBusy = true; AppState.speedResults.clear()
        val engine = ServerProbeEngine(AppState.context(), AppState.balancerStrategy, { active(id) && current(it) })
        try {
            Thread {
                try {
                    engine.run(list.take(10), 1, onFailure = { t, note ->
                        tasks.complete(id, t.server.id, BatchProbeOutcome.FAILURE) {
                            if (engine.current(t)) AppState.speedResults[t.server.id] = SpeedResult(0L, 0L, 0L, note)
                        }
                    }) { endpoint ->
                        val result = SpeedTest.measure(endpoint.connector, url, SpeedTest.ALL_SECONDS, SpeedTest.ALL_MAX_BYTES) { engine.current(endpoint.target) }
                        tasks.complete(id, endpoint.target.server.id, outcome(result.ok)) {
                            if (engine.current(endpoint.target)) AppState.speedResults[endpoint.target.server.id] = result
                        }
                    }
                } catch (_: Exception) {
                    AppState.message = "Не удалось запустить проверку"
                } finally {
                    AppState.speedAllBusy = false; tasks.finish(id)
                }
            }.start()
        } catch (_: Exception) { AppState.speedAllBusy = false; tasks.finish(id) }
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
        val owner = begin(ProbeKind.VPN, listOf(server)) ?: return
        AppState.pingBusy = true
        try {
            Thread {
                try {
                    val r = HeadProbe.head(url, connector(path), allowed = { active(owner) && current(server) &&
                        RayVpnService.connected && ConnectionEvidence.token == token && probePath == path })
                    if (current(server) && AppState.selectedId == id && RayVpnService.connected &&
                        RayVpnService.since == since && ConnectionEvidence.token == token && probePath == path) {
                        tasks.complete(owner, id, outcome(r.ms >= 0)) {
                            if (current(server) && AppState.selectedId == id && RayVpnService.connected &&
                                RayVpnService.since == since && ConnectionEvidence.token == token && probePath == path) {
                                AppState.pingNotes[id] = r.note; AppState.pings[id] = r.ms
                            }
                        }
                    }
                } finally {
                    AppState.pingBusy = false; tasks.finish(owner)
                }
            }.start()
        } catch (_: Exception) { AppState.pingBusy = false; tasks.finish(owner) }
    }

    fun directBatch(list: List<Server>, mode: Int, workers: Int) {
        val targets = list.filter { !it.isAuto && current(it) }
        val id = begin(if (mode == 0) ProbeKind.TCP else ProbeKind.ICMP, targets) ?: return
        AppState.pingBusy = true
        try {
            Thread {
                try {
                    ProbeWorkers.forEach(targets, workers) { sv ->
                        if (!active(id) || !current(sv)) return@forEach
                        val result = runCatching {
                            val parsed = Links.parse(sv.link)
                            val ip = ProbeDns.shared.resolve(setOf(parsed.host), 8000) { active(id) }[parsed.host] ?: error("DNS")
                            if (!active(id)) return@forEach
                            val addr = InetAddress.getByName(ip)
                            if (mode == 0) {
                                val t0 = System.nanoTime()
                                java.net.Socket().use { it.connect(java.net.InetSocketAddress(addr, parsed.port), 3000) }
                                ((System.nanoTime() - t0) / 1_000_000).toInt()
                            } else IcmpPing.ping(addr).also { if (it < 0) error("нет ответа") }
                        }.getOrDefault(-1)
                        tasks.complete(id, sv.id, outcome(result >= 0)) {
                            if (current(sv)) { AppState.pings[sv.id] = result; AppState.pingNotes.remove(sv.id) }
                        }
                    }
                } finally {
                    AppState.pingBusy = false; tasks.finish(id)
                }
            }.start()
        } catch (_: Exception) { AppState.pingBusy = false; tasks.finish(id) }
    }

}

class SubWorker(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    override fun doWork(): Result {
        AppState.init(applicationContext)
        val lifetime = PeriodicWorkLifetime { !isStopped && AppState.autoUpd && !AppState.frozen && !Demo.active }
        if (!lifetime.allowed()) return Result.success()
        lifetime.forEach(AppState.subs.toList()) { sub ->
            AppState.refreshPeriodic(sub, lifetime::allowed)
        }
        return Result.success()
    }
}

/** Existing periodic worker; adapt only its catalog probes, never the active VPN watcher. */
class MonitorWorker(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    companion object {
        private val adaptive = AdaptiveMonitor()
        internal fun resetAdaptive() = adaptive.reset()
    }

    private fun scope(servers: List<Server>): MonitorScope? {
        // Bound memory; an unavailable network identity disables skipping.
        if (servers.size > 2000) return null
        val network = runCatching {
            applicationContext.getSystemService(android.net.ConnectivityManager::class.java)
                ?.activeNetwork?.networkHandle
        }.getOrNull() ?: return null
        return MonitorScope(network, AppState.pingUrl, AppState.balancerStrategy, ConnectionEvidence.token,
            AppState.monitorMin.coerceAtLeast(15) * 60_000L, AppState.monitorWifi,
            servers.filterNot { it.isAuto }.associate { it.id to it.link })
    }

    override fun doWork(): Result {
        AppState.init(applicationContext)
        val lifetime = PeriodicWorkLifetime { !isStopped && AppState.monitor && !AppState.frozen && !Demo.active }
        val allowed = lifetime::allowed
        if (!allowed()) {
            adaptive.reset()
            return Result.success()
        }
        val servers = AppState.servers.toList()
        if (!allowed() || servers.isEmpty()) {
            adaptive.reset()
            return Result.success()
        }
        val before = scope(servers)
        val saver = applicationContext.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true
        val ids = adaptive.select(before, servers.map { it.id }, saver, android.os.SystemClock.elapsedRealtime()).toSet()
        val due = servers.filter { it.id in ids }
        if (due.isEmpty()) return Result.success()
        val results = Pinger.runMonitor(due, allowed)
        if (allowed() && before == scope(AppState.servers.toList())) {
            adaptive.record(before, due.map { it.id }, results.orEmpty(), android.os.SystemClock.elapsedRealtime())
        } else {
            adaptive.reset()
        }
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
        MonitorWorker.resetAdaptive()
        val wm = WorkManager.getInstance(ctx)
        if (!AppState.monitor) { wm.cancelUniqueWork("monitor"); return }
        val req = PeriodicWorkRequestBuilder<MonitorWorker>(AppState.monitorMin.coerceAtLeast(15).toLong(), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (AppState.monitorWifi) NetworkType.UNMETERED else NetworkType.CONNECTED).build()).build()
        wm.enqueueUniquePeriodicWork("monitor", ExistingPeriodicWorkPolicy.UPDATE, req)
    }
}
