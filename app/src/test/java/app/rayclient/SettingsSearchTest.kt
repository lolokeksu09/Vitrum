package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class SettingsSearchTest {
    @Test fun emptySearchShowsEverySection() {
        assertTrue(SettingsSearch.matches(" ", "Сеть и DNS", "Трафик, замер задержки"))
    }

    @Test fun matchesCaseInsensitiveAcrossTitleAndDescription() {
        assertTrue(SettingsSearch.matches("DNS трафик", "Сеть и DNS", "Трафик и замер задержки"))
        assertTrue(SettingsSearch.matches("килл", "Защита", "Килл свитч и журнал"))
    }

    @Test fun russianSettingAliasesAreSearchable() {
        assertTrue(SettingsSearch.matches("блокировка приложения", "Защита", "Kill switch, приватные уведомления, блокировка приложения"))
        assertTrue(SettingsSearch.matches("автозапуск", "Подключение", "Запуск, подписки, автозапуск"))
        assertTrue(SettingsSearch.matches("фрагментация mtu", "Сеть и DNS", "DNS, фрагментация, MTU"))
    }

    @Test fun removedPrivilegeSettingsAreNotSearchable() {
        listOf("protect", "routes", "connect", "auto", "network", "look", "service",
            "traffic", "diagnostics", "help", "about").forEach { page ->
            assertFalse(SettingsSearch.matches("root", "", SettingsSearchKeywords.forPage(page)))
            assertFalse(page, SettingsSearch.matches("рут-доступ", "", SettingsSearchKeywords.forPage(page)))
            assertFalse(page, SettingsSearch.matches("рут функции", "", SettingsSearchKeywords.forPage(page)))
        }
    }

    @Test fun partialRoutingSearchStillWorks() {
        assertTrue(SettingsSearch.matches("рут", "", SettingsSearchKeywords.forPage("routes")))
        assertTrue(SettingsSearch.matches("маршрут", "", SettingsSearchKeywords.forPage("routes")))
    }

    @Test fun catalogKeepsEveryLegacyIdAndOneDataPage() {
        val ids = SettingsDestination.entries.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        assertEquals(setOf("protect", "routes", "connect", "auto", "network", "look", "service",
            "traffic", "diagnostics", "help", "about", "data"), ids.toSet())
        assertNull(SettingsCatalog.resolve("unknown"))
        assertNull(SettingsCatalog.resolve(null))
        assertTrue(SettingsGroup.entries.all { group -> SettingsDestination.entries.any { it.group == group } })
    }

    @Test fun catalogRanksTitlesAndRetainsAliases() {
        val translate: (String) -> String = { if (it == "Сеть и DNS") "Network and DNS" else it }
        assertEquals(SettingsDestination.NETWORK, SettingsCatalog.search("network and dns", translate).first())
        assertEquals(SettingsDestination.NETWORK, SettingsCatalog.search("сеть и dns", translate).first())
        assertEquals(SettingsDestination.DATA, SettingsCatalog.search("backup restore", translate).first())
        assertEquals(SettingsDestination.DATA, SettingsCatalog.search("резервная копия", translate).first())
        assertTrue(SettingsCatalog.search("unmatched-fixture", translate).isEmpty())
        assertEquals(SettingsDestination.entries.toList(), SettingsCatalog.search(" ", translate))
    }

    @Test fun unrelatedTermsDoNotMatch() {
        assertFalse(SettingsSearch.matches("dns root", "Сеть и DNS", "DNS и трафик"))
        assertFalse(SettingsSearch.matches("vpn", "Оформление", "Тема"))
    }
}
