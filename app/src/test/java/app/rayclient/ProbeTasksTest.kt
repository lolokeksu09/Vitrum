package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class ProbeTasksTest {
    @Test fun cancelKeepsLeaseAndRejectsLatePublicationsUntilCleanup() {
        var clock = 10L
        val tasks = ProbeTasks { clock }
        val id = tasks.begin(ProbeKind.HEAD, listOf("a", "b", "c"))!!
        var value = 0
        assertTrue(tasks.complete(id, "a", BatchProbeOutcome.SUCCESS) { value = 1 })
        assertFalse(tasks.complete(id, "a", BatchProbeOutcome.FAILURE) { value = -1 })
        assertTrue(tasks.cancel(id))
        assertFalse(tasks.accepting(id))
        assertFalse(tasks.complete(id, "b", BatchProbeOutcome.FAILURE) { value = -2 })
        assertNull(tasks.begin(ProbeKind.SPEED, listOf("b")))
        clock = 20
        val done = tasks.finish(id)!!
        assertEquals(1, done.completed)
        assertEquals(2, done.skipped)
        assertEquals(0, done.failed)
        assertEquals(1, value)
        assertEquals(20L, done.finishedAt!!)
        val next = tasks.begin(ProbeKind.SPEED, listOf("b"))!!
        assertFalse(tasks.cancel(id))
        assertFalse(tasks.complete(id, "b", BatchProbeOutcome.SUCCESS))
        assertNull(tasks.finish(id))
        assertTrue(tasks.complete(next, "b", BatchProbeOutcome.SUCCESS))
    }

    @Test fun historyIsBoundedAndDuplicateTargetsCountOnce() {
        val tasks = ProbeTasks()
        assertNull(tasks.begin(ProbeKind.TCP, emptyList()))
        repeat(25) {
            val id = tasks.begin(ProbeKind.ICMP, listOf("a", "a"))!!
            assertFalse(tasks.complete(id, "unknown", BatchProbeOutcome.SUCCESS))
            assertTrue(tasks.complete(id, "a", BatchProbeOutcome.FAILURE))
            val p = tasks.finish(id)!!
            assertEquals(1, p.total)
            assertEquals(1, p.failed)
            assertEquals(0, p.skipped)
        }
        assertEquals(20, tasks.state.value.recent.size)
        assertNull(tasks.state.value.active)
    }

    @Test fun resolverStopsWithoutStartingWhenCancelled() {
        val dns = ProbeDns({ error("lookup must not run") }, 1)
        assertTrue(dns.resolve(setOf("example.org"), 1000) { false }.isEmpty())
    }

    @Test fun boundedResolverReturnsOnlySuccessfulLookups() {
        val dns = ProbeDns({ name -> if (name == "a") "203.0.113.1" else null }, 2)
        assertEquals(mapOf("a" to "203.0.113.1"), dns.resolve(setOf("a", "b"), 2000) { true })
    }
}
