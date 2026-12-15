package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class VpnTrafficSampleTest {
    @Test fun dailyLogOnlyReceivesPositiveAccountableDeltas() {
        for (valid in listOf(false, true)) {
            for (rx in listOf(-1L, 0L, 1L)) {
                for (tx in listOf(-1L, 0L, 1L)) {
                    val sample = VpnTrafficSample(0, 0, 0, rx, tx, valid)
                    assertEquals(valid && !(rx <= 0L && tx <= 0L), sample.hasTrafficDelta)
                }
            }
        }
        val sampler = VpnTrafficSampler(100, 100, 0)
        assertFalse(sampler.sample(100, 100, 1_000_000_000).hasTrafficDelta)
        assertTrue(sampler.sample(101, 100, 2_000_000_000).hasTrafficDelta)
    }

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
        assertEquals(0L, sample.rxDelta)
        assertEquals(0L, sample.txDelta)
        assertEquals(0L, sample.downPerSecond)
        assertEquals(0L, sample.upPerSecond)
        assertEquals(0L, sample.sessionTotal)
    }
}

class VpnTrafficSamplerTest {
    @Test fun unsupportedStartupDoesNotCountLifetimeCounters() {
        val sampler = VpnTrafficSampler(-1, -1, 0)
        val first = sampler.sample(10_000, 20_000, 1_000_000_000)
        assertFalse(first.accountable)
        assertEquals(0L, first.sessionTotal)
        val next = sampler.sample(10_100, 20_050, 2_000_000_000)
        assertTrue(next.accountable)
        assertEquals(150L, next.sessionTotal)
    }

    @Test fun counterResetNeverMakesSessionTotalDecrease() {
        val sampler = VpnTrafficSampler(1000, 2000, 0)
        assertEquals(300L, sampler.sample(1100, 2200, 1_000_000_000).sessionTotal)
        val reset = sampler.sample(10, 2250, 2_000_000_000)
        assertEquals(0L, reset.rxDelta)
        assertEquals(50L, reset.txDelta)
        assertEquals(350L, reset.sessionTotal)
        assertEquals(380L, sampler.sample(20, 2270, 3_000_000_000).sessionTotal)
    }

    @Test fun unsupportedGapKeepsPreviousTotalAndResumesFromNewBaseline() {
        val sampler = VpnTrafficSampler(100, 100, 0)
        assertEquals(20L, sampler.sample(110, 110, 1_000_000_000).sessionTotal)
        assertEquals(20L, sampler.sample(-1, 120, 2_000_000_000).sessionTotal)
        val recovered = sampler.sample(100_000, 150, 3_000_000_000)
        assertFalse(recovered.accountable)
        assertEquals(0L, recovered.downPerSecond)
        assertEquals(20L, recovered.sessionTotal)
        assertEquals(40L, sampler.sample(100_010, 160, 4_000_000_000).sessionTotal)
    }

    @Test fun usesRealTimeSincePreviousRead() {
        val sampler = VpnTrafficSampler(10, 20, 0)
        val sample = sampler.sample(410, 220, 2_000_000_000)
        assertEquals(200L, sample.downPerSecond)
        assertEquals(100L, sample.upPerSecond)
        assertEquals(600L, sample.sessionTotal)
    }

    @Test fun hugeCountersSaturateInsteadOfWrapping() {
        val sampler = VpnTrafficSampler(0, 0, 0)
        assertEquals(Long.MAX_VALUE, sampler.sample(Long.MAX_VALUE, Long.MAX_VALUE, 1_000_000_000).sessionTotal)
        sampler.sample(0, 0, 2_000_000_000)
        assertEquals(Long.MAX_VALUE, sampler.sample(1, 1, 3_000_000_000).sessionTotal)
    }

    @Test fun maintenanceCoalescesMissedIntervalsAndUsesElapsedTime() {
        val maintenance = VpnTrafficMaintenance(100)
        assertFalse(maintenance.due(59_000_000_100L))
        assertTrue(maintenance.due(60_000_000_100L))
        assertFalse(maintenance.due(60_000_000_100L))
        assertTrue(maintenance.due(240_000_000_100L))
        assertFalse(maintenance.due(240_000_000_101L))
    }
}

class VpnTrafficNetworkSamplingTest {
    private val sec = 1_000_000_000L
    private val idle = VpnTrafficSample(0, 0, 0, 0, 0, true)
    private val active = VpnTrafficSample(1, 0, 1, 1, 0, true)
    private val invalid = idle.copy(accountable = false, rxDelta = 10)

    @Test fun idleHourNeedsNoNetworkEnumeration() {
        val sampling = VpnTrafficNetworkSampling()
        var calls = 0
        repeat(3600) { assertFalse(sampling.mobileFor(idle, it * sec) { calls++; true }) }
        assertEquals(0, calls)
    }

    @Test fun activeSamplesReuseClassificationUntilExactBoundary() {
        val sampling = VpnTrafficNetworkSampling()
        var calls = 0
        repeat(5) { assertTrue(sampling.mobileFor(active, it * sec) { calls++; true }) }
        assertEquals(1, calls)
        assertFalse(sampling.mobileFor(active, 5 * sec) { calls++; false })
        assertEquals(2, calls)
    }

    @Test fun newTrafficAfterLongIdleRechecksCurrentNetwork() {
        val sampling = VpnTrafficNetworkSampling()
        assertTrue(sampling.mobileFor(active, 0) { true })
        repeat(60) { assertFalse(sampling.mobileFor(idle, (it+1) * sec) { error("idle read") }) }
        assertFalse(sampling.mobileFor(active, 61 * sec) { false })
    }

    @Test fun unsupportedCountersNeverTriggerClassificationAndClockRollbackRefreshes() {
        val sampling = VpnTrafficNetworkSampling()
        assertFalse(sampling.mobileFor(invalid, 0) { error("invalid read") })
        assertTrue(sampling.mobileFor(active, 10 * sec) { true })
        assertFalse(sampling.mobileFor(active, 9 * sec) { false })
    }

    @Test fun oneHourContinuousTrafficBoundsReadsAndPreservesClassification() {
        val sampling = VpnTrafficNetworkSampling()
        var reads = 0
        repeat(3600) { assertTrue(sampling.mobileFor(active, it * sec) { reads++; true }) }
        assertEquals(720, reads)
    }
}
