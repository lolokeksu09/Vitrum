package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class ManualProofOwnershipTest {
    @Test fun manualChecksDoNotAdvanceConnectionGeneration() {
        val generation = EvidenceGeneration()
        val owner = ManualProofOwnership(generation)
        val session = generation.token
        val first = owner.begin(session)!!
        val second = owner.begin(session)!!
        assertEquals(session, generation.token)
        assertFalse(owner.isCurrent(first))
        assertTrue(owner.isCurrent(second))
        assertNotEquals(first, second)
    }

    @Test fun realSessionInvalidationRejectsAllOldRequests() {
        val generation = EvidenceGeneration()
        val owner = ManualProofOwnership(generation)
        val first = owner.begin(generation.token)!!
        val next = generation.advance()
        assertFalse(owner.isCurrent(first))
        assertNull(owner.begin(first.generation))
        val current = owner.begin(next)!!
        assertTrue(owner.isCurrent(current))
    }

    @Test fun deferredInvalidationDoesNotEraseNewSessionProof() {
        val generation = EvidenceGeneration()
        val old = EvidenceSnapshot(ProbeOutcome.REACHABLE, 50, 1000, "a", 900, generation.token)
        val next = generation.advance()
        val fresh = old.copy(token = next, outcome = ProbeOutcome.CHECKING)
        assertTrue(EvidencePolicy.shouldClear(old, next, generation.token))
        assertFalse(EvidencePolicy.shouldClear(fresh, next, generation.token))
        generation.advance()
        assertFalse(EvidencePolicy.shouldClear(fresh, next, generation.token))
        assertFalse(EvidencePolicy.shouldClear(null, next, generation.token))
    }

    @Test fun independentManualCheckPreservesOtherCurrentObservations() {
        val generation = EvidenceGeneration()
        val owner = ManualProofOwnership(generation)
        val now = 100_000L
        val token = generation.token
        val connection = HomeConnection(true, false, false, false, false, 1_000L, "a", token, "synthetic")
        val watch = SmartFailoverWatch()
        val observationOwner = FailoverObservationOwner(1_000L, "a", token, 7)
        watch.observe(observationOwner, 600, "", true, now - 1)
        val advisory = watch.observe(observationOwner, 600, "", true, now)
        val gaming = SmartGamingBatch("example.org", 0, token, now, emptyList())
        val monitor = AdaptiveMonitor()
        val scope = MonitorScope(1L, "https://example.org", 0, token, 900_000L, true, mapOf("a" to "synthetic"))
        monitor.select(scope, listOf("a"), false, now - 3)
        monitor.record(scope, listOf("a"), mapOf("a" to 80), now - 2)
        monitor.record(scope, listOf("a"), mapOf("a" to 80), now - 1)

        val request = owner.begin(token)!!
        assertTrue(gaming.isCurrent("example.org", 0, generation.token, now))
        assertTrue(monitor.select(scope.copy(token = generation.token), listOf("a"), true, now).isEmpty())
        val proof = EvidenceSnapshot(ProbeOutcome.REACHABLE, 50, now, "a", 1_000L, request.generation)
        assertEquals(ConnectionFinding.MIXED,
            ConnectionIntelligence.evaluate(connection, proof, advisory, now).finding)
        assertEquals(RecommendationAction.RECHECK,
            SmartRecommendations.evaluate(connection, proof, advisory, true, now)?.action)

        val changed = generation.advance()
        assertFalse(owner.isCurrent(request))
        assertFalse(gaming.isCurrent("example.org", 0, changed, now))
        assertEquals(listOf("a"), monitor.select(scope.copy(token = changed), listOf("a"), true, now))
        assertEquals(ConnectionFinding.UNKNOWN,
            ConnectionIntelligence.evaluate(connection.copy(evidenceToken = changed), proof, advisory, now).finding)
    }
}
