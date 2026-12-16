package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class VpnWatchLogProjectionTest {
    @Test fun identicalErrorPollsReuseProjectionWithoutReparsing() {
        var calls = 0
        val policy = VpnWatchLogProjection { calls++; "error" }
        val raw = "prefix connection refused"
        val first = policy.project(raw)
        repeat(3600) { assertSame(first, policy.project(String(raw.toCharArray()))) }
        assertEquals(1, calls)
        assertEquals(raw, first.tail)
        assertEquals("error", first.hint)
    }

    @Test fun replacementAndEmptyReadDoNotReuseObsoleteHint() {
        var calls = 0
        val policy = VpnWatchLogProjection { calls++; it }
        val first = "REALITY error A"
        val replacement = "REALITY error B"
        assertEquals(first, policy.project(first).hint)
        assertEquals(first.length, replacement.length)
        assertEquals(replacement, policy.project(replacement).hint)
        assertEquals("", policy.project("").hint)
        assertEquals("", policy.project("healthy").hint)
        assertEquals(first, policy.project(first).hint)
        assertEquals(3, calls)
    }

    @Test fun preservesTailAndErrorWindowBoundaries() {
        val policy = VpnWatchLogProjection { it }
        val outside = "REALITY" + "x".repeat(800)
        assertEquals("", policy.project(outside).hint)
        for (marker in listOf("i/o timeout", "connection refused", "REALITY", "no such host")) {
            val raw = "a".repeat(2000) + marker + "x".repeat(800 - marker.length)
            val result = policy.project(raw)
            assertEquals(raw.takeLast(1500), result.tail)
            assertEquals(raw.takeLast(800), result.hint)
        }
    }
}
