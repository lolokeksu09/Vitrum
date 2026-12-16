package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class VpnRouteRestartTest {
    @Test fun successfulRestartPreservesPhaseOrder() {
        val gate = VpnSessionGate()
        val g = gate.advance()
        val order = mutableListOf<String>()
        val result = VpnRouteRestart.run(gate, g, { true }, { true },
            { order += "retire"; true }, { order += "clear" },
            { order += "launch"; true }, { order += "confirm"; true },
            { order += "wait $it" })
        assertEquals(RouteRestartDecision.PROCEED, result)
        assertEquals(listOf("retire", "wait 300", "clear", "launch", "wait 1500", "confirm"), order)
    }

    @Test fun deferredRestartDoesNotTouchResources() {
        val gate = VpnSessionGate()
        val g = gate.advance()
        val result = VpnRouteRestart.run(gate, g, { true }, { false },
            { error("retire") }, { error("clear") }, { error("launch") },
            { error("confirm") }, { error("pause") })
        assertEquals(RouteRestartDecision.DEFERRED, result)
    }

    @Test fun newGenerationDuringRetirementPauseCannotRelaunch() {
        val gate = VpnSessionGate()
        val g = gate.advance()
        val result = VpnRouteRestart.run(gate, g, { true }, { true },
            { true }, { error("clear") }, { error("launch") }, { error("confirm") },
            { gate.advance() })
        assertEquals(RouteRestartDecision.ABORTED, result)
    }

    @Test fun handoverDefersUntilReplacementAndInvalidatesOldShieldEvidence() {
        val gate = VpnSessionGate()
        val generation = gate.advance()
        val evidence = EvidenceGeneration()
        val registration = VpnNetworkRegistration<String>(gate, { true }, { true }) {
            evidence.advance()
        }
        val owner = registration.begin(generation)!!
        registration.available(owner, "wifi")
        val proof = ShieldNet(emptyList(), "192.0.2.1", "192.0.2.2", "",
            1000L, "server", 10L, proofToken = evidence.token)
        fun current() = ShieldEvidencePolicy.isCurrent(proof, "server", 10L, evidence.token, 1001L)
        assertTrue(current())
        registration.lost(owner, "wifi")
        assertFalse(current())
        val deferred = VpnRouteRestart.run(gate, generation, { true },
            { registration.claimReconnect(generation) },
            { error("retire during outage") }, { error("clear") }, { error("launch") },
            { error("confirm") }, { error("pause") })
        assertEquals(RouteRestartDecision.DEFERRED, deferred)

        registration.available(owner, "lte")
        registration.lost(owner, "wifi")
        val phases = mutableListOf<String>()
        val restored = VpnRouteRestart.run(gate, generation, { true },
            { registration.claimReconnect(generation) },
            { phases += "retire"; true }, { phases += "clear" },
            { phases += "launch"; true }, { phases += "confirm"; true }, {})
        assertEquals(RouteRestartDecision.PROCEED, restored)
        assertEquals(listOf("retire", "clear", "launch", "confirm"), phases)
        assertFalse(registration.claimReconnect(generation))
        assertFalse(current())
    }

    @Test fun stopDuringHandoverRejectsOldCallbacksAndPreventsRelaunch() {
        val gate = VpnSessionGate()
        val generation = gate.advance()
        val registration = VpnNetworkRegistration<String>(gate, { true }, { true }) {}
        val owner = registration.begin(generation)!!
        registration.available(owner, "wifi")
        registration.available(owner, "lte")
        var replacement: VpnNetworkRegistration.Owner? = null
        val aborted = VpnRouteRestart.run(gate, generation, { true },
            { registration.claimReconnect(generation) },
            { true }, { error("obsolete clear") }, { error("obsolete launch") },
            { error("obsolete confirmation") }, {
                val next = gate.advance()
                registration.retire(owner)
                replacement = registration.begin(next)!!
                registration.available(replacement!!, "wifi")
                registration.lost(owner, "wifi")
                registration.available(owner, "lte")
            })
        assertEquals(RouteRestartDecision.ABORTED, aborted)
        assertNotNull(replacement)
        assertEquals("wifi", registration.state.last)
        assertFalse(registration.state.lost)
        assertFalse(registration.claimReconnect(gate.generation))
        assertFalse(registration.claimReconnect(generation))
    }

    @Test fun launchFailureDoesNotConfirm() {
        val gate = VpnSessionGate()
        val g = gate.advance()
        val pauses = mutableListOf<Long>()
        val result = VpnRouteRestart.run(gate, g, { true }, { true },
            { true }, {}, { false }, { error("confirm") }, { pauses += it })
        assertEquals(RouteRestartDecision.ABORTED, result)
        assertEquals(listOf(300L), pauses)
    }
}
