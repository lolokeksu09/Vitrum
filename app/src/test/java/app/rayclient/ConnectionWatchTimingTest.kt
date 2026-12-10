package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class ConnectionWatchTimingTest {
    @Test fun clockJumpsCannotAdvanceOrDelayElapsedIntervals() {
        var elapsed = 100_000L
        var wall = 1_800_000_000_000L
        val timing = ConnectionWatchTiming { elapsed }
        val originalWall = wall
        wall += 3_600_000L
        elapsed += 1_000L
        assertTrue(wall - originalWall > 60_000L)
        assertFalse(timing.stable(timing.now()))
        assertFalse(timing.probeDue(timing.now()))
        assertFalse(HyRestart.due(true, true, 1, timing.sinceStart(timing.now())))
        wall -= 7_200_000L
        elapsed += 60_000L
        assertTrue(wall < originalWall)
        assertTrue(timing.stable(timing.now()))
        assertTrue(timing.probeDue(timing.now()))
        assertTrue(HyRestart.due(true, true, 1, timing.sinceStart(timing.now())))
    }

    @Test fun preservesExactWarmupAndRetryWindowBoundaries() {
        var elapsed = 100L
        val timing = ConnectionWatchTiming { elapsed }
        elapsed += 12_000L
        assertFalse(timing.probeDue(timing.now()))
        elapsed++
        assertTrue(timing.probeDue(timing.now()))
        timing.checked(timing.now())
        elapsed += 9_999L
        assertFalse(timing.probeDue(timing.now()))
        elapsed++
        assertTrue(timing.probeDue(timing.now()))
        elapsed = 60_100L
        assertFalse(timing.stable(timing.now()))
        assertTrue(HyRestart.due(true, true, 1, timing.sinceStart(timing.now())))
        elapsed++
        assertTrue(timing.stable(timing.now()))
    }

    @Test fun routeRestartStartsNewWarmupWithoutResettingClockSource() {
        var elapsed = 0L
        val timing = ConnectionWatchTiming { elapsed }
        elapsed = 80_000L
        timing.checked(timing.now())
        timing.restarted()
        assertEquals(0L, timing.sinceStart(timing.now()))
        assertFalse(timing.stable(timing.now()))
        elapsed += 12_000L
        assertFalse(timing.probeDue(timing.now()))
        elapsed++
        assertTrue(timing.probeDue(timing.now()))
        elapsed += 100_000L
        timing.restarted(resetCheck = true)
        assertFalse(timing.probeDue(timing.now()))
        assertFalse(HyRestart.due(true, true, 1, timing.sinceStart(timing.now())))
        elapsed += 12_001L
        assertTrue(timing.probeDue(timing.now()))
    }

    @Test fun hysteriaScheduleKeepsExistingEnablementAndMinimum() {
        var elapsed = 0L
        val timing = ConnectionWatchTiming { elapsed }
        elapsed = 60_000L
        val age = timing.sinceStart(timing.now())
        assertFalse(HyRestart.due(false, true, 1, age))
        assertFalse(HyRestart.due(true, false, 1, age))
        assertFalse(HyRestart.due(true, true, 2, age))
        assertTrue(HyRestart.due(true, true, 1, age))
    }
}
