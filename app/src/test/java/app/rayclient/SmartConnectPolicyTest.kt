package app.rayclient

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class SmartConnectPolicyTest {
    private val now = 100_000_000L
    private fun samples(n: Int, ok: Boolean, method: HealthMethod = HealthMethod.QUICK,
                        age: Long = 1L) = List(n) { Sample(now - age, ok, if (ok) 80 else -1, method) }

    @Test fun failedOrUnmeasuredRoutesNeverWin() {
        assertNull(SmartConnectPolicy.evaluate("failed", -1, samples(100, true), now))
        assertNull(SmartConnectPolicy.evaluate("unknown", 0, emptyList(), now))
        assertNull(SmartConnectPolicy.choose(emptyList()))
    }

    @Test fun stableRouteBeatsFasterButUnreliableRoute() {
        val stable = SmartConnectPolicy.evaluate("stable", 100, samples(12, true), now)!!
        val fast = SmartConnectPolicy.evaluate("fast", 50, samples(12, false), now)!!
        assertEquals(stable, SmartConnectPolicy.choose(listOf(fast, stable)))
        assertTrue(stable.availability > fast.availability)
    }

    @Test fun unknownGamingExpiredAndFutureHistoryCannotInflateConfidence() {
        val irrelevant = samples(20, true, HealthMethod.GAME) + samples(20, true, HealthMethod.UNKNOWN) +
            samples(20, true, age = 25 * 3_600_000L) + samples(20, true, age = -1)
        val row = SmartConnectPolicy.evaluate("s", 80, irrelevant, now)!!
        assertEquals(0, row.historyCount)
        assertEquals(0.5, row.availability, 0.00001)
    }

    @Test fun recentEvidenceHasMoreWeightAndSingleSuccessIsNotCertainty() {
        val fresh = SmartConnectPolicy.evaluate("fresh", 80, samples(3, true), now)!!
        val older = SmartConnectPolicy.evaluate("older", 80, samples(3, true, age = 12 * 3_600_000L), now)!!
        assertTrue(fresh.availability > older.availability)
        assertTrue(SmartConnectPolicy.evaluate("one", 80, samples(1, true), now)!!.availability < 0.8)
    }

    @Test fun autoPlanHistoryDoesNotCertifyReplacedRoute() {
        val badOldPlan = SmartConnectPolicy.evaluate("auto", 80, samples(100, false), now, autoPlan = true)!!
        val goodOldPlan = SmartConnectPolicy.evaluate("auto", 80, samples(100, true), now, autoPlan = true)!!
        assertEquals(badOldPlan, goodOldPlan)
        assertEquals(1, goodOldPlan.historyCount)
        assertEquals(0.6, goodOldPlan.availability, 0.00001)
    }

    @Test fun evidenceExpiresOnMonotonicClockAndEndpointChange() {
        val evidence = SmartConnectEvidence("https://example.com", 100L)
        assertTrue(evidence.matches("https://example.com", 300_100L))
        assertFalse(evidence.matches("https://example.com", 300_101L))
        assertFalse(evidence.matches("https://example.com", 99L))
        assertFalse(evidence.matches("https://example.org", 100L))
    }

    @Test fun tiesAreDeterministic() {
        val a = SmartConnectPolicy.evaluate("a", 80, emptyList(), now)!!
        val b = a.copy(serverId = "b")
        assertEquals(a, SmartConnectPolicy.choose(listOf(b, a)))
    }

    @Test fun measuredAutoPlanAndStrategyMustStillMatch() {
        val server = Server("s", "Synthetic", "vitrum-auto://sub/one", "sub")
        val plan = AutoPlan("Synthetic", emptyList<JSONObject>(), emptyList<JSONObject>(), null)
        val decision = SmartConnectPolicy.evaluate("s", 50, emptyList(), now)!!
        val result = SmartConnectResult(decision, ServerProbeEngine.Target(server, plan), 1,
            SmartConnectEvidence("https://example.com", 100L))
        val url = "https://example.com"
        assertTrue(result.matches(server, plan, 1, url, 100L))
        assertFalse(result.matches(server, AutoPlan(plan.name, plan.outbounds, plan.balancers, plan.burst), 1, url, 100L))
        assertFalse(result.matches(server, plan, 2, url, 100L))
        assertFalse(result.matches(server.copy(link = "other"), plan, 1, url, 100L))
        assertFalse(result.matches(server, plan, 1, "https://example.org", 100L))
        assertFalse(result.matches(server, plan, 1, url, 300_101L))
    }
}
