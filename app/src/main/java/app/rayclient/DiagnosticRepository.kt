package app.rayclient

import android.content.Context
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive

internal data class ProbeSession(val serverId: String?, val since: Long, val token: Long, val path: String, val ready: Boolean,
    val link: String? = null)
/** Independent traffic presentation; unrelated diagnostics must not be evaluated to read it. */
internal data class DiagnosticAppTrafficState(val appTraffic: AppTraffic.Result?, val appTrafficBusy: Boolean)

internal data class DiagnosticUiState(
    val report: String?, val diagnosticBusy: Boolean, val speed: SpeedResult?,
    val appTraffic: AppTraffic.Result?, val appTrafficBusy: Boolean,
    val speedAllBusy: Boolean, val speedResults: Map<String, SpeedResult>,
    val candidates: List<Server>, val selected: Server?, val session: ProbeSession,
    val logTail: String
)
/** A report may be produced while disconnected; ownership still includes the selected link and connection epoch. */
internal class DiagnosticOwner(private val session: ProbeSession, private val link: String?) {
    private val transport = session.copy(link = null)
    fun matches(current: ProbeSession, currentLink: String?): Boolean =
        session == current && link == currentLink
    fun allows(current: ProbeSession, currentLink: String?, active: Boolean, frozen: Boolean, demo: Boolean): Boolean =
        active && !frozen && !demo && matches(current, currentLink)
    fun allowsTransport(current: ProbeSession, active: Boolean, frozen: Boolean, demo: Boolean): Boolean =
        active && !frozen && !demo && transport == current
}

/** The root dialog only needs a validated report. An absent report requires no catalog/session read. */
internal fun visibleDiagnosticReport(report: String?, owner: DiagnosticOwner?, demo: Boolean,
                                     current: () -> ProbeSession): String? {
    if (report == null || demo) return report
    if (owner == null) return null
    val session = current()
    return report.takeIf { owner.matches(session, session.link) }
}

internal fun requireDiagnosticActive(allowed: () -> Boolean) {
    if (!allowed()) throw java.util.concurrent.CancellationException("diagnostic no longer current")
}
internal enum class DiagnosticKind { WIZARD, SERVER, PORTS, ALL_PORTS }
internal object DiagnosticRequestPolicy {
    fun sameSession(original: ProbeSession, current: ProbeSession): Boolean =
        original.ready && current.ready && original == current
    /** Hot-path guard: avoid catalog lookup on every bounded socket read. Full identity is checked before and after the operation. */
    fun continueSpeed(original: ProbeSession, current: ProbeSession, active: Boolean, frozen: Boolean, demo: Boolean): Boolean =
        active && !frozen && !demo && original.ready && current.ready && original.since > 0L &&
            original.serverId == current.serverId && original.since == current.since &&
            original.token == current.token && original.path == current.path
    fun allow(kind: DiagnosticKind, directConsent: Boolean): Boolean =
        kind != DiagnosticKind.PORTS && kind != DiagnosticKind.ALL_PORTS || directConsent
}
internal interface DiagnosticRepository {
    val snapshots: Flow<DiagnosticUiState>
    fun current(): DiagnosticUiState
    val reports: Flow<String?>
    val appTrafficSnapshots: Flow<DiagnosticAppTrafficState>
    fun currentAppTraffic(): DiagnosticAppTrafficState
    suspend fun run(kind: DiagnosticKind, server: Server?, owner: DiagnosticOwner): String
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
    private fun transport(): ProbeSession {
        val selected = AppState.selectedId
        return ProbeSession(selected, RayVpnService.since,
            ConnectionEvidence.token, Pinger.probePath, RayVpnService.connected && !RayVpnService.busy &&
                !RayVpnService.blocked && !RayVpnService.switching && RayVpnService.since > 0L && Pinger.probePath.isNotBlank())
    }
    private fun session(): ProbeSession = transport().let { transport ->
        transport.copy(link = AppState.servers.firstOrNull { it.id == transport.serverId }?.link)
    }
    override val snapshots = ConnectionEvidence.observe { snapshotFlow { current() } }
    override fun currentAppTraffic() = DiagnosticAppTrafficState(AppState.appTraffic, AppState.appTrafficBusy)
    override val appTrafficSnapshots = snapshotFlow { currentAppTraffic() }
    @Volatile private var speedSession: ProbeSession? = null
    private var reportOwner by androidx.compose.runtime.mutableStateOf<DiagnosticOwner?>(null)
    // Keep generation invalidation even if observable Compose fields do not change.
    override val reports = ConnectionEvidence.observe {
        snapshotFlow { visibleDiagnosticReport(AppState.diag, reportOwner, Demo.active, ::session) }
    }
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
    override suspend fun run(kind: DiagnosticKind, server: Server?, owner: DiagnosticOwner): String = withContext(Dispatchers.IO) {
        val context = coroutineContext
        val allowed = { owner.allowsTransport(transport(), context.isActive, AppState.frozen, Demo.active) }
        fun validate() {
            val current = session()
            requireDiagnosticActive { owner.allows(current, current.link, context.isActive, AppState.frozen, Demo.active) }
        }
        validate()
        val result = when (kind) {
            DiagnosticKind.WIZARD -> {
                val w = ConnWizard.run(app, server, allowed)
                validate()
                if (server != null && !ConnWizard.hasCause(w)) w + "\n\n— Подробная проверка сервера —\n" + Diagnostics.run(server, allowed) else w
            }
            DiagnosticKind.SERVER -> server?.let { Diagnostics.run(it, allowed) }.orEmpty()
            DiagnosticKind.PORTS -> LeakCheck.run(allowed = allowed)
            DiagnosticKind.ALL_PORTS -> LeakCheck.run(true, allowed)
        }
        validate()
        result
    }
    override suspend fun speed(session: ProbeSession, url: String) = withContext(Dispatchers.IO) {
        val owner = coroutineContext
        if (!DiagnosticRequestPolicy.sameSession(session, this@LegacyDiagnosticRepository.session()))
            return@withContext SpeedResult(0, 0, 0, "Отменено")
        val result = SpeedTest.measure(Pinger.connector(session.path), url.ifBlank { SpeedTest.DEFAULT_URL }, allowed = {
            DiagnosticRequestPolicy.continueSpeed(session, transport(), owner.isActive, AppState.frozen, Demo.active)
        })
        owner.ensureActive()
        if (DiagnosticRequestPolicy.sameSession(session, this@LegacyDiagnosticRepository.session()) && !AppState.frozen && !Demo.active)
            result else SpeedResult(0, 0, 0, "Отменено")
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
