package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class ShieldDashboardPolicyTest {
    @Test fun distributionIncludesAllFiveStatesWithoutConvertingUnknown() {
        val rows = St.entries.map { Check("synthetic", it, "", key = "kill") }
        val result = ShieldDashboardPolicy.distribution(rows)
        assertEquals(5, result.total)
        St.entries.forEach { assertEquals(1, result.count(it)) }
        assertEquals(listOf(rows.single { it.st == St.UNKNOWN }), ShieldDashboardPolicy.filtered(rows, St.UNKNOWN))
        assertEquals(rows, ShieldDashboardPolicy.filtered(rows, null))
        assertEquals(0, ShieldDashboardPolicy.distribution(emptyList()).total)
    }

    @Test fun emptyOrVanishedStatusDoesNotKeepAStaleFilter() {
        val unknown = Check("synthetic", St.UNKNOWN, "", key = "ip")
        val distribution = ShieldDashboardPolicy.distribution(listOf(unknown))
        assertEquals(St.UNKNOWN, ShieldDashboardPolicy.availableFilter(distribution, St.UNKNOWN))
        assertNull(ShieldDashboardPolicy.availableFilter(distribution, St.OK))
        assertNull(ShieldDashboardPolicy.availableFilter(distribution, null))
        assertNull(ShieldDashboardPolicy.availableFilter(ShieldDashboardPolicy.distribution(emptyList()), St.UNKNOWN))
    }

    @Test fun categoryCardsShareExistingSeverityAndKeepDnsUnknown() {
        val rows = ShieldPresentation.overviewChecks(listOf(
            Check("synthetic", St.OK, "", key = "kill"),
            Check("synthetic", St.BAD, "", key = "signature")), null)
        val categories = ShieldDashboardPolicy.categories(rows)
        assertEquals(ShieldCategory.entries.toList(), categories.map { it.category })
        assertEquals(rows.size, categories.sumOf { it.distribution.total })
        assertEquals(St.BAD, categories.single { it.category == ShieldCategory.DEVICE }.state)
        assertEquals(St.UNKNOWN, categories.single { it.category == ShieldCategory.DNS }.state)
        assertEquals(St.INFO, categories.single { it.category == ShieldCategory.BACKGROUND }.state)
    }

    private fun entry(at: Long, kind: ShieldAuditKind, finding: AuditFinding = AuditFinding.UNKNOWN) =
        ShieldAuditEntry(at, PortObservation.UNKNOWN, ProbeObservation.UNKNOWN,
            ProbeObservation.UNKNOWN, kind, finding)

    @Test fun historyFilterComparesOnlySameKindAndPreservesRecordingOrder() {
        val first = entry(1000, ShieldAuditKind.DNS)
        val other = entry(2000, ShieldAuditKind.DIRECT)
        val last = entry(900, ShieldAuditKind.DNS, AuditFinding.CONFIG)
        val rows = ShieldDashboardPolicy.history(listOf(first, other, last), ShieldAuditKind.DNS)
        assertEquals(listOf(last, first), rows.map { it.entry })
        assertEquals(first, rows.first().previous)
        assertNull(rows.last().previous)
        assertEquals(listOf(2, 0), rows.map { it.index })
        assertTrue(ShieldDashboardPolicy.history(listOf(first), ShieldAuditKind.TRACE).isEmpty())
    }

    @Test fun historyDoesNotTreatAnUnchangedObservationAsImprovedProtection() {
        val a = entry(1, ShieldAuditKind.FAMILY)
        val b = a.copy(atMs = 2)
        val row = ShieldDashboardPolicy.history(listOf(a, b), null).first()
        assertTrue(ShieldAuditPolicy.diff(row.previous!!, row.entry).isEmpty())
        assertEquals(ProbeObservation.UNKNOWN, row.entry.ipv6)
    }
}
