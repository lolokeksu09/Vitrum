package app.rayclient

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test

class VpnReloadRequestsTest {
    @Test fun noRequestMeansNoReload() {
        val requests = VpnReloadRequests()
        assertFalse(requests.pending)
        assertFalse(requests.claim())
    }

    @Test fun simultaneousSettingsChangesCoalesce() {
        val requests = VpnReloadRequests()
        repeat(5) { requests.request() }
        assertTrue(requests.pending)
        assertTrue(requests.claim())
        assertFalse(requests.pending)
        assertFalse(requests.claim())
    }

    @Test fun requestDuringReloadIsNotLost() {
        val requests = VpnReloadRequests()
        requests.request()
        assertTrue(requests.claim())
        val changed = CountDownLatch(1)
        val producer = Thread { requests.request(); changed.countDown() }
        producer.start()
        try {
            assertTrue(changed.await(3, TimeUnit.SECONDS))
            assertTrue(requests.pending)
            assertTrue(requests.claim())
            assertFalse(requests.claim())
        } finally { producer.join(3000) }
    }

    @Test fun onlyOneConsumerClaimsEachPendingReload() {
        val requests = VpnReloadRequests()
        requests.request()
        val ready = CountDownLatch(2)
        val release = CountDownLatch(1)
        val accepted = AtomicInteger()
        val consumers = List(2) {
            Thread {
                ready.countDown()
                if (release.await(3, TimeUnit.SECONDS) && requests.claim()) accepted.incrementAndGet()
            }
        }
        consumers.forEach { it.start() }
        try { assertTrue(ready.await(3, TimeUnit.SECONDS)) }
        finally { release.countDown(); consumers.forEach { it.join(3000) } }
        assertEquals(1, accepted.get())
        assertFalse(requests.pending)
    }

    @Test fun obsoleteWatcherCannotConsumePendingReload() {
        val gate = VpnSessionGate()
        val old = gate.advance()
        val requests = VpnReloadRequests()
        requests.request()
        val next = gate.advance()
        assertFalse(gate.commit(old) { requests.claim() })
        assertTrue(requests.pending)
        assertTrue(gate.commit(next) { assertTrue(requests.claim()) })
        assertFalse(requests.pending)
    }
}
