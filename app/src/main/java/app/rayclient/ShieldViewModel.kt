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
