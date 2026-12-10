package app.rayclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal data class CatalogRow(
    val server: Server,
    val selected: Boolean,
    val favorite: Boolean,
    val subscriptionName: String?,
    val ping: Int?,
    val note: String?,
    val sampleCount: Int,
    val uptime: Double,
    val medianMs: Int,
    val methodStats: List<MethodStat> = emptyList()
)
internal data class CatalogGroup(val subscription: Sub, val count: Int, val rows: List<CatalogRow>,
    val autoCount: Int = 0, val refresh: SubscriptionRefreshStatus? = null)
internal data class CatalogUiState(
    val filters: CatalogFilters,
    val effectiveCountry: String,
    val countries: List<Pair<String, Int>>,
    val favorites: List<CatalogRow>,
    val manual: List<CatalogRow>,
    val groups: List<CatalogGroup>,
    val subscriptionCounts: Map<String, Int>,
    val hasServers: Boolean,
    val hasSubscriptions: Boolean,
    val filteredEmpty: Boolean,
    val sort: CatalogSort,
    val subBusy: Int,
    val pingBusy: Boolean,
    val connected: Boolean,
    val routeBusy: Boolean,
    val internetAvailable: Boolean,
    val comparisonRows: List<CatalogRow> = emptyList(),
    val hasAuto: Boolean = false,
    val subscriptions: List<Sub> = emptyList(),
    val refreshStates: Map<String, SubscriptionRefreshStatus> = emptyMap(),
    val refreshHistory: Map<String, List<SubscriptionRefreshStatus>> = emptyMap(),
    val geography: CatalogGeography = CatalogGeography()
) {
    // Favorites, manual rows and group rows are disjoint in the projection.
    val visibleCount: Int get() = favorites.size + manual.size + groups.sumOf { it.rows.size }
}

internal object CatalogGroupPolicy {
    fun filtered(filters: CatalogFilters): Boolean = filters.query.isNotBlank() || filters.country.isNotBlank() || filters.favoritesOnly || filters.type != CatalogType.ALL
    fun expanded(id: String, collapsed: Set<String>, filters: CatalogFilters): Boolean = filtered(filters) || id !in collapsed
    fun toggle(id: String, collapsed: Set<String>, filters: CatalogFilters): Set<String> =
        if (filtered(filters)) collapsed else if (id in collapsed) collapsed - id else collapsed + id
}

