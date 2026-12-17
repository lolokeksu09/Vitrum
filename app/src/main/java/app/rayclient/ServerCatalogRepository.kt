package app.rayclient

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

internal enum class CatalogSort { DEFAULT, PING, RATING }
internal enum class CatalogType { ALL, ORDINARY, AUTO }
internal data class CatalogFilters(val query: String = "", val country: String = "", val favoritesOnly: Boolean = false, val type: CatalogType = CatalogType.ALL)
internal data class CatalogSource(
    val servers: List<Server>,
    val subscriptions: List<Sub>,
    val favorites: Set<String>,
    val selectedId: String?,
    val pings: Map<String, Int>,
    val pingNotes: Map<String, String>,
    val sort: CatalogSort,
    val healthVersion: Int,
    val subBusy: Int,
    val pingBusy: Boolean,
    val connected: Boolean,
    val routeBusy: Boolean,
    val refreshStates: Map<String, SubscriptionRefreshStatus> = emptyMap(),
    val refreshHistory: Map<String, List<SubscriptionRefreshStatus>> = emptyMap()
)

internal interface ServerCatalogRepository {
    val snapshots: Flow<CatalogSource>
    val internet: Flow<Boolean>
    fun current(): CatalogSource
    fun internetNow(): Boolean
    fun initialFilters(): CatalogFilters
    fun stats(link: String): Stat?
    fun stats(link: String, now: Long): Stat? = stats(link)
    fun comparisonStats(link: String, period: CatalogHistoryPeriod, now: Long): List<ComparisonMethodStat> = emptyList()
    fun setSort(sort: CatalogSort)
    fun refreshAll()
    fun refresh(id: String)
    val subscriptionReview: Flow<SubscriptionReviewUi?> get() = kotlinx.coroutines.flow.flowOf(null)
    fun reviewSubscription(id: String) {}
    fun applyReview(ticket: Long) {}
    fun cancelReview(ticket: Long) {}
    fun setJson(id: String, enabled: Boolean)
    fun deleteSubscription(id: String)
    fun deleteServer(id: String)
    fun toggleFavorite(id: String)
    fun pingAll()
    fun autoSummary(id: String): AutoPlanSummary? = null
    fun requestAdd()
    fun addInput(text: String, name: String)
}

/** One bridge to the existing storage and VPN actions. No Activity or second store is retained. */
internal class LegacyServerCatalogRepository(context: Context) : ServerCatalogRepository {
    private val app = context.applicationContext
    override val snapshots = snapshotFlow { current() }
    override val internet = callbackFlow {
        val manager = app.getSystemService(ConnectivityManager::class.java)
        fun update() { trySend(internetNow()) }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = update()
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = update()
            override fun onLost(network: Network) = update()
        }
        val registered = runCatching { manager.registerDefaultNetworkCallback(callback) }.isSuccess
        update()
        awaitClose { if (registered) runCatching { manager.unregisterNetworkCallback(callback) } }
    }.distinctUntilChanged()

    override fun current() = CatalogSource(
        AppState.servers.toList(), AppState.subs.toList(), AppState.favs.toSet(), AppState.selectedId,
        AppState.pings.toMap(), AppState.pingNotes.toMap(),
        when { AppState.sortRating -> CatalogSort.RATING; AppState.sortPing -> CatalogSort.PING; else -> CatalogSort.DEFAULT },
        HealthUi.version, AppState.subBusy, AppState.pingBusy, RayVpnService.connected,
        RayVpnService.switching || RayVpnService.busy || RayVpnService.blocked || AppState.quickBusy,
        SubscriptionRefreshUi.states.toMap(), SubscriptionRefreshUi.history.toMap()
    )

    override fun initialFilters() = CatalogFilters(AppState.query, AppState.countryFilter, AppState.onlyFav)
    override fun internetNow(): Boolean = if (Demo.active && Demo.networkUnavailable) false else runCatching {
        val manager = app.getSystemService(ConnectivityManager::class.java)
        val network = manager.activeNetwork ?: return@runCatching false
        val capabilities = manager.getNetworkCapabilities(network) ?: return@runCatching false
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    override fun stats(link: String) = Health.catalogStats(link)
    override fun stats(link: String, now: Long) = Health.catalogStats(link, now)
    override fun comparisonStats(link: String, period: CatalogHistoryPeriod, now: Long) =
        Health.comparisonStats(link, period, now)

    override fun setSort(sort: CatalogSort) = CatalogActions.setSort(sort)

    override fun refreshAll() = CatalogActions.submit {
        if (!AppState.frozen && !Demo.active && internetNow() && AppState.subBusy == 0) AppState.refreshAllSubs()
    }
    override fun refresh(id: String) = CatalogActions.submit {
        if (!AppState.frozen && !Demo.active && internetNow()) AppState.subs.firstOrNull { it.id == id }?.let { AppState.refreshSub(it) }
    }
    override val subscriptionReview = SubscriptionReviewOwner.state
    override fun reviewSubscription(id: String) = CatalogActions.submit {
        if (!AppState.frozen && !Demo.active && internetNow())
            AppState.subs.firstOrNull { it.id == id }?.let { AppState.reviewSub(it) }
    }
    override fun applyReview(ticket: Long) = CatalogActions.submit {
        if (!Demo.active) AppState.applySubscriptionReview(ticket)
    }
    override fun cancelReview(ticket: Long) = SubscriptionReviewOwner.cancel(ticket)
    override fun setJson(id: String, enabled: Boolean) = CatalogActions.submit {
        if (!AppState.frozen && !Demo.active && (!enabled || internetNow())) AppState.subs.firstOrNull { it.id == id }?.let { AppState.setJson(it, enabled) }
    }
    override fun deleteSubscription(id: String) = CatalogActions.submit {
        if (!AppState.frozen) AppState.subs.firstOrNull { it.id == id }?.let { AppState.deleteSub(it) }
    }
    override fun deleteServer(id: String) = CatalogActions.submit {
        if (!AppState.frozen) AppState.servers.firstOrNull { it.id == id && it.subId == null }?.let { AppState.delete(it) }
    }
    override fun toggleFavorite(id: String) = CatalogActions.toggleFavorite(id)
    override fun autoSummary(id: String): AutoPlanSummary? {
        val server = AppState.servers.firstOrNull { it.id == id && it.isAuto } ?: return null
        return AutoStore.get(app, server.link)?.let(AutoPlanSummary::from)
    }
    override fun pingAll() {
        if (!AppState.frozen && !Demo.active && !AppState.pingBusy && internetNow()) AppState.pingAll()
    }
    override fun requestAdd() { if (!AppState.frozen) AppState.showAdd = true }
    override fun addInput(text: String, name: String) = CatalogActions.submit {
        if (!AppState.frozen && !Demo.active) AppState.addInput(text, name)
    }
}
