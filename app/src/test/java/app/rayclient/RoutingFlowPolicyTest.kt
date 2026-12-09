package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class RoutingFlowPolicyTest {
    @Test fun enabledRulesAndAdditionalExceptionsAreSeparateCounts() {
        val result = RoutingFlowPolicy.summarize(listOf(
            Rule(0, "example.org", 0, true),
            Rule(0, "example.net", 1, true),
            Rule(0, "example.com", 2, true),
            Rule(0, "disabled.example", 1, false)
        ), setOf("a", "b"), true, true, 1, listOf("a", "a", "b"), 2)
        assertEquals(RoutingFlowSummary(1, 1, 1, 1, 4, 1, 2, RouteVerdict.BLOCK), result)
    }

    @Test fun noRulesDoesNotImplyVpnAndUnknownFallbackIsNotGuessed() {
        assertEquals(RouteVerdict.DIRECT, RoutingFlowPolicy.summarize(emptyList(), emptySet(),
            false, false, 0, emptyList(), 1).fallback)
        assertNull(RoutingFlowPolicy.action(99))
        assertEquals(0, RoutingFlowPolicy.summarize(emptyList(), emptySet(),
            false, false, 0, emptyList(), 0).vpn)
    }

    @Test fun excludedApplicationNeverShowsXrayAsItsRoute() {
        assertEquals(listOf(RouteFlowStage.APP, RouteFlowStage.ANDROID_EXCLUDED),
            RoutingFlowPolicy.stages(RouteVerdict.EXCLUDED))
    }

    @Test fun unknownRemainsUnknownAndKnownVerdictsUseExistingLabels() {
        assertEquals(RouteFlowStage.UNKNOWN, RoutingFlowPolicy.stages(RouteVerdict.UNKNOWN).last())
        assertEquals(RouteFlowStage.VPN, RoutingFlowPolicy.stages(RouteVerdict.VPN).last())
        assertEquals(RouteFlowStage.DIRECT, RoutingFlowPolicy.stages(RouteVerdict.DIRECT).last())
        assertEquals(RouteFlowStage.BLOCK, RoutingFlowPolicy.stages(RouteVerdict.BLOCK).last())
    }
}
