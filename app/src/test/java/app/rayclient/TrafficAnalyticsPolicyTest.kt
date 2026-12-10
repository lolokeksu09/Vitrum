package app.rayclient

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class TrafficAnalyticsPolicyTest {
    @Before fun reset() = TrafficLog.clear()

    @Test fun coherentDailySnapshotDistinguishesMissingRecordsAndCopiesValues() {
        val today = LocalDate.of(2026, 12, 9)
        TrafficLog.add("2026-12-09", 10, 20, true)
        TrafficLog.add("2026-12-07", 30, 40)
        val snapshot = TrafficLog.overview(today)
        assertEquals(31, snapshot.daily.size)
        assertEquals(TrafficTotals(10, 20, 30), snapshot.daily.first().totals)
        assertNull(snapshot.daily[1].totals)
        assertEquals(TrafficTotals(30, 40, 0), snapshot.daily[2].totals)
        TrafficLog.clear()
        assertEquals(30L, snapshot.daily.first().totals!!.total)
        assertNull(TrafficLog.overview(today).daily.first().totals)
    }

    @Test fun periodsUseSameSnapshotDateAndExcludeFutureAndOtherMonths() {
        val today = LocalDate.of(2026, 12, 2)
        TrafficLog.add("2026-12-02", 10, 20, true)
        TrafficLog.add("2026-11-30", 40, 50)
        TrafficLog.add("2026-11-04", 5, 6)
        TrafficLog.add("2026-12-31", 100, 100)
        val daily = TrafficLog.overview(today).daily
        val week = TrafficAnalyticsPolicy.project(daily, TrafficAnalyticsPeriod.WEEK)
        val month = TrafficAnalyticsPolicy.project(daily, TrafficAnalyticsPeriod.MONTH)
        val thirty = TrafficAnalyticsPolicy.project(daily, TrafficAnalyticsPeriod.DAYS_30)
        assertEquals(7, week.days.size)
        assertEquals(120L, week.totals.total)
        assertEquals(2, month.days.size)
        assertEquals(30L, month.totals.total)
        assertEquals(30, thirty.days.size)
        assertEquals(131L, thirty.totals.total)
        assertEquals(3, thirty.recorded)
        assertEquals(230L, TrafficLog.overview(today).month.total)
    }

    @Test fun todayAndEmptyPeriodsPreserveMissingVersusRecordedZero() {
        val missing = TrafficDay("2026-12-09", null)
        val zero = TrafficDay("2026-12-08", TrafficTotals())
        val today = TrafficAnalyticsPolicy.project(listOf(missing, zero), TrafficAnalyticsPeriod.TODAY)
        assertEquals(listOf(missing), today.days)
        assertFalse(today.hasRecords)
        val week = TrafficAnalyticsPolicy.project(listOf(missing, zero), TrafficAnalyticsPeriod.WEEK)
        assertTrue(week.hasRecords)
        assertEquals(0L, week.totals.total)
        assertFalse(TrafficAnalyticsPolicy.project(emptyList(), TrafficAnalyticsPeriod.TODAY).hasRecords)
        assertTrue(TrafficAnalyticsPolicy.project(listOf(zero), TrafficAnalyticsPeriod.TODAY).hasRecords)
    }

    @Test fun peakUsesCombinedTrafficAndFractionIsBounded() {
        val result = TrafficAnalyticsPolicy.project(listOf(
            TrafficDay("2026-12-09", TrafficTotals(60, 40, 10)),
            TrafficDay("2026-12-08", TrafficTotals(25, 0)),
            TrafficDay("2026-12-07", null)
        ), TrafficAnalyticsPeriod.WEEK)
        assertEquals(100.0, result.peak, 0.0)
        assertEquals(0.6f, result.fraction(60), 0.0001f)
        assertEquals(0.4f, result.fraction(40), 0.0001f)
        assertEquals(0f, result.fraction(-1), 0f)
        assertEquals(1f, result.fraction(200), 0f)
    }

    @Test fun selectionFallsBackToCurrentDayAndEmptyChartIsSafe() {
        val today = TrafficDay("2026-12-09", null)
        val past = TrafficDay("2026-12-08", TrafficTotals())
        val result = TrafficAnalyticsPolicy.project(listOf(today, past), TrafficAnalyticsPeriod.WEEK)
        assertEquals(1, result.recorded)
        assertEquals(today, TrafficAnalyticsPolicy.select(result, "stale"))
        assertEquals(past, TrafficAnalyticsPolicy.select(result, past.date))
        val empty = TrafficAnalyticsPolicy.project(emptyList(), TrafficAnalyticsPeriod.MONTH)
        assertNull(TrafficAnalyticsPolicy.select(empty, null))
        assertEquals(0f, empty.fraction(0), 0f)
    }
}
