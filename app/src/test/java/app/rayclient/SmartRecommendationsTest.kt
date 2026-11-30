package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class SmartRecommendationsTest {
    private val now = 100_000L
    private val conn = HomeConnection(true, false, false, false, false, 1_000L, "a", 9L, "synthetic")
    private fun proof(outcome: ProbeOutcome, symptom: ProbeSymptom = ProbeSymptom.UNKNOWN) =
        EvidenceSnapshot(outcome, if (outcome == ProbeOutcome.REACHABLE) 80 else -1, now, "a", 1_000L, 9L, symptom)
    private fun advisory(quality: FailoverQuality) =
        FailoverAdvisory(FailoverObservationOwner(1_000L, "a", 9L, 7), quality, null, now)
    private fun recommendation(p: EvidenceSnapshot? = null, a: FailoverAdvisory? = null,
        c: HomeConnection = conn, hasAlternative: Boolean = true, time: Long = now) =
        SmartRecommendations.evaluate(c, p, a, hasAlternative, time)

    @Test fun noActionForUnknownHealthyOrCollectingEvidence() {
        assertNull(recommendation())
        assertNull(recommendation(proof(ProbeOutcome.REACHABLE)))
        assertNull(recommendation(a = advisory(FailoverQuality.OBSERVING)))
        assertNull(recommendation(a = advisory(FailoverQuality.RESPONSIVE)))
    }

    @Test fun networkOutageSuggestsCheckingDeviceNetworkNotSwitchingServer() {
        val r = recommendation(a = advisory(FailoverQuality.NETWORK_UNAVAILABLE))!!
        assertEquals(RecommendationKind.CHECK_DEVICE_NETWORK, r.kind)
        assertEquals(RecommendationAction.NONE, r.action)
    }

    @Test fun localProbeFailureOpensJournalWithoutRestarting() {
        val r = recommendation(proof(ProbeOutcome.NO_REPLY, ProbeSymptom.LOCAL_SOCKET))!!
        assertEquals(RecommendationAction.OPEN_JOURNAL, r.action)
        assertEquals(RecommendationAction.OPEN_JOURNAL,
            recommendation(a = advisory(FailoverQuality.PROBE_UNAVAILABLE))!!.action)
    }

    @Test fun timeoutAndOtherHttpFailuresSuggestManualRecheck() {
        for (symptom in listOf(ProbeSymptom.TIMEOUT, ProbeSymptom.CLOSED, ProbeSymptom.HTTP_ERROR, ProbeSymptom.UNKNOWN)) {
            assertEquals(RecommendationAction.RECHECK, recommendation(proof(ProbeOutcome.NO_REPLY, symptom))!!.action)
        }
    }

    @Test fun degradationOnlyOffersCatalogWhenAlternativeExists() {
        val a = advisory(FailoverQuality.DEGRADED)
        assertEquals(RecommendationAction.OPEN_SERVERS, recommendation(a = a)!!.action)
        assertEquals(RecommendationAction.RECHECK, recommendation(a = a, hasAlternative = false)!!.action)
    }

    @Test fun mixedEvidenceSuggestsRecheckNotServerSwitch() {
        assertEquals(RecommendationAction.RECHECK,
            recommendation(proof(ProbeOutcome.REACHABLE), advisory(FailoverQuality.DEGRADED))!!.action)
    }

    @Test fun staleOrChangedConnectionCannotProduceRecommendation() {
        val p = proof(ProbeOutcome.NO_REPLY)
        assertNull(recommendation(p, time = now + 60_001))
        assertNull(recommendation(p, c = conn.copy(evidenceToken = 10L)))
        assertNull(recommendation(p, c = conn.copy(selectedId = "b")))
        assertNull(recommendation(p, c = conn.copy(switching = true)))
    }

    @Test fun checkingSuppressesRecheckAndOldActionCannotBeReused() {
        val a = advisory(FailoverQuality.DEGRADED)
        val old = recommendation(a = a, hasAlternative = false)
        assertNotNull(old)
        assertNull(recommendation(proof(ProbeOutcome.CHECKING), a, hasAlternative = false))
        val next = recommendation(a = a, hasAlternative = true)
        assertNotEquals(old, next)
        assertNotEquals(old, recommendation(a = a.copy(atMs = now + 1), time = now + 1, hasAlternative = false))
    }
}
