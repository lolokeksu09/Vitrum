package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class StartupMaintenanceTest {
    @Test fun retainedOwnerSubmitsMaintenanceOnlyOnce() {
        val retained = StartupMaintenance()
        var submissions = 0
        repeat(5) { retained.run { submissions++ } }
        assertEquals(1, submissions)
        StartupMaintenance().run { submissions++ }
        assertEquals(2, submissions)
    }

    @Test fun failedSubmissionCanBeRetried() {
        val retained = StartupMaintenance()
        try {
            retained.run { error("submission failed") }
            fail("failure swallowed")
        } catch (_: IllegalStateException) {}
        var submissions = 0
        retained.run { submissions++ }
        retained.run { submissions++ }
        assertEquals(1, submissions)
    }
}
