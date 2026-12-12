package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class RouteRestartAdmissionTest {
    @Test fun lossBeforeAdmissionDefersAndRetainsPendingHandover() {
        val gate = VpnSessionGate()
        val g = gate.advance()
        var state = NetworkEvidencePolicy.available(NetworkEvidenceState(last = "wifi"), "lte", true, true).state
        assertTrue(state.reconnectPending)
        gate.commit(g) { state = NetworkEvidencePolicy.lost(state, "lte", true).state }
        var retirements = 0
        fun admit() = gate.admitRouteRestart(g, { true }, {
            assertTrue(Thread.holdsLock(gate.lock))
            val (next, claimed) = NetworkEvidencePolicy.claimReconnect(state, true)
            state = next
            claimed
        }) {
            assertTrue(Thread.holdsLock(gate.lock))
            retirements++
            true
        }
        assertEquals(RouteRestartDecision.DEFERRED, admit())
        assertTrue(state.reconnectPending)
        assertEquals(0, retirements)
        gate.commit(g) { state = NetworkEvidencePolicy.available(state, "wifi", true, true).state }
        assertEquals(RouteRestartDecision.PROCEED, admit())
        assertEquals(RouteRestartDecision.DEFERRED, admit())
        assertEquals(1, retirements)
    }

    @Test fun disabledReconnectAtAdmissionDoesNotRetireChild() {
        val gate = VpnSessionGate()
        val g = gate.advance()
        var state = NetworkEvidenceState(last = "lte", reconnectPending = true)
        val decision = gate.admitRouteRestart(g, { true }, {
            val (next, claimed) = NetworkEvidencePolicy.claimReconnect(state, false)
            state = next
            claimed
        }) { fail("Disabled reconnect must not retire child"); false }
        assertEquals(RouteRestartDecision.DEFERRED, decision)
        assertFalse(state.reconnectPending)
    }

    @Test fun periodicRestartCannotRetireChildAfterObservedLossOrHandover() {
        val gate = VpnSessionGate()
        val g = gate.advance()
        for (state in listOf(
            NetworkEvidenceState(last = "wifi", lost = true),
            NetworkEvidenceState(last = "lte", reconnectPending = true)
        )) {
            assertEquals(RouteRestartDecision.DEFERRED,
                gate.admitRouteRestart(g, { true }, { NetworkEvidencePolicy.allowPeriodicRestart(state) }) {
                    fail("Periodic restart must defer"); false
                })
        }
        assertEquals(RouteRestartDecision.PROCEED,
            gate.admitRouteRestart(g, { true }, { NetworkEvidencePolicy.allowPeriodicRestart(NetworkEvidenceState(last = "wifi")) }) { true })
    }

    @Test fun obsoleteOrClosedSessionCannotClaimOrRetire() {
        val gate = VpnSessionGate()
        val old = gate.advance()
        val current = gate.advance()
        for ((generation, tunnel) in listOf(old to true, current to false)) {
            assertEquals(RouteRestartDecision.ABORTED,
                gate.admitRouteRestart(generation, { tunnel }, { fail("No claim"); false }) {
                    fail("No retirement"); false
                })
        }
    }

    @Test fun failedRetirementDoesNotPermitContinuation() {
        val gate = VpnSessionGate()
        val g = gate.advance()
        assertEquals(RouteRestartDecision.ABORTED,
            gate.admitRouteRestart(g, { true }, { true }) { false })
    }
}
