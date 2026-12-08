package app.rayclient

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class VpnSessionGateTest {
    @Test fun obsoleteDnsResultCannotReplaceNewSessionConfig() {
        val gate = VpnSessionGate()
        val old = gate.advance()
        val waiting = CountDownLatch(1)
        val resolved = CountDownLatch(1)
        var config = "old"
        val worker = Thread {
            waiting.countDown()
            if (resolved.await(3, TimeUnit.SECONDS)) gate.commit(old) { config = "stale" }
        }
        worker.start()
        try {
            assertTrue(waiting.await(3, TimeUnit.SECONDS))
            val current = gate.advance()
            assertTrue(gate.commit(current) { config = "new" })
        } finally { resolved.countDown(); worker.join(3000) }
        assertFalse(worker.isAlive)
        assertEquals("new", config)
    }

    @Test fun staleMonitorCannotPublishAfterStop() {
        val gate = VpnSessionGate()
        val old = gate.advance()
        val stop = gate.advance()
        assertTrue(gate.commit(stop) {})
        assertFalse(gate.commit(old) { fail("old monitor published") })
    }

    @Test fun staleStopCannotClearNewSessionResources() {
        val gate = VpnSessionGate()
        val stop = gate.advance()
        val next = gate.advance()
        var config = "new"
        assertFalse(gate.commit(stop) { config = "" })
        assertTrue(gate.commit(next) { config = "current" })
        assertEquals("current", config)
    }

    @Test fun retirementCompletesBeforeNextGenerationCanCommit() {
        val gate = VpnSessionGate()
        val first = gate.advance()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val order = java.util.Collections.synchronizedList(mutableListOf<String>())
        val retiring = Thread {
            gate.commit(first) {
                entered.countDown()
                release.await(3, TimeUnit.SECONDS)
                order += "retired"
            }
        }
        val starting = Thread {
            val next = gate.advance()
            gate.commit(next) { order += "started" }
        }
        retiring.start()
        try {
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            starting.start()
        } finally {
            release.countDown()
            retiring.join(3000)
            starting.join(3000)
        }
        assertEquals(listOf("retired", "started"), order)
    }

    @Test fun retirementInvalidatesOldOwnerBeforeCleanup() {
        val gate = VpnSessionGate()
        val original = gate.advance()
        var cleanupGeneration = 0
        assertTrue(gate.retire(original) { next ->
            cleanupGeneration = next
            assertFalse(gate.commit(original) { fail("old owner committed during retirement") })
            assertTrue(gate.commit(next) {})
        })
        assertEquals(original + 1, cleanupGeneration)
        assertFalse(gate.retire(original) { fail("obsolete owner retired a new session") })
        assertEquals(cleanupGeneration, gate.generation)
    }

    @Test fun retirementStillInvalidatesIfCleanupThrows() {
        val gate = VpnSessionGate()
        val original = gate.advance()
        try {
            gate.retire(original) { throw IllegalStateException("synthetic cleanup failure") }
            fail("exception should propagate")
        } catch (_: IllegalStateException) {}
        assertFalse(gate.commit(original) { fail("obsolete owner committed") })
        assertEquals(original + 1, gate.generation)
    }

    @Test fun workerInitiatedRetirementDoesNotInterruptCleanupCaller() {
        val gate = VpnSessionGate()
        val group = VpnSessionWorkers()
        val g = gate.advance()
        val monitorEntered = CountDownLatch(1)
        val monitorStopped = CountDownLatch(1)
        val monitorStale = java.util.concurrent.atomic.AtomicBoolean(false)
        val retired = CountDownLatch(1)
        val callerInterrupted = java.util.concurrent.atomic.AtomicBoolean(true)
        group.start("monitor") {
            try { monitorEntered.countDown(); Thread.sleep(30000) }
            catch (_: InterruptedException) {
                monitorStale.set(!gate.commit(g) {})
                monitorStopped.countDown()
            }
        }
        try {
            assertTrue(monitorEntered.await(3, TimeUnit.SECONDS))
            group.start("watcher") {
                gate.retire(g) {
                    group.cancel()
                    callerInterrupted.set(Thread.currentThread().isInterrupted)
                }
                retired.countDown()
            }
            assertTrue(retired.await(3, TimeUnit.SECONDS))
            assertTrue(monitorStopped.await(3, TimeUnit.SECONDS))
            assertFalse(callerInterrupted.get())
            assertTrue(monitorStale.get())
            val next = gate.advance()
            assertTrue(gate.commit(next) {})
        } finally { group.cancel() }
    }

    @Test fun staleRetirementCannotCancelCurrentWorkers() {
        val gate = VpnSessionGate()
        val group = VpnSessionWorkers()
        val old = gate.advance()
        val next = gate.advance()
        val entered = CountDownLatch(1)
        val released = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val committed = java.util.concurrent.atomic.AtomicBoolean(false)
        group.start("new") {
            try {
                entered.countDown()
                if (released.await(3, TimeUnit.SECONDS)) committed.set(gate.commit(next) {})
            } finally { finished.countDown() }
        }
        try {
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            assertFalse(gate.retire(old) { group.cancel() })
            released.countDown()
            assertTrue(finished.await(3, TimeUnit.SECONDS))
            assertTrue(committed.get())
        } finally { released.countDown(); group.cancel() }
    }

    @Test fun sessionWorkersAreInterruptedAndCanStartNewWork() {
        val group = VpnSessionWorkers()
        val entered = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        val next = CountDownLatch(1)
        group.start("old") {
            try { entered.countDown(); Thread.sleep(30000) }
            catch (_: InterruptedException) { stopped.countDown() }
        }
        try {
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            group.cancel()
            assertTrue(stopped.await(3, TimeUnit.SECONDS))
            group.start("new") { next.countDown() }
            assertTrue(next.await(3, TimeUnit.SECONDS))
        } finally { group.cancel() }
    }
}
