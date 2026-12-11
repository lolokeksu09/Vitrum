package app.rayclient

/** Home presentation only; never used to authorize a VPN start or select a route. */
internal data class HomeCatalogMetadata(
    val selected: Server?,
    val hasServers: Boolean,
    val hasAlternative: Boolean
) {
    companion object {
        fun from(servers: List<Server>, selectedId: String?): HomeCatalogMetadata {
            val selected = servers.firstOrNull { it.id == selectedId }
            return HomeCatalogMetadata(selected, servers.isNotEmpty(),
                selected != null && servers.any { it.id != selected.id && it.link != selected.link })
        }
    }
}

/** One immutable catalog snapshot per active collector. Identity lookup avoids an O(n)
 * equality scan when only traffic, connection evidence or other unrelated fields change.
 * The caller must pass the immutable SnapshotStateList.toList snapshot. */
internal class HomeCatalogCache {
    private data class Entry(val servers: List<Server>, val selectedId: String?,
                             val result: HomeCatalogMetadata)
    private var entry: Entry? = null

    fun get(servers: List<Server>, selectedId: String?): HomeCatalogMetadata {
        val old = entry
        if (old != null && old.servers === servers && old.selectedId == selectedId) return old.result
        return HomeCatalogMetadata.from(servers, selectedId)
            .also { entry = Entry(servers, selectedId, it) }
    }
}
