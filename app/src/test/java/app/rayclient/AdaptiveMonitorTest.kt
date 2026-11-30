package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class AdaptiveMonitorTest {
    private val interval = 900_000L
    private val scope = MonitorScope(1, "https://example.org", 0, 1, interval, true, mapOf("a" to "synthetic-a", "b" to "synthetic-b"))
    private val ids = listOf("a", "b", "auto")
    private fun stable(p: AdaptiveMonitor) {
        p.select(scope, ids, true, 0)
        p.record(scope, ids, mapOf("a" to 80, "b" to 700), 0)
        p.select(scope, ids, true, interval)
        p.record(scope, ids, mapOf("a" to 85, "b" to 700), interval)
    }

    @Test fun onlyStableOrdinaryServerSkipsOneCycle() {
        val p = AdaptiveMonitor()
        stable(p)
        assertEquals(listOf("b", "auto"), p.select(scope, ids, true, 2 * interval))
        p.record(scope, listOf("b", "auto"), mapOf("b" to 700), 2 * interval)
        assertEquals(ids, p.select(scope, ids, true, 3 * interval))
    }

    @Test fun normalPowerNeverSkips() {
        val p = AdaptiveMonitor()
        stable(p)
        assertEquals(ids, p.select(scope, ids, false, 2 * interval))
    }

    @Test fun missingOrFailedMeasurementResetsStreak() {
        val p = AdaptiveMonitor()
        stable(p)
        p.record(scope, ids, emptyMap(), interval + 1)
        assertEquals(ids, p.select(scope, ids, true, 2 * interval))
    }

    @Test fun changedContextOrUnknownNetworkRequiresFreshMeasurements() {
        for (next in listOf(scope.copy(network = 2), scope.copy(url = "https://other.example"), scope.copy(token = 2),
            scope.copy(strategy = 1), scope.copy(intervalMs = 2 * interval),
            scope.copy(links = mapOf("a" to "changed")), null)) {
            val p = AdaptiveMonitor()
            stable(p)
            assertEquals(ids, p.select(next, ids, true, 2 * interval))
        }
    }

    @Test fun staleOrBackwardClockCannotSkip() {
        for (now in listOf(interval - 1, 4 * interval)) {
            val p = AdaptiveMonitor()
            stable(p)
            assertEquals(ids, p.select(scope, ids, true, now))
        }
    }

    @Test fun resetRejectsLateCompletion() {
        val p = AdaptiveMonitor()
        stable(p)
        p.reset()
        p.record(scope, ids, mapOf("a" to 80), interval + 1)
        assertEquals(ids, p.select(scope, ids, true, 2 * interval))
    }
}
