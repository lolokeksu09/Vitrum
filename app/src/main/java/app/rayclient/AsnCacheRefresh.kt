package app.rayclient

/** A refresh stages data before publishing; existing readers keep the previous snapshot. */
internal object AsnCacheRefresh {
    data class Result(val next: Map<String, Pair<Long, List<String>>>, val error: String?)
    fun prepare(current: Map<String, Pair<Long, List<String>>>, requested: Collection<String>,
                force: Boolean, now: () -> Long, maxAgeMs: Long,
                fetch: (String) -> List<String>): Result {
        val next = HashMap(current)
        var error: String? = null
        for (asn in requested.distinct()) {
            val old = next[asn]
            if (!force && old != null && now() - old.first < maxAgeMs) continue
            try {
                val prefixes = fetch(asn)
                require(prefixes.isNotEmpty())
                next[asn] = now() to prefixes.toList()
            } catch (_: Exception) {
                if (old == null) error = "Не удалось обновить базу"
            }
        }
        return Result(next, error)
    }

    /** Do not rewrite an unchanged cache, or publish a rejected replacement. */
    fun commit(current: Map<String, Pair<Long, List<String>>>, next: Map<String, Pair<Long, List<String>>>,
               persist: (Map<String, Pair<Long, List<String>>>) -> Unit,
               publish: (Map<String, Pair<Long, List<String>>>) -> Unit): Boolean {
        if (current == next) return true
        try { persist(next) } catch (_: Exception) { return false }
        publish(next)
        return true
    }
}
