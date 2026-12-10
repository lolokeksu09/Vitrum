package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class RoutingAppListPolicyTest {
    private val apps = listOf("Mail" to "test.mail", "Mail" to "test.other", "Browser" to "test.web")
    @Test fun searchesBothFieldsAndFiltersWithoutReordering() {
        assertEquals(apps.take(2), RoutingAppListPolicy.visible(apps, " MAIL "))
        assertEquals(listOf(apps[2]), RoutingAppListPolicy.visible(apps, "test.web"))
        assertEquals(listOf(apps[1]), RoutingAppListPolicy.visible(apps, "mail", setOf("test.other", "missing")))
        assertTrue(RoutingAppListPolicy.visible(apps, "", emptySet()).isEmpty())
        assertEquals(apps, RoutingAppListPolicy.visible(apps, ""))
    }
    @Test fun revealsIdsForAmbiguityOrPackageSearch() {
        val duplicates = RoutingAppListPolicy.duplicateNames(apps)
        assertEquals(setOf("mail"), duplicates)
        assertTrue(RoutingAppListPolicy.showPackage("Mail", "test.mail", duplicates, "", false))
        assertFalse(RoutingAppListPolicy.showPackage("Browser", "test.web", duplicates, "", false))
        assertTrue(RoutingAppListPolicy.showPackage("Browser", "test.web", duplicates, "test.web", false))
        assertTrue(RoutingAppListPolicy.showPackage("Browser", "test.web", duplicates, "", true))
    }
}
