package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class OwnedFailoverWatchTest {
    private val route = FailoverObservationOwner(1000, "server", 1, 42)
    private val original = VpnProbeOwner(route, "synthetic-a", "/probe/a")
    private fun changed(token: Long = 1, process: Int = 42, server: String = "server",
                        session: Long = 1000, link: String = "synthetic-a", path: String = "/probe/a") =
        VpnProbeOwner(FailoverObservationOwner(session, server, token, process), link, path)

    @Test fun currentRoutePreservesThreshold() {
        val w = OwnedFailoverWatch()
        repeat(2) { assertEquals(Failover.Verdict.FAIL_COUNTED, w.accept(original, changed(), false, "", true)) }
        assertEquals(Failover.Verdict.SWITCH, w.accept(original, changed(), false, "", true))
    }

    @Test fun obsoleteThirdFailureCannotTriggerSwitch() {
        val w = OwnedFailoverWatch()
        repeat(2) { w.accept(original, original, false, "", true) }
        val next = changed(token = 2)
        assertNull(w.accept(original, next, false, "", true))
        assertEquals(Failover.Verdict.FAIL_COUNTED, w.accept(next, next, false, "", true))
    }

    @Test fun manualSwitchReloadOrStopRejectOutstandingResult() {
        val w = OwnedFailoverWatch()
        repeat(2) { w.accept(original, original, false, "", true) }
        assertNull(w.accept(original, null, false, "", true))
        assertEquals(Failover.Verdict.FAIL_COUNTED, w.accept(original, original, false, "", true))
    }

    @Test fun exactIdentityIncludesLinkSocketProcessAndSession() {
        for (other in listOf(changed(link = "synthetic-b"), changed(path = "/probe/b"),
            changed(process = 43), changed(server = "other"), changed(session = 1001), changed(token = 2))) {
            assertFalse(VpnProbeOwner.accepts(original, other))
            assertNull(OwnedFailoverWatch().accept(original, other, true, "", true))
        }
        assertTrue(VpnProbeOwner.accepts(original, changed()))
    }

    @Test fun unavailableSocketDoesNotDisableNewRoute() {
        val w = OwnedFailoverWatch()
        assertEquals(Failover.Verdict.DISABLED, w.accept(original, original, false, HeadProbe.PROXY_UNAVAILABLE, true))
        assertTrue(w.disabled)
        val next = changed(token = 2)
        w.sync(next)
        assertFalse(w.disabled)
        assertEquals(Failover.Verdict.OK, w.accept(next, next, true, "", true))
    }

    @Test fun outageBreaksCurrentStreak() {
        val w = OwnedFailoverWatch()
        repeat(2) { w.accept(original, original, false, "", true) }
        assertEquals(Failover.Verdict.IGNORED, w.accept(original, original, false, "", false))
        assertEquals(Failover.Verdict.FAIL_COUNTED, w.accept(original, original, false, "", true))
    }
}
