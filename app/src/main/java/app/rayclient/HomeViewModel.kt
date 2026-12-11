package app.rayclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal enum class HomePowerAction { STOP, START, ADD, CHOOSE, IGNORE }
internal object HomeActionPolicy {
    fun power(source: HomeSource): HomePowerAction =
        power(source.connection, source.hasServers, source.selected != null)

    fun power(connection: HomeConnection, hasServers: Boolean, hasSelection: Boolean): HomePowerAction =
        with(connection) {
            when {
                selecting -> HomePowerAction.IGNORE
                connected || busy || switching || blocked -> HomePowerAction.STOP
                !hasServers -> HomePowerAction.ADD
                !hasSelection -> HomePowerAction.CHOOSE
                else -> HomePowerAction.START
            }
        }

    /** Display the actual policy action, not an independently inferred status action. */
    fun label(action: HomePowerAction, connection: HomeConnection): String = when (action) {
        HomePowerAction.START -> "Подключиться"
        HomePowerAction.STOP -> if (connection.busy && !connection.connected &&
            !connection.switching && !connection.blocked) "Отменить подключение" else "Отключиться"
        HomePowerAction.ADD -> "Добавить сервер"
        HomePowerAction.CHOOSE -> "Выбрать сервер"
        HomePowerAction.IGNORE -> "Подбираю…"
    }
    fun quickStillCurrent(selection: QuickSelection, current: HomeConnection): Boolean =
        current.selecting && !current.connected && !current.busy && !current.switching && !current.blocked &&
            current.selectedId == selection.selectedId && current.evidenceToken == selection.token

    fun canStart(request: QuickStart, current: HomeConnection): Boolean =
        current.idle && current.selectedId == request.serverId && current.evidenceToken == request.token

    fun sameProbeSession(request: HomeConnection, current: HomeConnection): Boolean =
        request.canProbe && current.canProbe && request.since == current.since &&
            request.selectedId == current.selectedId && request.evidenceToken == current.evidenceToken &&
            request.socketPath == current.socketPath
}
/** Independent rendering inputs derived from the same authoritative screen snapshot. */
internal data class HomeChrome(
    val connection: HomeConnection, val status: String, val hint: String, val selected: Server?,
    val hasServers: Boolean, val uptime: Double?, val killSwitch: Boolean, val gameMode: Boolean,
    val gamePing: Int?, val myIp: String, val ipBusy: Boolean
) {
    val error get() = status.startsWith("Ошибка")
    val powerAction get() = HomeActionPolicy.power(connection, hasServers, selected != null)
    val presentation get() = HomeStatusPolicy.from(connection.connected, connection.busy || connection.selecting,
        connection.blocked, error, connection.selecting, connection.switching)
}

internal data class HomeTraffic(val down: List<Long>, val up: List<Long>, val total: Long, val today: Long)
internal data class HomeEvidence(val proof: EvidenceSnapshot?, val fresh: Boolean, val ageSeconds: Long?)

internal data class HomeUiState(val source: HomeSource, val now: Long, val ipBusy: Boolean) {
    val chrome get() = HomeChrome(source.connection, source.status, source.hint, source.selected,
        source.hasServers, source.uptime, source.killSwitch, source.gameMode, source.gamePing, source.myIp, ipBusy)
    val traffic get() = HomeTraffic(source.down, source.up, source.total, source.today)
    val evidence get(): HomeEvidence {
        val fresh = proofFresh
        val proof = source.proof.takeIf { fresh }
        return HomeEvidence(proof, fresh, proof?.takeIf { it.outcome == ProbeOutcome.REACHABLE }
            ?.let { (now - it.atMs) / 1000 })
    }
    val failoverAdvisory get() = source.failoverAdvisory?.takeIf {
        connection.canProbe && it.isCurrent(connection.since, connection.selectedId, connection.evidenceToken, now)
    }
    val connectionAnalysis get() = ConnectionIntelligence.evaluate(connection, source.proof, source.failoverAdvisory, now)
    val recommendation get() = if (source.recommendationsEnabled) SmartRecommendations.evaluate(connection,
        source.proof, source.failoverAdvisory, source.hasAlternative, now) else null
    val connection get() = source.connection
    val error get() = source.status.startsWith("Ошибка")
    val presentation get() = HomeStatusPolicy.from(connection.connected, connection.busy || connection.selecting,
        connection.blocked, error, connection.selecting, connection.switching)
    val proofFresh get() = EvidencePolicy.isCurrent(source.proof, connection.canProbe,
        connection.since, connection.selectedId, connection.evidenceToken, now)
    val elapsedSeconds: Long? get() =
        if (connection.connected && !connection.switching && connection.since > 0 && now >= connection.since)
            (now - connection.since) / 1000 else null
}

