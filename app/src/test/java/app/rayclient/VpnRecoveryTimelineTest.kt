package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class VpnRecoveryTimelineTest {
    private fun e(type: VpnEventType, t: Long, reason: VpnRecoveryReason? = null, wall: Long = t) =
        VpnEvent(type, wall, elapsedMs = t, reason = reason)

    @Test fun monotonicDurationSurvivesWallClockRollbackAndIsNotNetworkProof() {
        val rows = VpnRecoveryTimeline.analyze(listOf(
            e(VpnEventType.RECONNECTING, 1000, VpnRecoveryReason.PROCESS_EXIT, wall = 9000),
            e(VpnEventType.RECONNECTED, 4000, wall = 500)))
        assertEquals(3000L, rows.single().durationMs)
        assertEquals(VpnRecoveryOutcome.PROCESS_STARTED, rows.single().outcome)
    }

    @Test fun networkAndRestartIntervalsRemainIndependent() {
        val rows = VpnRecoveryTimeline.analyze(listOf(
            e(VpnEventType.NETWORK_LOST, 100),
            e(VpnEventType.NETWORK_AVAILABLE, 200),
            e(VpnEventType.RECONNECTING, 210, VpnRecoveryReason.NETWORK_CHANGE),
            e(VpnEventType.RECONNECTED, 310)))
        assertEquals(listOf(VpnRecoveryOutcome.PROCESS_STARTED, VpnRecoveryOutcome.NETWORK_SIGNAL),
            rows.map { it.outcome })
        assertEquals(listOf(100L, 100L), rows.map { it.durationMs })
    }

    @Test fun repeatedLaunchDoesNotReplaceFailoverAndRollbackIsNotNewRoute() {
        val rows = VpnRecoveryTimeline.analyze(listOf(
            e(VpnEventType.AUTO_SWITCH_REQUEST, 10),
            e(VpnEventType.RECONNECTING, 20), e(VpnEventType.RECONNECTING, 30),
            e(VpnEventType.AUTO_SWITCH_RESTORED, 60)))
        assertEquals(VpnRecoveryReason.FAILOVER, rows.single().reason)
        assertEquals(VpnRecoveryOutcome.PREVIOUS_VERIFIED, rows.single().outcome)
        assertEquals(50L, rows.single().durationMs)
    }

    @Test fun stopAndNewSessionCannotPairOldStartWithNewResult() {
        val rows = VpnRecoveryTimeline.analyze(listOf(
            e(VpnEventType.SWITCH_REQUEST, 10), e(VpnEventType.STOP_REQUEST, 20),
            e(VpnEventType.START_REQUEST, 30), e(VpnEventType.CONNECTED, 40),
            e(VpnEventType.SWITCHED, 50)))
        assertEquals(listOf(VpnRecoveryOutcome.PROCESS_STARTED, VpnRecoveryOutcome.INTERRUPTED), rows.map { it.outcome })
    }

    @Test fun absentOpeningAndMissingCompletionNeverInventDuration() {
        assertTrue(VpnRecoveryTimeline.analyze(listOf(e(VpnEventType.RECONNECTED, 100))).isEmpty())
        val row = VpnRecoveryTimeline.analyze(listOf(e(VpnEventType.NETWORK_LOST, 100))).single()
        assertEquals(VpnRecoveryOutcome.NOT_RECORDED, row.outcome)
        assertNull(row.durationMs)
    }

    @Test fun coalescedNetworkLossRetainsFirstMonotonicTime() {
        var events = VpnEventPolicy.append(emptyList(), VpnEventType.NETWORK_LOST, 900, 100)
        events = VpnEventPolicy.append(events, VpnEventType.NETWORK_LOST, 100, 200)
        events = VpnEventPolicy.append(events, VpnEventType.NETWORK_AVAILABLE, 50, 400)
        assertEquals(2, events.first().count)
        val row = VpnRecoveryTimeline.analyze(events).single()
        assertEquals(300L, row.durationMs)
        assertEquals(900L, row.startedAtMs)
    }

    @Test fun blockedOrCancelledSwitchNeverClaimsVerifiedRoute() {
        val blocked = VpnRecoveryTimeline.analyze(listOf(e(VpnEventType.AUTO_SWITCH_REQUEST, 10),
            e(VpnEventType.FAIL_CLOSED, 20))).single()
        assertEquals(VpnRecoveryOutcome.BLOCKED, blocked.outcome)
        val cancelled = VpnRecoveryTimeline.analyze(listOf(e(VpnEventType.SWITCH_REQUEST, 10),
            e(VpnEventType.SWITCH_CANCELLED, 20))).single()
        assertEquals(VpnRecoveryOutcome.INTERRUPTED, cancelled.outcome)
    }

    @Test fun negativeMonotonicDeltaAndLegacyEventsHaveUnknownDuration() {
        val invalid = VpnRecoveryTimeline.analyze(listOf(e(VpnEventType.START_REQUEST, 20),
            e(VpnEventType.CONNECTED, 10))).single()
        assertNull(invalid.durationMs)
        assertNull(VpnRecoveryTimeline.analyze(listOf(VpnEvent(VpnEventType.START_REQUEST, 10),
            VpnEvent(VpnEventType.CONNECTED, 20))).single().durationMs)
    }

    @Test fun consecutiveStartRequestsRemainDistinctAndSupersede() {
        var events = VpnEventPolicy.append(emptyList(), VpnEventType.START_REQUEST, 100, 100)
        events = VpnEventPolicy.append(events, VpnEventType.START_REQUEST, 200, 200)
        events = VpnEventPolicy.append(events, VpnEventType.CONNECTED, 300, 300)
        assertEquals(3, events.size)
        assertEquals(listOf(VpnRecoveryOutcome.PROCESS_STARTED, VpnRecoveryOutcome.INTERRUPTED),
            VpnRecoveryTimeline.analyze(events).map { it.outcome })
    }
}
