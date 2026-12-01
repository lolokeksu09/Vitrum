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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class ShieldViewModel(private val repository: ShieldRepository) : ViewModel() {
    val state = ConnectionEvidence.observe { flow {
        emit(Unit)
        while (true) { delay(10_000); emit(Unit) }
    }.flatMapLatest { snapshotFlow { repository.current() } } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), repository.current())
    private val inspection = MutableStateFlow<OwnedDnsInspection?>(null)
    // Only observe system/settings keys while there is an inspection to validate.
    // Session invalidation is immediate; system-only changes retain the existing poll interval.
    val dns = inspection.observeOwnedDns {
        ConnectionEvidence.observe {
            flow {
                emit(Unit)
                while (true) { delay(10_000); emit(Unit) }
            }.flatMapLatest { snapshotFlow { repository.dnsKey() } }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, 0), null)
    private val dnsRunning = MutableStateFlow(false)
    val dnsBusy = dnsRunning.asStateFlow()
    private var dnsJob: Job? = null
    private var dnsRequest = 0L
    fun inspectDns() {
        if (dnsJob?.isActive == true || AppState.frozen || Demo.active) return
        val historyTicket = ShieldAuditHistory.begin()
        val request = ++dnsRequest
        val key = repository.dnsKey()
        dnsRunning.value = true
        inspection.value = null
        dnsJob = viewModelScope.launch {
            try {
                val value = repository.inspectDns()
                if (request == dnsRequest && key == repository.dnsKey() && !AppState.frozen && !Demo.active) {
                    inspection.value = OwnedDnsInspection(value, key)
                    ShieldAuditHistory.record(historyTicket, ShieldAuditPolicy.captureDns(value, System.currentTimeMillis()))
                }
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
    fun compareDirect(owner: ProbeSession) = repository.compareDirect(owner)
    fun clearHistory() = repository.clearHistory()
    fun owners() = repository.owners()
    fun traces() = repository.traces()
    fun truth() = repository.truth()
    fun strengthen(acts: List<Act>) = repository.strengthen(acts)
}

/** The key producer has no collector until a user-requested inspection exists. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal fun Flow<OwnedDnsInspection?>.observeOwnedDns(keys: () -> Flow<DnsInspectionKey>): Flow<DnsInspection?> =
    flatMapLatest { owned ->
        if (owned == null) flowOf(null)
        else keys().map { key -> owned.current(key) }
    }
