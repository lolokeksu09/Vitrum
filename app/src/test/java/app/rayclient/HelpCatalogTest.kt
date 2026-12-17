package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class HelpCatalogTest {
    @Test fun preservesAllDefinitionsAndStableIds() {
        val expected = listOf("subscription", "xray", "protocols", "reality_tls", "transports", "bridge",
            "kill_switch", "split_tunnel", "profile", "dns", "geo", "latency", "head", "stability", "shield", "log")
        assertEquals(expected, HelpCatalog.topics.map { it.id })
        assertEquals(16, GLOSSARY.size)
        assertEquals(GLOSSARY, HelpCatalog.topics.map { it.term to it.text })
        assertTrue(HelpCatalog.topics.all { it.term.isNotBlank() && it.text.isNotBlank() })
        assertEquals(listOf(6, 3, 4, 3), HelpCategory.entries.map { group ->
            HelpCatalog.topics.count { it.category == group }
        })
    }

    @Test fun searchesTermsAndDefinitionsInBothLanguages() {
        val dns = HelpCatalog.topics.single { it.id == "dns" }
        val translations = mapOf(dns.term to "DNS and DoH", dns.text to "DNS resolves a website name")
        val translate: (String) -> String = { translations[it] ?: it }
        assertEquals(dns, HelpCatalog.search("DNS and DoH", translate).first())
        assertEquals(dns, HelpCatalog.search("DNS и DoH", translate).first())
        assertEquals(dns, HelpCatalog.search("website name", translate).single())
        assertEquals(dns, HelpCatalog.search("имя сайта", translate).single())
        assertEquals("kill_switch", HelpCatalog.search("KILL SWITCH", translate).first().id)
        assertTrue(HelpCatalog.search("unmatched-fixture", translate).isEmpty())
        assertEquals(HelpCatalog.topics, HelpCatalog.search("   ", translate))
    }

    @Test fun shieldHelpDescribesObservationsNotProtectionScore() {
        val shield = HelpCatalog.topics.single { it.id == "shield" }
        assertEquals(HelpCategory.PROTECTION, shield.category)
        assertEquals("Показывает результаты проверок настроек и сети и рекомендации. Это не оценка уровня защиты.", shield.text)
        assertEquals("shield", HelpCatalog.search("Щит приватности") { it }.first().id)
    }

    @Test fun disclosureTogglesOnlyOneId() {
        assertEquals("dns", HelpCatalog.toggle(null, "dns"))
        assertNull(HelpCatalog.toggle("dns", "dns"))
        assertEquals("geo", HelpCatalog.toggle("dns", "geo"))
    }
}
