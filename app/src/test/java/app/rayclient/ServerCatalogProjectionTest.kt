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
        assertTrue(ui.hasServers)
    }

    @Test fun pingSortKeepsFailuresAtEndAndRankEvaluatesEachServerOnce() {
        val noFavs = source.copy(favorites = emptySet(), sort = CatalogSort.PING)
        assertEquals(listOf(nl.id, de.id), project(noFavs).groups.first().rows.map { it.server.id })
        val calls = mutableListOf<String>()
        val ranked = CatalogProjection.build(noFavs.copy(sort = CatalogSort.RATING), CatalogFilters(), true,
            { null }, { link, _ -> calls += link; if (link == de.link) 1.0 else 0.0 })
        assertEquals(3, calls.size)
        assertEquals(3, calls.distinct().size)
        assertEquals(de.id, ranked.groups.first().rows.first().server.id)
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
}
