package app.rayclient

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class TrafficLogTest {
    private val today = LocalDate.of(2026, 10, 7)
    @Before fun reset() = TrafficLog.clear()

    @Test fun monthRangePreservesAllDaysAndExcludesAdjacentMonths() {
        val date = LocalDate.of(2026, 12, 9)
        TrafficLog.add("2026-11-30", 100, 100, true)
        TrafficLog.add("2026-12-01", 2, 3, true)
        TrafficLog.add("2026-12-31", 5, 7)
        TrafficLog.add("2027-01-01", 100, 100, true)
        assertEquals(TrafficTotals(7, 10, 5), TrafficLog.monthTotals(date))
        assertEquals(TrafficTotals(100, 100, 200), TrafficLog.monthTotals(date.plusMonths(1)))
        assertEquals(TrafficTotals(), TrafficLog.monthTotals(date.minusMonths(2)))
    }

    @Test fun sumsPerDayWeekAndMonth() {
        TrafficLog.add("2026-10-07", 100, 10); TrafficLog.add("2026-10-07", 50, 5); TrafficLog.add("2026-10-03", 1000, 100)
        TrafficLog.add("2026-09-30", 7000, 700); TrafficLog.add("2026-09-01", 1, 1)
        assertEquals(150L to 15L, TrafficLog.lastDays(1, today))
        assertEquals(1150L to 115L, TrafficLog.lastDays(7, today))
        assertEquals("месяц — октябрь, сентябрь не входит", 1150L to 115L, TrafficLog.month(today))
        assertEquals(7, TrafficLog.byDay(7, today).size); assertEquals("2026-10-07", TrafficLog.byDay(7, today).first().first)
        assertEquals(0L, TrafficLog.byDay(7, today)[1].second)
    }

    @Test fun overviewMatchesExistingTotalsAcrossMonthBoundaryAndMobileBreakdown() {
        val date = LocalDate.of(2026, 11, 2)
        TrafficLog.add("2026-11-02", 100, 50, true)
        TrafficLog.add("2026-11-01", 20, 10)
        TrafficLog.add("2026-10-31", 200, 30, true)
        TrafficLog.add("2026-10-20", 500, 60, true)
        val overview = TrafficLog.overview(date)
        assertEquals(TrafficTotals(100, 50, 150), overview.today)
        assertEquals(TrafficTotals(320, 90, 380), overview.week)
        assertEquals(TrafficTotals(120, 60, 150), overview.month)
        assertEquals(TrafficLog.byDay(7, date), overview.rows)
        assertEquals(TrafficLog.lastDays(7, date), overview.week.rx to overview.week.tx)
        assertEquals(TrafficLog.mobileMonth(date), overview.month.mobile)
        assertEquals(TrafficLog.month(date), overview.month.rx to overview.month.tx)
        TrafficLog.clear()
        assertEquals(TrafficTotals(), TrafficLog.overview(date).week)
        assertEquals(7, TrafficLog.overview(date).rows.size)
        assertEquals(410L, overview.week.total)
    }

    @Test fun monthlySnapshotAndLimitKeyAreLocaleIndependent() {
        val previous = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar-EG"))
            TrafficLog.add("2026-10-07", 100, 50, true)
            TrafficLog.add("2026-10-01", 20, 5)
            TrafficLog.add("2026-09-30", 900, 900, true)
            assertEquals(TrafficTotals(120, 55, 150), TrafficLog.monthTotals(today))
            assertEquals(120L to 55L, TrafficLog.month(today))
            assertEquals(150L, TrafficLog.mobileMonth(today))
            assertEquals("2026-10", TrafficLimit.monthKey(today))
        } finally { java.util.Locale.setDefault(previous) }
    }

    @Test fun ignoresEmptyAndNegativeAdds() {
        TrafficLog.add("2026-10-07", 0, 0); TrafficLog.add("2026-10-07", -5, -5); TrafficLog.add("2026-10-07", -5, 20)
        assertEquals(0L to 20L, TrafficLog.lastDays(1, today))
    }

    @Test fun jsonRoundTripKeepsOnlyRecentDays() {
        TrafficLog.add("2026-10-07", 5, 6); TrafficLog.add("2026-01-01", 9, 9)
        val json = TrafficLog.toJson(today)
        assertFalse("старше 62 дней отбрасывается", json.contains("2026-01-01"))
        TrafficLog.fromJson(json)
        assertEquals(5L to 6L, TrafficLog.lastDays(1, today))
    }

    @Test fun unchangedIdleSamplesReuseSerializedHistory() {
        TrafficLog.add(today.toString(), 10, 5, true)
        val first = TrafficLog.toJson(today)
        val revision = TrafficLog.tick
        repeat(60) {
            TrafficLog.add(today.toString(), 0, 0)
            assertSame(first, TrafficLog.toJson(today))
        }
        assertEquals(revision, TrafficLog.tick)
        assertEquals(TrafficTotals(10, 5, 15), TrafficLog.monthTotals(today))
    }

    @Test fun serializationInvalidatesOnActualTrafficClearAndImport() {
        val date = today.toString()
        TrafficLog.add(date, 1, 2, true)
        val first = TrafficLog.toJson(today)
        TrafficLog.add(date, -1, 5)
        val next = TrafficLog.toJson(today)
        assertNotEquals(first, next)
        assertEquals(7L, org.json.JSONObject(next).getJSONArray(date).getLong(1))
        TrafficLog.clear()
        assertEquals("{}", TrafficLog.toJson(today))
        TrafficLog.fromJson(first)
        assertEquals(first, TrafficLog.toJson(today))
        TrafficLog.fromJson("invalid")
        assertEquals("{}", TrafficLog.toJson(today))
    }

    @Test fun midnightAndClockRollbackRecomputeRetentionWithoutNewTraffic() {
        val boundary = today.minusDays((TrafficLog.KEEP_DAYS - 1).toLong()).toString()
        TrafficLog.add(boundary, 2, 3)
        TrafficLog.add(today.toString(), 10, 20)
        val first = TrafficLog.toJson(today)
        assertTrue(org.json.JSONObject(first).has(boundary))
        val next = TrafficLog.toJson(today.plusDays(1))
        assertFalse(org.json.JSONObject(next).has(boundary))
        assertTrue(org.json.JSONObject(next).has(today.toString()))
        assertEquals(first, TrafficLog.toJson(today))
    }

    @Test fun overviewReusesExactSnapshotUntilDataOrDateChanges() {
        TrafficLog.add(today.toString(), 10, 5, true)
        val first = TrafficLog.overview(today)
        repeat(60) {
            TrafficLog.add(today.toString(), 0, 0)
            assertSame(first, TrafficLog.overview(today))
        }
        TrafficLog.add(today.toString(), 1, 2)
        val second = TrafficLog.overview(today)
        assertNotSame(first, second)
        assertEquals(TrafficTotals(11, 7, 15), second.today)
        assertEquals(TrafficTotals(10, 5, 15), first.today)
        val tomorrow = TrafficLog.overview(today.plusDays(1))
        assertEquals(today.plusDays(1).toString(), tomorrow.daily.first().date)
        assertNull(tomorrow.daily.first().totals)
        assertEquals(second.today, tomorrow.daily[1].totals)
        assertEquals(second, TrafficLog.overview(today))
    }

    @Test fun overviewCacheCannotSurviveClearOrImport() {
        TrafficLog.add(today.toString(), 10, 20)
        val first = TrafficLog.overview(today)
        val saved = TrafficLog.toJson(today)
        TrafficLog.clear()
        val cleared = TrafficLog.overview(today)
        assertNull(cleared.daily.first().totals)
        assertNotSame(first, cleared)
        TrafficLog.fromJson(saved)
        assertEquals(first, TrafficLog.overview(today))
        TrafficLog.fromJson("invalid")
        assertNull(TrafficLog.overview(today).daily.first().totals)
    }

    @Test fun overviewKeepsMonthAndWeekSemanticsDuringActiveTraffic() {
        val day = LocalDate.of(2026, 12, 1)
        TrafficLog.add("2026-11-30", 2, 3, true)
        TrafficLog.add("2026-12-31", 7, 8)
        repeat(20) {
            TrafficLog.add(day.toString(), 1, 2, it % 2 == 0)
            val snapshot = TrafficLog.overview(day)
            assertEquals(TrafficLog.lastDays(7, day), snapshot.week.rx to snapshot.week.tx)
            assertEquals(TrafficLog.monthTotals(day), snapshot.month)
            assertEquals(TrafficLog.byDay(7, day), snapshot.rows)
            assertEquals(31, snapshot.daily.size)
            assertNull(snapshot.daily[2].totals)
        }
    }

    @Test fun brokenJsonGivesEmptyLog() {
        TrafficLog.add("2026-10-07", 5, 6); TrafficLog.fromJson("не json"); assertEquals(0L to 0L, TrafficLog.lastDays(1, today))
        TrafficLog.fromJson("""{"плохая дата":[1,2],"2026-10-07":[3,4]}"""); assertEquals(3L to 4L, TrafficLog.lastDays(1, today))
    }
    @Test fun unchangedPreferenceSkipsEditorsButChangedDataAndExternalReplacementWrite() {
        var stored: String? = null
        var writes = 0
        fun save() = TrafficLog.saveIfChanged(today, { stored }) { stored = it; writes++ }
        TrafficLog.add(today.toString(), 10, 20)
        assertTrue(save())
        repeat(60) { assertFalse(save()) }
        assertEquals(1, writes)
        TrafficLog.add(today.toString(), 1, 2)
        assertTrue(save())
        stored = "externally replaced"
        assertTrue(save())
        TrafficLog.clear()
        assertTrue(save())
        assertEquals("{}", stored)
        assertEquals(4, writes)
    }

    @Test fun retentionDateChangeAndRollbackAreNotSkipped() {
        val boundary = today.minusDays((TrafficLog.KEEP_DAYS - 1).toLong()).toString()
        TrafficLog.add(boundary, 1, 2)
        var stored: String? = null
        fun save(day: LocalDate) = TrafficLog.saveIfChanged(day, { stored }) { stored = it }
        assertTrue(save(today))
        assertTrue(save(today.plusDays(1)))
        assertEquals("{}", stored)
        assertTrue(save(today))
        assertTrue(org.json.JSONObject(stored!!).has(boundary))
    }

    @Test fun failedWriteDoesNotAcknowledgeAnUnchangedSnapshot() {
        var stored: String? = null
        TrafficLog.add(today.toString(), 1, 2)
        try {
            TrafficLog.saveIfChanged(today, { stored }) { throw IllegalStateException("write failed") }
            fail("failure swallowed")
        } catch (_: IllegalStateException) {}
        assertTrue(TrafficLog.saveIfChanged(today, { stored }) { stored = it })
        assertFalse(TrafficLog.saveIfChanged(today, { stored }) { error("unchanged write") })
    }

}

