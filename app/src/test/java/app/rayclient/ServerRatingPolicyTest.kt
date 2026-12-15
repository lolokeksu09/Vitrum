package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class ServerRatingPolicyTest {
    private val now = 2_000_000_000_000L
    private val hour = 3_600_000L
    private fun rows(n: Int, ok: Boolean, ms: Int = 80, age: Long = 0,
                     method: HealthMethod = HealthMethod.HEAD) =
        List(n) { Sample(now - age, ok, if (ok) ms else -1, method) }
    private fun rate(samples: List<Sample>) = ServerRatingPolicy.evaluate(samples, now)

    @Test fun stableServerOutranksFasterUnreliableServer() {
        val stable = rate(rows(20, true, 150))
        val fast = rate(rows(10, true, 50) + rows(10, false))
        assertTrue(stable.score() > fast.score())
        assertTrue(stable.score() > rate(rows(1, true, 50)).score())
    }

    @Test fun unknownAndGameAndFutureAndExpiredEvidenceCannotAffectRating() {
        val samples = rows(8, true, method = HealthMethod.GAME) +
            rows(8, true, method = HealthMethod.UNKNOWN) +
            rows(8, true, age = -1) + rows(8, true, age = 25 * hour)
        assertEquals(ServerRatingPolicy.unknown, rate(samples))
        assertEquals(0.5, rate(samples).score(), 0.0)
    }

    @Test fun recentResultsHaveGreaterWeightForBothSuccessAndFailure() {
        assertTrue(rate(rows(8, true)).score() > rate(rows(8, true, age = 12 * hour)).score())
        assertTrue(rate(rows(8, false)).score() < rate(rows(8, false, age = 12 * hour)).score())
        val degraded = rate(rows(20, true, age = 12 * hour) + rows(8, false))
        assertTrue(degraded.score() < rate(rows(20, true, age = 12 * hour)).score())
    }

    @Test fun neutralPriorAndBoundedLatencyDoNotOverstateSingleMeasurement() {
        val one = rate(rows(1, true, 1))
        assertEquals(1, one.count)
        assertTrue(one.score() in 0.5..0.61)
        assertEquals(0.5, ServerRatingPolicy.unknown.score(), 0.0)
        assertTrue(rate(rows(1, false)).score() < 0.5)
        assertTrue(rate(rows(20, true, Int.MAX_VALUE)).score() in 0.0..1.0)
        assertTrue(rate(rows(20, false)).score() in 0.0..1.0)
    }

    @Test fun exactFreshnessAndExpiryBoundaries() {
        val samples = rows(1, true, age = 6 * hour) + rows(1, true, age = 24 * hour)
        val rating = rate(samples)
        assertEquals(2, rating.count)
        assertEquals(1, rating.recentCount)
        assertEquals(1.25, rating.weightedAttempts, 0.0)
        val expired = ServerRatingPolicy.evaluate(samples, now + 1)
        assertEquals(1, expired.count)
        assertEquals(0, expired.recentCount)
        assertEquals(0.25, expired.weightedAttempts, 0.0)
    }

    @Test fun cacheRecomputesAtSixHourBoundaryAndFutureArrival() {
        Health.clear()
        try {
            Health.add("synthetic", true, 80, now - 6 * hour, HealthMethod.HEAD)
            Health.add("synthetic", true, 20, now + 2, HealthMethod.QUICK)
            val first = Health.catalogStats("synthetic", now)!!
            assertEquals(1, first.rating.recentCount)
            assertSame(first, Health.catalogStats("synthetic", now))
            val next = Health.catalogStats("synthetic", now + 1)!!
            assertEquals(0, next.rating.recentCount)
            assertEquals(1, next.n)
            val arrived = Health.catalogStats("synthetic", now + 2)!!
            assertEquals(2, arrived.rating.count)
            assertEquals(1, arrived.rating.recentCount)
            assertEquals(Health.rank("synthetic", now = now + 2), arrived.rating.score(), 1e-12)
            assertEquals(first.rating, Health.catalogStats("synthetic", now)!!.rating)
        } finally { Health.clear() }
    }

    @Test fun invalidSuccessAndNonpositiveTimeAreExcluded() {
        val invalid = listOf(Sample(0, true, 50, HealthMethod.HEAD),
            Sample(now, true, -1, HealthMethod.QUICK))
        assertEquals(ServerRatingPolicy.unknown, rate(invalid))
    }

    @Test fun explicitFreshHttpOverrideChangesOnlyLatencyComponent() {
        val rating = rate(rows(10, true, 300))
        assertTrue(rating.score(50) > rating.score())
        assertEquals(rating.score(), rating.score(-1), 0.0)
        assertEquals(rating.score(), rating.score(0), 0.0)
    }

    @Test fun persistenceRetainsScoreAndMethodExclusions() {
        Health.clear()
        try {
            Health.add("synthetic", true, 90, now - hour, HealthMethod.MONITOR)
            Health.add("synthetic", false, -1, now, HealthMethod.GAME)
            val before = Health.catalogStats("synthetic", now)!!.rating
            val snapshot = Health.toJson()
            Health.clear()
            Health.fromJson(snapshot, now)
            assertEquals(before, Health.catalogStats("synthetic", now)!!.rating)
            assertEquals(snapshot, Health.toJson())
        } finally { Health.clear() }
    }
}
