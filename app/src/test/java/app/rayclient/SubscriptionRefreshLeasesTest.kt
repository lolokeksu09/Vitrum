package app.rayclient

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SubscriptionRefreshLeasesTest {
    @Test fun duplicateGenerationIsCoalescedButNewGenerationIsAdmitted() {
        val leases = SubscriptionRefreshLeases()
        val first = SubscriptionRefreshLeases.Key("sub", 1)
        val next = SubscriptionRefreshLeases.Key("sub", 2)
        assertEquals(SubscriptionRefreshLeases.Admission.ACCEPTED, leases.acquire(first))
        assertEquals(SubscriptionRefreshLeases.Admission.DUPLICATE, leases.acquire(first))
        assertEquals(SubscriptionRefreshLeases.Admission.ACCEPTED, leases.acquire(next))
        leases.release(first)
        assertEquals(SubscriptionRefreshLeases.Admission.DUPLICATE, leases.acquire(next))
        leases.release(next)
        assertEquals(SubscriptionRefreshLeases.Admission.ACCEPTED, leases.acquire(next))
    }

    @Test fun duplicateReleaseDoesNotCountAsCompletedWork() {
        val leases = SubscriptionRefreshLeases()
        val key = SubscriptionRefreshLeases.Key("one", 0)
        val next = SubscriptionRefreshLeases.Key("one", 1)
        assertEquals(SubscriptionRefreshLeases.Admission.ACCEPTED, leases.acquire(key))
        assertEquals(SubscriptionRefreshLeases.Admission.ACCEPTED, leases.acquire(next))
        assertTrue(leases.release(key))
        assertFalse(leases.release(key))
        assertEquals(SubscriptionRefreshLeases.Admission.DUPLICATE, leases.acquire(next))
        assertTrue(leases.release(next))
    }

    @Test fun capacityDoesNotEvictAcceptedWork() {
        val leases = SubscriptionRefreshLeases(1)
        val a = SubscriptionRefreshLeases.Key("a", 0)
        val b = SubscriptionRefreshLeases.Key("b", 0)
        assertEquals(SubscriptionRefreshLeases.Admission.ACCEPTED, leases.acquire(a))
        assertEquals(SubscriptionRefreshLeases.Admission.FULL, leases.acquire(b))
        assertEquals(SubscriptionRefreshLeases.Admission.DUPLICATE, leases.acquire(a))
        leases.release(a)
        assertEquals(SubscriptionRefreshLeases.Admission.ACCEPTED, leases.acquire(b))
    }

    @Test fun concurrentManualAndPeriodicAdmissionHasOneOwner() {
        val leases = SubscriptionRefreshLeases()
        val key = SubscriptionRefreshLeases.Key("same", 1)
        val go = CountDownLatch(1)
        val done = CountDownLatch(2)
        val accepted = AtomicInteger()
        repeat(2) {
            Thread {
                try {
                    go.await()
                    if (leases.acquire(key) == SubscriptionRefreshLeases.Admission.ACCEPTED)
                        accepted.incrementAndGet()
                } finally { done.countDown() }
            }.start()
        }
        go.countDown()
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(1, accepted.get())
    }
}
