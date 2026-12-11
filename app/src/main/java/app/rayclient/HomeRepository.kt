package app.rayclient

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.time.LocalDate
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

internal data class HomeConnection(
    val connected: Boolean,
    val busy: Boolean,
    val blocked: Boolean,
    val switching: Boolean,
    val selecting: Boolean,
    val since: Long,
    val selectedId: String?,
    val evidenceToken: Long,
    val socketPath: String
) {
    val idle: Boolean get() = !connected && !busy && !blocked && !switching && !selecting
    val canProbe: Boolean get() = connected && !busy && !blocked && !switching && since > 0 && socketPath.isNotBlank()
}
internal data class HomeSource(
    val connection: HomeConnection,
    val status: String,
    val hint: String,
    val selected: Server?,
    val hasServers: Boolean,
    val uptime: Double?,
    val killSwitch: Boolean,
    val gameMode: Boolean,
    val gamePing: Int?,
    val myIp: String,
    val down: List<Long>,
    val up: List<Long>,
    val total: Long,
    val today: Long,
    val proof: EvidenceSnapshot?,
    val failoverAdvisory: FailoverAdvisory? = null,
    val hasAlternative: Boolean = false,
    val recommendationsEnabled: Boolean = true
)
internal data class QuickSelection(val selectedId: String?, val token: Long, val pool: List<Server>)
internal data class QuickStart(val serverId: String, val token: Long, val link: String,
    val plan: AutoPlan? = null, val strategy: Int = 0, val evidence: SmartConnectEvidence? = null) {
    fun matches(server: Server?): Boolean = server?.id == serverId && server.link == link
    override fun toString() = "QuickStart(serverId=$serverId, token=$token)"
}

internal interface HomeRepository {
    val snapshots: Flow<HomeSource>
    fun current(): HomeSource
    fun beginQuick(): QuickSelection?
    suspend fun findBest(selection: QuickSelection): SmartConnectResult?
    fun finishQuick(selection: QuickSelection, best: SmartConnectResult?): QuickStart?
    fun cancelQuick()
    fun canStart(request: QuickStart): Boolean
    suspend fun readIp(connection: HomeConnection): String
    fun publishIp(connection: HomeConnection, value: String)
    fun checkAccess()
    fun toggleKillSwitch()
    fun requestAdd()
    fun showShield()
    fun showJournal()
    fun showGame()
}

