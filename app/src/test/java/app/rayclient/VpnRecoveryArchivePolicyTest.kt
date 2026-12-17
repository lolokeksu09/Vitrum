package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class VpnRecoveryArchivePolicyTest {
    private val now = 1_800_000_000_000L
    private val policy = VpnRecoveryArchivePolicy
    private fun add(state: VpnRecoveryArchiveState, type: VpnEventType, offset: Long,
                    elapsed: Long = offset + 10_000, reason: VpnRecoveryReason? = null,
                    clock: Long = now + offset) = policy.append(state, type, now + offset, elapsed, reason, clock)

    @Test fun optInIsOffByDefaultAndDoesNotSaveEarlierEvents() {
        val disabled = add(policy.restore(null, now), VpnEventType.START_REQUEST, 0)
        assertFalse(disabled.enabled)
        assertNull(policy.encode(disabled))
        val enabled = disabled.withEnabled(true)
        assertEquals("v1", policy.encode(enabled))
        assertTrue(enabled.current.isEmpty())
        assertTrue(enabled.previous.isEmpty())
    }

    @Test fun restartRetainsEventsButNeverJoinsSeparateProcessIntervals() {
        val first = add(VpnRecoveryArchiveState(true), VpnEventType.START_REQUEST, 0)
        val restored = policy.restore(policy.encode(first), now + 100)
        assertEquals(listOf(first.current), restored.previous)
        assertTrue(restored.current.isEmpty())
        val second = add(restored, VpnEventType.CONNECTED, 200, elapsed = 20_000)
        assertEquals(VpnRecoveryOutcome.NOT_RECORDED, policy.recovery(second.previous.single()).single().outcome)
        assertTrue(policy.recovery(second.current).isEmpty())
        val again = policy.restore(policy.encode(second), now + 300)
        assertEquals(2, again.previous.size)
        assertTrue(again.current.isEmpty())
    }

    @Test fun completedIntervalsRoundTripWithSameMonotonicDuration() {
        var state = add(VpnRecoveryArchiveState(true), VpnEventType.RECONNECTING, 0,
            elapsed = 100, reason = VpnRecoveryReason.PROCESS_EXIT)
        state = add(state, VpnEventType.RECONNECTED, 500, elapsed = 600)
        val restored = policy.restore(policy.encode(state), now + 500)
        val interval = policy.recovery(restored.previous.single()).single()
        assertEquals(VpnRecoveryOutcome.PROCESS_STARTED, interval.outcome)
        assertEquals(500L, interval.durationMs)
        assertEquals(now, interval.startedAtMs)
    }

    @Test fun capAppliesAcrossAllPreviousAndCurrentGroups() {
        var state = VpnRecoveryArchiveState(true)
        repeat(5) { group ->
            repeat(12) { n -> state = add(state, VpnEventType.STOPPED, (group * 12 + n).toLong()) }
            state = policy.restore(policy.encode(state), now + group * 12 + 11)
        }
        assertEquals(40, state.previous.sumOf { it.size })
        assertEquals(now + 20, state.previous.first().first().atMs)
        state = add(state, VpnEventType.START_REQUEST, 60)
        assertEquals(40, state.previous.sumOf { it.size } + state.current.size)
        assertEquals(now + 21, state.previous.first().first().atMs)
    }

    @Test fun retentionDropsExpiredOpeningEventWithoutInventingDuration() {
        var state = add(VpnRecoveryArchiveState(true), VpnEventType.START_REQUEST, 0)
        state = add(state, VpnEventType.CONNECTED, 1000)
        val restored = policy.restore(policy.encode(state), now + policy.RETENTION_MS + 1)
        assertEquals(VpnEventType.CONNECTED, restored.previous.single().single().type)
        assertTrue(policy.recovery(restored.previous.single()).isEmpty())
        assertTrue(policy.prune(restored, now + policy.RETENTION_MS + 1001).previous.isEmpty())
    }

    @Test fun malformedOrUnknownRecordsFailClosedAndCannotGrantConsent() {
        val good = policy.encode(add(VpnRecoveryArchiveState(true), VpnEventType.STOPPED, 0))!!
        for (bad in listOf("v2", "v1\n@", good.replace("STOPPED", "unknown"),
            good + "\nhttps://secret.example", good.replace("|1|10000|", "|0|10000|"),
            "x".repeat(17_000))) {
            val restored = policy.restore(bad, now)
            assertFalse(restored.enabled)
            assertTrue(restored.previous.isEmpty())
            assertNull(policy.encode(restored))
        }
        assertFalse(good.contains("://"))
    }

    @Test fun wallClockRollbackDoesNotJoinAcrossDiscardedFutureEvents() {
        var state = add(VpnRecoveryArchiveState(true), VpnEventType.START_REQUEST, 0)
        state = add(state, VpnEventType.CONNECTED, 500)
        state = add(state, VpnEventType.STOPPED, 100, elapsed = 11_000)
        assertEquals(listOf(VpnEventType.STOPPED), state.current.map { it.type })
        assertTrue(policy.recovery(state.current).isEmpty())
    }

    @Test fun clearingAndDisablingEraseBothGroupsAndKeepConsentSeparate() {
        val before = add(VpnRecoveryArchiveState(true), VpnEventType.STOPPED, 0)
        val restored = policy.restore(policy.encode(before), now)
        val active = add(restored, VpnEventType.START_REQUEST, 1)
        assertEquals("v1", policy.encode(active.clear()))
        assertTrue(active.clear().enabled)
        val disabled = active.withEnabled(false)
        assertNull(policy.encode(disabled))
        assertTrue(disabled.previous.isEmpty())
        assertTrue(disabled.current.isEmpty())
        assertTrue(disabled.withEnabled(true).current.isEmpty())
    }
}
