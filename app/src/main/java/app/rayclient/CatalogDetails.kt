package app.rayclient

import androidx.compose.runtime.mutableStateMapOf

internal enum class SubscriptionRefreshPhase { DOWNLOADING, JSON, DONE, PARTIAL, FAILED, PROTECTED, UNSUPPORTED }
internal data class SubscriptionRefreshStatus(val phase: SubscriptionRefreshPhase, val at: Long)
internal object SubscriptionRefreshUi {
    val states = mutableStateMapOf<String, SubscriptionRefreshStatus>()
    fun set(id: String, phase: SubscriptionRefreshPhase) {
        states[id] = SubscriptionRefreshStatus(phase, System.currentTimeMillis())
    }
    fun clear(id: String) { states.remove(id) }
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
