package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class RoutingRuleIdentityTest {
    @Test fun equalButDistinctRulesDoNotShareMenuState() {
        val a = Rule(0, "example.com", 0)
        val b = Rule(0, "example.com", 0)
        assertEquals(RoutingRuleIdentity(a), RoutingRuleIdentity(a))
        assertEquals(RoutingRuleIdentity(a).hashCode(), RoutingRuleIdentity(a).hashCode())
        assertNotEquals(RoutingRuleIdentity(a), RoutingRuleIdentity(b))
    }
}