internal object CatalogProjection {
    fun build(source: CatalogSource, filters: CatalogFilters, internet: Boolean,
              stats: (String) -> Stat?, rank: (Stat?, Int?) -> Double = Health::rankFromStats,
              previousRows: List<CatalogRow> = emptyList(),
              checkActive: () -> Unit = {}): CatalogUiState {
        // Per projection only: no retained cache of server links or expired daily stats.
        val history = HashMap<String, Stat?>()
        fun health(link: String): Stat? {
            checkActive()
            if (!history.containsKey(link)) history[link] = stats(link)
            return history[link]
        }
        // One cancellable metadata pass: decode each flag once and count groups
        // without creating intermediate lists of all names/subscription IDs.
        val flagById = HashMap<String, String?>()
        val geography = CatalogGeographyBuilder()
        val counts = HashMap<String, Int>()
        val autoCounts = HashMap<String, Int>()
        var hasAuto = false
        for (server in source.servers) {
            checkActive()
            val flag = Countries.flagCode(server.name)
            flagById[server.id] = flag
            geography.add(flag, source.pings[server.id], server.id == source.selectedId)
            val auto = server.isAuto
            if (auto) hasAuto = true
            server.subId?.let { id ->
                counts[id] = (counts[id] ?: 0) + 1
                if (auto) autoCounts[id] = (autoCounts[id] ?: 0) + 1
            }
        }
        val atlas = geography.build()
        val countries = atlas.countries.map { it.code to it.count }
        val country = filters.country.takeIf { code -> countries.any { it.first == code } }.orEmpty()
        val matching = source.servers.filter {
            checkActive()
            (filters.query.isBlank() || it.name.contains(filters.query, ignoreCase = true)) &&
                (country.isEmpty() || flagById[it.id] == country) &&
                (!filters.favoritesOnly || it.link in source.favorites) &&
                (filters.type == CatalogType.ALL || it.isAuto == (filters.type == CatalogType.AUTO))
        }
        // Compute ranking once per matching server, not from inside the sort comparator.
        val sorted = when (source.sort) {
            CatalogSort.DEFAULT -> matching
            CatalogSort.PING -> matching.sortedBy { source.pings[it.id]?.takeIf { p -> p > 0 } ?: Int.MAX_VALUE }
            CatalogSort.RATING -> matching.map { it to rank(health(it.link), source.pings[it.id]) }.sortedByDescending { it.second }.map { it.first }
        }
        val names = source.subscriptions.associate { it.id to it.name }
        fun row(s: Server): CatalogRow {
            val health = health(s.link)
            return CatalogRow(s, s.id == source.selectedId, s.link in source.favorites,
                s.subId?.let { names[it] }, source.pings[s.id], source.pingNotes[s.id],
                health?.n ?: 0, health?.uptime ?: 0.0, health?.medianMs ?: 0, health?.methods.orEmpty())
        }
        // Keep only equal row instances from the immediately preceding projection.
        // Changes to a link, selection, ping, subscription or history always replace the row.
        val previousById = previousRows.associateBy { it.server.id }
        val comparisonRows = source.servers.map { server ->
            val next = row(server)
            previousById[server.id]?.takeIf { it == next } ?: next
        }
        val rowsById = comparisonRows.associateBy { it.server.id }
        val rows = sorted.map { rowsById.getValue(it.id) }
        val grouped = rows.filter { it.server.subId != null }.groupBy { it.server.subId }
        val showEmptyGroups = filters.query.isBlank() && country.isEmpty() && filters.type == CatalogType.ALL
        val groups = if (filters.favoritesOnly) emptyList() else source.subscriptions.mapNotNull { sub ->
            val matches = grouped[sub.id].orEmpty()
            // Keep a subscription manageable even when it has never returned servers.
            if (matches.isEmpty() && !(showEmptyGroups && (counts[sub.id] ?: 0) == 0)) null
            else CatalogGroup(sub, counts[sub.id] ?: 0, matches.filterNot { it.favorite }, autoCounts[sub.id] ?: 0, source.refreshStates[sub.id])
        }
        return CatalogUiState(filters, country, countries, rows.filter { it.favorite },
            if (filters.favoritesOnly) emptyList() else rows.filter { it.server.subId == null && !it.favorite },
            groups, counts, source.servers.isNotEmpty(), source.subscriptions.isNotEmpty(),
            source.servers.isNotEmpty() && rows.isEmpty(), source.sort, source.subBusy, source.pingBusy,
            source.connected, source.routeBusy, internet, comparisonRows, hasAuto, source.subscriptions,
            source.refreshStates, source.refreshHistory, atlas)
    }
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class ServerCatalogViewModel(
    private val repository: ServerCatalogRepository,
    testScope: CoroutineScope? = null
) : ViewModel() {
    private val filters = MutableStateFlow(repository.initialFilters())
    private val collapsed = MutableStateFlow<Set<String>>(emptySet())
    val collapsedGroups = collapsed.asStateFlow()
    fun toggleGroup(id: String, filters: CatalogFilters) { collapsed.update { CatalogGroupPolicy.toggle(id, it, filters) } }
    val state = flow {
        // Scoped to the active upstream subscription; no separate persistent row cache.
        var previousRows = emptyList<CatalogRow>()
        emitAll(combine(repository.snapshots, filters, repository.internet) { source, filter, online ->
            Triple(source, filter, online)
        }.mapLatest { (source, filter, online) ->
            val next = withContext(Dispatchers.Default) {
                CatalogProjection.build(source, filter, online, repository::stats,
                    previousRows = previousRows, checkActive = { ensureActive() })
            }
            previousRows = next.comparisonRows
            next
        })
    }.stateIn(testScope ?: viewModelScope, SharingStarted.WhileSubscribed(0),
        CatalogProjection.build(repository.current(), filters.value, repository.internetNow(), { null }, { _, _ -> 0.5 }))

    fun search(query: String) { filters.update { it.copy(query = query) } }
    fun selectCountry(country: String) { filters.update { it.copy(country = country) } }
    private val compared = MutableStateFlow<List<String>>(emptyList())
    val comparison = combine(compared, state) { ids, ui ->
        CatalogComparison.retain(ids, ui.comparisonRows.map { it.server.id }.toSet())
    }.stateIn(testScope ?: viewModelScope, SharingStarted.WhileSubscribed(0), emptyList())
    private val period = MutableStateFlow(CatalogHistoryPeriod.DAY)
    val comparisonPeriod = period.asStateFlow()
    fun setComparisonPeriod(value: CatalogHistoryPeriod) { period.value = value }
    // Only the open comparison dialog subscribes; no idle polling or retained history cache.
    private val historyClock = flow {
        while (true) { emit(Unit); delay(60_000L) }
    }
    val comparisonHistory: StateFlow<CatalogHistorySnapshot?> =
        combine(repository.snapshots, compared, period, historyClock) { source, ids, window, _ ->
            Triple(source, ids, window)
        }.mapLatest { (source, ids, window) ->
            withContext(Dispatchers.Default) {
                CatalogComparison.history(source, ids, window, System.currentTimeMillis(),
                    repository::comparisonStats, checkActive = { ensureActive() })
            }
        }.stateIn(testScope ?: viewModelScope, SharingStarted.WhileSubscribed(0, 0), null)
    fun toggleComparison(id: String) {
        val current = repository.current().servers.map { it.id }.toSet()
        compared.update { ids ->
            val retained = CatalogComparison.retain(ids, current)
            if (id in current) CatalogComparison.toggle(retained, id) else retained
        }
    }
    fun clearComparison() { compared.value = emptyList() }
    fun autoSummary(id: String) = repository.autoSummary(id)
    fun selectType(type: CatalogType) { filters.update { it.copy(type = type) } }
    fun showFavorites(only: Boolean) { filters.update { it.copy(favoritesOnly = only) } }
    fun resetFilters() { filters.value = CatalogFilters() }
    fun sort(sort: CatalogSort) = repository.setSort(sort)
    fun refreshAll() = repository.refreshAll()
    fun refresh(id: String) = repository.refresh(id)
    fun setJson(id: String, enabled: Boolean) = repository.setJson(id, enabled)
    fun deleteSubscription(id: String) = repository.deleteSubscription(id)
    fun deleteServer(id: String) = repository.deleteServer(id)
    fun toggleFavorite(id: String) = repository.toggleFavorite(id)
    val probeTasks = Pinger.taskState
    fun cancelProbe(id: Long) { Pinger.cancelTask(id) }
    fun pingAll() = repository.pingAll()
    fun requestAdd() = repository.requestAdd()
    fun addInput(text: String, name: String = "") = repository.addInput(text, name)
}
