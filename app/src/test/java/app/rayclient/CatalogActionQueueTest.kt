package app.rayclient

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.Collections

class CatalogActionQueueTest {
    @Test fun queuedEditsRunInOrderAndOffCallerThread() {
        val caller = Thread.currentThread()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val done = CountDownLatch(1)
        val seen = Collections.synchronizedList(mutableListOf<Int>())
        val threads = Collections.synchronizedList(mutableListOf<Thread>())
        val queue = CatalogActionQueue(2) { fail("unexpected operation error") }
        try {
            assertTrue(queue.submit {
                threads.add(Thread.currentThread())
                seen.add(1)
                entered.countDown()
                release.await(5, TimeUnit.SECONDS)
            })
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            assertTrue(queue.submit { threads.add(Thread.currentThread()); seen.add(2) })
            assertTrue(queue.submit { seen.add(3); done.countDown() })
            assertFalse(queue.submit { seen.add(4) })
            release.countDown()
            assertTrue(done.await(5, TimeUnit.SECONDS))
            assertEquals(listOf(1, 2, 3), seen.toList())
            assertEquals(2, threads.size)
            assertNotSame(caller, threads.first())
            assertSame(threads.first(), threads.last())
        } finally { release.countDown(); queue.close() }
    }

    @Test fun failedActionDoesNotDiscardNextAcceptedEdit() {
        val failed = CountDownLatch(1)
        val done = CountDownLatch(1)
        val queue = CatalogActionQueue(2) { failed.countDown() }
        try {
            assertTrue(queue.submit { error("synthetic storage failure") })
            assertTrue(queue.submit { done.countDown() })
            assertTrue(failed.await(5, TimeUnit.SECONDS))
            assertTrue(done.await(5, TimeUnit.SECONDS))
        } finally { queue.close() }
        assertFalse(queue.submit {})
    }
}
