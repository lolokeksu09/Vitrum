package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class TrafficPresentationTest {
    private val gb = 1024L * 1024 * 1024
    private fun state(limit: Int, mobile: Boolean = false, total: Long = 0, mobileBytes: Long = 0,
                      rows: List<Triple<String, Long, Long>> = emptyList()) =
        TrafficScreenState(TrafficOverview(TrafficTotals(), TrafficTotals(),
            TrafficTotals(total, 0, mobileBytes), rows), TrafficLimitSettings(limit, mobile))

    @Test fun noLimitHasNoProgressOrThreshold() {
        val limit = state(0, total = gb).limit
        assertFalse(limit.enabled)
        assertEquals("", limit.text)
        assertEquals(0f, limit.progress, 0f)
        assertEquals(0, limit.level)
    }

    @Test fun mobileOnlyLimitDoesNotChangeHistory() {
        val all = state(10, total = 9 * gb, mobileBytes = 2 * gb)
        val mobile = all.copy(settings = TrafficLimitSettings(10, true))
        assertEquals(all.overview, mobile.overview)
        assertEquals(9 * gb, all.limit.used)
        assertEquals(2 * gb, mobile.limit.used)
        assertEquals(80, all.limit.level)
        assertEquals(0, mobile.limit.level)
    }

    @Test fun thresholdsMatchTrafficLimitAtExactBoundaries() {
        assertEquals(0, state(10, total = 8 * gb - 1).limit.level)
        assertEquals(80, state(10, total = 8 * gb).limit.level)
        assertEquals(100, state(10, total = 10 * gb).limit.level)
        assertEquals(0.8f, state(10, total = 8 * gb).limit.progress, 0.0001f)
    }

    @Test fun progressIsBoundedWhenUsageExceedsLimit() {
        val limit = state(1, total = 5 * gb).limit
        assertEquals(100, limit.level)
        assertEquals(1f, limit.progress, 0f)
        assertEquals(5 * gb, limit.used)
    }

    @Test fun emptyAndNonemptyHistoryHaveSafeChartScale() {
        val empty = state(1)
        assertEquals(1L, empty.peak)
        assertEquals(0f, empty.rowProgress(0, 0), 0f)
        val history = state(1, rows = listOf(Triple("2026-12-01", 100, 100),
            Triple("2026-12-02", 50, 0)))
        assertEquals(200L, history.peak)
        assertEquals(0.25f, history.rowProgress(50, 0), 0.0001f)
        assertEquals(1f, history.rowProgress(100, 100), 0f)
    }

    @Test fun limitInputKeepsExistingFiveDigitBoundAndEmptyDisables() {
        assertEquals(0, TrafficInputPolicy.limitGb(""))
        assertEquals(0, TrafficInputPolicy.limitGb("0"))
        assertEquals(123, TrafficInputPolicy.limitGb("1a2 3"))
        assertEquals(12345, TrafficInputPolicy.limitGb("123456"))
        assertEquals(0, TrafficInputPolicy.limitGb("abc"))
    }
}
