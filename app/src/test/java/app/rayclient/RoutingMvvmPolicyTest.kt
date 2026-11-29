package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class RoutingMvvmPolicyTest {
    private val a = Rule(0, "example.com", 0)
    private val b = Rule(0, "example.org", 1)
    private val rules = listOf(a, b)
    @Test fun staleEditorCannotModifyAnotherProfile() {
        val target = RuleTarget("one", 0, a)
        assertTrue(RoutingEditPolicy.matches("one", rules, target))
        assertFalse(RoutingEditPolicy.matches("two", rules, target))
        assertFalse(RoutingEditPolicy.matches("sub", rules, target))
    }
    @Test fun staleIndexCannotReplaceOrDeleteDifferentRule() {
        val target = RuleTarget("one", 0, a)
        assertFalse(RoutingEditPolicy.matches("one", listOf(b, a), target))
        assertFalse(RoutingEditPolicy.matches("one", emptyList(), target))
        assertFalse(RoutingEditPolicy.matches("one", listOf(Rule(0, "example.com", 0)), target))
    }
    @Test fun newRuleOnlyAppliesToOriginalEditableProfile() {
        val target = RuleTarget("one", -1, null)
        assertTrue(RoutingEditPolicy.matches("one", rules, target))
        assertFalse(RoutingEditPolicy.matches("two", rules, target))
        assertFalse(RoutingEditPolicy.matches("sub", rules, RuleTarget("sub", -1, null)))
    }
    @Test fun bankConfirmationCannotApplyAfterAppModeOrSelectionChanges() {
        val apps = listOf("existing")
        val plan = BankConfirmation(1, apps, BankApps.plan(1, apps, setOf("ru.sberbankmobile")))
        assertTrue(RoutingEditPolicy.canApplyBank(1, apps, plan))
        assertFalse(RoutingEditPolicy.canApplyBank(0, apps, plan))
        assertFalse(RoutingEditPolicy.canApplyBank(1, listOf("different"), plan))
    }
}
