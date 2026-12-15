package app.rayclient

internal data class GameBatchOverview(val servers: Int, val complete: Int, val attempted: Int, val responses: Int)

internal object GameAnalysisPolicy {
    const val COMPARE_LIMIT = 3

    /** Raw HTTP observations belong only to the current in-memory batch.
     * Legacy/demo summary rows have no raw series; do not reconstruct them. */
    fun series(row: GameRow): List<Int>? = row.samples.takeIf {
        row.sampleCount in 1..SmartGamingPolicy.SERIES_SIZE &&
            it.size == row.sampleCount && it.all { value -> value >= -1 } &&
            row.successCount == it.count { value -> value >= 0 }
    }

    fun overview(rows: List<GameRow>): GameBatchOverview {
        val valid = rows.filter { it.sampleCount in 0..SmartGamingPolicy.SERIES_SIZE &&
            it.successCount in 0..it.sampleCount }
        return GameBatchOverview(rows.size, valid.count(SmartGamingPolicy::recordable),
            valid.sumOf { it.sampleCount }, valid.sumOf { it.successCount })
    }

    fun chartScale(series: List<List<Int>>): Int =
        series.fold(100) { scale, samples -> maxOf(scale, samples.maxOrNull() ?: 0) }

    fun retain(ids: List<String>, rows: List<GameRow>): List<String> {
        val current = rows.mapTo(HashSet()) { it.id }
        return ids.distinct().filter { it in current }.take(COMPARE_LIMIT)
    }

    fun toggle(ids: List<String>, id: String, rows: List<GameRow>): List<String> {
        val current = retain(ids, rows)
        return when {
            id in current -> current - id
            current.size >= COMPARE_LIMIT || rows.none { it.id == id } -> current
            else -> current + id
        }
    }

    fun comparison(ids: List<String>, rows: List<GameRow>): List<GameRow> {
        val byId = rows.associateBy { it.id }
        return retain(ids, rows).mapNotNull(byId::get)
    }
}
