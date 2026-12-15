package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class GameQualityPolicyTest {
    private fun row(id: String, samples: List<Int>) = GameStats.row(id, id, Series(1, samples, ""))

    @Test fun upperMedianAndNearestRankP90UseSuccessfulRepliesOnly() {
        val quality = row("a", listOf(10,20,30,40,50,60,70,80,90,100,-1,-1)).quality!!
        assertEquals(60, quality.medianMs)
        assertEquals(90, quality.p90Ms)
        assertEquals(2, quality.longestNoReply)
    }

    @Test fun p90RequiresTenRepliesAndNeverInventsMissingValues() {
        val nine = row("a", List(9) { 80 } + List(3) { -1 })
        assertNull(nine.quality!!.p90Ms)
        assertTrue(SmartGamingPolicy.eligible(nine))
        val dead = row("dead", List(12) { -1 }).quality!!
        assertNull(dead.medianMs)
        assertNull(dead.p90Ms)
        assertNull(dead.adjacentJitterMs)
        assertEquals(12, dead.longestNoReply)
        assertEquals(Double.POSITIVE_INFINITY, dead.score, 0.0)
    }

    @Test fun variationDoesNotBridgeFailedAttempts() {
        val quality = row("a", listOf(20, 30, -1, 200, 210)).quality!!
        assertEquals(10.0, quality.adjacentJitterMs!!, 0.0)
        assertNull(row("b", listOf(20, -1, 200)).quality!!.adjacentJitterMs)
    }

    @Test fun burstLossLosesToDistributedLossWithSameLatencyAndCount() {
        val burst = row("burst", List(9) { 40 } + List(3) { -1 })
        val scattered = row("scattered", List(3) { listOf(40,40,40,-1) }.flatten())
        assertEquals(burst.loss, scattered.loss)
        assertEquals(3, burst.quality!!.longestNoReply)
        assertEquals(1, scattered.quality!!.longestNoReply)
        assertSame(scattered, SmartGamingPolicy.choose(listOf(burst, scattered)))
    }

    @Test fun stableModerateRouteBeatsFastSpikesOrBurstLoss() {
        val stable = row("stable", List(12) { 65 })
        val spike = row("spike", List(11) { 20 } + 400)
        val burst = row("burst", List(9) { 20 } + List(3) { -1 })
        assertSame(stable, SmartGamingPolicy.choose(listOf(spike, burst, stable)))
        assertEquals(stable.score, SmartGamingPolicy.score(stable), 0.0)
    }

    @Test fun partialSeriesCanBeAnalyzedButNeverRecommendedOrRecorded() {
        val partial = row("partial", listOf(10, -1, 30))
        assertEquals(30, partial.quality!!.medianMs)
        assertEquals(1, partial.quality!!.longestNoReply)
        assertFalse(SmartGamingPolicy.recordable(partial))
        assertNull(SmartGamingPolicy.choose(listOf(partial)))
        assertNull(row("empty", emptyList()).quality)
    }

    @Test fun summaryOnlyAndInconsistentRowsCannotCertifyARecommendation() {
        val legacy = GameRow("legacy", "Legacy", 40, 40, 40, 0, 0, 1, "", 12, 12)
        val malformed = GameRow("bad", "Bad", 10, 10, 10, 0, 0, 1, "", 12, 12, List(12) { 40 })
        val impossible = row("invalid", List(11) { 40 } + -2)
        assertFalse(SmartGamingPolicy.recordable(legacy))
        assertFalse(SmartGamingPolicy.recordable(malformed))
        assertNull(impossible.quality)
        assertNull(SmartGamingPolicy.choose(listOf(legacy, malformed, impossible)))
    }

    @Test fun zeroLatencyAndRealFullFailuresRemainActualObservations() {
        val zero = row("zero", List(12) { 0 })
        val dead = row("dead", List(12) { -1 })
        assertEquals(0, zero.quality!!.medianMs)
        assertTrue(SmartGamingPolicy.recordable(dead))
        assertTrue(SmartGamingPolicy.recordable(zero))
        assertSame(zero, SmartGamingPolicy.choose(listOf(dead, zero)))
    }

    @Test fun completeEquivalentSeriesRetainDeterministicOrder() {
        val a = row("a", List(12) { 50 })
        val b = row("b", List(12) { 50 })
        assertEquals(listOf(a,b), SmartGamingPolicy.order(listOf(b,a)))
    }
}
