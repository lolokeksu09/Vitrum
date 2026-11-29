package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class DiagnosticMvvmPolicyTest {
    private val session = ProbeSession("a", 1000, 7, "/private/test", true)
    @Test fun speedResultCannotBePublishedForReplacedSession() {
        assertTrue(DiagnosticRequestPolicy.sameSession(session, session))
        assertFalse(DiagnosticRequestPolicy.sameSession(session, session.copy(serverId = "b")))
        assertFalse(DiagnosticRequestPolicy.sameSession(session, session.copy(token = 8)))
        assertFalse(DiagnosticRequestPolicy.sameSession(session, session.copy(since = 2000)))
    }
    @Test fun stoppedOrRecreatedProbeSocketIsNotCurrent() {
        assertFalse(DiagnosticRequestPolicy.sameSession(session, session.copy(ready = false)))
        assertFalse(DiagnosticRequestPolicy.sameSession(session, session.copy(path = "/other")))
        assertFalse(DiagnosticRequestPolicy.sameSession(session.copy(ready = false), session))
    }
    @Test fun directIpChecksRequireExplicitConsent() {
        for (kind in listOf(DiagnosticKind.PORTS, DiagnosticKind.ALL_PORTS)) {
            assertFalse(DiagnosticRequestPolicy.allow(kind, false))
            assertTrue(DiagnosticRequestPolicy.allow(kind, true))
        }
        assertTrue(DiagnosticRequestPolicy.allow(DiagnosticKind.WIZARD, false))
        assertTrue(DiagnosticRequestPolicy.allow(DiagnosticKind.SERVER, false))
    }
}