class TrafficLimitTest {
    private val gb = 1024L * 1024 * 1024
    @Test fun levels() {
        assertEquals(0, TrafficLimit.level(100 * gb, 0)); assertEquals(0, TrafficLimit.level(0, 10)); assertEquals(0, TrafficLimit.level(8 * gb - 1, 10))
        assertEquals(80, TrafficLimit.level(8 * gb, 10)); assertEquals(80, TrafficLimit.level(10 * gb - 1, 10)); assertEquals(100, TrafficLimit.level(10 * gb, 10)); assertEquals(100, TrafficLimit.level(50 * gb, 10))
    }

    @Test fun largeLimitCannotOverflowThresholdCalculation() {
        val limit = Int.MAX_VALUE.toLong() * gb
        val threshold = limit - limit / 5
        assertEquals(0, TrafficLimit.level(threshold - 1, Int.MAX_VALUE))
        assertEquals(80, TrafficLimit.level(threshold, Int.MAX_VALUE))
        assertEquals(100, TrafficLimit.level(limit, Int.MAX_VALUE))
    }

    @Test fun warnsOncePerLevelPerMonth() {
        assertFalse(TrafficLimit.shouldWarn(0, "2026-10", null))
        assertTrue(TrafficLimit.shouldWarn(80, "2026-10", null))
        assertFalse("тот же уровень повторно не сообщаем", TrafficLimit.shouldWarn(80, "2026-10", "2026-10:80"))
        assertTrue("100 после 80 сообщаем", TrafficLimit.shouldWarn(100, "2026-10", "2026-10:80"))
        assertFalse(TrafficLimit.shouldWarn(100, "2026-10", "2026-10:100"))
        assertTrue("новый месяц — снова", TrafficLimit.shouldWarn(80, "2026-11", "2026-10:100"))
        assertTrue(TrafficLimit.shouldWarn(80, "2026-10", "мусор"))
    }

    @Test fun monthKey() = assertEquals("2026-03", TrafficLimit.monthKey(LocalDate.of(2026, 3, 9)))
}

class MemLimitTest {
    @Test fun env() {
        assertNull(MemLimit.env(0)); assertEquals("128MiB", MemLimit.env(1)); assertEquals("256MiB", MemLimit.env(2)); assertNull(MemLimit.env(9)); assertNull(MemLimit.env(-1))
    }
}
