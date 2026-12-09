package app.rayclient

import androidx.compose.runtime.mutableStateMapOf

internal enum class SubscriptionRefreshPhase {
    DOWNLOADING, JSON, DONE, PARTIAL, FAILED, PROTECTED, UNSUPPORTED, QUEUED, CANCELLED;
    val inProgress: Boolean get() = this == QUEUED || this == DOWNLOADING || this == JSON
}
internal data class SubscriptionRefreshStatus(val phase: SubscriptionRefreshPhase, val at: Long,
    val reason: SubscriptionFailure? = null, val usedFallback: Boolean = false)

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
            reason: SubscriptionFailure? = null, fallback: Boolean = false): Boolean {
        if (owners[key.id] != key) return false
        val old = states[key.id]
        val entry = SubscriptionRefreshStatus(phase, now(),
            reason ?: old?.reason?.takeIf { phase == SubscriptionRefreshPhase.PARTIAL },
            fallback || old?.usedFallback == true)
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
            reason: SubscriptionFailure? = null, fallback: Boolean = false) =
        journal.set(key, phase, reason, fallback)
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

internal object CatalogComparison {
    const val LIMIT = 4
    fun toggle(ids: List<String>, id: String): List<String> =
        if (id in ids) ids.filterNot { it == id } else if (ids.size < LIMIT) ids + id else ids
}
