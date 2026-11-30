package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class ConnectionIntelligenceTest {
    private val now = 100_000L
    private val connection = HomeConnection(true, false, false, false, false, 1_000L, "a", 9L, "synthetic")
    private fun proof(outcome: ProbeOutcome, symptom: ProbeSymptom = ProbeSymptom.UNKNOWN, at: Long = now) =
        EvidenceSnapshot(outcome, if (outcome == ProbeOutcome.REACHABLE) 80 else -1, at, "a", 1_000L, 9L, symptom)
    private fun observation(quality: FailoverQuality, at: Long = now) =
        FailoverAdvisory(FailoverObservationOwner(1_000L, "a", 9L, 7), quality, null, at)
    private fun assess(p: EvidenceSnapshot? = null, a: FailoverAdvisory? = null, c: HomeConnection = connection) =
        ConnectionIntelligence.evaluate(c, p, a, now)

    @Test fun noEvidenceIsUnknownAndTransitionsHideEvidence() {
        assertEquals(ConnectionFinding.UNKNOWN, assess().finding)
        val p = proof(ProbeOutcome.REACHABLE)
        for (c in listOf(connection.copy(connected = false), connection.copy(switching = true),
            connection.copy(blocked = true), connection.copy(busy = true), connection.copy(socketPath = ""))) {
            assertEquals(ConnectionFinding.UNKNOWN, assess(p, c = c).finding)
        }
    }

    @Test fun staleFutureOrDifferentSessionEvidenceIsRejected() {
        val p = proof(ProbeOutcome.REACHABLE)
        for (old in listOf(p.copy(atMs = now - 60_001), p.copy(atMs = now + 1),
            p.copy(token = 8), p.copy(session = 999), p.copy(serverId = "b"))) {
            assertEquals(ConnectionFinding.UNKNOWN, assess(old).finding)
        }
        assertEquals(ConnectionFinding.UNKNOWN, assess(a = observation(FailoverQuality.RESPONSIVE, now - 35_001)).finding)
    }

    @Test fun manualTimeoutIsNotProofOfServerFailure() {
        assertEquals(ConnectionFinding.HTTP_TIMEOUT, assess(proof(ProbeOutcome.NO_REPLY, ProbeSymptom.TIMEOUT)).finding)
        assertEquals(ConnectionFinding.HTTP_NO_REPLY, assess(proof(ProbeOutcome.NO_REPLY)).finding)
    }

    @Test fun unavailableNetworkAndLocalSocketAreDistinct() {
        assertEquals(ConnectionFinding.NETWORK_UNAVAILABLE, assess(a = observation(FailoverQuality.NETWORK_UNAVAILABLE)).finding)
        assertEquals(ConnectionFinding.LOCAL_PROBE_UNAVAILABLE, assess(a = observation(FailoverQuality.PROBE_UNAVAILABLE)).finding)
        assertEquals(ConnectionFinding.LOCAL_PROBE_UNAVAILABLE, assess(proof(ProbeOutcome.NO_REPLY, ProbeSymptom.LOCAL_SOCKET)).finding)
    }

    @Test fun contradictoryObservationsAreNotCollapsedToHealthy() {
        val result = assess(proof(ProbeOutcome.REACHABLE), observation(FailoverQuality.DEGRADED))
        assertEquals(ConnectionFinding.MIXED, result.finding)
        assertTrue(result.manual)
        assertTrue(result.monitor)
        assertEquals(ConnectionFinding.MIXED,
            assess(proof(ProbeOutcome.NO_REPLY), observation(FailoverQuality.RESPONSIVE)).finding)
    }

    @Test fun checkingIsNotEvidenceAndMonitorCanStandAlone() {
        assertEquals(ConnectionFinding.UNKNOWN, assess(proof(ProbeOutcome.CHECKING)).finding)
        val r = assess(proof(ProbeOutcome.CHECKING), observation(FailoverQuality.DEGRADED))
        assertEquals(ConnectionFinding.DEGRADED, r.finding)
        assertFalse(r.manual)
        assertTrue(r.monitor)
    }

    @Test fun classifyOnlyKnownSymptomsWithoutRetainingRawDetails() {
        assertEquals(ProbeSymptom.LOCAL_SOCKET, ProbeSymptom.from(HeadResult(-1, HeadProbe.PROXY_UNAVAILABLE)))
        assertEquals(ProbeSymptom.TIMEOUT, ProbeSymptom.from(HeadResult(-1, "таймаут")))
        assertEquals(ProbeSymptom.CLOSED, ProbeSymptom.from(HeadResult(-1, "сервер закрыл соединение")))
        assertEquals(ProbeSymptom.HTTP_ERROR, ProbeSymptom.from(HeadResult(-1, "сервер ответил кодом 503")))
        assertEquals(ProbeSymptom.UNKNOWN, ProbeSymptom.from(HeadResult(-1, "synthetic exception details")))
        assertEquals(ProbeSymptom.NONE, ProbeSymptom.from(HeadResult(0, "")))
        assertEquals(ProbeSymptom.UNKNOWN, ProbeSymptom.from(null))
    }

    @Test fun manualSuccessAndKnownFailureCategories() {
        assertEquals(ConnectionFinding.HTTP_RESPONSE, assess(proof(ProbeOutcome.REACHABLE)).finding)
        assertEquals(ConnectionFinding.HTTP_CLOSED, assess(proof(ProbeOutcome.NO_REPLY, ProbeSymptom.CLOSED)).finding)
        assertEquals(ConnectionFinding.HTTP_ERROR, assess(proof(ProbeOutcome.NO_REPLY, ProbeSymptom.HTTP_ERROR)).finding)
        assertEquals(ConnectionFinding.OBSERVING, assess(a = observation(FailoverQuality.OBSERVING)).finding)
    }
}
