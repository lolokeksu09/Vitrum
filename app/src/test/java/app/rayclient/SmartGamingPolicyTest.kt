package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class SmartGamingPolicyTest {
    private fun row(id: String, samples: List<Int>) =
        GameStats.row(id, id, Series(5, samples, ""))

    @Test fun incompleteAndUnresponsiveSeriesCannotWin() {
        val short = row("short", List(8) { 20 })
        val dead = row("dead", List(12) { -1 })
        val sparse = row("sparse", List(8) { 20 } + List(4) { -1 })
        assertNull(SmartGamingPolicy.choose(listOf(short, dead, sparse)))
    }

    @Test fun stableRouteBeatsFastButLossyRoute() {
        val stable = row("stable", List(12) { 85 })
        val lossy = row("lossy", List(9) { 20 } + List(3) { -1 })
        assertEquals(stable, SmartGamingPolicy.choose(listOf(lossy, stable)))
        assertTrue(SmartGamingPolicy.eligible(lossy))
    }

    @Test fun latencySpikesAndJitterArePenalized() {
        val stable = row("stable", List(12) { 65 })
        val spiky = row("spiky", List(11) { 20 } + 400)
        assertEquals(stable, SmartGamingPolicy.choose(listOf(spiky, stable)))
    }

    @Test fun displayedOrderAgreesWithRecommendationAndPenalizesIncompleteRows() {
        val stable = row("stable", List(12) { 65 })
        val spiky = row("spiky", List(11) { 20 } + 400)
        val incomplete = row("incomplete", listOf(1))
        val failedSetup = row("unknown", emptyList())
        val rows = listOf(incomplete, failedSetup, spiky, stable)
        val ordered = SmartGamingPolicy.order(rows)
        assertEquals(listOf(stable, spiky, incomplete, failedSetup), ordered)
        assertSame(ordered.first(), SmartGamingPolicy.choose(rows))
        assertEquals(stable.score, SmartGamingPolicy.score(stable), 0.0)
    }

    @Test fun onlyCompletedActualSeriesCanEnterHistory() {
        assertFalse(SmartGamingPolicy.recordable(row("setup", emptyList())))
        assertFalse(SmartGamingPolicy.recordable(row("partial", listOf(20, -1))))
        assertTrue(SmartGamingPolicy.recordable(row("complete", List(12) { 20 })))
        assertTrue(SmartGamingPolicy.recordable(row("failed", List(12) { -1 })))
    }

    @Test fun tiesAreDeterministicAndSampleCountsAreReal() {
        val a = row("a", List(12) { 40 })
        val b = row("b", List(12) { 40 })
        assertEquals(12, a.sampleCount)
        assertEquals(12, a.successCount)
        assertEquals(a, SmartGamingPolicy.choose(listOf(b, a)))
    }

    @Test fun changedTargetStrategyTokenOrExpiredBatchIsRejected() {
        val batch = SmartGamingBatch("example.org", 1, 2, 1000, emptyList())
        assertTrue(batch.isCurrent("example.org", 1, 2, 301000))
        assertFalse(batch.isCurrent("other.org", 1, 2, 2000))
        assertFalse(batch.isCurrent("example.org", 0, 2, 2000))
        assertFalse(batch.isCurrent("example.org", 1, 3, 2000))
        assertFalse(batch.isCurrent("example.org", 1, 2, 301001))
        assertFalse(batch.isCurrent("example.org", 1, 2, 999))
    }

    @Test fun visibleRecommendationExpiresWithoutDiscardingHistoricalResults() {
        val best = row("best", List(12) { 40 })
        val expiry = SmartGamingPolicy.expiresAt(1000)
        val state = GameUiState(false, "example.org", null, listOf(best), false, true,
            "best", false, emptyList(), 0, best, expiry)
        assertSame(best, state.withoutExpiredRecommendation(expiry - 1).recommendation)
        assertNull(state.withoutExpiredRecommendation(expiry).recommendation)
        assertEquals(listOf(best), state.withoutExpiredRecommendation(expiry).results)
        assertFalse(SmartGamingPolicy.fresh(1000, expiry))
    }

    @Test fun recommendationRequiresOriginalLinkAndAutoPlanIdentity() {
        val server = Server("s", "Synthetic", "vitrum-auto://sub/one", "sub")
        val plan = AutoPlan("Synthetic", emptyList(), emptyList(), null)
        val measurement = SmartGamingMeasurement(ServerProbeEngine.Target(server, plan), row("s", List(12) { 60 }))
        assertTrue(measurement.matches(server, plan))
        assertFalse(measurement.matches(server.copy(link = "changed"), plan))
        assertFalse(measurement.matches(server, AutoPlan("Synthetic", emptyList(), emptyList(), null)))
        assertFalse(measurement.matches(null, plan))
    }
    @Test fun replayResetNeverRetainsRecommendationButPreservesHistory() {
        val best = row("best", List(12) { 40 })
        val state = GameUiState(false, "example.org", null, listOf(best), false, true,
            "best", false, emptyList(), 0, best, 301001)
        val reset = state.withoutRecommendation()
        assertNull(reset.recommendation)
        assertNull(reset.recommendationExpiresAt)
        assertEquals(state.results, reset.results)
        assertEquals(state.selectedId, reset.selectedId)
    }
}
