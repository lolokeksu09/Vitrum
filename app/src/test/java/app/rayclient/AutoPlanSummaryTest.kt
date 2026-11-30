package app.rayclient

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AutoPlanSummaryTest {
    @Test fun onlySafeCountsAndKnownStrategyAreExposed() {
        val plan = AutoPlan("secret name", listOf(
            JSONObject("""{"tag":"proxy-a","settings":{"password":"secret"}}"""),
            JSONObject("""{"tag":"proxy-b","settings":{"address":"secret"}}"""),
            JSONObject("""{"tag":"other"}""")
        ), listOf(JSONObject("""{"tag":"main","selector":["proxy-"],"strategy":{"type":"random"}}""")), JSONObject())
        val result = AutoPlanSummary.from(plan)
        assertEquals(3, result.outbounds)
        assertEquals(2, result.candidates)
        assertEquals(1, result.balancers)
        assertEquals("random", result.strategy)
        assertTrue(result.observer)
        assertFalse(result.toString().contains("secret"))
        assertNull(AutoPlanSummary.from(AutoPlan("x", plan.outbounds, listOf(JSONObject("""{"strategy":{"type":"secret"}}""")), null)).strategy)
    }
}
