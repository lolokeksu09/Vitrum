package app.rayclient

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class ProbeDnsCancellationTest {
    @Test fun cancellingQueuedResolutionRemovesItWhilePlatformLookupIsBlocked() {
        val entered = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        val done = CountDownLatch(1)
        val active = AtomicBoolean(true)
        val staleLookups = AtomicInteger()
        val cancelledResult = AtomicReference<Map<String, String>>()
        val resolver = ProbeDns({ host ->
            if (host == "blocked") {
                entered.countDown()
                unblock.await(5, TimeUnit.SECONDS)
            } else staleLookups.incrementAndGet()
            "203.0.113.1"
        }, workers = 1)
        val first = Thread { resolver.resolve(setOf("blocked"), 5000) { true } }
        val second = Thread {
            try {
                cancelledResult.set(resolver.resolve(setOf("queued"), 5000) { active.get() })
            } finally { done.countDown() }
        }
        try {
            first.start()
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            second.start()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
            while (resolver.queuedCount() == 0 && System.nanoTime() < deadline) Thread.sleep(5)
            assertEquals(1, resolver.queuedCount())
            active.set(false)
            assertTrue(done.await(2, TimeUnit.SECONDS))
            assertEquals(0, resolver.queuedCount())
            assertEquals(emptyMap<String, String>(), cancelledResult.get())
            assertEquals(0, staleLookups.get())
        } finally {
            active.set(false)
            unblock.countDown()
            first.join(5000)
            second.join(5000)
        }
    }

    @Test fun inactiveResolutionNeverStartsLookup() {
        val resolver = ProbeDns({ error("must not resolve") }, workers = 1)
        assertTrue(resolver.resolve(setOf("example.org"), 1000) { false }.isEmpty())
        assertEquals(0, resolver.queuedCount())
    }
}
