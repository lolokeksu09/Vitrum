package app.rayclient

/** Each group belongs to one process; never join groups into a single
 * recovery timeline, even when their wall times overlap. */
internal data class VpnRecoveryArchiveState(
    val enabled: Boolean = false,
    val previous: List<List<VpnEvent>> = emptyList(),
    val current: List<VpnEvent> = emptyList()
) {
    fun withEnabled(value: Boolean) = if (enabled == value) this else VpnRecoveryArchiveState(value)
    fun clear() = VpnRecoveryArchiveState(enabled)
}

internal object VpnRecoveryArchivePolicy {
    const val MAX_ITEMS = VpnEventPolicy.MAX_ITEMS
    const val RETENTION_MS = 7 * 24 * 60 * 60_000L
    private const val MAX_CHARS = 16_384
    private const val MAX_COUNT = 1_000_000
    private const val VERSION = "v1"

    private fun valid(event: VpnEvent): Boolean =
        event.atMs > 0 && event.firstAtMs in 1L..event.atMs &&
            event.count in 1..MAX_COUNT && event.elapsedMs != null &&
            event.firstElapsedMs != null && event.firstElapsedMs in 0L..event.elapsedMs

    /** Drop a prefix through the last invalid/expired record, not arbitrary middle
     * endpoints that might otherwise manufacture an interval. */
    fun prune(state: VpnRecoveryArchiveState, now: Long): VpnRecoveryArchiveState {
        if (!state.enabled) return VpnRecoveryArchiveState()
        if (now <= 0) return state.clear()
        val cutoff = (now - RETENTION_MS).coerceAtLeast(1)
        var remaining = MAX_ITEMS
        fun retained(rows: List<VpnEvent>): List<VpnEvent> {
            val result = rows.takeLastWhile {
                valid(it) && it.firstAtMs >= cutoff && it.atMs <= now
            }.takeLast(remaining)
            remaining -= result.size
            return result
        }
        val current = retained(state.current)
        val previous = state.previous.asReversed().map(::retained)
            .filter { it.isNotEmpty() }.asReversed()
        return state.copy(previous = previous, current = current)
    }

    fun append(state: VpnRecoveryArchiveState, type: VpnEventType, at: Long,
               elapsed: Long, reason: VpnRecoveryReason?, now: Long): VpnRecoveryArchiveState {
        if (!state.enabled) return state
        val before = prune(state, now)
        if (at <= 0 || at > now || elapsed < 0) return before
        val current = before.current.takeUnless { rows ->
            rows.lastOrNull()?.elapsedMs?.let { elapsed < it } == true
        } ?: emptyList()
        return prune(before.copy(current = VpnEventPolicy.append(current, type, at, elapsed, reason)), now)
    }

    /** The only persisted fields are fixed enum names, timestamps and counts.
     * Null means disabled. An enabled empty archive has the version header. */
    fun encode(state: VpnRecoveryArchiveState): String? {
        if (!state.enabled) return null
        return buildString {
            append(VERSION)
            (state.previous + listOf(state.current)).filter { it.isNotEmpty() }.forEach { group ->
                append("\n@")
                group.forEach { event ->
                    append("\n")
                    append(listOf(event.type.name, event.atMs, event.count,
                        event.elapsedMs, event.firstElapsedMs, event.reason?.name ?: "-", event.firstAtMs)
                        .joinToString("|"))
                }
            }
        }
    }

    /** All-or-nothing strict decoding. Invalid data never grants opt-in consent
     * or silently joins endpoints across corrupt group boundaries. */
    private fun decode(raw: String): List<List<VpnEvent>>? = runCatching {
        require(raw.length <= MAX_CHARS)
        val lines = raw.split('\n')
        require(lines.firstOrNull() == VERSION)
        val groups = mutableListOf<MutableList<VpnEvent>>()
        var count = 0
        for (line in lines.drop(1)) {
            if (line == "@") {
                require(groups.size < MAX_ITEMS && groups.lastOrNull()?.isEmpty() != true)
                groups.add(mutableListOf())
                continue
            }
            val group = requireNotNull(groups.lastOrNull())
            val f = line.split('|')
            require(f.size == 7 && ++count <= MAX_ITEMS)
            val event = VpnEvent(VpnEventType.valueOf(f[0]), f[1].toLong(), f[2].toInt(),
                f[3].toLong(), f[4].toLong(), f[5].takeUnless { it == "-" }?.let { VpnRecoveryReason.valueOf(it) },
                f[6].toLong())
            require(valid(event))
            require(group.lastOrNull()?.elapsedMs?.let { event.firstElapsedMs!! >= it } != false)
            group.add(event)
        }
        require(groups.lastOrNull()?.isEmpty() != true)
        groups.map { it.toList() }
    }.getOrNull()

    fun restore(raw: String?, now: Long): VpnRecoveryArchiveState {
        val groups = raw?.let(::decode) ?: return VpnRecoveryArchiveState()
        return prune(VpnRecoveryArchiveState(true, groups), now)
    }

    fun recovery(group: List<VpnEvent>): List<VpnRecoveryInterval> =
        VpnRecoveryTimeline.analyze(group)
}
