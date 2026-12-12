package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class VpnChildProcessTest {
    @Test fun obsoleteRetirementCannotStopCurrentChild() {
        val gate = VpnSessionGate()
        val old = gate.advance()
        val current = gate.advance()
        val stopped = mutableListOf<Int>()
        val child = VpnChildProcess(gate) { stopped += it }
        assertEquals(42, child.spawn { 42 })
        assertFalse(child.retire(old) { true })
        assertFalse(child.retire(current) { false })
        assertEquals(42, child.pid)
        assertTrue(stopped.isEmpty())
        assertTrue(child.retire(current) { true })
        assertEquals(listOf(42), stopped)
        assertEquals(0, child.pid)
    }

    @Test fun retirementKeepsHandleUntilStopReturns() {
        val gate = VpnSessionGate()
        val g = gate.advance()
        lateinit var child: VpnChildProcess
        child = VpnChildProcess(gate) { pid -> assertEquals(pid, child.pid) }
        child.spawn { 18 }
        assertTrue(child.retire(g) { true })
        assertEquals(0, child.pid)
    }

    @Test fun failedStopRetainsHandle() {
        val gate = VpnSessionGate()
        val g = gate.advance()
        val child = VpnChildProcess(gate) { throw IllegalStateException("synthetic stop failure") }
        child.spawn { 18 }
        try {
            child.retire(g) { true }
            fail("expected stop exception")
        } catch (_: IllegalStateException) {}
        assertEquals(18, child.pid)
    }

    @Test fun staleLivenessResultDoesNotClearReplacement() {
        val gate = VpnSessionGate()
        val g = gate.advance()
        val child = VpnChildProcess(gate) { fail("dead child must not be signaled") }
        child.spawn { 18 }
        assertTrue(child.clearDead(g, 18))
        child.spawn { 19 }
        assertFalse(child.clearDead(g, 18))
        assertEquals(19, child.pid)
        assertTrue(child.clearDead(g, 19))
        assertEquals(0, child.pid)
    }
}
