package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class ServerCatalogProjectionTest {
    private val de = Server("de", "🇩🇪 Frankfurt", "de-link", "sub")
    private val nl = Server("nl", "🇳🇱 Amsterdam", "nl-link", "sub")
    private val manual = Server("manual", "Manual", "manual-link", null)
    private val empty = Sub("empty", "https://example.com/empty", "Empty", 0)
    private val source = CatalogSource(listOf(de, nl, manual),
        listOf(Sub("sub", "https://example.com/sub", "Subscription", 0), empty),
        setOf(de.link), nl.id, mapOf(de.id to 90, nl.id to 30, manual.id to -1), emptyMap(),
        CatalogSort.DEFAULT, 0, 0, false, false, false)
    private fun project(input: CatalogSource = source, filters: CatalogFilters = CatalogFilters(), online: Boolean = true) =
        CatalogProjection.build(input, filters, online, { null }, { _, _ -> 0.5 })

    @Test fun typeFiltersAndComparisonRetainAllSources() {
        val auto = Server("auto", "Auto", "vitrum-auto://sub/auto", "sub")
        val data = source.copy(servers = source.servers + auto)
        val filtered = project(data, CatalogFilters(type = CatalogType.AUTO))
        assertTrue(filtered.hasAuto)
        assertEquals(listOf("auto"), filtered.groups.single().rows.map { it.server.id })
        assertEquals(1, filtered.groups.single().autoCount)
        assertEquals(3, filtered.groups.single().count)
        assertTrue(filtered.manual.isEmpty())
        assertEquals(4, filtered.comparisonRows.size)
        assertEquals(3, project(data, CatalogFilters(type = CatalogType.ORDINARY)).let { it.favorites.size + it.manual.size + it.groups.sumOf { g -> g.rows.size } })
        assertTrue(CatalogGroupPolicy.filtered(CatalogFilters(type = CatalogType.AUTO)))
    }

    @Test fun comparisonKeepsMethodBreakdownWithFilteredServer() {
        val method = MethodStat(HealthMethod.HEAD, 3, 1.0, 40, 1000)
        val ui = CatalogProjection.build(source, CatalogFilters(query = "Frankfurt"), true,
            { link -> if (link == nl.link) Stat(3, 1.0, 40, listOf(true), listOf(method)) else null },
            { _, _ -> 0.5 })
        assertEquals(listOf(method), ui.comparisonRows.single { it.server.id == nl.id }.methodStats)
        assertTrue(ui.favorites.single().methodStats.isEmpty())
    }

    @Test fun historyComparisonRetainsOnlyCurrentSelectionAndReadsEachLinkOnce() {
        val duplicate = Server("duplicate", "Duplicate", de.link, null)
        val data = source.copy(servers = source.servers + duplicate)
        val reads = mutableListOf<String>()
        val snapshot = CatalogComparison.history(data, listOf("missing", de.id, duplicate.id, nl.id),
            CatalogHistoryPeriod.WEEK, 123L, { link, period, time ->
                reads += link
                assertEquals(CatalogHistoryPeriod.WEEK, period)
                assertEquals(123L, time)
                emptyList()
            })
        assertEquals(listOf(de.id, duplicate.id, nl.id), snapshot.rows.map { it.id })
        assertEquals(listOf(de.link, nl.link), reads)
        assertEquals(90, snapshot.rows.first().ping)
        assertEquals(listOf(de.id, nl.id), CatalogComparison.retain(listOf(de.id, "missing", de.id, nl.id), setOf(de.id, nl.id)))
    }

    @Test fun comparisonCancellationStopsBeforeAdditionalReads() {
        var reads = 0
        val error = runCatching {
            CatalogComparison.history(source, listOf(de.id, nl.id), CatalogHistoryPeriod.DAY, 123L,
                { _, _, _ -> reads++; emptyList() }, checkActive = {
                    if (reads > 0) throw java.util.concurrent.CancellationException()
                })
        }.exceptionOrNull()
        assertTrue(error is java.util.concurrent.CancellationException)
        assertEquals(1, reads)
    }

    @Test fun comparisonSelectionIsBoundedAndToggleable() {
        val ids = (1..5).fold(emptyList<String>()) { a, n -> CatalogComparison.toggle(a, n.toString()) }
        assertEquals(listOf("1", "2", "3", "4"), ids)
        assertEquals(listOf("1", "3", "4"), CatalogComparison.toggle(ids, "2"))
    }

    @Test fun favoritesAreNotDuplicatedAndSubscriptionRemainsManageable() {
        val ui = project()
        assertEquals(listOf(de.id), ui.favorites.map { it.server.id })
        assertEquals(listOf(manual.id), ui.manual.map { it.server.id })
        assertEquals(listOf(nl.id), ui.groups.first().rows.map { it.server.id })
        assertEquals(2, ui.groups.first().count)
        assertEquals(empty.id, ui.groups.last().subscription.id)
        assertTrue(ui.groups.last().rows.isEmpty())
        assertTrue(ui.groups.first().rows.single().selected)
    }

    @Test fun countrySearchAndFavoritesComposeWithoutFalseEmptyState() {
        val ui = project(filters = CatalogFilters("frank", "DE", true))
        assertEquals(de.id, ui.favorites.single().server.id)
        assertTrue(ui.groups.isEmpty())
        assertFalse(ui.filteredEmpty)
        assertTrue(project(filters = CatalogFilters("Amsterdam", "DE", true)).filteredEmpty)
    }

    @Test fun unavailableCountryFilterFallsBackWithoutDroppingServers() {
        val ui = project(filters = CatalogFilters(country = "US"))
        assertEquals("", ui.effectiveCountry)
        assertFalse(ui.filteredEmpty)
        assertEquals(ui.geography.total, ui.visibleCount)
        assertTrue(ui.hasServers)
    }

    @Test fun pingSortKeepsFailuresAtEndAndRankEvaluatesEachServerOnce() {
        val noFavs = source.copy(favorites = emptySet(), sort = CatalogSort.PING)
        assertEquals(listOf(nl.id, de.id), project(noFavs).groups.first().rows.map { it.server.id })
        val calls = mutableListOf<Int?>()
        val ranked = CatalogProjection.build(noFavs.copy(sort = CatalogSort.RATING), CatalogFilters(), true,
            { link -> if (link == de.link) Stat(3, 1.0, 40, emptyList()) else null },
            { stat, ping -> calls += ping; if (stat != null) 1.0 else 0.0 })
        assertEquals(3, calls.size)
        assertTrue(calls.all { it == null }) // Untyped/stale catalog pings must not enter rating.
        assertEquals(de.id, ranked.groups.first().rows.first().server.id)
    }

    @Test fun rowsShareOneHistoryLookupPerUniqueLinkIncludingMissingHistory() {
        val duplicateLink = Server("duplicate", "Duplicate", de.link, null)
        val calls = mutableListOf<String>()
        val data = source.copy(servers = source.servers + duplicateLink, sort = CatalogSort.RATING)
        val ui = CatalogProjection.build(data, CatalogFilters(), true, { link ->
            calls += link
            if (link == de.link) Stat(3, 1.0, 40, emptyList()) else null
        })
        assertEquals(source.servers.map { it.link }.toSet(), calls.toSet())
        assertEquals(3, calls.size)
        val displayed = ui.favorites + ui.manual + ui.groups.flatMap { it.rows }
        assertEquals(4, displayed.size)
        displayed.forEach { row ->
            assertSame(row, ui.comparisonRows.single { it.server.id == row.server.id })
        }
        assertEquals(data.servers.map { it.id }, ui.comparisonRows.map { it.server.id })
    }

    @Test fun cancelledProjectionStopsBeforeFurtherHistoryReads() {
        var calls = 0
        val error = runCatching {
            CatalogProjection.build(source, CatalogFilters(), true, { calls++; null },
                checkActive = { if (calls == 1) throw java.util.concurrent.CancellationException() })
        }.exceptionOrNull()
        assertTrue(error is java.util.concurrent.CancellationException)
        assertEquals(1, calls)
    }

    @Test fun successiveProjectionsReuseOnlyUnchangedRows() {
        val first = project()
        val next = CatalogProjection.build(source.copy(pings = source.pings + (nl.id to 42)),
            CatalogFilters(query = "Amsterdam"), true, { null }, previousRows = first.comparisonRows)
        val old = first.comparisonRows.associateBy { it.server.id }
        val current = next.comparisonRows.associateBy { it.server.id }
        assertSame(old.getValue(de.id), current.getValue(de.id))
        assertSame(old.getValue(manual.id), current.getValue(manual.id))
        assertNotSame(old.getValue(nl.id), current.getValue(nl.id))
        assertEquals(42, current.getValue(nl.id).ping)
        assertSame(current.getValue(nl.id), next.groups.single().rows.single())
    }

    @Test fun rowReuseNeverKeepsRemovedServersOrReplacedLinksAndStats() {
        val first = project()
        val changed = de.copy(link = "replacement-link")
        val next = CatalogProjection.build(source.copy(servers = listOf(changed, nl)),
            CatalogFilters(), true, { link -> if (link == nl.link) Stat(3, 1.0, 40, emptyList()) else null },
            previousRows = first.comparisonRows)
        assertEquals(listOf(de.id, nl.id), next.comparisonRows.map { it.server.id })
        assertEquals(changed.link, next.comparisonRows.first().server.link)
        assertNotSame(first.comparisonRows.first(), next.comparisonRows.first())
        assertNotSame(first.comparisonRows[1], next.comparisonRows[1])
        assertEquals(3, next.comparisonRows[1].sampleCount)
    }

    @Test fun offlineCatalogStillShowsCachedServersAndEmptySubscription() {
        val ui = project(online = false)
        assertFalse(ui.internetAvailable)
        assertTrue(ui.hasServers)
        assertEquals(2, ui.groups.size)
        val emptyCatalog = project(source.copy(servers = emptyList()), online = false)
        assertFalse(emptyCatalog.hasServers)
        assertTrue(emptyCatalog.hasSubscriptions)
        assertEquals(2, emptyCatalog.groups.size)
        assertFalse(emptyCatalog.filteredEmpty)
    }

    @Test fun atlasUsesEntireCatalogWithoutInventingLocationsOrMeasurements() {
        val unknown = Server("unknown", "🇿🇿 Unknown", "unknown-link", null)
        val ui = project(source.copy(servers = source.servers + unknown),
            CatalogFilters(query = "Frankfurt"))
        assertEquals(4, ui.geography.total)
        assertEquals(2, ui.geography.unmapped)
        assertEquals(CatalogCountry("DE", 1, 1, 90, false),
            ui.geography.countries.single { it.code == "DE" })
        assertEquals(CatalogCountry("NL", 1, 1, 30, true),
            ui.geography.countries.single { it.code == "NL" })
        assertNull(ui.geography.countries.single { it.code == "ZZ" }.bestLastPing)
    }

    @Test fun singleCountryCanBeSelectedWithoutLosingUnflaggedServersFromAll() {
        val data = source.copy(servers = listOf(de, manual))
        val filtered = project(data, CatalogFilters(country = "DE"))
        assertEquals("DE", filtered.effectiveCountry)
        assertEquals(listOf(de.id), filtered.favorites.map { it.server.id })
        assertEquals(1, filtered.visibleCount)
        assertTrue(filtered.manual.isEmpty())
        assertEquals(listOf(manual.id), project(data).manual.map { it.server.id })
    }

    @Test fun metadataPassPreservesCountryAndAutoCountsWhileFiltering() {
        val auto = Server("auto", "🇩🇪 Auto", "vitrum-auto://sub/auto", "sub")
        val data = source.copy(servers = source.servers + auto)
        val ui = project(data, CatalogFilters(country = "DE", type = CatalogType.AUTO))
        assertEquals(listOf("DE" to 2, "NL" to 1), ui.countries)
        assertEquals(3, ui.subscriptionCounts["sub"])
        assertEquals(1, ui.groups.single().autoCount)
        assertEquals(listOf(auto.id), ui.groups.single().rows.map { it.server.id })
        assertEquals(4, ui.comparisonRows.size)
    }

    @Test fun cancellationCanStopMetadataScanBeforeAnyHistoryLookup() {
        var checks = 0
        var reads = 0
        val error = runCatching {
            CatalogProjection.build(source, CatalogFilters(), true, { reads++; null },
                checkActive = { if (++checks == 2) throw java.util.concurrent.CancellationException() })
        }.exceptionOrNull()
        assertTrue(error is java.util.concurrent.CancellationException)
        assertEquals(0, reads)
    }

    @Test fun filterEditsReuseStaticAndGeographicMetadataButReadFreshHistory() {
        var flagReads = 0
        var historyReads = 0
        val cache = CatalogMetadataCache { name -> flagReads++; Countries.flagCode(name) }
        fun build(query: String, online: Boolean = true) = CatalogProjection.build(
            source, CatalogFilters(query = query), online,
            { historyReads++; null }, metadataCache = cache)
        val first = build("")
        val second = build("Frank")
        val third = build("", false)
        assertSame(first.geography, second.geography)
        assertSame(first.geography, third.geography)
        assertSame(first.subscriptionCounts, second.subscriptionCounts)
        assertEquals(3, flagReads)
        assertEquals(9, historyReads)
        assertEquals(listOf(de.id), second.favorites.map { it.server.id })
        assertFalse(third.internetAvailable)
        assertEquals(project(filters = CatalogFilters(query = "Frank")), second)
    }

    @Test fun pingAndSelectionChangeGeographyWithoutRedecodingFlags() {
        var flagReads = 0
        val cache = CatalogMetadataCache { name -> flagReads++; Countries.flagCode(name) }
        val first = cache.get(source)
        val changed = source.copy(pings = source.pings + (de.id to 15), selectedId = de.id)
        val second = cache.get(changed)
        assertNotSame(first.geography, second.geography)
        assertSame(first.flags, second.flags)
        assertEquals(3, flagReads)
        assertEquals(CatalogCountry("DE", 1, 1, 15, true), second.geography.countries.single { it.code == "DE" })
        assertFalse(second.geography.countries.single { it.code == "NL" }.hasSelected)
        assertEquals(CatalogMetadataCache().get(changed), second)
    }

    @Test fun replacedNamesRemovedServersAndAutoMembershipInvalidateMetadata() {
        val cache = CatalogMetadataCache()
        cache.get(source)
        val changed = source.copy(servers = listOf(de.copy(name = "🇫🇷 Paris"), nl.copy(subId = null),
            Server("auto", "🇩🇪 Auto", "vitrum-auto://sub/auto", "sub")))
        val next = cache.get(changed)
        assertFalse(manual.id in next.flags)
        assertEquals("FR", next.flags[de.id])
        assertEquals(2, next.counts["sub"])
        assertEquals(1, next.autoCounts["sub"])
        assertTrue(next.hasAuto)
        assertEquals(CatalogMetadataCache().get(changed), next)
        assertEquals(0, cache.get(changed.copy(servers = emptyList())).geography.total)
    }

    @Test fun cancelledMetadataRebuildKeepsOnlyPreviousCompleteEntry() {
        val cache = CatalogMetadataCache()
        val first = cache.get(source)
        val changed = source.copy(servers = source.servers + Server("other", "Other", "other-link", null))
        var checks = 0
        val failure = runCatching { cache.get(changed) {
            if (++checks == 3) throw java.util.concurrent.CancellationException()
        } }.exceptionOrNull()
        assertTrue(failure is java.util.concurrent.CancellationException)
        assertSame(first, cache.get(source))
        assertEquals(CatalogMetadataCache().get(changed), cache.get(changed))
    }

    @Test fun syntheticThousandServerSearchAvoidsRepeatedFlagParsing() {
        val big = source.copy(servers = (0 until 1000).map { i ->
            Server("synthetic-$i", "🇩🇪 Synthetic $i", "fixture-$i", null)
        }, favorites = emptySet(), pings = emptyMap(), selectedId = null)
        var baselineReads = 0
        var optimizedReads = 0
        val shared = CatalogMetadataCache { name -> optimizedReads++; Countries.flagCode(name) }
        for (query in listOf("") + (0 until 20).map { "Synthetic $it" }) {
            val filters = CatalogFilters(query = query)
            val baseline = CatalogProjection.build(big, filters, true, { null },
                metadataCache = CatalogMetadataCache { name -> baselineReads++; Countries.flagCode(name) })
            val optimized = CatalogProjection.build(big, filters, true, { null }, metadataCache = shared)
            assertEquals(baseline, optimized)
        }
        assertEquals(21000, baselineReads)
        assertEquals(1000, optimizedReads)
    }

    @Test fun comparisonWithoutSelectionsNeverReadsCatalog() {
        val unread = object : AbstractList<CatalogRow>() {
            override val size: Int get() = error("Unexpected catalog traversal")
            override fun get(index: Int): CatalogRow = error("Unexpected catalog access")
        }
        assertEquals(emptyList<String>(), CatalogComparison.retainRows(emptyList(), unread))
    }

    @Test fun comparisonStopsOnceAllRequestedRowsFoundAndPreservesOrder() {
        val rows = project().comparisonRows
        var reads = 0
        val prefix = object : AbstractList<CatalogRow>() {
            override val size = rows.size
            override fun get(index: Int): CatalogRow {
                reads++
                return rows[index]
            }
        }
        assertEquals(listOf(nl.id, de.id), CatalogComparison.retainRows(listOf(nl.id, de.id, nl.id), prefix))
        assertEquals(2, reads)
        assertEquals(listOf(nl.id), CatalogComparison.retainRows(listOf("missing", nl.id), rows))
    }

    @Test fun favoriteOnlySubscriptionIsRetainedButItsRowsAreNotDuplicated() {
        val allFavorite = source.copy(favorites = setOf(de.link, nl.link, manual.link))
        val ui = project(allFavorite)
        assertEquals(listOf(de.id, nl.id, manual.id), ui.favorites.map { it.server.id })
        assertTrue(ui.manual.isEmpty())
        assertEquals(listOf("sub", empty.id), ui.groups.map { it.subscription.id })
        assertTrue(ui.groups.all { it.rows.isEmpty() })
        val filtered = project(allFavorite, CatalogFilters(query = "Frankfurt"))
        assertEquals(listOf(de.id), filtered.favorites.map { it.server.id })
        assertEquals("sub", filtered.groups.single().subscription.id)
        assertTrue(filtered.groups.single().rows.isEmpty())
        assertTrue(project(allFavorite, CatalogFilters(favoritesOnly = true)).groups.isEmpty())
    }

    @Test fun rowReuseChecksEveryChangedPresentationField() {
        val method = MethodStat(HealthMethod.HEAD, 3, 1.0, 40, 1000)
        val old = CatalogProjection.build(source, CatalogFilters(), true,
            { Stat(3, 1.0, 40, emptyList(), listOf(method)) })
        fun changed(input: CatalogSource = source, health: Stat = Stat(3, 1.0, 40, emptyList(), listOf(method))) {
            val next = CatalogProjection.build(input, CatalogFilters(), true, { health }, previousRows = old.comparisonRows)
            val cold = CatalogProjection.build(input, CatalogFilters(), true, { health })
            assertEquals(cold, next)
            assertNotSame(old.comparisonRows.first(), next.comparisonRows.first())
        }
        changed(source.copy(servers = listOf(de.copy(name = "Renamed"), nl, manual)))
        changed(source.copy(selectedId = de.id))
        changed(source.copy(favorites = emptySet()))
        changed(source.copy(subscriptions = listOf(source.subscriptions.first().copy(name = "Renamed"), empty)))
        changed(source.copy(pings = source.pings + (de.id to 42)))
        changed(source.copy(pingNotes = mapOf(de.id to "changed")))
        changed(health = Stat(4, 1.0, 40, emptyList(), listOf(method)))
        changed(health = Stat(3, .5, 40, emptyList(), listOf(method)))
        changed(health = Stat(3, 1.0, 55, emptyList(), listOf(method)))
        changed(health = Stat(3, 1.0, 40, emptyList(), emptyList()))
    }

    @Test fun thousandServerProjectionsReuseUnchangedRowsWhileKeepingHistoryFresh() {
        val big = source.copy(servers = (0 until 1000).map { i ->
            Server("synthetic-$i", "Synthetic $i", "fixture-$i", null)
        }, favorites = emptySet(), pings = emptyMap(), selectedId = null)
        var reads = 0
        val metadata = CatalogMetadataCache()
        val first = CatalogProjection.build(big, CatalogFilters(), true,
            { reads++; null }, metadataCache = metadata)
        val second = CatalogProjection.build(big.copy(pings = mapOf("synthetic-10" to 10)),
            CatalogFilters(query = "Synthetic 10"), true, { reads++; null },
            previousRows = first.comparisonRows, metadataCache = metadata)
        assertEquals(2000, reads)
        assertEquals(999, first.comparisonRows.zip(second.comparisonRows).count { (a, b) -> a === b })
        assertEquals(10, second.comparisonRows[10].ping)
        assertEquals(second.comparisonRows.filter { it.server.name.contains("Synthetic 10") }, second.manual)
    }

    @Test fun ratingIgnoresUntypedPingsAndAutoPlanHistory() {
        val now = 2_000_000_000_000L
        val auto = Server("auto", "Auto", "vitrum-auto://sub/auto", "sub")
        val evidence = ServerRatingPolicy.evaluate(List(12) { Sample(now, true, 150, HealthMethod.HEAD) }, now)
        val input = source.copy(servers = listOf(nl, auto, de), favorites = emptySet(),
            sort = CatalogSort.RATING, pings = mapOf(nl.id to 1, auto.id to 1, de.id to 500))
        val ui = CatalogProjection.build(input, CatalogFilters(), true, { link ->
            if (link == de.link || link == auto.link) Stat(12, 1.0, 150, emptyList(), rating = evidence) else null
        })
        assertEquals(listOf(de.id, nl.id, auto.id), ui.groups.single { it.subscription.id == "sub" }.rows.map { it.server.id })
        assertEquals(evidence, ui.comparisonRows.single { it.server.id == de.id }.rating)
        assertNull(ui.comparisonRows.single { it.server.id == auto.id }.rating)
        assertNull(ui.comparisonRows.single { it.server.id == nl.id }.rating)
    }
}
