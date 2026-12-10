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
    @Test fun speedResultCannotBePublishedForReplacedLinkWithSameId() {
        val original = session.copy(link = "synthetic-old")
        assertTrue(DiagnosticRequestPolicy.sameSession(original, original.copy()))
        assertFalse(DiagnosticRequestPolicy.sameSession(original, original.copy(link = "synthetic-new")))
    }

    @Test fun gameDiscoveryPreservesExistingAppsAndCountsOnlyNewUniquePackages() {
        val old = listOf("existing.pkg", "game.pkg")
        val next = GameAppSelection.merge(old, listOf("game.pkg", "new.pkg", "new.pkg", ""))
        assertEquals(listOf("existing.pkg", "game.pkg", "new.pkg"), next)
        assertEquals(1, next.size - old.size)
        var live = old
        assertFalse(SettingsMutation.apply(false, change = { set({ live }, { live = it }, next) }) { false })
        assertEquals(old, live)
        assertTrue(SettingsMutation.apply(false, change = { set({ live }, { live = it }, next) }) { true })
        assertEquals(next, live)
    }

    @Test fun stoppedOrRecreatedProbeSocketIsNotCurrent() {
        assertFalse(DiagnosticRequestPolicy.sameSession(session, session.copy(ready = false)))
        assertFalse(DiagnosticRequestPolicy.sameSession(session, session.copy(path = "/other")))
        assertFalse(DiagnosticRequestPolicy.sameSession(session.copy(ready = false), session))
    }
    @Test fun reportOwnershipWorksOfflineAndRejectsChangedLinkOrSession() {
        val offline = ProbeSession("a", 0, 7, "", false)
        val owner = DiagnosticOwner(offline, "synthetic")
        assertTrue(owner.matches(offline, "synthetic"))
        assertFalse(owner.matches(offline.copy(token = 8), "synthetic"))
        assertFalse(owner.matches(offline, "replaced"))
        assertFalse(owner.matches(offline.copy(serverId = "b"), "synthetic"))
        assertFalse(owner.matches(session, "synthetic"))
        val connected = DiagnosticOwner(session, "synthetic")
        assertFalse(connected.matches(session.copy(path = "/other"), "synthetic"))
        assertFalse(connected.matches(session.copy(ready = false), "synthetic"))
    }
    @Test fun dnsSnapshotRejectsChangedProfileRulesSettingsOrEpoch() {
        val key = DnsInspectionKey("a", listOf(listOf(2, "53", 0, true)), listOf(false, "1.1.1.1"), 7)
        val snapshot = DnsInspection(null, null, AndroidPrivateDnsMode.UNKNOWN)
        val owned = OwnedDnsInspection(snapshot, key)
        assertSame(snapshot, owned.current(key.copy()))
        assertNull(owned.current(key.copy(profile = "b")))
        assertNull(owned.current(key.copy(rules = emptyList())))
        assertNull(owned.current(key.copy(settings = listOf(true, "1.1.1.1"))))
        assertNull(owned.current(key.copy(token = 8)))
    }
    @Test fun directIpChecksRequireExplicitConsent() {
        for (kind in listOf(DiagnosticKind.PORTS, DiagnosticKind.ALL_PORTS)) {
            assertFalse(DiagnosticRequestPolicy.allow(kind, false))
            assertTrue(DiagnosticRequestPolicy.allow(kind, true))
        }
        assertTrue(DiagnosticRequestPolicy.allow(DiagnosticKind.WIZARD, false))
        assertTrue(DiagnosticRequestPolicy.allow(DiagnosticKind.SERVER, false))
    }
    @Test fun speedContinuationRejectsCancellationAndObsoleteTransport() {
        fun allowed(current: ProbeSession = session, active: Boolean = true, frozen: Boolean = false, demo: Boolean = false) =
            DiagnosticRequestPolicy.continueSpeed(session, current, active, frozen, demo)
        assertTrue(allowed())
        assertFalse(allowed(active = false))
        assertFalse(allowed(frozen = true))
        assertFalse(allowed(demo = true))
        assertFalse(allowed(session.copy(token = 8)))
        assertFalse(allowed(session.copy(ready = false)))
        assertFalse(allowed(session.copy(path = "/changed")))
        assertFalse(allowed(session.copy(since = 2000)))
        assertFalse(allowed(session.copy(serverId = "b")))
    }

    @Test fun speedTransportGuardDoesNotReplaceFinalLinkValidation() {
        val original = session.copy(link = "synthetic-old")
        val current = original.copy(link = "synthetic-new")
        assertTrue(DiagnosticRequestPolicy.continueSpeed(original, current, true, false, false))
        assertFalse(DiagnosticRequestPolicy.sameSession(original, current))
    }


    @Test fun absentOrDemoReportNeedsNoSessionLookup() {
        assertNull(visibleDiagnosticReport(null, null, false) { error("no report") })
        assertNull(visibleDiagnosticReport("unowned", null, false) { error("no owner") })
        assertEquals("demo", visibleDiagnosticReport("demo", null, true) { error("demo") })
    }

    @Test fun visibleReportRequiresExactSessionAndLinkEvenOffline() {
        val original = ProbeSession("a", 0, 7, "", false, "fixture")
        val owner = DiagnosticOwner(original, original.link)
        fun report(current: ProbeSession) = visibleDiagnosticReport("completed", owner, false) { current }
        assertEquals("completed", report(original))
        assertNull(report(original.copy(link = "different")))
        assertNull(report(original.copy(token = 8)))
        assertNull(report(original.copy(serverId = "b")))
        assertNull(report(original.copy(ready = true)))
    }
}
