package app.rayclient

/** In-memory evidence only; never log or persist these configuration identities. */
internal data class MonitorScope(val network: Long, val url: String, val strategy: Int, val token: Long,
    val intervalMs: Long, val wifiOnly: Boolean, val links: Map<String, String>)

/** Skip at most one scheduled check for stable ordinary servers, only in system power saver. */
internal class AdaptiveMonitor {
    private data class Evidence(val streak: Int, val at: Long, val skipped: Boolean)
    private var scope: MonitorScope? = null
    private val evidence = HashMap<String, Evidence>()

    @Synchronized fun reset() {
        scope = null
        evidence.clear()
    }

    private fun fresh(e: Evidence, now: Long, interval: Long): Boolean =
        now >= e.at && now - e.at <= 2 * interval

    @Synchronized fun select(next: MonitorScope?, ids: List<String>, powerSave: Boolean, now: Long): List<String> {
        if (scope != next) {
            reset()
            scope = next
        }
        if (next == null || !powerSave) return ids
        return ids.filter { id ->
            val e = evidence[id]
            if (id in next.links && e != null && e.streak >= 2 && !e.skipped && fresh(e, now, next.intervalMs)) {
                evidence[id] = e.copy(skipped = true)
                false
            } else true
        }
    }

    @Synchronized fun record(expected: MonitorScope?, attempted: List<String>, successful: Map<String, Int>, now: Long) {
        if (expected == null || expected != scope) return
        for (id in attempted) {
            if (id !in expected.links) continue
            val ms = successful[id]
            if (ms == null || ms !in 1..250) {
                evidence.remove(id)
                continue
            }
            val old = evidence[id]?.takeIf { fresh(it, now, expected.intervalMs) }
            evidence[id] = Evidence(((old?.streak ?: 0) + 1).coerceAtMost(2), now, false)
        }
    }
}
