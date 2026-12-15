package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class HealthTest {
    private val H = 3600_000L
    @Test fun startupRestorePreservesOrderedRowsAndStablySortsUnorderedLegacyRows() {
        val now = 2_000_000_000_000L
        try {
            Health.clear()
            val key = "0123456789abcdef"
            val sorted = """{"$key":[[${now - 2},1,80],[${now - 1},0,-1,4],[${now - 1},1,120,3],[$now,1,50]]}"""
            val unsorted = """{"$key":[[$now,1,50],[${now - 1},0,-1,4],[${now - 2},1,80],[${now - 1},1,120,3]]}"""
            Health.fromJson(sorted, now)
            assertEquals(sorted, Health.toJson())
            Health.fromJson(unsorted, now)
            assertEquals(sorted, Health.toJson())
            assertEquals(4, Health.count())
        } finally { Health.clear() }
    }

    @Test fun unchangedHistorySkipsRepeatedAtomicReplacements() {
        val directory = java.nio.file.Files.createTempDirectory("health-clean").toFile()
        val now = 2_000_000_000_000L
        try {
            Health.clear()
            Health.add("a", true, 80, now)
            val file = java.io.File(directory, "health.json")
            assertTrue(Health.saveIfChanged(file, now))
            val saved = file.readText()
            repeat(60) { assertFalse(Health.saveIfChanged(file, now + it)) }
            assertEquals(saved, file.readText())
            Health.add("a", false, 0, now + 60)
            assertTrue(Health.saveIfChanged(file, now + 60))
            assertEquals(Health.toJson(), file.readText())
            assertFalse(Health.saveIfChanged(file, now + 60))
        } finally { Health.clear(); directory.deleteRecursively() }
    }

    @Test fun retentionExpiryMakesPreviouslyCleanHistoryDirty() {
        val directory = java.nio.file.Files.createTempDirectory("health-retention").toFile()
        val now = 2_000_000_000_000L
        try {
            Health.clear()
            Health.add("old", true, 80, now)
            val file = java.io.File(directory, "health.json")
            assertTrue(Health.saveIfChanged(file, now))
            assertFalse(Health.saveIfChanged(file, now + 7 * 24 * H))
            assertTrue(Health.saveIfChanged(file, now + 7 * 24 * H + 1))
            assertEquals("{}", file.readText())
            assertFalse(Health.saveIfChanged(file, now + 7 * 24 * H + 1))
        } finally { Health.clear(); directory.deleteRecursively() }
    }

    @Test fun clearAndImportForceNewConfirmedWriteEvenWithoutNewProbe() {
        val directory = java.nio.file.Files.createTempDirectory("health-import").toFile()
        val now = 2_000_000_000_000L
        try {
            Health.clear()
            Health.add("a", true, 80, now)
            val file = java.io.File(directory, "health.json")
            assertTrue(Health.saveIfChanged(file, now))
            val saved = file.readText()
            Health.clear()
            assertTrue(Health.saveIfChanged(file, now))
            assertEquals("{}", file.readText())
            Health.fromJson(saved, now)
            assertTrue(Health.saveIfChanged(file, now))
            assertEquals(saved, file.readText())
            assertFalse(Health.saveIfChanged(file, now))
        } finally { Health.clear(); directory.deleteRecursively() }
    }

    @Test fun streamingSnapshotMatchesLegacySchemaAndRestoresHistory() {
        val now = 2_000_000_000_000L
        val directory = java.nio.file.Files.createTempDirectory("health-stream").toFile()
        try {
            Health.clear()
            val link = "synthetic://private"
            val key = java.security.MessageDigest.getInstance("SHA-256")
                .digest(link.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
            Health.add(link, true, 80, now - 2)
            Health.add(link, false, 0, now - 1, HealthMethod.GAME)
            Health.add(link, true, 120, now, HealthMethod.MONITOR)
            val target = java.io.File(directory, "health.json")
            Health.writeSnapshot(target)
            val expected = """{"$key":[[${now - 2},1,80],[${now - 1},0,-1,4],[$now,1,120,3]]}"""
            assertEquals(expected, target.readText())
            assertEquals(expected, Health.toJson())
            assertFalse(target.readText().contains(link))
            val rank = Health.rank(link, null, now)
            Health.clear()
            Health.fromJson(target.readText(), now)
            assertEquals(3, Health.count())
            assertEquals(rank, Health.rank(link, null, now), 1e-12)
            assertEquals(listOf(HealthMethod.UNKNOWN, HealthMethod.MONITOR, HealthMethod.GAME),
                Health.catalogStats(link, now)!!.methods.map { it.method })
        } finally { Health.clear(); directory.deleteRecursively() }
    }

    @Test fun largeStreamingSnapshotRemainsReadableWithExactSampleCount() {
        val now = 2_000_000_000_000L
        val directory = java.nio.file.Files.createTempDirectory("health-large").toFile()
        try {
            Health.clear()
            repeat(100) { server ->
                repeat(100) { i -> Health.add("synthetic-$server", i % 3 != 0, i, now - 100 + i,
                    HealthMethod.entries[i % HealthMethod.entries.size]) }
            }
            val target = java.io.File(directory, "health.json")
            Health.writeSnapshot(target)
            assertEquals(10_000, Health.count())
            val before = Health.rank("synthetic-99", 50, now)
            val json = target.readText()
            assertEquals(100, org.json.JSONObject(json).length())
            assertEquals(Health.toJson(), json)
            Health.clear()
            Health.fromJson(json, now)
            assertEquals(10_000, Health.count())
            assertEquals(before, Health.rank("synthetic-99", 50, now), 1e-12)
        } finally { Health.clear(); directory.deleteRecursively() }
    }

    @Test fun emptyHistoryWritesEmptyObjectAndCanReplacePreviousSnapshot() {
        val directory = java.nio.file.Files.createTempDirectory("health-empty").toFile()
        try {
            Health.clear()
            val target = java.io.File(directory, "health.json").apply { writeText("old") }
            Health.writeSnapshot(target)
            assertEquals("{}", target.readText())
            assertEquals("{}", Health.toJson())
        } finally { Health.clear(); directory.deleteRecursively() }
    }

    @Test fun comparisonWindowsUseRetainedSameMethodHistoryAndExcludeFuture() {
        Health.clear()
        val now = 2_000_000_000_000L
        try {
            Health.add("a", true, 10, now - 7 * 24 * H + 1, HealthMethod.HEAD)
            Health.add("a", true, 20, now - 24 * H, HealthMethod.HEAD)
            Health.add("a", false, 0, now, HealthMethod.HEAD)
            Health.add("a", true, 30, now, HealthMethod.GAME)
            Health.add("a", true, 1, now + 1, HealthMethod.HEAD)
            val day = Health.comparisonStats("a", CatalogHistoryPeriod.DAY, now)
            val week = Health.comparisonStats("a", CatalogHistoryPeriod.WEEK, now)
            assertEquals(2, day.first().count)
            assertEquals(1, day.first().successes)
            assertEquals(3, week.first().count)
            assertEquals(2, week.first().successes)
            assertEquals(HealthMethod.GAME, week.last().method)
            assertEquals(now, week.first().lastAt)
            assertEquals(2, Health.comparisonStats("a", CatalogHistoryPeriod.WEEK, now + 2).first().successes)
            // Exercise the exact inclusive boundary independently of retention pruning.
            val boundary = Sample(now - 7 * 24 * H, true, 10, HealthMethod.HEAD)
            assertEquals(1, CatalogComparison.summarize(listOf(boundary), CatalogHistoryPeriod.WEEK, now).single().count)
            assertTrue(CatalogComparison.summarize(listOf(boundary), CatalogHistoryPeriod.WEEK, now + 1).isEmpty())
        } finally { Health.clear() }
    }

    @Test fun comparisonP90NeedsTenSuccessesAndDoesNotIncludeFailures() {
        val now = 2_000_000_000_000L
        val samples = (1..10).map { Sample(now, true, it * 10, HealthMethod.HEAD) } +
            listOf(Sample(now, false, -1, HealthMethod.HEAD), Sample(now, true, -1, HealthMethod.HEAD))
        val row = CatalogComparison.summarize(samples, CatalogHistoryPeriod.DAY, now).single()
        assertEquals(11, row.count)
        assertEquals(10, row.successes)
        assertEquals(60, row.medianMs)
        assertEquals(90, row.p90Ms)
        assertNull(CatalogComparison.summarize(samples.take(9), CatalogHistoryPeriod.DAY, now).single().p90Ms)
        val failed = CatalogComparison.summarize(listOf(Sample(now, false, -1)), CatalogHistoryPeriod.DAY, now).single()
        assertNull(failed.medianMs)
        assertNull(failed.p90Ms)
    }

    @Test fun rating() {
        Health.clear()
        val now = 1_000_000_000_000L
        // A: стабильный (20 из 20), 150 мс. B: быстрый, но нестабильный (12 из 20), 70 мс. C: мало данных. D: всегда мёртвый.
        for (i in 0 until 20) { Health.add("A", true, 150, now - (20 - i) * H / 2, HealthMethod.HEAD); Health.add("B", i % 5 < 3, 70, now - (20 - i) * H / 2, HealthMethod.HEAD); Health.add("D", false, 0, now - (20 - i) * H / 2, HealthMethod.HEAD) }
        Health.add("C", true, 60, now - H, HealthMethod.HEAD)
        val a = Health.rank("A", null, now); val b = Health.rank("B", null, now); val c = Health.rank("C", null, now); val d = Health.rank("D", null, now)
        println("A=$a B=$b C=$c D=$d")
        assertTrue("стабильный выше быстрого, но нестабильного", a > b)
        assertTrue("мало данных не обгоняет стабильный", a > c)
        assertTrue("мёртвый хуже всех", d < b && d < c)
        val sa = Health.stats("A", now)!!
        assertEquals(1.0, sa.uptime, 1e-9); assertEquals(150, sa.medianMs); assertEquals(12, sa.dots.size)
        assertEquals(0.6, Health.stats("B", now)!!.uptime, 1e-9)
        assertNull(Health.stats("нет такого", now))
    }
    @Test fun sharedCatalogSummaryProducesSameRatingAsDirectHistory() {
        Health.clear()
        val now = 2_000_000_000_000L
        Health.add("known", true, 80, now - 2, HealthMethod.HEAD)
        Health.add("known", true, 120, now - 1, HealthMethod.GAME)
        Health.add("known", false, 0, now, HealthMethod.MONITOR)
        for (link in listOf("known", "missing")) {
            for (ping in listOf(null, -1, 0, 20, 800)) {
                assertEquals(Health.rank(link, ping, now),
                    Health.rankFromStats(Health.catalogStats(link, now), ping), 1e-12)
            }
        }
    }

    @Test fun expiredHistoryFromOtherServersIsPruned() {
        Health.clear()
        val now = 2_000_000_000_000L
        Health.add("old", true, 10, now - 8 * 24 * H)
        Health.add("new", true, 20, now)
        assertEquals(1, Health.count())
    }

    @Test fun malformedRestoreDoesNotDiscardCurrentHistory() {
        Health.clear()
        Health.add("keep", true, 10)
        try { Health.fromJson("not json"); fail("invalid JSON accepted") } catch (_: Exception) {}
        assertEquals(1, Health.count())
    }

    @Test fun globalServerLimitIsEnforced() {
        Health.clear()
        val now = 2_000_000_000_000L
        repeat(Health.SERVER_LIMIT + 10) { Health.add("server-$it", true, 10, now + it) }
        assertEquals(Health.SERVER_LIMIT, Health.count())
        assertNull(Health.stats("server-0", now + Health.SERVER_LIMIT))
        assertNotNull(Health.stats("server-${Health.SERVER_LIMIT + 9}", now + Health.SERVER_LIMIT + 10))
    }

    @Test fun methodHistorySurvivesPersistenceWithoutChangingAggregateRating() {
        Health.clear()
        val now = 2_000_000_000_000L
        Health.add("X", true, 100, now - 2, HealthMethod.HEAD)
        Health.add("X", false, 0, now - 1, HealthMethod.GAME)
        Health.add("X", true, 20, now, HealthMethod.GAME)
        Health.add("X", true, 50, now - 2 * 24 * H, HealthMethod.MONITOR)
        val rank = Health.rank("X", null, now)
        val json = Health.toJson()
        Health.clear()
        Health.fromJson(json, now)
        val stats = Health.catalogStats("X", now)!!
        assertEquals(3, stats.n)
        assertEquals(2.0 / 3, stats.uptime, 1e-9)
        assertEquals(rank, Health.rank("X", null, now), 1e-9)
        assertEquals(listOf(HealthMethod.HEAD, HealthMethod.GAME), stats.methods.map { it.method })
        val game = stats.methods.last()
        assertEquals(2, game.n)
        assertEquals(0.5, game.uptime, 1e-9)
        assertEquals(20, game.medianMs)
        assertEquals(now, game.lastAt)
        assertTrue(Health.stats("X", now)!!.methods.isEmpty())
    }

    @Test fun oldAndUnknownMethodIdsRemainUnknown() {
        Health.clear()
        val now = 2_000_000_000_000L
        Health.fromJson("""{"legacy://example":[[$now,1,100],[$now,0,-1,999]]}""", now)
        val stats = Health.catalogStats("legacy://example", now)!!
        assertEquals(HealthMethod.UNKNOWN, stats.methods.single().method)
        assertEquals(2, stats.methods.single().n)
        assertEquals(0.5, stats.methods.single().uptime, 1e-9)
        assertFalse(Health.toJson().contains("legacy://"))
    }

    @Test fun windowAndPersistence() {
        Health.clear()
        val now = 2_000_000_000_000L
        Health.add("X", false, 0, now - 30 * H)   // старше суток: в статистику не входит
        Health.add("X", true, 100, now - 2 * H); Health.add("X", true, 120, now - H); Health.add("X", true, 110, now)
        val st = Health.stats("X", now)!!
        assertEquals(3, st.n); assertEquals(110, st.medianMs)
        val json = Health.toJson(); Health.clear(); assertNull(Health.stats("X", now)); Health.fromJson(json)
        assertEquals(3, Health.stats("X", now)!!.n)
        for (i in 0 until 400) Health.add("Y", true, 10, now - 400 + i)   // кольцевой буфер ограничен
        assertTrue(Health.count() <= 4 + 200)
    }
    @Test fun rankOnlyPathMatchesFullSummaryAcrossWindowBoundaries() {
        Health.clear()
        val now = 2_000_000_000_000L
        try {
            for (n in 0..12) {
                val link = "synthetic-$n"
                repeat(n) { i ->
                    Health.add(link, i % 4 != 0, (i * 37) % 700,
                        now - (n - i) * 3 * H, HealthMethod.HEAD)
                }
                for (time in listOf(now - H, now, now + 24 * H + 1)) {
                    for (ping in listOf(null, -1, 0, 20, 500, 1000)) {
                        assertEquals(Health.rankFromStats(Health.stats(link, time), ping),
                            Health.rank(link, ping, time), 1e-12)
                    }
                }
            }
        } finally { Health.clear() }
    }

    @Test fun directHexEncodingPreservesPersistedHealthKey() {
        Health.clear()
        val now = 2_000_000_000_000L
        try {
            val link = "synthetic://тест"
            val expected = java.security.MessageDigest.getInstance("SHA-256")
                .digest(link.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
            Health.add(link, true, 80, now)
            val json = Health.toJson()
            assertTrue(org.json.JSONObject(json).has(expected))
            Health.clear()
            Health.fromJson(json, now)
            assertEquals(80, Health.stats(link, now)!!.medianMs)
        } finally { Health.clear() }
    }

    @Test fun catalogSummaryReusesUnchangedBucketUntilExactExpiry() {
        Health.clear()
        val now = 2_000_000_000_000L
        try {
            Health.add("a", true, 80, now - 24 * H, HealthMethod.HEAD)
            Health.add("a", false, 0, now, HealthMethod.GAME)
            val first = Health.catalogStats("a", now)!!
            assertEquals(2, first.n)
            assertSame(first, Health.catalogStats("a", now))
            Health.add("b", true, 50, now)
            assertSame(first, Health.catalogStats("a", now))
            val expired = Health.catalogStats("a", now + 1)!!
            assertEquals(1, expired.n)
            assertEquals(0.0, expired.uptime, 0.0)
            assertSame(expired, Health.catalogStats("a", now + 100))
        } finally { Health.clear() }
    }

    @Test fun catalogSummaryInvalidatesOnBucketWriteAndClear() {
        Health.clear()
        val now = 2_000_000_000_000L
        try {
            Health.add("a", true, 80, now)
            val first = Health.catalogStats("a", now)!!
            Health.add("a", false, 0, now)
            val next = Health.catalogStats("a", now)!!
            assertNotSame(first, next)
            assertEquals(2, next.n)
            assertEquals(0.5, next.uptime, 0.0)
            Health.clear()
            assertNull(Health.catalogStats("a", now))
        } finally { Health.clear() }
    }

    @Test fun catalogSummaryRecomputesWhenClockMovesBackwards() {
        Health.clear()
        val now = 2_000_000_000_000L
        try {
            Health.add("a", true, 100, now - 24 * H)
            assertNull(Health.catalogStats("a", now + 1))
            assertEquals(1, Health.catalogStats("a", now)!!.n)
        } finally { Health.clear() }
    }

    @Test fun catalogSummaryDoesNotSurviveHistoryRestore() {
        Health.clear()
        val now = 2_000_000_000_000L
        try {
            Health.add("a", true, 100, now)
            val saved = Health.toJson()
            Health.add("a", false, 0, now)
            assertEquals(2, Health.catalogStats("a", now)!!.n)
            Health.fromJson(saved, now)
            assertEquals(1, Health.catalogStats("a", now)!!.n)
        } finally { Health.clear() }
    }

    @Test fun catalogSummaryDoesNotSurviveHistoryEviction() {
        Health.clear()
        val now = 2_000_000_000_000L
        try {
            Health.add("old", true, 100, now - 24 * H)
            assertNotNull(Health.catalogStats("old", now))
            repeat(Health.SERVER_LIMIT) { Health.add("new-$it", true, 80, now + it) }
            assertNull(Health.catalogStats("old", now))
        } finally { Health.clear() }
    }

    @Test fun cachedCatalogStatsMatchesUncachedRatingAcrossRepeatedReads() {
        Health.clear()
        val now = 2_000_000_000_000L
        try {
            repeat(50) { i -> Health.add("a", i % 3 != 0, 40 + i, now - i * H / 2,
                HealthMethod.entries[i % HealthMethod.entries.size]) }
            for (time in listOf(now, now + H, now + 2 * H, now - H, now + 25 * H)) {
                val expected = Health.stats("a", time)
                repeat(3) {
                    val actual = Health.catalogStats("a", time)
                    assertEquals(expected?.n, actual?.n)
                    assertEquals(expected?.medianMs, actual?.medianMs)
                    assertEquals(expected?.dots, actual?.dots)
                    assertEquals(Health.rank("a", null, time), Health.rankFromStats(actual, null), 1e-12)
                }
            }
        } finally { Health.clear() }
    }
}
