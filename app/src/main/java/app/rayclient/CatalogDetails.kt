package app.rayclient

import androidx.compose.runtime.mutableStateMapOf

internal enum class SubscriptionRefreshPhase {
    DOWNLOADING, JSON, DONE, PARTIAL, FAILED, PROTECTED, UNSUPPORTED, QUEUED, CANCELLED, REVIEWED;
    val inProgress: Boolean get() = this == QUEUED || this == DOWNLOADING || this == JSON
}
internal data class SubscriptionRefreshStatus(val phase: SubscriptionRefreshPhase, val at: Long,
    val reason: SubscriptionFailure? = null, val usedFallback: Boolean = false,
    val ordinary: SubscriptionImportCounts? = null, val auto: SubscriptionImportCounts? = null,
    val preserved: Boolean = false, val httpCode: Int? = null)

/** Process-only journal. Callers serialize all changes with the existing AppState monitor.
 * No URL, server response, credentials, exception text or configuration is retained. */
internal class SubscriptionRefreshJournal(
    val states: MutableMap<String, SubscriptionRefreshStatus> = mutableMapOf(),
    val history: MutableMap<String, List<SubscriptionRefreshStatus>> = mutableMapOf(),
    private val now: () -> Long = System::currentTimeMillis,
    private val maxSubscriptions: Int = 128
) {
    private val owners = mutableMapOf<String, SubscriptionRefreshLeases.Key>()

    fun begin(key: SubscriptionRefreshLeases.Key) {
        owners[key.id] = key
        states[key.id] = SubscriptionRefreshStatus(SubscriptionRefreshPhase.QUEUED, now())
    }

    fun set(key: SubscriptionRefreshLeases.Key, phase: SubscriptionRefreshPhase,
            reason: SubscriptionFailure? = null, fallback: Boolean = false,
            ordinary: SubscriptionImportCounts? = null, auto: SubscriptionImportCounts? = null,
            preserved: Boolean = false, httpCode: Int? = null): Boolean {
        if (owners[key.id] != key) return false
        val old = states[key.id]
        val entry = SubscriptionRefreshStatus(phase, now(),
            reason ?: old?.reason?.takeIf { phase == SubscriptionRefreshPhase.PARTIAL },
            fallback || old?.usedFallback == true,
            ordinary ?: old?.ordinary, auto ?: old?.auto,
            preserved || old?.preserved == true,
            httpCode?.takeIf { it in 100..599 } ?: old?.httpCode?.takeIf { phase == SubscriptionRefreshPhase.PARTIAL })
        states[key.id] = entry
        if (!phase.inProgress) {
            owners.remove(key.id)
            history[key.id] = (listOf(entry) + history[key.id].orEmpty()).take(8)
            while (history.size > maxSubscriptions) {
                val oldest = history.entries.minWithOrNull(
                    compareBy<Map.Entry<String, List<SubscriptionRefreshStatus>>> { it.value.first().at }
                        .thenBy { it.key })?.key ?: break
                history.remove(oldest)
                if (oldest !in owners) states.remove(oldest)
            }
        }
        return true
    }

    fun finish(key: SubscriptionRefreshLeases.Key) {
        // Successful/failed terminal outcomes have already retired their owner.
        set(key, SubscriptionRefreshPhase.CANCELLED)
    }

    fun clear(id: String) {
        owners.remove(id)
        states.remove(id)
        history.remove(id)
    }
}

internal object SubscriptionRefreshUi {
    private val journal = SubscriptionRefreshJournal(mutableStateMapOf(), mutableStateMapOf())
    val states get() = journal.states
    val history get() = journal.history
    fun begin(key: SubscriptionRefreshLeases.Key) = journal.begin(key)
    fun set(key: SubscriptionRefreshLeases.Key, phase: SubscriptionRefreshPhase,
            reason: SubscriptionFailure? = null, fallback: Boolean = false,
            ordinary: SubscriptionImportCounts? = null, auto: SubscriptionImportCounts? = null,
            preserved: Boolean = false, httpCode: Int? = null) =
        journal.set(key, phase, reason, fallback, ordinary, auto, preserved, httpCode)
    fun finish(key: SubscriptionRefreshLeases.Key) = journal.finish(key)
    fun clear(id: String) = journal.clear(id)
}

