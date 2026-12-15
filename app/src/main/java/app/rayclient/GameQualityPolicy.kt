package app.rayclient

/** Pure analysis of attempted HTTP requests; failed attempts are not latency values.
 * Median and P90 describe responses only, not UDP packets or predicted gameplay.
 */
internal data class GameSeriesQuality(
    val medianMs: Int?,
    val p90Ms: Int?,
    val longestNoReply: Int,
    val adjacentJitterMs: Double?,
    val score: Double
)

internal object GameQualityPolicy {
    fun analyze(row: GameRow): GameSeriesQuality? {
        val samples = GameAnalysisPolicy.series(row) ?: return null
        val responses = samples.filter { it >= 0 }.sorted()
        var streak = 0
        var longest = 0
        var variation = 0.0
        var adjacentPairs = 0
        var previous: Int? = null
        for (sample in samples) {
            if (sample < 0) {
                streak++
                longest = maxOf(longest, streak)
                previous = null
            } else {
                streak = 0
                previous?.let {
                    variation += kotlin.math.abs(sample.toLong() - it)
                    adjacentPairs++
                }
                previous = sample
            }
        }
        val jitter = if (adjacentPairs > 0) variation / adjacentPairs else null
        if (responses.isEmpty()) return GameSeriesQuality(null, null, longest, jitter, Double.POSITIVE_INFINITY)
        val middle = responses.size / 2
        // Upper median for even counts, consistent with retained catalog history.
        val median = responses[middle]
        val p90 = if (responses.size >= 10) responses[(responses.size * 9 + 9) / 10 - 1] else null
        val average = responses.average()
        val max = responses.last()
        // For nine-response eligible batches P90 is unavailable; conservatively
        // use the measured maximum for the tail component, never a fabricated P90.
        val tail = p90 ?: max
        val noReply = 100.0 * (samples.size - responses.size) / samples.size
        val score = 0.3 * average + 0.4 * median + 0.3 * tail +
            2.0 * (jitter ?: 0.0) + 8.0 * noReply + 35.0 * longest +
            0.25 * (max - median).coerceAtLeast(0)
        return GameSeriesQuality(median, p90, longest, jitter, score)
    }

    /** A candidate must carry the original complete series, with consistent
     * summary metrics. Imported/legacy summaries cannot certify a route.
     */
    fun complete(row: GameRow): Boolean {
        val samples = GameAnalysisPolicy.series(row) ?: return false
        if (samples.size != SmartGamingPolicy.SERIES_SIZE) return false
        val expected = GameStats.live(samples)
        val responses = samples.filter { it >= 0 }
        return row.avg == expected.avg && row.jitter == expected.jitter &&
            row.loss == expected.loss && row.min == (responses.minOrNull() ?: -1) &&
            row.max == (responses.maxOrNull() ?: -1)
    }
}
