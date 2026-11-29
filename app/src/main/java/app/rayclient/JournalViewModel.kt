package app.rayclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal data class JournalSelection(val page: Int = 0, val filter: Int = 0, val group: Boolean = true)
internal data class JournalUiState(
    val selection: JournalSelection,
    val settings: JournalSettings,
    val all: List<ConnEntry>,
    val rows: List<ConnEntry>,
    val totals: List<Int>,
    val events: List<VpnEvent>,
    val summary: VpnEventSummary
)

internal object JournalProjection {
    fun build(traffic: List<ConnEntry>, events: List<VpnEvent>, settings: JournalSettings, selection: JournalSelection): JournalUiState {
        val all = ConnLog.project(traffic, selection.group)
        return JournalUiState(
            selection, settings, all,
            all.filter { selection.filter == 0 || it.out == selection.filter - 1 },
            ConnLog.totals(traffic).toList(), events, VpnEventPolicy.summary(events)
        )
    }
}

/** Activity-scoped screen state. The repository owns records, the VM owns presentation. */
internal class JournalViewModel(
    private val repository: JournalRepository,
    testScope: CoroutineScope? = null
) : ViewModel() {
    private val selection = MutableStateFlow(JournalSelection())
    val state = combine(repository.traffic, repository.events, repository.settings, selection, JournalProjection::build)
        .stateIn(testScope ?: viewModelScope, SharingStarted.WhileSubscribed(0),
            JournalProjection.build(repository.traffic.value, repository.events.value, repository.currentSettings(), selection.value))

    fun selectPage(page: Int) { require(page in 0..1); selection.update { it.copy(page = page) } }
    fun selectFilter(filter: Int) { require(filter in 0..3); selection.update { it.copy(filter = filter) } }
    fun toggleGrouping() { selection.update { it.copy(group = !it.group) } }
    fun reset() { selection.value = JournalSelection() }

    fun setLogging(enabled: Boolean) = repository.setLogging(enabled)
    fun clear(page: Int) {
        require(page in 0..1)
        if (page == 1) repository.clearEvents() else repository.clearTraffic()
    }
    fun addRule(entry: ConnEntry, wholeDomain: Boolean, action: Int) =
        repository.addRule(entry, wholeDomain, action)
    fun report(events: List<VpnEvent>): String = VpnEventPolicy.report(events)
}
