package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class IntelligenceIntegrationTest {
    @Test fun connectionEvidenceGenerationInvalidatesWatchAdviceGamingAndAdaptiveReuse() {
        val now = 100_000L
        val owner = FailoverObservationOwner(1_000L, "a", 9L, 7)
        val watch = SmartFailoverWatch()
        watch.observe(owner, 600, "", true, now - 1)
        val observation = watch.observe(owner, 600, "", true, now)
        val connection = HomeConnection(true, false, false, false, false, 1_000L, "a", 9L, "synthetic")
        assertEquals(RecommendationAction.OPEN_SERVERS,
            SmartRecommendations.evaluate(connection, null, observation, true, now)?.action)
        val gaming = SmartGamingBatch("example.org", 0, 9L, now, emptyList())
        val scope = MonitorScope(1L, "https://example.org", 0, 9L, 900_000L, true, mapOf("a" to "synthetic"))
        val monitor = AdaptiveMonitor()
        monitor.select(scope, listOf("a"), false, now - 2)
        monitor.record(scope, listOf("a"), mapOf("a" to 80), now - 2)
        monitor.record(scope, listOf("a"), mapOf("a" to 80), now - 1)
        assertTrue(monitor.select(scope, listOf("a"), true, now).isEmpty())

        val changed = connection.copy(evidenceToken = 10L)
        assertEquals(ConnectionFinding.UNKNOWN, ConnectionIntelligence.evaluate(changed, null, observation, now).finding)
        assertNull(SmartRecommendations.evaluate(changed, null, observation, true, now))
        assertFalse(gaming.isCurrent("example.org", 0, 10L, now))
        assertEquals(listOf("a"), monitor.select(scope.copy(token = 10L), listOf("a"), true, now))
    }

    @Test fun unavailableProbeNeverBecomesRecommendationToSwitchAndUnknownDoesNotCountAsSuccess() {
        val now = 100_000L
        val owner = FailoverObservationOwner(1_000L, "a", 9L, 7)
        val observation = SmartFailoverWatch().observe(owner, -1, HeadProbe.PROXY_UNAVAILABLE, true, now)
        val connection = HomeConnection(true, false, false, false, false, 1_000L, "a", 9L, "synthetic")
        assertEquals(ConnectionFinding.LOCAL_PROBE_UNAVAILABLE,
            ConnectionIntelligence.evaluate(connection, null, observation, now).finding)
        assertEquals(RecommendationAction.OPEN_JOURNAL,
            SmartRecommendations.evaluate(connection, null, observation, true, now)?.action)
        assertNull(SmartConnectPolicy.evaluate("a", -1, emptyList(), now))
        val failed = GameStats.row("a", "Synthetic", Series(5, List(12) { -1 }, ""))
        assertNull(SmartGamingPolicy.choose(listOf(failed)))
    }
}
