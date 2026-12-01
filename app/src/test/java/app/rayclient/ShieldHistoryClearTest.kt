package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class ShieldHistoryClearTest {
    private fun entry(kind: ShieldAuditKind, at: Long = 1000L) =
        ShieldAuditEntry(at, PortObservation.UNKNOWN, ProbeObservation.UNKNOWN,
            ProbeObservation.UNKNOWN, kind)

    @Test fun clearRejectsEveryPreviouslyStartedCheck() {
        val history = ShieldAuditBuffer()
        val old = history.begin()
        history.record(old, entry(ShieldAuditKind.NETWORK))
        history.clear()
        for (kind in ShieldAuditKind.entries) {
            assertFalse(history.record(old, entry(kind)))
        }
        assertTrue(history.entries.isEmpty())
    }

    @Test fun chainedFamilyResultCannotRepopulateClearedNetworkHistory() {
        val history = ShieldAuditBuffer()
        val network = history.begin()
        assertTrue(history.record(network, entry(ShieldAuditKind.NETWORK)))
        history.clear()
        val newCheck = history.begin()
        assertTrue(history.record(newCheck, entry(ShieldAuditKind.DNS)))
        assertFalse(history.record(network, entry(ShieldAuditKind.FAMILY)))
        assertEquals(listOf(ShieldAuditKind.DNS), history.entries.map { it.kind })
    }

    @Test fun newChecksAfterRepeatedClearsStillKeepBoundedHistory() {
        val history = ShieldAuditBuffer()
        val first = history.begin()
        history.clear()
        val second = history.begin()
        history.clear()
        val current = history.begin()
        assertFalse(history.record(first, entry(ShieldAuditKind.TRACE)))
        assertFalse(history.record(second, entry(ShieldAuditKind.DIRECT)))
        repeat(17) { i ->
            assertTrue(history.record(current, entry(ShieldAuditKind.NETWORK, i.toLong())))
        }
        assertEquals((5L..16L).toList(), history.entries.map { it.atMs })
    }
}
