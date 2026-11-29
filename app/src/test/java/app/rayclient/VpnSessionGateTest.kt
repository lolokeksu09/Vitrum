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
