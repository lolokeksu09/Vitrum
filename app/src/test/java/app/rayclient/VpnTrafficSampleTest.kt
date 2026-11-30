package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class VpnTrafficSampleTest {
    @Test fun ratesUseActualElapsedTimeAndKeepSessionTotal() {
        val sample = VpnTrafficSample.calculate(100, 200, 500, 300, 50, 100, 2_000_000_000)
        assertEquals(200L, sample.downPerSecond)
        assertEquals(50L, sample.upPerSecond)
        assertEquals(650L, sample.sessionTotal)
        assertEquals(400L, sample.rxDelta)
        assertEquals(100L, sample.txDelta)
        assertTrue(sample.accountable)
    }

    @Test fun shortIntervalRetainsExistingMinimumAndCounterResetIsClamped() {
        val sample = VpnTrafficSample.calculate(500, 100, 400, 200, 0, 0, 10_000_000)
        assertEquals(0L, sample.downPerSecond)
        assertEquals(500L, sample.upPerSecond)
        assertEquals(0L, sample.rxDelta)
        assertTrue(sample.accountable)
    }

    @Test fun unsupportedCounterCannotEnterDailyAccounting() {
        val sample = VpnTrafficSample.calculate(-1, 100, 0, 200, -1, 100, 1_000_000_000)
        assertFalse(sample.accountable)
        assertEquals(1L, sample.rxDelta)
        assertEquals(100L, sample.txDelta)
    }
}
