package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class GameDashboardPolicyTest {
    private fun row(id: String, samples: List<Int>) =
        GameStats.row(id, id, Series(1, samples, ""))

    @Test fun testAdmissionPreservesEveryExistingBlock() {
        for (busy in listOf(false, true)) for (servers in listOf(false, true))
            for (valid in listOf(false, true)) for (changed in listOf(false, true)) {
                val block = GameDashboardPolicy.testBlock(busy, servers, valid, changed)
                assertEquals(!busy && servers && valid && !changed, block == GameTestBlock.READY)
            }
        assertEquals(GameTestBlock.BUSY, GameDashboardPolicy.testBlock(true, false, false, true))
        assertEquals(GameTestBlock.NO_SERVERS, GameDashboardPolicy.testBlock(false, false, true, false))
        assertEquals(GameTestBlock.INVALID_TARGET, GameDashboardPolicy.testBlock(false, true, false, true))
        assertEquals(GameTestBlock.UNSAVED_TARGET, GameDashboardPolicy.testBlock(false, true, true, true))
    }

    @Test fun recommendationCannotComeFromDraftBusyOrStaleRow() {
        val best = row("best", List(12) { 40 })
        val state = GameUiState(false, "example.com", null, listOf(best), false, true,
            "other", false, emptyList(), 0, best, 301001)
        assertSame(best, GameDashboardPolicy.recommendation(state, true, false))
        assertNull(GameDashboardPolicy.recommendation(state, true, true))
        assertNull(GameDashboardPolicy.recommendation(state, false, false))
        assertNull(GameDashboardPolicy.recommendation(state.copy(busy = true), true, false))
        assertNull(GameDashboardPolicy.recommendation(state.copy(hasServers = false), true, false))
        assertNull(GameDashboardPolicy.recommendation(state.copy(results = listOf(row("best", List(12) { 40 }))), true, false))
        val partial = row("partial", listOf(20))
        assertNull(GameDashboardPolicy.recommendation(state.copy(results = listOf(partial), recommendation = partial), true, false))
        assertNull(GameDashboardPolicy.recommendation(state.withoutExpiredRecommendation(301001), true, false))
    }

    @Test fun missingOrFailedSeriesNeverInventLatencyOrJitter() {
        assertEquals(GameResultMetrics(null, null, null, null, null), GameDashboardPolicy.metrics(row("setup", emptyList())))
        assertEquals(GameResultMetrics(null, null, 100, null, null), GameDashboardPolicy.metrics(row("failed", List(12) { -1 })))
        assertEquals(GameResultMetrics(40, null, 50, 40, 40), GameDashboardPolicy.metrics(row("one", listOf(40, -1))))
    }

    @Test fun metricsRetainMeasuredValuesAndRejectImpossibleCounts() {
        val valid = row("stable", List(12) { 48 })
        assertEquals(GameResultMetrics(48, 0, 0, 48, 48), GameDashboardPolicy.metrics(valid))
        val malformed = GameRow("bad", "bad", 10, 5, 15, 2, 0, 0, "", 13, 13)
        assertEquals(GameResultMetrics(null, null, null, null, null), GameDashboardPolicy.metrics(malformed))
        val range = GameRow("bad-range", "bad-range", 10, 20, 5, 2, 0, 0, "", 12, 12)
        val metrics = GameDashboardPolicy.metrics(range)
        assertNull(metrics.minimum); assertNull(metrics.maximum)
    }
}
