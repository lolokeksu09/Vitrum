package app.rayclient

/** Immutable presentation metadata. Never includes measurements from Health or persistent data. */
internal data class CatalogMetadata(
    val flags: Map<String, String?>,
    val counts: Map<String, Int>,
    val autoCounts: Map<String, Int>,
    val hasAuto: Boolean,
    val geography: CatalogGeography,
    val countries: List<Pair<String, Int>>
)

/**
 * One cache per active catalog collection, used serially by mapLatest.
 * Static labels/counts depend on the immutable server snapshot. Geography additionally
 * depends on the current pings and selection. Health remains a fresh read per projection.
 * A cancelled computation never replaces the previous complete entry.
 */
internal class CatalogMetadataCache(
    private val flagCode: (String) -> String? = Countries::flagCode
) {
    private data class Static(
        val servers: List<Server>,
        val flags: Map<String, String?>,
        val counts: Map<String, Int>,
        val autoCounts: Map<String, Int>,
        val hasAuto: Boolean
    )
    private data class Entry(
        val static: Static,
        val pings: Map<String, Int>,
        val selectedId: String?,
        val metadata: CatalogMetadata
    )
    private var entry: Entry? = null

    fun get(source: CatalogSource, checkActive: () -> Unit = {}): CatalogMetadata {
        checkActive()
        val previous = entry
        val sameServers = previous != null && previous.static.servers == source.servers
        if (previous != null && sameServers &&
            previous.pings == source.pings && previous.selectedId == source.selectedId) {
            return previous.metadata
        }
        val static = if (previous != null && sameServers) previous.static else {
            val flags = HashMap<String, String?>()
            val counts = HashMap<String, Int>()
            val autoCounts = HashMap<String, Int>()
            var hasAuto = false
            for (server in source.servers) {
                checkActive()
                flags[server.id] = flagCode(server.name)
                val auto = server.isAuto
                if (auto) hasAuto = true
                server.subId?.let { id ->
                    counts[id] = (counts[id] ?: 0) + 1
                    if (auto) autoCounts[id] = (autoCounts[id] ?: 0) + 1
                }
            }
            Static(source.servers, flags, counts, autoCounts, hasAuto)
        }
        val builder = CatalogGeographyBuilder()
        for (server in source.servers) {
            checkActive()
            builder.add(static.flags[server.id], source.pings[server.id], server.id == source.selectedId)
        }
        val atlas = builder.build()
        val metadata = CatalogMetadata(static.flags, static.counts, static.autoCounts, static.hasAuto,
            atlas, atlas.countries.map { it.code to it.count })
        checkActive()
        entry = Entry(static, source.pings, source.selectedId, metadata)
        return metadata
    }
}
