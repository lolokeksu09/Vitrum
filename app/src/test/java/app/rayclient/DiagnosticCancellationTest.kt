package app.rayclient

import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test

class DiagnosticCancellationTest {
    @Test fun cancelledPortScanDoesNotStartWorkersOrPublishEmptySuccess() {
        val result = runCatching {
            BoundedPortScan.scan(listOf(1, 2, 3), allowed = { false }) { error("must not probe") }
        }
        assertTrue(result.exceptionOrNull() is CancellationException)
    }

    @Test fun scanCancellationStopsNewPortsAndRejectsPartialResults() {
        val active = AtomicBoolean(true)
        val count = AtomicInteger()
        val result = runCatching {
            BoundedPortScan.scan((1..100).toList(), workers = 1, allowed = active::get) {
                count.incrementAndGet()
                active.set(false)
                true
            }
        }
        assertTrue(result.exceptionOrNull() is CancellationException)
        assertEquals(1, count.get())
    }

    @Test fun successfulScanRetainsSortedResults() {
        assertEquals(listOf(2, 4), BoundedPortScan.scan(listOf(4, 3, 2, 1), workers = 2) { it % 2 == 0 })
    }

    @Test fun cancellationGuardRejectsFrozenDemoAndChangedOwner() {
        val original = ProbeSession("a", 1000, 7, "/private/test", true, "synthetic")
        val owner = DiagnosticOwner(original, original.link)
        assertTrue(owner.allows(original, original.link, true, false, false))
        assertFalse(owner.allows(original, original.link, false, false, false))
        assertFalse(owner.allows(original, original.link, true, true, false))
        assertFalse(owner.allows(original, original.link, true, false, true))
        assertFalse(owner.allows(original.copy(token = 8), original.link, true, false, false))
        assertFalse(owner.allows(original, "changed", true, false, false))
    }

    @Test fun cancelledHeadDoesNotWriteAfterSocketOpen() {
        var active = true
        var closed = false
        val output = java.io.ByteArrayOutputStream()
        val conn = object : Conn {
            override val input = java.io.ByteArrayInputStream("HTTP/1.1 200 OK\\r\\n\\r\\n".toByteArray())
            override val output = output
            override fun close() { closed = true }
        }
        val result = HeadProbe.head("http://example.org/", { active = false; conn }, retry = false, allowed = { active })
        assertEquals(-1, result.ms)
        assertEquals(0, output.size())
        assertTrue(closed)
    }
}
