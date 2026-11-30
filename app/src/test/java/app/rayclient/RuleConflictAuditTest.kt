package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class RuleConflictAuditTest {
    @Test fun domainOverlapRespectsFullSuffixAndOrder() {
        val rules = listOf(Rule(0, "example.com", 0), Rule(0, "full:api.example.com", 1),
            Rule(0, "notexample.com", 1), Rule(0, "example.com", 1, false),
            Rule(0, "regexp:.*", 2))
        assertEquals(listOf(RuleConflictAudit.Conflict(0, 1)), RuleConflictAudit.inspect(rules).conflicts)
        assertEquals(listOf(RuleConflictAudit.Conflict(0, 1)), RuleConflictAudit.inspect(rules.take(2).reversed()).conflicts)
        assertTrue(RuleConflictAudit.inspect(listOf(Rule(0, "full:example.com", 0), Rule(0, "full:api.example.com", 1))).conflicts.isEmpty())
    }

    @Test fun literalNetworksAndPortsOverlapButSeparateFamiliesDoNot() {
        val rules = listOf(Rule(1, "10.0.0.0/8,2001:db8::/32", 0),
            Rule(1, "10.1.0.0/16", 1), Rule(1, "2001:db8:1::/48", 2),
            Rule(1, "192.0.2.0/24", 1), Rule(2, "50-60", 0), Rule(2, "53,853", 1),
            Rule(2, "61", 1), Rule(1, "::ffff:10.1.0.0/112", 1))
        assertEquals(listOf(RuleConflictAudit.Conflict(0, 1), RuleConflictAudit.Conflict(0, 2),
            RuleConflictAudit.Conflict(4, 5)), RuleConflictAudit.inspect(rules).conflicts)
    }

    @Test fun sameActionAndDisabledRulesDoNotWarnAndLimitsAreExplicit() {
        assertTrue(RuleConflictAudit.inspect(listOf(Rule(2, "53", 0, false), Rule(2, "53", 1),
            Rule(2, "53", 1))).conflicts.isEmpty())
        assertTrue(RuleConflictAudit.inspect(List(257) { Rule(2, "53", 0) }).limited)
        assertTrue(RuleConflictAudit.inspect(listOf(Rule(2, (1..65).joinToString(","), 0))).limited)
    }
}
