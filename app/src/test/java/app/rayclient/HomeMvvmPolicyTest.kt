package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class HomeMvvmPolicyTest {
    private val server = Server("s", "Server", "link", null)
    private val idle = HomeConnection(false, false, false, false, false, 0, "s", 1, "")
    private val active = idle.copy(connected = true, since = 1000, socketPath = "/test/socket")
    private fun source(c: HomeConnection = idle, selected: Server? = server, hasServers: Boolean = true,
                       proof: EvidenceSnapshot? = null) =
        HomeSource(c, "", "", selected, hasServers, null, false, false, null, "",
            emptyList(), emptyList(), 0, 0, proof)

    @Test fun powerDoesNotStartWhenSessionIsBlockedOrSwitching() {
        assertEquals(HomePowerAction.STOP, HomeActionPolicy.power(source(idle.copy(blocked = true))))
        assertEquals(HomePowerAction.STOP, HomeActionPolicy.power(source(idle.copy(switching = true))))
        assertEquals(HomePowerAction.IGNORE, HomeActionPolicy.power(source(idle.copy(selecting = true))))
        assertEquals(HomePowerAction.START, HomeActionPolicy.power(source()))
        assertEquals(HomePowerAction.ADD, HomeActionPolicy.power(source(selected = null, hasServers = false)))
        assertEquals(HomePowerAction.CHOOSE, HomeActionPolicy.power(source(selected = null)))
    }

    @Test fun quickSelectionCannotOverrideManualChoiceOrNewConnection() {
        val request = QuickSelection("s", 1, listOf(server))
        val selecting = idle.copy(selecting = true)
        assertTrue(HomeActionPolicy.quickStillCurrent(request, selecting))
        assertFalse(HomeActionPolicy.quickStillCurrent(request, selecting.copy(selectedId = "other")))
        assertFalse(HomeActionPolicy.quickStillCurrent(request, selecting.copy(evidenceToken = 2)))
        assertFalse(HomeActionPolicy.quickStillCurrent(request, selecting.copy(connected = true)))
    }

    @Test fun queuedQuickStartNeverStopsOrRestartsNewVpn() {
        val start = QuickStart("s", 1, server.link)
        assertTrue(HomeActionPolicy.canStart(start, idle))
        assertFalse(HomeActionPolicy.canStart(start, active))
        assertFalse(HomeActionPolicy.canStart(start, idle.copy(blocked = true)))
        assertFalse(HomeActionPolicy.canStart(start, idle.copy(evidenceToken = 2)))
    }

    @Test fun queuedQuickStartRejectsReplacedLinkEvenWhenIdSurvives() {
        val start = QuickStart("s", 1, server.link)
        assertTrue(start.matches(server))
        assertFalse(start.matches(Server("s", "Server", "changed", null)))
        assertFalse(start.matches(null))
    }

    @Test fun externalIpResultBelongsOnlyToSameProbeSession() {
        assertTrue(HomeActionPolicy.sameProbeSession(active, active))
        assertFalse(HomeActionPolicy.sameProbeSession(active, active.copy(socketPath = "/other")))
        assertFalse(HomeActionPolicy.sameProbeSession(active, active.copy(since = 2000)))
        assertFalse(HomeActionPolicy.sameProbeSession(active, active.copy(evidenceToken = 2)))
        assertFalse(HomeActionPolicy.sameProbeSession(active, active.copy(switching = true)))
        assertFalse(HomeActionPolicy.sameProbeSession(active, idle))
    }

    @Test fun vpnPermissionIsSingleUseAndRejectsChangedSelectionOrSession() {
        val gate = VpnPermissionGate()
        assertTrue(gate.begin(source()))
        assertFalse(gate.begin(source()))
        assertFalse(gate.finish(true, source(active)))
        assertFalse(gate.finish(true, source()))
        assertTrue(gate.begin(source()))
        assertFalse(gate.finish(true, source(idle.copy(evidenceToken = 2))))
        assertTrue(gate.begin(source()))
        assertFalse(gate.finish(true, source(selected = Server("s", "Server", "changed", null))))
        assertTrue(gate.begin(source()))
        assertFalse(gate.finish(false, source()))
        assertTrue(gate.begin(source()))
        assertTrue(gate.finish(true, source()))
        assertFalse(gate.finish(true, source()))
        assertFalse(gate.begin(source(active)))
        assertFalse(gate.begin(source(selected = null)))
    }

    @Test fun measuredPermissionRetainsExactRequestUntilConsumed() {
        val gate = VpnPermissionGate()
        val measured = QuickStart("s", 1, server.link,
            evidence = SmartConnectEvidence("https://example.com", 100))
        assertTrue(gate.begin(source(), measured))
        assertFalse(gate.finish(true, source()) { request ->
            assertSame(measured, request)
            false
        })
        assertFalse(gate.finish(true, source()) { true })
        assertTrue(gate.begin(source(), measured))
        assertTrue(gate.finish(true, source()) { request -> request === measured })
        assertFalse(gate.begin(source(), measured.copy(token = 2)))
    }

    @Test fun measuredPermissionDoesNotBypassEvidenceValidation() {
        val gate = VpnPermissionGate()
        val measured = QuickStart("s", 1, server.link,
            evidence = SmartConnectEvidence("https://example.com", 100))
        assertTrue(gate.begin(source(), measured))
        assertFalse(gate.finish(true, source()))
        assertTrue(gate.begin(source(), measured))
        assertFalse(gate.finish(false, source()) { error("denied callback must not validate") })
    }

    @Test fun clockAndTrafficChangesDoNotChangeChromeProjection() {
        val proof = EvidenceSnapshot(ProbeOutcome.REACHABLE, 20, 2000, "s", 1000, 1)
        val ui = HomeUiState(source(active, proof = proof), 3000, false)
        val next = ui.copy(now = 4000, source = ui.source.copy(down = listOf(100L), up = listOf(20L),
            total = 120L, today = 120L))
        assertEquals(ui.chrome, next.chrome)
        assertNotEquals(ui.traffic, next.traffic)
        assertNotEquals(ui.elapsedSeconds, next.elapsedSeconds)
        assertEquals(2L, next.evidence.ageSeconds)
        assertNotEquals(ui.chrome, next.copy(ipBusy = true).chrome)
        assertNotEquals(ui.chrome, next.copy(source = next.source.copy(connection = idle)).chrome)
    }

    @Test fun evidenceProjectionExpiresAndDoesNotShowAgeForWrongSession() {
        val proof = EvidenceSnapshot(ProbeOutcome.REACHABLE, 20, 2000, "s", 1000, 1)
        val ui = HomeUiState(source(active, proof = proof), 3000, false)
        assertEquals(1L, ui.evidence.ageSeconds)
        assertTrue(ui.evidence.fresh)
        assertEquals(HomeEvidence(null, false, null), ui.copy(now = 63000).evidence)
        assertEquals(HomeEvidence(null, false, null),
            ui.copy(source = source(active.copy(evidenceToken = 2), proof = proof)).evidence)
    }

    @Test fun timerAndProofRemainSeparateAndExpire() {
        val proof = EvidenceSnapshot(ProbeOutcome.REACHABLE, 20, 2000, "s", 1000, 1)
        val ui = HomeUiState(source(active, proof = proof), 3000, false)
        assertEquals(2L, ui.elapsedSeconds)
        assertTrue(ui.proofFresh)
        assertFalse(ui.copy(now = 63000).proofFresh)
        assertNull(HomeUiState(source(active.copy(switching = true)), 3000, false).elapsedSeconds)
        assertFalse(HomeUiState(source(active.copy(evidenceToken = 2), proof = proof), 3000, false).proofFresh)
    }
    @Test fun evidenceIsHiddenDuringBlockedBusyAndMissingSocketStates() {
        val proof = EvidenceSnapshot(ProbeOutcome.REACHABLE, 20, 2000, "s", 1000, 1)
        val ui = HomeUiState(source(active, proof = proof), 3000, false)
        assertTrue(ui.proofFresh)
        for (c in listOf(active.copy(blocked = true), active.copy(busy = true),
            active.copy(switching = true), active.copy(socketPath = ""))) {
            val invalid = ui.copy(source = source(c, proof = proof))
            assertFalse(invalid.proofFresh)
            assertEquals(HomeEvidence(null, false, null), invalid.evidence)
        }
    }
}
