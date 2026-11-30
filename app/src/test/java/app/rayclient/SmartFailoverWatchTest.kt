package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class SmartFailoverWatchTest {
    private val owner = FailoverObservationOwner(1000, "server", 1, 42)
    private val watch = SmartFailoverWatch()
    private fun sample(ms: Int, network: Boolean = true, note: String = "", key: FailoverObservationOwner = owner) =
        watch.observe(key, ms, note, network, 2000)

    @Test fun degradationAndRecoveryRequireConsecutiveSamples() {
        assertEquals(FailoverQuality.OBSERVING, sample(550).quality)
        assertEquals(FailoverQuality.DEGRADED, sample(-1).quality)
        assertEquals(FailoverQuality.DEGRADED, sample(80).quality)
        assertEquals(FailoverQuality.RESPONSIVE, sample(80).quality)
    }

    @Test fun singleFailureDoesNotReplaceResponsiveState() {
        sample(80); sample(80)
        assertEquals(FailoverQuality.RESPONSIVE, sample(-1).quality)
        assertEquals(FailoverQuality.RESPONSIVE, sample(70).quality)
    }

    @Test fun networkOutageBreaksStreakWithoutBlamingServer() {
        sample(-1)
        val missing = sample(-1, network = false)
        assertEquals(FailoverQuality.NETWORK_UNAVAILABLE, missing.quality)
        assertNull(missing.latencyMs)
        assertEquals(FailoverQuality.OBSERVING, sample(-1).quality)
    }

    @Test fun localProbeFailureIsUnknownNotDegradation() {
        sample(-1)
        assertEquals(FailoverQuality.PROBE_UNAVAILABLE, sample(-1, note = HeadProbe.PROXY_UNAVAILABLE).quality)
        assertEquals(FailoverQuality.OBSERVING, sample(-1).quality)
    }

    @Test fun differentProcessOrSessionResetsHistory() {
        sample(-1)
        assertEquals(FailoverQuality.OBSERVING, sample(-1, key = owner.copy(process = 43)).quality)
        assertEquals(FailoverQuality.OBSERVING, sample(-1, key = owner.copy(session = 1001)).quality)
        watch.reset()
        assertEquals(FailoverQuality.OBSERVING, sample(-1).quality)
    }

    @Test fun evidenceExpiresAndCannotCrossSessionOrNetworkToken() {
        val row = sample(80)
        assertTrue(row.isCurrent(1000, "server", 1, 2000))
        assertFalse(row.isCurrent(1001, "server", 1, 2000))
        assertFalse(row.isCurrent(1000, "other", 1, 2000))
        assertFalse(row.isCurrent(1000, "server", 2, 2000))
        assertFalse(row.isCurrent(1000, "server", 1, 37001))
        assertFalse(row.isCurrent(1000, "server", 1, 1999))
    }
}
