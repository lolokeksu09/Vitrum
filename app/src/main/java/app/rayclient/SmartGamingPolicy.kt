package app.rayclient

/** A recommendation needs a complete, sufficiently responsive HTTP series. */
internal object SmartGamingPolicy {
    const val SERIES_SIZE = 12
    private const val MAX_AGE_MS = 300_000L

    /** History accepts only a full series of actually attempted HTTP requests. */
    fun recordable(row: GameRow): Boolean = row.sampleCount == SERIES_SIZE &&
        row.successCount in 0..SERIES_SIZE

    fun eligible(row: GameRow): Boolean = recordable(row) &&
        row.successCount in 9..SERIES_SIZE && row.avg >= 0 &&
        row.min in 0..row.avg && row.max >= row.avg && row.jitter >= 0 && row.loss in 0..25

    fun score(row: GameRow): Double = row.score

    private val ranking = compareByDescending<GameRow> { eligible(it) }
        .thenByDescending { it.avg >= 0 }.thenByDescending { recordable(it) }
        .thenBy(::score).thenBy { it.loss }.thenBy { it.avg }.thenBy { it.id }

    fun order(rows: Collection<GameRow>): List<GameRow> = rows.sortedWith(ranking)

    fun choose(rows: List<GameRow>): GameRow? = rows.filter(::eligible).minWithOrNull(ranking)

    /** Exclusive expiry, matching the inclusive age check below. */
    fun expiresAt(startedAt: Long): Long = startedAt + MAX_AGE_MS + 1L

    fun fresh(startedAt: Long, now: Long): Boolean =
        startedAt >= 0 && now >= startedAt && now - startedAt <= MAX_AGE_MS
}

internal data class CurrentGamingRecommendation(val row: GameRow, val expiresAt: Long)

/** Keep measured identities local; never print links, target URLs or plan data. */
internal class SmartGamingMeasurement(val target: ServerProbeEngine.Target, val row: GameRow) {
    fun matches(server: Server?, plan: AutoPlan?): Boolean =
        server?.id == target.server.id && server.link == target.server.link &&
            (!server.isAuto || (target.plan != null && target.plan === plan))
}

internal class SmartGamingBatch(val targetText: String, val strategy: Int, val token: Long,
    val startedAt: Long, val measurements: List<SmartGamingMeasurement>) {
    fun isCurrent(target: String, currentStrategy: Int, currentToken: Long, now: Long): Boolean =
        targetText == target && strategy == currentStrategy && token == currentToken &&
            SmartGamingPolicy.fresh(startedAt, now)
}
