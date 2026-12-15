package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class VpnNetworkRegistrationTest {
    private class Fixture {
        val sessions = VpnSessionGate()
        var established = true
        var reconnect = true
        val events = mutableListOf<VpnEventType>()
        val monitor = VpnNetworkRegistration<String>(sessions, { established }, { reconnect }) {
            assertTrue(Thread.holdsLock(sessions.lock))
            events += it
        }
        val g = sessions.advance()
        val owner = monitor.begin(g)!!
    }

    @Test fun initialCallbackDoesNotRequestReconnectAndLossDefersUntilReplacement() {
        val f = Fixture()
        f.monitor.available(f.owner, "wifi")
        assertTrue(f.events.isEmpty())
        f.monitor.lost(f.owner, "wifi")
        assertEquals(listOf(VpnEventType.NETWORK_LOST), f.events)
        assertFalse(f.monitor.claimReconnect(f.g))
        f.monitor.available(f.owner, "lte")
        assertEquals(listOf(VpnEventType.NETWORK_LOST, VpnEventType.NETWORK_AVAILABLE), f.events)
        assertTrue(f.monitor.claimReconnect(f.g))
        assertFalse(f.monitor.claimReconnect(f.g))
    }

    @Test fun retiredListenerCannotPublishEvenWithinSameGeneration() {
        val f = Fixture()
        f.monitor.available(f.owner, "wifi")
        f.monitor.retire(f.owner)
        f.monitor.available(f.owner, "lte")
        assertNull(f.monitor.state.last)
        val replacement = f.monitor.begin(f.g)!!
        f.monitor.available(replacement, "wifi")
        f.monitor.lost(f.owner, "wifi")
        assertFalse(f.monitor.state.lost)
        assertTrue(f.events.isEmpty())
    }

    @Test fun staleRetirementCannotClearNewListener() {
        val f = Fixture()
        val next = f.monitor.begin(f.g)!!
        f.monitor.available(next, "wifi")
        f.monitor.retire(f.owner)
        assertEquals("wifi", f.monitor.state.last)
        f.monitor.lost(next, "wifi")
        assertTrue(f.monitor.state.lost)
    }

    @Test fun generationChangeRejectsQueuedCallbackAndObsoleteRegistration() {
        val f = Fixture()
        f.monitor.available(f.owner, "wifi")
        val next = f.sessions.advance()
        f.monitor.resetEvidence()
        assertNull(f.monitor.begin(f.g))
        f.monitor.available(f.owner, "lte")
        assertFalse(f.monitor.claimReconnect(f.g))
        assertNull(f.monitor.state.last)
        val owner = f.monitor.begin(next)!!
        f.monitor.available(owner, "lte")
        assertEquals("lte", f.monitor.state.last)
        assertTrue(f.events.isEmpty())
    }

    @Test fun disablingReconnectDoesNotDisableEvidenceInvalidation() {
        val f = Fixture()
        f.monitor.available(f.owner, "wifi")
        f.monitor.available(f.owner, "lte")
        f.reconnect = false
        assertFalse(f.monitor.claimReconnect(f.g))
        assertFalse(f.monitor.state.reconnectPending)
        f.monitor.lost(f.owner, "lte")
        assertEquals(listOf(VpnEventType.NETWORK_AVAILABLE, VpnEventType.NETWORK_LOST), f.events)
        f.monitor.available(f.owner, "wifi")
        assertFalse(f.monitor.state.reconnectPending)
    }

    @Test fun blockedOrUnestablishedSessionCannotInventRecoveryEvidence() {
        val f = Fixture()
        f.established = false
        f.monitor.available(f.owner, "wifi")
        f.monitor.lost(f.owner, "wifi")
        f.monitor.available(f.owner, "lte")
        assertTrue(f.events.isEmpty())
        assertFalse(f.monitor.claimReconnect(f.g))
    }

    @Test fun lateOldNetworkLossDoesNotCancelReplacementOrDuplicateRecovery() {
        val f = Fixture()
        f.monitor.available(f.owner, "wifi")
        f.monitor.available(f.owner, "lte")
        f.monitor.lost(f.owner, "wifi")
        f.monitor.available(f.owner, "lte")
        assertFalse(f.monitor.state.lost)
        assertTrue(f.monitor.claimReconnect(f.g))
        assertEquals(listOf(VpnEventType.NETWORK_AVAILABLE), f.events)
    }
}
