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
