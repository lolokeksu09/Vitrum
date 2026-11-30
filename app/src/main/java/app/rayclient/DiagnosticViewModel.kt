package app.rayclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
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

internal class DiagnosticViewModel(private val repository: DiagnosticRepository) : ViewModel() {
    val state = repository.snapshots.stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), repository.current())
    private val speedRunning = MutableStateFlow(false)
    val speedBusy = speedRunning.asStateFlow()
    private var speedJob: Job? = null
    private var diagnosticJob: Job? = null
    private var trafficJob: Job? = null
    private var trafficRequest = 0L

    fun diagnose(kind: DiagnosticKind, directConsent: Boolean = false) {
        if (AppState.frozen || Demo.active || !DiagnosticRequestPolicy.allow(kind, directConsent) ||
            diagnosticJob?.isActive == true || repository.current().diagnosticBusy) return
        val original = repository.current()
        val selected = original.selected
        if (kind == DiagnosticKind.SERVER && selected == null) return
        val owner = DiagnosticOwner(original.session, selected?.link)
        diagnosticJob = viewModelScope.launch {
            repository.setDiagnosticBusy(true)
            repository.setReport(null)
            try {
                val report = repository.run(kind, selected)
                val current = repository.current()
                if (owner.matches(current.session, current.selected?.link)) repository.setReport(report, owner)
            }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                val current = repository.current()
                if (owner.matches(current.session, current.selected?.link)) repository.setReport("Ошибка", owner)
            }
            finally { repository.setDiagnosticBusy(false) }
        }
    }
    fun dismissReport() { diagnosticJob?.cancel(); repository.setReport(null) }
    fun measureSpeed(url: String) {
        if (AppState.frozen || Demo.active || speedJob?.isActive == true) return
        val original = repository.current().session
        if (!original.ready) return
        speedJob = viewModelScope.launch {
            speedRunning.value = true
            repository.setSpeed(null)
            try {
                val result = repository.speed(original, url)
                if (DiagnosticRequestPolicy.sameSession(original, repository.current().session)) repository.setSpeed(result, original)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (DiagnosticRequestPolicy.sameSession(original, repository.current().session)) repository.setSpeed(SpeedResult(0L, 0L, 0L, "Ошибка"), original)
            } finally { speedRunning.value = false }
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
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class ShieldViewModel(private val repository: ShieldRepository) : ViewModel() {
    val state = flow {
        emit(Unit)
        while (true) { delay(10_000); emit(Unit) }
    }.flatMapLatest { snapshotFlow { repository.current() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), repository.current())
    private val inspection = MutableStateFlow<OwnedDnsInspection?>(null)
    // Poll non-Compose Android network state as well as observing Compose settings.
    private val dnsKeys = flow {
        emit(Unit)
        while (true) { delay(10_000); emit(Unit) }
    }.flatMapLatest { snapshotFlow { repository.dnsKey() } }
    val dns = combine(inspection, dnsKeys) { value, key -> value?.current(key) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), null)
    private val dnsRunning = MutableStateFlow(false)
    val dnsBusy = dnsRunning.asStateFlow()
    private var dnsJob: Job? = null
    private var dnsRequest = 0L
    fun inspectDns() {
        if (dnsJob?.isActive == true) return
        val request = ++dnsRequest
        val key = repository.dnsKey()
        dnsRunning.value = true
        inspection.value = null
        dnsJob = viewModelScope.launch {
            try {
                val value = repository.inspectDns()
                if (request == dnsRequest && key == repository.dnsKey()) inspection.value = OwnedDnsInspection(value, key)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (request == dnsRequest) inspection.value = null }
            finally { if (request == dnsRequest) dnsRunning.value = false }
        }
    }
    fun reset() {
        ++dnsRequest
        dnsJob?.cancel()
        dnsRunning.value = false
        inspection.value = null
    }
    fun full() = repository.full()
    fun family() = repository.family()
    fun compareDirect() = repository.compareDirect()
    fun clearHistory() = repository.clearHistory()
    fun owners() = repository.owners()
    fun traces() = repository.traces()
    fun truth() = repository.truth()
    fun strengthen(acts: List<Act>) = repository.strengthen(acts)
}

internal class GameViewModel(private val repository: GameRepository) : ViewModel() {
    val state = repository.snapshots.stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), repository.current())
    fun setMode(enabled: Boolean) = repository.setMode(enabled)
    fun setTarget(target: String) = repository.setTarget(target)
    val probeTasks = Pinger.taskState
    fun cancelProbe(id: Long) { Pinger.cancelTask(id) }
    fun test() = repository.test()
    fun addGames(packages: List<String>) = repository.addGames(packages)
    fun setAppMode(mode: Int) = repository.setAppMode(mode)
}
