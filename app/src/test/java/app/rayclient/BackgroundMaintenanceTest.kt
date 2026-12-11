package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class BackgroundMaintenanceTest {
    @Test fun stoppedSubscriptionCycleDoesNotVisitRemainingItems() {
        var enabled = true
        val owner = PeriodicWorkLifetime { enabled }
        val seen = mutableListOf<Int>()
        owner.forEach(1..1000) {
            seen += it
            if (it == 2) enabled = false
        }
        assertEquals(listOf(1, 2), seen)
        enabled = true
        assertFalse(owner.allowed())
        assertTrue(PeriodicWorkLifetime { enabled }.allowed())
    }

    @Test fun stoppedBeforeEntryDoesNotStartAnyWork() {
        val owner = PeriodicWorkLifetime { false }
        owner.forEach(listOf(1)) { error("retired") }
        assertFalse(owner.allowed())
    }

    @Test fun completedCyclePreservesOrderAndAllItems() {
        val seen = mutableListOf<Int>()
        PeriodicWorkLifetime { true }.forEach(1..5) { seen += it }
        assertEquals((1..5).toList(), seen)
    }

    @Test fun identicalRequestsShareOnePendingOrRunningSlot() {
        val pending = mutableListOf<Runnable>()
        val owner = MaintenanceSingleFlight<Set<String>> { pending += it }
        var calls = 0
        val key = setOf("a", "b")
        assertTrue(owner.submit(key) {
            calls++
            assertFalse(owner.submit(setOf("b", "a")) { error("duplicate") })
        })
        repeat(60) { assertFalse(owner.submit(setOf("b", "a")) { error("duplicate") }) }
        assertEquals(1, pending.size)
        pending.removeAt(0).run()
        assertEquals(1, calls)
        assertTrue(owner.submit(key) { calls++ })
        pending.removeAt(0).run()
        assertEquals(2, calls)
    }

    @Test fun differentConfigurationIsNotDroppedAndFailureReleasesOnlyItsSlot() {
        val pending = mutableListOf<Runnable>()
        val owner = MaintenanceSingleFlight<String> { pending += it }
        assertTrue(owner.submit("a") { error("synthetic failure") })
        assertTrue(owner.submit("b") {})
        assertEquals(2, pending.size)
        assertTrue(runCatching { pending.removeAt(0).run() }.isFailure)
        assertFalse(owner.submit("b") { error("duplicate") })
        assertTrue(owner.submit("a") {})
        pending.forEach { it.run() }
        assertTrue(owner.submit("b") {})
    }

    @Test fun launchFailureReleasesReservationForRetry() {
        var launchFails = true
        val owner = MaintenanceSingleFlight<Unit> { task ->
            if (launchFails) throw IllegalStateException("synthetic launch failure")
            task.run()
        }
        assertFalse(owner.submit(Unit) { error("not launched") })
        launchFails = false
        var calls = 0
        assertTrue(owner.submit(Unit) { calls++ })
        assertEquals(1, calls)
    }
}
