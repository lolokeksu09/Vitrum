package app.rayclient

/** A generation-specific lease is shared by queued manual refreshes and periodic work. */
internal class SubscriptionRefreshLeases(private val limit: Int = 65) {
    internal data class Key(val id: String, val epoch: Long)
    internal enum class Admission { ACCEPTED, DUPLICATE, FULL }
    private val pending = HashSet<Key>()

    @Synchronized fun acquire(key: Key): Admission {
        if (key in pending) return Admission.DUPLICATE
        if (pending.size >= limit) return Admission.FULL
        pending += key
        return Admission.ACCEPTED
    }

    /** Return false for a duplicate or obsolete release; never decrement busy twice. */
    @Synchronized fun release(key: Key): Boolean = pending.remove(key)
}

/** Separate download worker: network waits must never occupy the catalog write queue. */
internal object SubscriptionRefreshOwner {
    val leases = SubscriptionRefreshLeases()
    val queue = CatalogActionQueue(capacity = 64, threadName = "vitrum-subscription-io") {
        AppState.message = "Не удалось выполнить обновление подписки"
    }
}

/** A proposal is transient and belongs to the last successfully refreshed subscription.
 * Never clear another subscription's pending confirmation. */
internal object SubscriptionMovePolicy {
    fun afterRefresh(pending: Pair<String, String>?, id: String, proposed: String?,
                     declined: String): Pair<String, String>? {
        val next = proposed?.takeUnless { declined.isNotBlank() && SubMetaParser.sameUrl(it, declined) }
        return if (next != null) id to next else pending?.takeUnless { it.first == id }
    }

    fun clearMatching(pending: Pair<String, String>?, id: String, url: String? = null): Pair<String, String>? =
        pending?.takeUnless { it.first == id && (url == null || it.second == url) }
}
