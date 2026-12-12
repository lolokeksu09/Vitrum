package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class VpnSwitchAttemptTest {
    private class Fixture {
        var current = true
        var prepareFails = false
        var retireOk = true
        var launchOk = true
        var process = 42
        var alive = true
        var clearOk = true
        var afterProbe: () -> Unit = {}
        var afterPause: (Long) -> Unit = {}
        val replies = ArrayDeque<Boolean>()
        val order = mutableListOf<String>()
        val attempt = VpnSwitchAttempt(
            current = { current },
            prepare = { order += "prepare"; if (prepareFails) error("synthetic preparation failure") },
            retire = { order += "retire"; retireOk },
            launch = { order += "launch"; launchOk },
            pid = { process },
            alive = { order += "alive $it"; alive },
            clearDead = { order += "clear $it"; clearOk },
            probe = { order += "probe"; replies.removeFirst().also { afterProbe() } },
            pause = { order += "pause $it"; afterPause(it) }
        )
        fun automatic() = attempt.automatic({ current }) { order += "begin"; true }
    }

    @Test fun manualVerificationRequiresReplyAndFinalLiveness() {
        val f = Fixture()
        f.replies.addAll(listOf(false, true))
        assertEquals(VpnSwitchAttemptResult.Verified(42), f.attempt.manual())
        assertEquals(listOf("prepare", "retire", "pause 300", "launch", "pause 1500", "alive 42",
            "probe", "probe", "alive 42"), f.order)
    }

    @Test fun preparationFailureDoesNotRetireChild() {
        val f = Fixture()
        f.prepareFails = true
        assertEquals(VpnSwitchAttemptResult.Failed(VpnSwitchFailure.PREPARATION), f.attempt.manual())
        assertEquals(listOf("prepare"), f.order)
    }

    @Test fun obsoleteManualAttemptCannotLaunchAfterPause() {
        val f = Fixture()
        f.afterPause = { f.current = false }
        assertEquals(VpnSwitchAttemptResult.Cancelled, f.attempt.manual())
        assertEquals(listOf("prepare", "retire", "pause 300"), f.order)
    }

    @Test fun deadManualChildMustBeClearedBeforeRollback() {
        val f = Fixture()
        f.alive = false
        assertEquals(VpnSwitchAttemptResult.Failed(VpnSwitchFailure.DEAD), f.attempt.manual())
        assertEquals("clear 42", f.order.last())
    }

    @Test fun staleDeadResultCancelsManualRollback() {
        val f = Fixture()
        f.alive = false
        f.clearOk = false
        assertEquals(VpnSwitchAttemptResult.Cancelled, f.attempt.manual())
    }

    @Test fun replacedPidCannotVerifyManualCandidate() {
        val f = Fixture()
        f.replies.add(true)
        f.afterProbe = { f.process = 43 }
        assertEquals(VpnSwitchAttemptResult.Failed(VpnSwitchFailure.NO_REPLY), f.attempt.manual())
    }

    @Test fun automaticDeadChildDoesNotClearAndNextCandidateRemainsPossible() {
        val f = Fixture()
        f.alive = false
        assertFalse(f.automatic())
        assertEquals(listOf("prepare", "begin", "retire", "pause 300", "launch", "pause 1500", "alive 42"), f.order)
    }

    @Test fun obsoleteAutomaticProbeCannotRetryOrConfirm() {
        val f = Fixture()
        f.replies.add(false)
        f.afterProbe = { f.current = false }
        assertFalse(f.automatic())
        assertEquals(1, f.order.count { it == "probe" })
        assertEquals("probe", f.order.last())
    }

    @Test fun automaticSuccessfulCandidatePreservesBeginOrder() {
        val f = Fixture()
        f.replies.add(true)
        assertTrue(f.automatic())
        assertEquals(listOf("prepare", "begin", "retire", "pause 300", "launch", "pause 1500",
            "alive 42", "probe", "alive 42"), f.order)
    }
}
