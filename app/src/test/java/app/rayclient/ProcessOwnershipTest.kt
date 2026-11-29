package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class ProcessOwnershipTest {
    @Test fun staleHandleCannotKillRecycledPid() {
        var running = true
        val killed = mutableListOf<Int>()
        val r = ProcessOwnership({ running }, { killed += it }, {})
        val old = r.start { 42 }
        running = false
        assertFalse(r.isRunning(old))
        running = true
        val current = r.start { 42 }
        assertNotEquals(old, current)
        r.stop(old)
        assertTrue(killed.isEmpty())
        assertTrue(r.isRunning(current))
    }

    @Test fun deadChildIsNeverSignalled() {
        val r = ProcessOwnership({ false }, { fail("dead child signalled") }, {})
        val handle = r.start { 42 }
        r.stop(handle)
        assertFalse(r.isRunning(handle))
    }

    @Test fun delayedReaperDoesNotObserveNewOwner() {
        var reaper: (() -> Boolean)? = null
        var checks = 0
        val r = ProcessOwnership({ checks++; true }, {}, { reaper = it })
        val retired = r.start { 42 }
        r.stop(retired)
        val current = r.start { 42 }
        val before = checks
        assertFalse(reaper!!.invoke())
        assertEquals(before, checks)
        assertTrue(r.isRunning(current))
    }

    @Test fun failedSpawnDoesNotRegisterProcess() {
        val r = ProcessOwnership({ fail("unknown process checked"); false }, { fail("unknown process killed") }, {})
        assertEquals(-1, r.start { -1 })
        r.stop(-1)
        assertFalse(r.isRunning(-1))
    }
}
