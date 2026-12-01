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
            assertFalse(SettingsSearch.matches("рут", "", SettingsSearchKeywords.forPage(page)))
        }
    }

    @Test fun unrelatedTermsDoNotMatch() {
        assertFalse(SettingsSearch.matches("dns root", "Сеть и DNS", "DNS и трафик"))
        assertFalse(SettingsSearch.matches("vpn", "Оформление", "Тема"))
    }
}
