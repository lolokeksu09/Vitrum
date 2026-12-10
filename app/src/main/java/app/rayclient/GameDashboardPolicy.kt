package app.rayclient

internal enum class GameTestBlock { READY, BUSY, NO_SERVERS, INVALID_TARGET, UNSAVED_TARGET }

internal data class GameResultMetrics(val average: Int?, val jitter: Int?,
    val noResponse: Int?, val minimum: Int?, val maximum: Int?)

/** Presentation only: the repository still owns admission, measurements and freshness. */
internal object GameDashboardPolicy {
    fun testBlock(busy: Boolean, hasServers: Boolean, targetValid: Boolean,
                  targetChanged: Boolean): GameTestBlock = when {
        busy -> GameTestBlock.BUSY
        !hasServers -> GameTestBlock.NO_SERVERS
        !targetValid -> GameTestBlock.INVALID_TARGET
        targetChanged -> GameTestBlock.UNSAVED_TARGET
        else -> GameTestBlock.READY
    }

    fun recommendation(state: GameUiState, targetValid: Boolean, targetChanged: Boolean): GameRow? =
        state.recommendation?.takeIf { candidate ->
            !state.busy && state.hasServers && targetValid && !targetChanged &&
                state.results.any { it === candidate } && SmartGamingPolicy.eligible(candidate)
        }

    fun metrics(row: GameRow): GameResultMetrics {
        val valid = row.sampleCount in 1..SmartGamingPolicy.SERIES_SIZE &&
            row.successCount in 0..row.sampleCount
        val responses = valid && row.successCount > 0
        val average = row.avg.takeIf { responses && it >= 0 }
        val jitter = row.jitter.takeIf { valid && row.successCount >= 2 && it >= 0 }
        val loss = row.loss.takeIf { valid && it in 0..100 }
        val rangeValid = average != null && row.min in 0..average && row.max >= average
        return GameResultMetrics(average, jitter, loss,
            row.min.takeIf { rangeValid }, row.max.takeIf { rangeValid })
    }
}
