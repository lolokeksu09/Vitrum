package app.rayclient

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class ShieldProbeOwnershipTest {
    private val session = ProbeSession("a", 100, 1, "/synthetic.sock", true)

    @Test fun obsoleteScanCannotSendDirectOrVpnRequests() {
        var current = session
        val result = runCatching {
            ShieldProbePolicy.collect(session, true, { ShieldProbePolicy.allows(session, current, false, false) },
                scan = { current = session.copy(token = 2); emptyList() },
                direct = { error("obsolete direct request") },
                vpn = { error("obsolete VPN request") }, now = { 1000 })
        }
        assertTrue(result.exceptionOrNull() is CancellationException)
    }

    @Test fun ordinaryAndOfflineChecksNeverRequestDirectIp() {
        val ordinary = ShieldProbePolicy.collect(session, false, { true }, { listOf(443) },
            { error("no consent") }, { "198.51.100.1" to "" }, { 1000 })
        assertNull(ordinary.realIp)
        assertEquals("198.51.100.1", ordinary.vpnIp)
        val offline = ShieldProbePolicy.collect(session.copy(ready = false), false, { true }, { emptyList() },
            { error("offline direct") }, { error("offline VPN") }, { 1000 })
        assertNull(offline.vpnIp)
        assertEquals(emptyList<Int>(), offline.ports)
    }

    @Test fun invalidatedDirectComparisonCannotContinueThroughVpn() {
        var active = true
        val result = runCatching {
            ShieldProbePolicy.collect(session, true, { active }, { emptyList() },
                { active = false; "192.0.2.1" to null }, { error("obsolete VPN request") }, { 1000 })
        }
        assertTrue(result.exceptionOrNull() is CancellationException)
    }

    @Test fun ownerRejectsChangedTransportAndReadOnlyModes() {
        assertTrue(ShieldProbePolicy.allows(session, session, false, false))
        for (changed in listOf(session.copy(token = 2), session.copy(path = "/new.sock"),
            session.copy(serverId = "b"), session.copy(since = 101), session.copy(ready = false))) {
            assertFalse(ShieldProbePolicy.allows(session, changed, false, false))
        }
        assertFalse(ShieldProbePolicy.allows(session, session, true, false))
        assertFalse(ShieldProbePolicy.allows(session, session, false, true))
        val offline = session.copy(ready = false)
        assertTrue(ShieldProbePolicy.allows(offline, offline, false, false))
    }
}