/** One bridge to the existing VPN service, preferences and monitoring stores. */
internal object LegacyHomeRepository : HomeRepository {
    private var healthCacheKey: Triple<String?, Int, Long>? = null
    private var cachedUptime: Double? = null
    private var trafficCacheKey: Pair<Long, LocalDate>? = null
    private var cachedToday = 0L
    @Synchronized private fun uptime(link: String?, version: Int): Double? {
        val key = Triple(link, version, System.currentTimeMillis() / 60_000L)
        if (key != healthCacheKey) {
            cachedUptime = link?.let { Health.stats(it)?.takeIf { stat -> stat.n >= 3 }?.uptime }
            healthCacheKey = key
        }
        return cachedUptime
    }
    @Synchronized private fun today(tick: Long): Long {
        val date = LocalDate.now()
        val key = tick to date
        if (key != trafficCacheKey) {
            cachedToday = TrafficLog.lastDays(1, date).let { it.first + it.second }
            trafficCacheKey = key
        }
        return cachedToday
    }
    private fun connection() = HomeConnection(RayVpnService.connected, RayVpnService.busy,
        RayVpnService.blocked, RayVpnService.switching, AppState.quickBusy, RayVpnService.since,
        AppState.selectedId, ConnectionEvidence.token, Pinger.probePath)
    // Cache belongs to an active collector, not to the application singleton.
    override val snapshots: Flow<HomeSource> = flow {
        val catalog = HomeCatalogCache()
        emitAll(ConnectionEvidence.observe { snapshotFlow { current(catalog) } })
    }
    override fun current(): HomeSource = current(null)
    private fun current(cache: HomeCatalogCache?): HomeSource {
        val link = connection()
        // SnapshotStateList.toList exposes the immutable snapshot without copying it.
        val servers = AppState.servers.toList()
        val catalog = cache?.get(servers, link.selectedId) ?: HomeCatalogMetadata.from(servers, link.selectedId)
        val selected = catalog.selected
        val health = uptime(selected?.link, HealthUi.version)
        val today = today(TrafficLog.tick)
        return HomeSource(link, RayVpnService.state, RayVpnService.hint, selected, catalog.hasServers,
            health, AppState.killSwitchEffective(), AppState.gameMode,
            AppState.gameLive?.avg, AppState.myIp, Speed.down.toList(), Speed.up.toList(), Speed.total, today,
            ConnectionEvidence.snapshot, RayVpnService.failoverAdvisory.takeIf { AppState.autoSwitch && !Demo.active },
            catalog.hasAlternative,
            !AppState.frozen && !Demo.active)
    }
    override fun beginQuick(): QuickSelection? = synchronized(AppState) {
        val link = connection()
        if (!link.idle || AppState.frozen || Demo.active || AppState.servers.isEmpty()) return null
        val pool = AppState.servers.filter { it.link in AppState.favs }.ifEmpty { AppState.servers.toList() }
        AppState.quickBusy = true
        QuickSelection(link.selectedId, link.evidenceToken, pool)
    }
    override suspend fun findBest(selection: QuickSelection): SmartConnectResult? =
        suspendCancellableCoroutine { continuation ->
            val owner = Pinger.smartConnect(selection.pool) { best ->
                if (continuation.isActive) continuation.resume(best)
            }
            if (owner != null) continuation.invokeOnCancellation { Pinger.cancelTask(owner) }
        }
    override fun finishQuick(selection: QuickSelection, best: SmartConnectResult?): QuickStart? = synchronized(AppState) {
        val link = connection()
        AppState.quickBusy = false
        if (!HomeActionPolicy.quickStillCurrent(selection, link) || AppState.frozen || Demo.active) return null
        val candidate = selection.pool.firstOrNull { it.id == best?.decision?.serverId }
        if (candidate == null || best == null) {
            AppState.message = I18n.tr("Не нашёл отвечающих серверов")
            return null
        }
        val current = AppState.servers.firstOrNull { it.id == candidate.id }
        val plan = if (candidate.isAuto) AutoStore.get(AppState.context(), candidate.link) else null
        if (!best.matches(current, plan, AppState.balancerStrategy, AppState.pingUrl,
                android.os.SystemClock.elapsedRealtime())) return null
        // IDs may survive a refresh; commit only the measured route and only after accepted save.
        if (!IdleServerSelection.commit(candidate)) return null
        AppState.message = I18n.tr("Smart Connect: ${best.decision.pingMs} мс, история: ${best.decision.historyCount} проверок")
        QuickStart(candidate.id, link.evidenceToken, candidate.link, plan, best.strategy, best.evidence)
    }
    override fun cancelQuick() { AppState.quickBusy = false }
    override fun canStart(request: QuickStart): Boolean = synchronized(AppState) {
        val server = AppState.servers.firstOrNull { it.id == request.serverId }
        HomeActionPolicy.canStart(request, connection()) && !AppState.frozen && !Demo.active && request.matches(server) &&
            (request.evidence?.matches(AppState.pingUrl, android.os.SystemClock.elapsedRealtime()) != false) &&
            (server?.isAuto != true || (request.plan != null && request.strategy == AppState.balancerStrategy &&
                AutoStore.get(AppState.context(), request.link) === request.plan))
    }

    override suspend fun readIp(connection: HomeConnection): String = withContext(Dispatchers.IO) {
        val r = HeadProbe.get("http://api.ipify.org", Pinger.connector(connection.socketPath))
        if (r.ms >= 0) LeakCheck.parseIp(r.body) ?: "не разобрал ответ"
        else "ошибка: ${r.note}"
    }
    override fun publishIp(connection: HomeConnection, value: String) {
        if (HomeActionPolicy.sameProbeSession(connection, this.connection())) AppState.myIp = value
    }
    override fun checkAccess() = ConnectionEvidence.check()
    override fun toggleKillSwitch() {
        synchronized(AppState) {
            try {
                SettingsMutation.apply(AppState.frozen, Demo.active, {
                    set(AppState::killSwitch, !AppState.killSwitchEffective())
                    set(AppState::scenarioKs, 0)
                }) { AppState.trySave() }
            } catch (_: Exception) {
                AppState.message = "Не удалось подтвердить сохранение. Перезапустите приложение."
            }
        }
    }
    override fun requestAdd() { AppState.showAdd = true }
    override fun showShield() { AppState.showShield = true }
    override fun showJournal() { AppState.showJournal = true }
    override fun showGame() { AppState.showGame = true }
}
