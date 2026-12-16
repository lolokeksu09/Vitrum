package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class NetworkEvidencePolicyTest {
    @Test fun initialNetworkIsNotAReconnect() {
        val event = NetworkEvidencePolicy.available(NetworkEvidenceState<String>(), "wifi", true, true)
        assertEquals("wifi", event.state.last)
        assertFalse(event.state.lost)
        assertFalse(event.invalidateProof)
        assertFalse(event.reconnect)
    }

    @Test fun newNetworkArrivesBeforeOldOneIsLost() {
        val initial = NetworkEvidenceState(last = "wifi")
        val switched = NetworkEvidencePolicy.available(initial, "lte", true, true)
        assertTrue(switched.invalidateProof)
        assertTrue(switched.reconnect)
        assertEquals("lte", switched.state.last)
        val lateLost = NetworkEvidencePolicy.lost(switched.state, "wifi", true)
        assertFalse(lateLost.invalidateProof)
        assertFalse(lateLost.state.lost)
        assertEquals("lte", lateLost.state.last)
    }

    @Test fun lossBeforeReplacementImmediatelyInvalidatesProofButDefersRestart() {
        val initial = NetworkEvidenceState(last = "wifi")
        val lost = NetworkEvidencePolicy.lost(initial, "wifi", true)
        assertTrue(lost.invalidateProof)
        assertTrue(lost.state.lost)
        assertFalse(lost.reconnect)
        val switched = NetworkEvidencePolicy.available(lost.state, "lte", true, true)
        assertTrue(switched.invalidateProof)
        assertTrue(switched.reconnect)
        assertFalse(switched.state.lost)
    }

    @Test fun sameNetworkReturnsAfterLossNeedsReconnect() {
        val lost = NetworkEvidencePolicy.lost(NetworkEvidenceState(last = "wifi"), "wifi", true)
        val back = NetworkEvidencePolicy.available(lost.state, "wifi", true, true)
        assertTrue(back.invalidateProof)
        assertTrue(back.reconnect)
        assertFalse(back.state.lost)
    }

    @Test fun autoReconnectOffStillInvalidatesManualEvidence() {
        val changed = NetworkEvidencePolicy.available(NetworkEvidenceState(last = "wifi"), "lte", true, false)
        assertTrue(changed.invalidateProof)
        assertFalse(changed.reconnect)
        val lost = NetworkEvidencePolicy.lost(NetworkEvidenceState(last = "lte"), "lte", true)
        assertTrue(lost.invalidateProof)
        assertFalse(lost.reconnect)
    }

    @Test fun inactiveVpnOrUnrelatedNetworkLossCannotVerifyAnything() {
        val old = NetworkEvidenceState(last = "lte")
        assertFalse(NetworkEvidencePolicy.lost(old, "wifi", true).invalidateProof)
        val stopped = NetworkEvidencePolicy.lost(old, "lte", false)
        assertFalse(stopped.invalidateProof)
        assertTrue(stopped.state.lost)
        assertFalse(NetworkEvidencePolicy.available(old, "wifi", false, true).reconnect)
    }

    @Test fun queuedHandoverWaitsWhenReplacementIsLostBeforeClaim() {
        val wifi = NetworkEvidenceState(last = "wifi")
        val lte = NetworkEvidencePolicy.available(wifi, "lte", true, true).state
        assertTrue(lte.reconnectPending)
        val lost = NetworkEvidencePolicy.lost(lte, "lte", true).state
        val (waiting, premature) = NetworkEvidencePolicy.claimReconnect(lost, true)
        assertFalse(premature)
        assertTrue(waiting.reconnectPending)
        val back = NetworkEvidencePolicy.available(waiting, "wifi", true, true).state
        val (claimed, restart) = NetworkEvidencePolicy.claimReconnect(back, true)
        assertTrue(restart)
        assertFalse(claimed.reconnectPending)
        assertFalse(NetworkEvidencePolicy.claimReconnect(claimed, true).second)
    }

    @Test fun networkChangesDuringAnEstablishedRestartRemainPendingForNextPass() {
        // The service temporarily publishes connected=false, but retains TUN and since.
        val active = NetworkEvidencePolicy.established(true, 1000L, false)
        assertTrue(active)
        val first = NetworkEvidencePolicy.available(NetworkEvidenceState(last = "wifi"), "lte", active, true)
        val (claimed, restart) = NetworkEvidencePolicy.claimReconnect(first.state, true)
        assertTrue(restart)
        val next = NetworkEvidencePolicy.available(claimed, "wifi", active, true)
        assertTrue(next.invalidateProof)
        assertTrue(NetworkEvidencePolicy.claimReconnect(next.state, true).second)
        assertFalse(NetworkEvidencePolicy.established(false, 1000L, false))
        assertFalse(NetworkEvidencePolicy.established(true, 0L, false))
        assertFalse(NetworkEvidencePolicy.established(true, 1000L, true))
    }

    @Test fun duplicateAndUnrelatedEventsDoNotDiscardPendingOrInvalidateAgain() {
        val queued = NetworkEvidencePolicy.available(NetworkEvidenceState(last = "wifi"), "lte", true, true).state
        val duplicate = NetworkEvidencePolicy.available(queued, "lte", true, true)
        assertFalse(duplicate.invalidateProof)
        assertFalse(duplicate.reconnect)
        assertTrue(duplicate.state.reconnectPending)
        val stale = NetworkEvidencePolicy.lost(duplicate.state, "wifi", true)
        assertEquals(duplicate.state, stale.state)
        assertFalse(stale.invalidateProof)
        val lost = NetworkEvidencePolicy.lost(stale.state, "lte", true)
        assertTrue(lost.invalidateProof)
        val repeated = NetworkEvidencePolicy.lost(lost.state, "lte", true)
        assertFalse(repeated.invalidateProof)
        assertEquals(lost.state, repeated.state)
    }

    @Test fun disablingReconnectCancelsQueuedWorkButPreservesEvidenceInvalidation() {
        val queued = NetworkEvidencePolicy.available(NetworkEvidenceState(last = "wifi"), "lte", true, true).state
        val (cancelled, restart) = NetworkEvidencePolicy.claimReconnect(queued, false)
        assertFalse(restart)
        assertFalse(cancelled.reconnectPending)
        assertFalse(NetworkEvidencePolicy.claimReconnect(cancelled, true).second)
        val changed = NetworkEvidencePolicy.available(cancelled, "wifi", true, false)
        assertTrue(changed.invalidateProof)
        assertFalse(changed.state.reconnectPending)
        assertFalse(NetworkEvidencePolicy.claimReconnect(NetworkEvidenceState<String>(), true).second)
    }

    @Test fun unavailableOrUnknownPlatformNetworkCannotCountServerFailure() {
        val watch = Failover.Watch()
        fun failed(query: () -> Boolean) = watch.onResult(
            false, "timeout", NetworkEvidencePolicy.networkAvailableForFailover(query))
        assertEquals(Failover.Verdict.FAIL_COUNTED, failed { true })
        assertEquals(Failover.Verdict.IGNORED, failed { throw SecurityException("synthetic") })
        assertEquals(0, watch.fails)
        repeat(4) {
            assertEquals(Failover.Verdict.IGNORED, failed { throw IllegalStateException("synthetic") })
            assertEquals(Failover.Verdict.IGNORED, failed { false })
        }
        assertEquals(0, watch.fails)
        assertEquals(Failover.Verdict.FAIL_COUNTED, failed { true })
        assertEquals(Failover.Verdict.FAIL_COUNTED, failed { true })
        assertEquals(Failover.Verdict.SWITCH, failed { true })
    }

    @Test fun unknownNetworkDoesNotDisableFailoverOnSocketFailure() {
        val watch = Failover.Watch()
        assertEquals(Failover.Verdict.IGNORED, watch.onResult(false, HeadProbe.PROXY_UNAVAILABLE,
            NetworkEvidencePolicy.networkAvailableForFailover { throw IllegalStateException("synthetic") }))
        assertFalse(watch.disabled)
        assertEquals(Failover.Verdict.DISABLED, watch.onResult(false, HeadProbe.PROXY_UNAVAILABLE,
            NetworkEvidencePolicy.networkAvailableForFailover { true }))
    }

    @Test fun timedRestartWaitsThroughKnownLossAndPendingHandover() {
        val wifi = NetworkEvidenceState(last = "wifi")
        assertTrue(NetworkEvidencePolicy.allowPeriodicRestart(wifi))
        val lost = NetworkEvidencePolicy.lost(wifi, "wifi", true).state
        assertFalse(NetworkEvidencePolicy.allowPeriodicRestart(lost))
        val replacement = NetworkEvidencePolicy.available(lost, "lte", true, true).state
        assertFalse(NetworkEvidencePolicy.allowPeriodicRestart(replacement))
        val claimed = NetworkEvidencePolicy.claimReconnect(replacement, true).first
        assertTrue(NetworkEvidencePolicy.allowPeriodicRestart(claimed))
        val disabled = NetworkEvidencePolicy.available(lost, "lte", true, false).state
        assertTrue(NetworkEvidencePolicy.allowPeriodicRestart(disabled))
        assertTrue(NetworkEvidencePolicy.allowPeriodicRestart(NetworkEvidenceState<String>()))
    }
}
