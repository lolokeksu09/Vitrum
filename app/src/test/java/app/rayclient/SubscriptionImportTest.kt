package app.rayclient

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class SubscriptionImportTest {
    @Test fun duplicateLinksAreParsedOnceInFirstSeenOrder() {
        val a = "vless://synthetic-a"
        val b = "ss://synthetic-b"
        val invalid = "trojan://synthetic-invalid"
        val calls = mutableListOf<String>()
        val parsed = SubscriptionImport.parse(
            listOf(a, "#comment", "  $a  ", invalid, invalid, b, a).joinToString("\n"), { true }) {
            calls += it
            if (it == invalid) error("invalid fixture")
            "name"
        }
        assertEquals(listOf(a, invalid, b), calls)
        assertEquals(listOf(a, b), parsed.map { it.link })
    }

    @Test fun materializationUsesCurrentIdentityAndDoesNotReuseOtherSubscriptionIds() {
        val a = "vless://synthetic-a"
        val b = "ss://synthetic-b"
        val candidates = listOf(SubscriptionCandidate(a, "new A"), SubscriptionCandidate(b, "B"))
        val live = listOf(Server("current", "old A", a, "sub"), Server("other", "B", b, "other-sub"))
        var allocated = 0
        val rows = SubscriptionImport.materialize(candidates, live, "sub") { "new-${++allocated}" }
        assertEquals(listOf("current", "new-1"), rows.map { it.id })
        assertEquals(listOf("new A", "B"), rows.map { it.name })
        assertEquals(1, allocated)
    }

    @Test fun cancelledParsingDoesNotReturnPartialCatalog() {
        var calls = 0
        try {
            SubscriptionImport.parse("vless://a\nss://b", { calls == 0 }) { calls++; "name" }
            fail("cancelled catalog returned")
        } catch (_: CancellationException) {}
        assertEquals(1, calls)
    }

    @Test fun boundedReadChecksCancellationAfterBlockingReadAndKeepsExactLimit() {
        val input = "1234".byteInputStream()
        var checks = 0
        try {
            BoundedNetworkInput.readUtf8(input, 4) {
                if (++checks == 2) throw CancellationException()
            }
            fail("cancelled read returned")
        } catch (_: CancellationException) {}
        assertEquals(2, checks)
        assertEquals("1234", BoundedNetworkInput.readUtf8("1234".byteInputStream(), 4))
        try {
            BoundedNetworkInput.readUtf8("12345".byteInputStream(), 4)
            fail("oversized response accepted")
        } catch (_: java.io.IOException) {}
    }

    @Test fun detailedImportCountsMalformedUnsupportedAndDuplicateRecordsWithoutEcho() {
        val result = SubscriptionImport.parseDetailed(
            "\uFEFFvless://synthetic-a\n# vless://comment\n vless://synthetic-a \ntrojan://broken\nwireguard://unsupported\nhttps://example.invalid/help\nplain text", { true }) {
            if (it.startsWith("trojan:")) error("bad record")
            "name"
        }
        assertEquals(SubscriptionImportCounts(1, 2, 1), result.counts)
        assertEquals(listOf("vless://synthetic-a"), result.candidates.map { it.link })
    }

    @Test fun ambiguousPartialResponseCannotRemovePreviousCatalog() {
        val old = setOf("old-a", "old-b")
        assertTrue(SubscriptionReplacementPolicy.preserve(old, setOf("old-a"), 1))
        assertTrue(SubscriptionReplacementPolicy.preserve(old, emptySet(), 0))
        assertTrue(SubscriptionReplacementPolicy.preserve(old, emptySet(), 4))
        assertFalse(SubscriptionReplacementPolicy.preserve(old, setOf("old-a", "old-b", "new"), 1))
        assertFalse(SubscriptionReplacementPolicy.preserve(old, setOf("old-a"), 0))
        assertFalse(SubscriptionReplacementPolicy.preserve(emptySet(), setOf("new"), 1))
    }

    @Test fun partialImportCannotDeleteSelectionOrNetworkAssignmentWhenRejected() {
        val a = "vless://a"
        val b = "vless://b"
        val old = listOf(Server("one", "One", a, "sub"), Server("two", "Two", b, "sub"))
        val parsed = SubscriptionImport.parseDetailed("$a\ntrojan://bad", { true }) {
            if (it != a) error("bad")
            "One"
        }
        val fresh = SubscriptionImport.materialize(parsed.candidates, old, "sub") { "new" }
        assertTrue(SubscriptionReplacementPolicy.preserve(old.map { it.link }.toSet(), fresh.map { it.link }.toSet(), parsed.counts.rejected))
        assertEquals("one", fresh.single().id)
    }
}
