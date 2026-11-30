package app.rayclient

/** Stage catalog changes without modifying live lists or the selected server. */
internal data class AutoCatalogSnapshot(
    val servers: List<Server>,
    val subs: List<Sub>,
    val selectedId: String?,
    val networkPolicy: NetworkServerPolicy
) {
    fun withCatalog(nextServers: List<Server>, nextSubs: List<Sub> = subs, preferredLink: String? = null): AutoCatalogSnapshot {
        val ids = nextServers.mapTo(HashSet()) { it.id }
        val selection = preferredLink?.let { link -> nextServers.firstOrNull { it.link == link }?.id }
            ?: selectedId?.takeIf { it in ids } ?: nextServers.firstOrNull()?.id
        return AutoCatalogSnapshot(nextServers, nextSubs, selection,
            networkPolicy.removeMissingServers { it in ids })
    }

    fun refreshOrdinary(subId: String, fresh: List<Server>, updatedSub: Sub): AutoCatalogSnapshot {
        require(updatedSub.id == subId && fresh.all { it.subId == subId && !it.isAuto })
        val retained = servers.filterNot { it.subId == subId && !it.isAuto }
        val oldLink = servers.firstOrNull { it.id == selectedId }?.link
        val preferred = fresh.firstOrNull { it.link == oldLink }?.id ?: selectedId
        return copy(selectedId = preferred).withCatalog(retained + fresh,
            subs.map { if (it.id == subId) updatedSub else it })
    }

    fun refresh(subId: String, refs: List<AutoRef>, newId: () -> String): AutoCatalogSnapshot {
        val known = servers.filter { it.subId == subId && it.isAuto }.associate { it.link to it.id }
        val retained = servers.filterNot { it.subId == subId && it.isAuto }
        val retainedLinks = retained.mapTo(HashSet()) { it.link }
        val incoming = refs.map { Server(known[it.key] ?: newId(), it.name, it.key, subId) }
            .filter { it.link !in retainedLinks }
        return withCatalog(incoming + retained, preferredLink = servers.firstOrNull { it.id == selectedId }?.link)
    }

    fun remove(subId: String, deleteSubscription: Boolean): AutoCatalogSnapshot {
        val nextServers = servers.filterNot { it.subId == subId && (deleteSubscription || it.isAuto) }
        val nextSubs = if (deleteSubscription) subs.filterNot { it.id == subId }
            else subs.map { if (it.id == subId) it.copy(json = false) else it }
        return withCatalog(nextServers, nextSubs)
    }
}

/** One preference transaction. A failed disk commit can already have changed the preference memory. */
internal object CatalogCommit {
    enum class Result { COMMITTED, ROLLED_BACK, UNCERTAIN }
    fun write(previous: Map<String, String?>, next: Map<String, String?>,
              commit: (Map<String, String?>) -> Boolean): Result {
        require(previous.keys == next.keys)
        fun attempt(values: Map<String, String?>) = try { commit(values) } catch (_: Exception) { false }
        if (attempt(next)) return Result.COMMITTED
        return if (attempt(previous)) Result.ROLLED_BACK else Result.UNCERTAIN
    }
}
