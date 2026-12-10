package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class CrashRestartTest {
    @Test fun failedSpawnCanRecoverOnSecondAttempt() {
        val attempts = mutableListOf<Int>()
        val result = CrashRestart.run(0, { true }) {
            attempts += it
            it == 2
        }
        assertEquals(listOf(1, 2), attempts)
        assertEquals(CrashRestartResult(CrashRestartOutcome.STARTED, 2), result)
    }

    @Test fun spawnFailuresAndEarlierCrashesShareOneBoundedBudget() {
        val attempts = mutableListOf<Int>()
        val result = CrashRestart.run(1, { true }) { attempts += it; false }
        assertEquals(listOf(2, 3), attempts)
        assertEquals(CrashRestartResult(CrashRestartOutcome.EXHAUSTED, 3), result)
        assertEquals(result, CrashRestart.run(3, { true }) { error("fourth attempt") })
    }

    @Test fun retiredSessionCannotStartOrFailReplacementSession() {
        val gate = VpnSessionGate()
        val g = gate.advance()
        val attempts = mutableListOf<Int>()
        val result = CrashRestart.run(0, { gate.generation == g }) {
            attempts += it
            gate.advance()
            true
        }
        assertEquals(listOf(1), attempts)
        assertEquals(CrashRestartResult(CrashRestartOutcome.CANCELLED, 1), result)
        assertEquals(CrashRestartResult(CrashRestartOutcome.CANCELLED, 0),
            CrashRestart.run(0, { gate.generation == g }) { error("retired") })
    }

    @Test fun exhaustedBudgetCannotFailAnAlreadyRetiredSession() {
        assertEquals(CrashRestartResult(CrashRestartOutcome.CANCELLED, 3),
            CrashRestart.run(3, { false }) { error("retired") })
    }
}
