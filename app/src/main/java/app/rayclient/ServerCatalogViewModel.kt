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
    val methodStats: List<MethodStat> = emptyList(),
    val rating: ServerRatingEvidence? = null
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
              metadataCache: CatalogMetadataCache = CatalogMetadataCache(),
              checkActive: () -> Unit = {}): CatalogUiState {
        // Per projection only: no retained cache of server links or expired daily stats.
        val history = HashMap<String, Stat?>()
        fun health(link: String): Stat? {
            checkActive()
            if (!history.containsKey(link)) history[link] = stats(link)
            return history[link]
        }
        val metadata = metadataCache.get(source, checkActive)
        val flagById = metadata.flags
        val counts = metadata.counts
        val autoCounts = metadata.autoCounts
        val hasAuto = metadata.hasAuto
        val atlas = metadata.geography
        val countries = metadata.countries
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
            CatalogSort.RATING -> matching.map {
                // Auto-plan identity can change without its link changing. Untyped ping
                // may be TCP/ICMP or stale; neither is evidence of the current HTTP route.
                it to rank(if (it.isAuto) null else health(it.link), null)
            }.sortedByDescending { it.second }.map { it.first }
        }
        val names = source.subscriptions.associate { it.id to it.name }
        val previousById = previousRows.associateBy { it.server.id }
        val rowsById = HashMap<String, CatalogRow>()
        val comparisonRows = source.servers.map { server ->
            val health = health(server.link)
            val selected = server.id == source.selectedId
            val favorite = server.link in source.favorites
            val name = server.subId?.let { names[it] }
            val ping = source.pings[server.id]
            val note = source.pingNotes[server.id]
            val count = health?.n ?: 0
            val uptime = health?.uptime ?: 0.0
            val median = health?.medianMs ?: 0
            val methods = health?.methods.orEmpty()
            val rating = health?.rating?.takeIf { !server.isAuto && it.count > 0 }
            val old = previousById[server.id]
            // Compare the actual fields before allocation, including fresh history.
            // Double.compareTo preserves data-class equality for NaN and signed zero.
            val next = if (old != null && old.server == server && old.selected == selected &&
                old.favorite == favorite && old.subscriptionName == name && old.ping == ping &&
                old.note == note && old.sampleCount == count && old.uptime.compareTo(uptime) == 0 &&
                old.medianMs == median && old.methodStats == methods && old.rating == rating) old
            else CatalogRow(server, selected, favorite, name, ping, note, count, uptime, median, methods, rating)
            rowsById[server.id] = next
            next
        }
        val favorites = ArrayList<CatalogRow>()
        val manual = ArrayList<CatalogRow>()
        val grouped = HashMap<String, MutableList<CatalogRow>>()
        // Partition the sorted rows once. Retain membership for favorite-only groups,
        // but do not allocate another filtered list per subscription.
        for (server in sorted) {
            checkActive()
            val row = rowsById.getValue(server.id)
            if (row.favorite) favorites.add(row)
            if (!filters.favoritesOnly) {
                val subId = row.server.subId
                if (subId != null) {
                    val group = grouped.getOrPut(subId) { ArrayList() }
                    if (!row.favorite) group.add(row)
                } else if (!row.favorite) manual.add(row)
            }
        }
        val showEmptyGroups = filters.query.isBlank() && country.isEmpty() && filters.type == CatalogType.ALL
        val groups = if (filters.favoritesOnly) emptyList() else source.subscriptions.mapNotNull { sub ->
            checkActive()
            val matches = grouped[sub.id]
            // A group containing only favorites must still be manageable.
            if (matches == null && !(showEmptyGroups && (counts[sub.id] ?: 0) == 0)) null
            else CatalogGroup(sub, counts[sub.id] ?: 0, matches.orEmpty(), autoCounts[sub.id] ?: 0, source.refreshStates[sub.id])
        }
        return CatalogUiState(filters, country, countries, favorites, manual,
            groups, counts, source.servers.isNotEmpty(), source.subscriptions.isNotEmpty(),
            source.servers.isNotEmpty() && sorted.isEmpty(), source.sort, source.subBusy, source.pingBusy,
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
        val metadataCache = CatalogMetadataCache()
        // Refresh expiring scores only while the catalog state has subscribers.
        val ratingClock = flow {
            while (true) { emit(System.currentTimeMillis()); delay(60_000L) }
        }
        emitAll(combine(repository.snapshots, filters, repository.internet, ratingClock) { source, filter, online, _ ->
            Triple(source, filter, online)
        }.mapLatest { (source, filter, online) ->
            val next = withContext(Dispatchers.Default) {
                val now = System.currentTimeMillis()
                CatalogProjection.build(source, filter, online, { repository.stats(it, now) },
                    previousRows = previousRows, metadataCache = metadataCache, checkActive = { ensureActive() })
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
        CatalogComparison.retainRows(ids, ui.comparisonRows)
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
    val subscriptionReview = repository.subscriptionReview
    fun reviewSubscription(id: String) = repository.reviewSubscription(id)
    fun applyReview(ticket: Long) = repository.applyReview(ticket)
    fun cancelReview(ticket: Long) = repository.cancelReview(ticket)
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
