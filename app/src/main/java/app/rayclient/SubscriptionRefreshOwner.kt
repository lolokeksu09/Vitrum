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

    @Synchronized fun release(key: Key) { pending.remove(key) }
}

/** Separate download worker: network waits must never occupy the catalog write queue. */
internal object SubscriptionRefreshOwner {
    val leases = SubscriptionRefreshLeases()
    val queue = CatalogActionQueue(capacity = 64, threadName = "vitrum-subscription-io") {
        AppState.message = "Не удалось выполнить обновление подписки"
    }
}