/** Counts and known enum values only. Never return credentials, addresses, tags or raw panel JSON. */
internal data class AutoPlanSummary(val outbounds: Int, val balancers: Int, val candidates: Int,
    val strategy: String?, val observer: Boolean) {
    companion object {
        fun from(plan: AutoPlan): AutoPlanSummary {
            val main = plan.balancers.firstOrNull()
            val selectors = main?.optJSONArray("selector")
            val candidates = plan.outbounds.count { outbound ->
                val tag = outbound.optString("tag")
                selectors != null && (0 until selectors.length()).any { tag.startsWith(selectors.getString(it)) }
            }
            val strategy = main?.optJSONObject("strategy")?.optString("type")
                ?.takeIf { it in setOf("random", "roundRobin", "leastPing", "leastLoad") }
            return AutoPlanSummary(plan.outbounds.size, plan.balancers.size, candidates, strategy, plan.burst != null)
        }
    }
}

internal enum class CatalogHistoryPeriod(val durationMs: Long) {
    DAY(24 * 3600_000L), WEEK(7 * 24 * 3600_000L)
}

internal data class ComparisonMethodStat(val method: HealthMethod, val count: Int,
    val successes: Int, val medianMs: Int?, val p90Ms: Int?, val lastAt: Long)

internal data class ComparisonServerHistory(val id: String, val name: String, val isAuto: Boolean,
    val ping: Int?, val methods: List<ComparisonMethodStat>)

internal data class CatalogHistorySnapshot(val period: CatalogHistoryPeriod, val rows: List<ComparisonServerHistory>)

internal object CatalogComparison {
    const val LIMIT = 4
    fun toggle(ids: List<String>, id: String): List<String> =
        if (id in ids) ids.filterNot { it == id } else if (ids.size < LIMIT) ids + id else ids

    fun retain(ids: List<String>, current: Set<String>): List<String> =
        ids.filter { it in current }.distinct().take(LIMIT)

    /** No catalog traversal when no comparisons are selected; store only requested IDs. */
    fun retainRows(ids: List<String>, rows: List<CatalogRow>): List<String> {
        if (ids.isEmpty()) return emptyList()
        val remaining = ids.toMutableSet()
        val found = HashSet<String>()
        for (row in rows) {
            if (remaining.remove(row.server.id)) {
                found.add(row.server.id)
                if (remaining.isEmpty()) break
            }
        }
        return retain(ids, found)
    }

    /** Same-method samples only. Future/malformed records are unknown, not failures.
     * P90 is the nearest-rank percentile, reported only with ten successful observations. */
    fun summarize(samples: Collection<Sample>, period: CatalogHistoryPeriod, now: Long): List<ComparisonMethodStat> {
        val valid = samples.filter { it.t > 0 && it.t <= now &&
            now - it.t <= period.durationMs && (!it.ok || it.ms >= 0) }
        return valid.groupBy { it.method }.entries.sortedBy { it.key.code }.map { (method, rows) ->
            val good = rows.filter { it.ok }.map { it.ms }.sorted()
            ComparisonMethodStat(method, rows.size, good.size,
                good.takeIf { it.isNotEmpty() }?.let { it[it.size / 2] },
                good.takeIf { it.size >= 10 }?.let { it[(9 * it.size + 9) / 10 - 1] },
                rows.maxOf { it.t })
        }
    }

    /** Preserve explicit selection order, deduplicate identical history lookups. */
    fun history(source: CatalogSource, ids: List<String>, period: CatalogHistoryPeriod, now: Long,
                stats: (String, CatalogHistoryPeriod, Long) -> List<ComparisonMethodStat>,
                checkActive: () -> Unit = {}): CatalogHistorySnapshot {
        val byId = source.servers.associateBy { it.id }
        val cache = HashMap<String, List<ComparisonMethodStat>>()
        val rows = retain(ids, byId.keys).map { id ->
            checkActive()
            val server = byId.getValue(id)
            ComparisonServerHistory(id, server.name, server.isAuto, source.pings[id],
                cache.getOrPut(server.link) { stats(server.link, period, now) })
        }
        return CatalogHistorySnapshot(period, rows)
    }
}
