package app.rayclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Build each initial snapshot only when its respective screen first requests it. */
internal class DiagnosticStateStreams(
    private val scope: CoroutineScope,
    private val current: () -> DiagnosticUiState,
    private val snapshots: Flow<DiagnosticUiState>,
    private val currentTraffic: () -> DiagnosticAppTrafficState,
    private val trafficSnapshots: Flow<DiagnosticAppTrafficState>,
    val reports: Flow<String?>
) {
    val full: StateFlow<DiagnosticUiState> by lazy {
        snapshots.stateIn(scope, SharingStarted.WhileSubscribed(0), current())
    }
    val traffic: StateFlow<DiagnosticAppTrafficState> by lazy {
        trafficSnapshots.stateIn(scope, SharingStarted.WhileSubscribed(0), currentTraffic())
    }
}

internal class DiagnosticViewModel(private val repository: DiagnosticRepository) : ViewModel() {
    private val streams = DiagnosticStateStreams(viewModelScope, repository::current, repository.snapshots,
        repository::currentAppTraffic, repository.appTrafficSnapshots, repository.reports)
    val reports get() = streams.reports
    val state get() = streams.full
    val appTrafficState get() = streams.traffic
    private val speedRunning = MutableStateFlow(false)
    val speedBusy = speedRunning.asStateFlow()
    private val speedStopping = MutableStateFlow(false)
    val speedCancelling = speedStopping.asStateFlow()
    private val diagnosticStopping = MutableStateFlow(false)
    val diagnosticCancelling = diagnosticStopping.asStateFlow()
    private var speedJob: Job? = null
    private var diagnosticJob: Job? = null
    private var trafficJob: Job? = null
    private var trafficRequest = 0L

    fun diagnose(kind: DiagnosticKind, directConsent: Boolean = false) {
        if (AppState.frozen || Demo.active || !DiagnosticRequestPolicy.allow(kind, directConsent) ||
            diagnosticJob?.isCompleted == false || repository.current().diagnosticBusy) return
        val original = repository.current()
        val selected = original.selected
        if (kind == DiagnosticKind.SERVER && selected == null) return
        val owner = DiagnosticOwner(original.session, selected?.link)
        diagnosticJob = viewModelScope.launch {
            diagnosticStopping.value = false
            repository.setDiagnosticBusy(true)
            repository.setReport(null)
            try {
                val report = repository.run(kind, selected, owner)
                val current = repository.current()
                if (owner.allows(current.session, current.selected?.link, true, AppState.frozen, Demo.active)) repository.setReport(report, owner)
            }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                val current = repository.current()
                if (owner.allows(current.session, current.selected?.link, true, AppState.frozen, Demo.active)) repository.setReport("Ошибка", owner)
            }
            finally { diagnosticStopping.value = false; repository.setDiagnosticBusy(false) }
        }
    }
    fun dismissReport() {
        diagnosticJob?.takeIf { !it.isCompleted }?.let {
            diagnosticStopping.value = true
            it.cancel()
        }
        repository.setReport(null)
    }
    fun measureSpeed(url: String) {
        if (AppState.frozen || Demo.active || speedJob?.isCompleted == false) return
        val original = repository.current().session
        if (!original.ready) return
        speedJob = viewModelScope.launch {
            speedStopping.value = false
            speedRunning.value = true
            repository.setSpeed(null)
            try {
                val result = repository.speed(original, url)
                if (!AppState.frozen && !Demo.active && DiagnosticRequestPolicy.sameSession(original, repository.current().session)) repository.setSpeed(result, original)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (DiagnosticRequestPolicy.sameSession(original, repository.current().session)) repository.setSpeed(SpeedResult(0L, 0L, 0L, "Ошибка"), original)
            } finally { speedStopping.value = false; speedRunning.value = false }
        }
    }
    fun cancelSpeed() {
        speedJob?.takeIf { !it.isCompleted }?.let {
            speedStopping.value = true
            it.cancel()
        }
    }
    fun loadTraffic(period: AppTraffic.Period) {
        if (AppState.frozen || Demo.active) return
        val request = ++trafficRequest
        trafficJob?.cancel()
        trafficJob = viewModelScope.launch {
            repository.setTrafficBusy(true)
            repository.setTraffic(null)
            try {
                val result = repository.traffic(period)
                if (request == trafficRequest) repository.setTraffic(result)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (request == trafficRequest) repository.setTraffic(null) }
            finally { if (request == trafficRequest) repository.setTrafficBusy(false) }
        }
    }
    val probeTasks = Pinger.taskState
    fun cancelProbe(id: Long) { Pinger.cancelTask(id) }
    fun speedAll(url: String, candidates: List<Server>) = repository.speedAll(url, candidates)
    fun clearLog() = repository.clearLog()
    fun clearTraffic() = repository.clearTraffic()
}
