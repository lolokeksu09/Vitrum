package app.rayclient

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicIntegerArray

class ProbeSchedulingTest {
    @Test fun mixedCatalogDispatchIncludesAutoPlansAndKeepsSpeedSerial() {
        val seen = mutableListOf<Int>()
        ProbeDispatch.run((0..9).toList(), { it % 2 == 0 }, 1,
            ordinary = { links, workers ->
                assertEquals(1, workers)
                assertEquals(listOf(1, 3, 5, 7, 9), links)
                seen.addAll(links)
            },
            auto = { seen.add(it) })
        assertEquals(listOf(1, 3, 5, 7, 9, 0, 2, 4, 6, 8), seen)
    }

    @Test fun autoOnlyCatalogIsNotSkippedAndNativeProcessBudgetIsTwo() {
        val seen = AtomicIntegerArray(79)
        val active = AtomicInteger()
        val peak = AtomicInteger()
        ProbeDispatch.run((0 until 79).toList(), { true }, 16,
            ordinary = { _, _ -> fail("Auto-only catalog must not run ordinary parser") },
            auto = { i ->
                val n = active.incrementAndGet()
                peak.updateAndGet { old -> maxOf(old, n) }
                try { seen.incrementAndGet(i) } finally { active.decrementAndGet() }
            })
        assertTrue((0 until 79).all { seen.get(it) == 1 })
        assertTrue(peak.get() in 1..2)
    }

    @Test fun emptyCatalogStartsNoProcesses() {
        ProbeDispatch.run(emptyList<Int>(), { true }, 2,
            ordinary = { _, _ -> fail("empty batch") }, auto = { fail("empty auto") })
    }

    @Test fun leaseRejectsConcurrentMeasurementsAndCanBeReused() {
        val lease = ProbeLease()
        assertTrue(lease.acquire())
        assertFalse(lease.acquire())
        lease.release()
        assertTrue(lease.acquire())
        lease.release()
    }

    @Test fun boundedWorkersVisitAllInputsAndNeverExceedLimit() {
        val visits = AtomicIntegerArray(1024)
        val active = AtomicInteger()
        val peak = AtomicInteger()
        ProbeWorkers.forEach((0 until 1024).toList(), 4) {
            val n = active.incrementAndGet()
            peak.updateAndGet { old -> maxOf(old, n) }
            try { visits.incrementAndGet(it) } finally { active.decrementAndGet() }
        }
        assertTrue((0 until 1024).all { visits.get(it) == 1 })
        assertTrue(peak.get() in 1..4)
    }

    @Test fun rankComputedOncePerCandidateAndFavoritesStillWin() {
        val calls = mutableListOf<Int>()
        val ranked = ProbeCandidateOrder.choose(listOf(1, 2, 3, 4), { it == 1 }, { calls += it; it.toDouble() }, 3)
        assertEquals(listOf(1, 4, 3), ranked)
        assertEquals(listOf(1, 2, 3, 4), calls)
    }

    @Test fun sameIpGroupIsSequential() {
        val items = listOf(listOf(1, 2, 3), listOf(4, 5))
        val seen = java.util.Collections.synchronizedList(mutableListOf<Int>())
        ProbeWorkers.forEach(items, 2) { group -> group.forEach { seen += it } }
        assertEquals(listOf(1, 2, 3), seen.filter { it < 4 })
        assertEquals(listOf(4, 5), seen.filter { it >= 4 })
    }
}
