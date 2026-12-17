package app.rayclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.mapLatest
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
    val summary: VpnEventSummary,
    val recovery: List<VpnRecoveryInterval> = VpnRecoveryTimeline.analyze(events)
)

internal object JournalProjection {
    fun build(traffic: List<ConnEntry>, events: List<VpnEvent>, settings: JournalSettings, selection: JournalSelection): JournalUiState =
        Cache().build(traffic, events, settings, selection)

    /** Only one immutable input snapshot is retained; no copy of raw log history on disk. */
    class Cache {
        private var traffic: List<ConnEntry>? = null
        private var grouped: List<ConnEntry>? = null
        private var ungrouped: List<ConnEntry>? = null
        private var totals = emptyList<Int>()
        private var lastRows: List<ConnEntry>? = null
        private var lastFilter = -1
        private var filtered = emptyList<ConnEntry>()
        private var events: List<VpnEvent>? = null
        private var eventSummary = VpnEventPolicy.summary(emptyList())
        private var recovery = emptyList<VpnRecoveryInterval>()

        fun build(input: List<ConnEntry>, eventInput: List<VpnEvent>, settings: JournalSettings,
                  selection: JournalSelection): JournalUiState {
            if (traffic !== input) {
                traffic = input
                grouped = null
                ungrouped = null
                totals = ConnLog.totals(input).toList()
                lastRows = null
            }
            val all = if (selection.group)
                grouped ?: ConnLog.project(input, true).also { grouped = it }
            else ungrouped ?: ConnLog.project(input, false).also { ungrouped = it }
            if (lastRows !== all || lastFilter != selection.filter) {
                filtered = if (selection.filter == 0) all else all.filter { it.out == selection.filter - 1 }
                lastRows = all
                lastFilter = selection.filter
            }
            if (events !== eventInput) {
                events = eventInput
                eventSummary = VpnEventPolicy.summary(eventInput)
                recovery = VpnRecoveryTimeline.analyze(eventInput)
            }
            return JournalUiState(selection, settings, all, filtered, totals, eventInput, eventSummary, recovery)
        }
    }
}

private data class JournalUiStateInput(val traffic: List<ConnEntry>, val events: List<VpnEvent>,
    val settings: JournalSettings, val selection: JournalSelection)

/** Activity-scoped screen state. The repository owns records, the VM owns presentation. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class JournalViewModel(
    private val repository: JournalRepository,
    testScope: CoroutineScope? = null
) : ViewModel() {
    private val selection = MutableStateFlow(JournalSelection())
    val state = flow {
        val cache = JournalProjection.Cache()
        emitAll(combine(repository.traffic, repository.events, repository.settings, selection) { traffic, events, settings, selected ->
            JournalUiStateInput(traffic, events, settings, selected)
        }.mapLatest { input ->
            withContext(Dispatchers.Default) {
                cache.build(input.traffic, input.events, input.settings, input.selection)
            }
        })
    }.stateIn(testScope ?: viewModelScope, SharingStarted.WhileSubscribed(0),
        JournalProjection.build(repository.traffic.value, repository.events.value, repository.currentSettings(), selection.value))

    fun selectPage(page: Int) { require(page in 0..1); selection.update { it.copy(page = page) } }
    fun selectFilter(filter: Int) { require(filter in 0..3); selection.update { it.copy(filter = filter) } }
    fun toggleGrouping() { selection.update { it.copy(group = !it.group) } }
    fun reset() { selection.value = JournalSelection() }

    val recoveryArchive = repository.recoveryArchive
    fun refreshRecoveryArchive() = repository.refreshRecoveryArchive()
    fun setRecoveryArchive(enabled: Boolean) = repository.setRecoveryArchive(enabled)
    fun setLogging(enabled: Boolean) = repository.setLogging(enabled)
    fun clear(page: Int) {
        require(page in 0..1)
        if (page == 1) repository.clearEvents() else repository.clearTraffic()
    }
    fun addRule(entry: ConnEntry, wholeDomain: Boolean, action: Int) =
        repository.addRule(entry, wholeDomain, action)
    fun report(events: List<VpnEvent>): String = VpnEventPolicy.report(events)
}