/** Root may observe pending VPN permission without opening the home dashboard.
 * Initialize one coherent screen seed only when the dashboard is actually requested. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class HomeStateStreams(
    private val scope: CoroutineScope,
    private val current: () -> HomeSource,
    private val snapshots: () -> kotlinx.coroutines.flow.Flow<HomeSource>,
    private val ipBusy: kotlinx.coroutines.flow.StateFlow<Boolean>,
    private val now: () -> Long
) {
    val state by lazy {
        val initial = current()
        val source = snapshots().stateIn(scope, SharingStarted.WhileSubscribed(0), initial)
        val clock = source.map { it.connection.connected && !it.connection.switching }
            .distinctUntilChanged().flatMapLatest { active ->
                flow {
                    emit(now())
                    while (active) { delay(1000); emit(now()) }
                }
            }
        combine(source, clock, ipBusy) { snapshot, _, busy -> HomeUiState(snapshot, now(), busy) }
            .stateIn(scope, SharingStarted.WhileSubscribed(0), HomeUiState(initial, now(), ipBusy.value))
    }
}

internal class HomeViewModel(
    private val repository: HomeRepository,
    testScope: CoroutineScope? = null,
    private val now: () -> Long = System::currentTimeMillis
) : ViewModel() {
    private val scope = testScope ?: viewModelScope
    private val ipBusy = MutableStateFlow(false)
    private val streams = HomeStateStreams(scope, repository::current, { repository.snapshots }, ipBusy, now)
    val state get() = streams.state
    private val pending = MutableStateFlow<QuickStart?>(null)
    val pendingConnect = pending.asStateFlow()
    private val permissionGate = VpnPermissionGate()
    fun beginVpnPermission(request: QuickStart? = null): Boolean =
        (request == null || repository.canStart(request)) && permissionGate.begin(repository.current(), request)
    fun finishVpnPermission(granted: Boolean): Boolean =
        permissionGate.finish(granted, repository.current(), repository::canStart)
    private var quickJob: Job? = null
    private var ipJob: Job? = null

    fun powerAction() = HomeActionPolicy.power(repository.current())
    fun quickConnect() {
        if (quickJob?.isActive == true || pending.value != null) return
        val request = repository.beginQuick() ?: return
        quickJob = scope.launch {
            var completed = false
            try {
                val best = repository.findBest(request)
                pending.value = repository.finishQuick(request, best)
                completed = true
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { repository.finishQuick(request, null); completed = true }
            finally { if (!completed) repository.cancelQuick() }
        }
    }
    /** The Activity consumes once, then handles Android's VPN permission prompt. */
    fun takeQuickConnect(request: QuickStart): Boolean {
        if (pending.value != request) return false
        pending.value = null
        return repository.canStart(request)
    }
    fun checkIp() {
        if (ipJob?.isActive == true) return
        val request = repository.current().connection
        if (!request.canProbe) return
        ipJob = scope.launch {
            ipBusy.value = true
            try {
                repository.publishIp(request, repository.readIp(request))
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { repository.publishIp(request, "не разобрал ответ") }
            finally { ipBusy.value = false }
        }
    }
    fun checkAccess() = repository.checkAccess()
    fun applyRecommendation(expected: SmartRecommendation, openServers: () -> Unit) {
        val current = HomeUiState(repository.current(), now(), false).recommendation ?: return
        if (current != expected) return
        when (current.action) {
            RecommendationAction.NONE -> Unit
            RecommendationAction.OPEN_JOURNAL -> repository.showJournal()
            RecommendationAction.RECHECK -> repository.checkAccess()
            RecommendationAction.OPEN_SERVERS -> openServers()
        }
    }
    fun toggleKillSwitch() = repository.toggleKillSwitch()
    fun requestAdd() = repository.requestAdd()
    fun showShield() = repository.showShield()
    fun showJournal() = repository.showJournal()
    fun showGame() = repository.showGame()
}
