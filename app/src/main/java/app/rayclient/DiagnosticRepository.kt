package app.rayclient

import android.content.Context
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

internal data class ProbeSession(val serverId: String?, val since: Long, val token: Long, val path: String, val ready: Boolean)
internal data class DiagnosticUiState(
    val report: String?, val diagnosticBusy: Boolean, val speed: SpeedResult?,
    val appTraffic: AppTraffic.Result?, val appTrafficBusy: Boolean,
    val speedAllBusy: Boolean, val speedResults: Map<String, SpeedResult>,
    val candidates: List<Server>, val selected: Server?, val session: ProbeSession,
    val logTail: String
)
/** A report may be produced while disconnected; ownership still includes the selected link and connection epoch. */
internal class DiagnosticOwner(private val session: ProbeSession, private val link: String?) {
    fun matches(current: ProbeSession, currentLink: String?): Boolean =
        session == current && link == currentLink
}
internal enum class DiagnosticKind { WIZARD, SERVER, PORTS, ALL_PORTS }
internal object DiagnosticRequestPolicy {
    fun sameSession(original: ProbeSession, current: ProbeSession): Boolean =
        original.ready && current.ready && original == current
    fun allow(kind: DiagnosticKind, directConsent: Boolean): Boolean =
        kind != DiagnosticKind.PORTS && kind != DiagnosticKind.ALL_PORTS || directConsent
}
internal interface DiagnosticRepository {
    val snapshots: Flow<DiagnosticUiState>
    fun current(): DiagnosticUiState
    suspend fun run(kind: DiagnosticKind, server: Server?): String
    suspend fun speed(session: ProbeSession, url: String): SpeedResult
    suspend fun traffic(period: AppTraffic.Period): AppTraffic.Result?
    fun setDiagnosticBusy(busy: Boolean)
    fun setReport(report: String?, owner: DiagnosticOwner? = null)
    fun setSpeed(result: SpeedResult?, owner: ProbeSession? = null)
    fun setTrafficBusy(busy: Boolean)
    fun setTraffic(result: AppTraffic.Result?)
    fun speedAll(url: String, candidates: List<Server>)
    fun clearLog()
    fun clearTraffic()
}

internal class LegacyDiagnosticRepository(context: Context) : DiagnosticRepository {
    private val app = context.applicationContext
    private fun session() = ProbeSession(AppState.selectedId, RayVpnService.since,
        ConnectionEvidence.token, Pinger.probePath, RayVpnService.connected && !RayVpnService.busy &&
            !RayVpnService.blocked && !RayVpnService.switching && Pinger.probePath.isNotBlank())
    override val snapshots = snapshotFlow { current() }
    @Volatile private var speedSession: ProbeSession? = null
    private var reportOwner by androidx.compose.runtime.mutableStateOf<DiagnosticOwner?>(null)
    override fun current(): DiagnosticUiState {
        val current = session()
        val result = SpeedTest.last.takeIf { speedSession?.let { DiagnosticRequestPolicy.sameSession(it, current) } == true }
        val selected = AppState.servers.firstOrNull { it.id == current.serverId }
        val report = AppState.diag.takeIf { reportOwner?.matches(current, selected?.link) == true || Demo.active }
        return DiagnosticUiState(report, AppState.diagBusy, result,
        AppState.appTraffic, AppState.appTrafficBusy, AppState.speedAllBusy, AppState.speedResults.toMap(),
        HealthUi.version.let { Pinger.gameCandidates() }, selected,
        current, RayVpnService.logTail)
    }
    override suspend fun run(kind: DiagnosticKind, server: Server?): String = withContext(Dispatchers.IO) {
        when (kind) {
            DiagnosticKind.WIZARD -> {
                val w = ConnWizard.run(app, server)
                if (server != null && !ConnWizard.hasCause(w)) w + "\n\n— Подробная проверка сервера —\n" + Diagnostics.run(server) else w
            }
            DiagnosticKind.SERVER -> server?.let { Diagnostics.run(it) }.orEmpty()
            DiagnosticKind.PORTS -> LeakCheck.run()
            DiagnosticKind.ALL_PORTS -> LeakCheck.run(true)
        }
    }
    override suspend fun speed(session: ProbeSession, url: String) = withContext(Dispatchers.IO) {
        SpeedTest.measure(Pinger.connector(session.path), url.ifBlank { SpeedTest.DEFAULT_URL })
    }
    override suspend fun traffic(period: AppTraffic.Period) = withContext(Dispatchers.IO) { AppTraffic.query(app, period) }
    override fun setDiagnosticBusy(busy: Boolean) { AppState.diagBusy = busy }
    override fun setReport(report: String?, owner: DiagnosticOwner?) {
        if (report != null && owner?.matches(session(), AppState.servers.firstOrNull { it.id == AppState.selectedId }?.link) != true) return
        reportOwner = if (report == null) null else owner
        AppState.diag = report
    }
    override fun setSpeed(result: SpeedResult?, owner: ProbeSession?) {
        if (result != null && (owner == null || !DiagnosticRequestPolicy.sameSession(owner, session()))) return
        speedSession = if (result == null) null else owner
        SpeedTest.last = result
    }
    override fun setTrafficBusy(busy: Boolean) { AppState.appTrafficBusy = busy }
    override fun setTraffic(result: AppTraffic.Result?) { AppState.appTraffic = result }
    override fun speedAll(url: String, candidates: List<Server>) {
        if (AppState.frozen || Demo.active || AppState.speedAllBusy) return
        val valid = candidates.filter { candidate -> AppState.servers.any { it.id == candidate.id && it.link == candidate.link } }
        if (valid.isNotEmpty()) Pinger.speedAll(url.ifBlank { SpeedTest.DEFAULT_URL }, valid)
    }
    override fun clearLog() {
        if (AppState.frozen || Demo.active) return
        if (runCatching { java.io.File(app.filesDir, "xray.log").writeText("") }.isSuccess) {
            RayVpnService.logTail = ""
            AppState.message = I18n.tr("Журнал Xray очищен")
        }
    }
    override fun clearTraffic() {
        if (!AppState.frozen && !Demo.active) { TrafficLog.clear(); TrafficLog.save(app) }
    }
}

