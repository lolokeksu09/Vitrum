package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class RootNavigationPolicyTest {
    private val hub = RootNavigationState(RootTabs.SETTINGS)

    @Test fun backPopsNestedPageThenParentThenSearchThenHome() {
        val searched = RootTabs.searchSettings(hub, "privacy")
        val protection = RootTabs.openSettings(searched, SettingsDestination.PROTECT)
        val data = RootTabs.openSettings(protection, SettingsDestination.DATA)
        assertTrue(data.settings.fromProtection)
        assertEquals(data, RootTabs.openSettings(data, SettingsDestination.DATA))
        assertEquals(data, RootTabs.openSettings(data, SettingsDestination.NETWORK))
        assertEquals(protection, RootTabs.openSettings(protection, SettingsDestination.CONNECT))
        assertEquals(protection, RootTabs.back(data))
        assertEquals(searched, RootTabs.back(protection))
        val cleared = RootTabs.back(searched)
        assertEquals("", cleared.settings.query)
        assertNull(cleared.settings.destination)
        assertEquals(searched.settings.queryRevision + 1, cleared.settings.queryRevision)
        assertEquals(RootTabs.HOME, RootTabs.back(cleared).tab)
    }

    @Test fun tabSwitchPreservesSettingsAndClosesSheet() {
        val data = RootTabs.openSettings(RootTabs.searchSettings(hub, "backup"), SettingsDestination.DATA)
        assertFalse(data.settings.fromProtection)
        for (tab in RootTabs.order) {
            val next = RootTabs.select(data.copy(servers = true), tab)
            assertEquals(tab, next.tab)
            assertFalse(next.servers)
            assertEquals(data.settings, next.settings)
            assertEquals(data, RootTabs.select(next, RootTabs.SETTINGS))
        }
    }

    @Test fun sheetBackHasPriorityAndLateSettingsEventsAreIgnored() {
        val page = RootTabs.openSettings(hub, SettingsDestination.PROTECT)
        val sheet = page.copy(servers = true)
        assertEquals(page, RootTabs.back(sheet))
        assertEquals(sheet, RootTabs.openSettings(sheet, SettingsDestination.DATA))
        assertEquals(sheet, RootTabs.searchSettings(sheet, "late"))
        val home = RootTabs.select(page, RootTabs.HOME)
        assertEquals(home, RootTabs.openSettings(home, SettingsDestination.DATA))
        assertEquals(home, RootTabs.searchSettings(home, "late"))
        assertEquals(page, RootTabs.searchSettings(page, "late"))
    }

    @Test fun restoreAcceptsOnlyKnownRoutesAndNeverRestoresQueryOrOverlay() {
        for (tab in RootTabs.order) for (destination in SettingsDestination.entries) {
            val restored = RootNavigationState.restore(tab, destination.id, true)
            assertEquals(tab, restored.tab)
            assertEquals(destination, restored.settings.destination)
            assertEquals(destination == SettingsDestination.DATA, restored.settings.fromProtection)
            assertEquals("", restored.settings.query)
            assertFalse(restored.servers)
        }
        assertEquals(RootNavigationState(), RootNavigationState.restore(-1, "unknown", true))
    }

    @Test fun repeatedQueryIsIdempotentAndBackAdmissionMatchesRoot() {
        val searched = RootTabs.searchSettings(hub, "dns")
        assertEquals(searched, RootTabs.searchSettings(searched, "dns"))
        assertEquals(1, searched.settings.queryRevision)
        assertFalse(RootTabs.handlesBack(RootNavigationState()))
        assertTrue(RootTabs.handlesBack(RootNavigationState(servers = true)))
        for (tab in RootTabs.order.filter { it != RootTabs.HOME }) {
            assertTrue(RootTabs.handlesBack(RootNavigationState(tab)))
        }
    }
}
