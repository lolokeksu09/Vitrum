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

internal object CatalogComparison {
    const val LIMIT = 4
    fun toggle(ids: List<String>, id: String): List<String> =
        if (id in ids) ids.filterNot { it == id } else if (ids.size < LIMIT) ids + id else ids
}