internal data class DnsInspection(val plain: DnsAuditResult?, val encrypted: EncryptedDnsRouteResult?, val privateDns: AndroidPrivateDnsMode)

/** Snapshot identity for visible routing settings and connection changes. No credentials. */
internal data class DnsInspectionKey(
    val profile: String,
    val rules: List<List<Any>>,
    val settings: List<Any>,
    val token: Long
)
internal data class OwnedDnsInspection(val value: DnsInspection, val key: DnsInspectionKey) {
    fun current(currentKey: DnsInspectionKey): DnsInspection? = value.takeIf { key == currentKey }
}
internal data class ShieldUiState(
    val checks: List<Check>, val score: ShieldScore, val family: FamilyHttpSnapshot?,
    val history: List<ShieldAuditEntry>, val busy: Boolean, val ready: Boolean, val connected: Boolean,
    val since: Long, val blockV6: Boolean, val routeDescription: String,
    val ports: Boolean, val rootOn: Boolean, val ownersBusy: Boolean, val owners: PortOwnersResult?,
    val traceBusy: Boolean, val trace: TraceResult?, val truthBusy: Boolean, val truth: TruthResult?
)
internal interface ShieldRepository {
    fun current(): ShieldUiState
    suspend fun inspectDns(): DnsInspection
    fun dnsKey(): DnsInspectionKey
    fun full()
    fun family()
    fun compareDirect()
    fun clearHistory()
    fun owners()
    fun traces()
    fun truth()
    fun strengthen(acts: List<Act>)
}
internal class LegacyShieldRepository(context: Context) : ShieldRepository {
    private val app = context.applicationContext
    override fun current(): ShieldUiState {
        val checks = Shield.evaluate(app)
        return ShieldUiState(checks, Shield.score(checks), FamilyHttpProbe.current(System.currentTimeMillis()),
            ShieldAuditHistory.entries.toList(), AppState.shieldBusy,
            RayVpnService.connected && !RayVpnService.busy && !RayVpnService.blocked && !RayVpnService.switching &&
                RayVpnService.since > 0L && Pinger.probePath.isNotBlank(),
            RayVpnService.connected, RayVpnService.since, AppState.blockV6,
            DnsRoutePolicy.describe(RoutingOptions(rules = AppState.rules.toList(), doh = AppState.dnsDoh,
                blockV6 = AppState.blockV6, fakeDns = AppState.fakeDns, defaultAction = AppState.defaultAction)),
            AppState.shieldNet?.ports?.isNotEmpty() == true, AppState.rootOn, AppState.ownersBusy,
            AppState.portOwners, AppState.traceBusy, AppState.traceResult, AppState.truthBusy, AppState.truthResult)
    }
    override fun dnsKey() = DnsInspectionKey(
        AppState.activeProfile,
        AppState.rules.map { listOf(it.kind, it.value, it.action, it.enabled) },
        listOf(AppState.presets.toSet(), AppState.exceptRu, AppState.useWhitelist,
            AppState.ruGeo, AppState.ruGeoAt, AsnUi.version, AppState.domainStrategy,
            AppState.transport, AppState.gameMode, AppState.dnsIps().toList(), AppState.dnsDoh,
            AppState.dnsTcp, AppState.dnsQuery, AppState.fakeDns, AppState.blockV6,
            AppState.blockAds, AppState.bypassLan, AppState.sniff, AppState.defaultAction,
            RayVpnService.connected, RayVpnService.busy, RayVpnService.blocked,
            RayVpnService.switching, RayVpnService.since, AndroidPrivateDnsObservation.read(app)),
        ConnectionEvidence.token
    )
    override suspend fun inspectDns(): DnsInspection = withContext(Dispatchers.IO) {
        val options = runCatching { AppState.routingOptions() }.getOrNull()
        val resolvers = AppState.dnsIps()
        DnsInspection(options?.let { DnsRouteAudit.inspect(it, resolvers) },
            options?.let { EncryptedDnsRouteAudit.inspect(it, resolvers) }, AndroidPrivateDnsObservation.read(app))
    }
    override fun full() { if (!AppState.frozen && !Demo.active && !AppState.shieldBusy) Shield.runFull() }
    override fun family() { if (!AppState.frozen && !Demo.active) FamilyHttpProbe.check() }
    override fun compareDirect() { if (!AppState.frozen && !Demo.active) Shield.runNet(compareDirectIp = true) }
    override fun clearHistory() = ShieldAuditHistory.clear()
    override fun owners() { if (!AppState.frozen && !Demo.active && AppState.rootOn && !AppState.ownersBusy) PortOwners.run(app) }
    override fun traces() { if (!AppState.frozen && !Demo.active && !AppState.traceBusy) VpnTraces.run(app) }
    override fun truth() { if (!AppState.frozen && !Demo.active && AppState.rootOn && !AppState.truthBusy) VpnTruth.run() }
    override fun strengthen(acts: List<Act>) {
        synchronized(AppState) {
            if (AppState.frozen) return
            if (Act.KILL in acts) AppState.killSwitch = true
            if (Act.DOH in acts) AppState.dnsDoh = true
            if (Act.RECONNECT in acts) AppState.reconnectNet = true
            AppState.save()
        }
    }
}

