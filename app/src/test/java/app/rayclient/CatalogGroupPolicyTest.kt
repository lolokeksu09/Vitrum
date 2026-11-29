package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class CatalogGroupPolicyTest {
    @Test fun collapseIsPerSubscriptionAndReversible() {
        val collapsed = CatalogGroupPolicy.toggle("a", emptySet(), CatalogFilters())
        assertFalse(CatalogGroupPolicy.expanded("a", collapsed, CatalogFilters()))
        assertTrue(CatalogGroupPolicy.expanded("b", collapsed, CatalogFilters()))
        assertTrue(CatalogGroupPolicy.toggle("a", collapsed, CatalogFilters()).isEmpty())
    }
    @Test fun searchAlwaysRevealsMatchingServersWithoutLosingCollapsePreference() {
        val collapsed = setOf("a")
        for (filters in listOf(CatalogFilters(query = "Frankfurt"), CatalogFilters(country = "DE"), CatalogFilters(favoritesOnly = true))) {
            assertTrue(CatalogGroupPolicy.expanded("a", collapsed, filters))
            assertEquals(collapsed, CatalogGroupPolicy.toggle("a", collapsed, filters))
        }
        assertFalse(CatalogGroupPolicy.expanded("a", collapsed, CatalogFilters()))
    }
}