internal data class GameUiState(val mode: Boolean, val target: String, val live: GameLive?,
    val results: List<GameRow>, val busy: Boolean, val hasServers: Boolean, val selectedId: String?,
    val connected: Boolean, val apps: List<String>, val appMode: Int)
internal interface GameRepository {
    val snapshots: Flow<GameUiState>
    fun current(): GameUiState
    fun setMode(enabled: Boolean)
    fun setTarget(target: String)
    fun test()
    fun addGames(packages: List<String>)
    fun setAppMode(mode: Int)
}
internal object LegacyGameRepository : GameRepository {
    override val snapshots = snapshotFlow { current() }
    override fun current() = GameUiState(AppState.gameMode, AppState.gameTarget, AppState.gameLive,
        AppState.gameResults.toList(), AppState.gameBusy, AppState.servers.isNotEmpty(), AppState.selectedId,
        RayVpnService.connected, AppState.apps.toList(), AppState.appMode)
    override fun setMode(enabled: Boolean) {
        synchronized(AppState) {
            if (AppState.frozen || AppState.gameMode == enabled) return
            AppState.gameMode = enabled
            AppState.save()
        }
        if (!Demo.active && RayVpnService.connected) RayVpnService.requestReload()
    }
    override fun setTarget(target: String) {
        synchronized(AppState) {
            if (AppState.frozen || AppState.gameBusy || !DiagnosticPresentation.validGameTarget(target) || AppState.gameTarget == target) return
            AppState.gameLive = null
            AppState.gameResults = emptyList()
            AppState.gameTarget = target
            AppState.save()
        }
    }
    override fun test() {
        if (!AppState.frozen && !Demo.active && !AppState.gameBusy && AppState.servers.isNotEmpty()) Pinger.gameTest()
    }
    override fun addGames(packages: List<String>) {
        synchronized(AppState) {
            if (AppState.frozen) return
            packages.distinct().forEach { if (it !in AppState.apps) AppState.apps += it }
            AppState.save()
            AppState.message = I18n.tr(if (packages.isEmpty()) "Игры с категорией «Игры» не найдены, выберите вручную" else "Добавлено игр: ${packages.size}")
        }
    }
    override fun setAppMode(mode: Int) {
        synchronized(AppState) {
            if (AppState.frozen || mode !in 0..2) return
            AppState.appMode = mode
            AppState.save()
        }
    }
}
