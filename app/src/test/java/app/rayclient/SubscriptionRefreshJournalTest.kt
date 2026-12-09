package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class SubscriptionRefreshJournalTest {
    private fun key(id: String = "a", epoch: Long = 1) = SubscriptionRefreshLeases.Key(id, epoch)

    @Test fun queuedFallbackAndJsonFailureProduceOneTerminalRecord() {
        var clock = 0L
        val journal = SubscriptionRefreshJournal(now = { ++clock })
        val owner = key()
        journal.begin(owner)
        assertEquals(SubscriptionRefreshPhase.QUEUED, journal.states["a"]!!.phase)
        journal.set(owner, SubscriptionRefreshPhase.DOWNLOADING)
        journal.set(owner, SubscriptionRefreshPhase.DOWNLOADING, fallback = true)
        journal.set(owner, SubscriptionRefreshPhase.JSON, SubscriptionFailure.TIMEOUT)
        journal.set(owner, SubscriptionRefreshPhase.PARTIAL)
        journal.finish(owner)
        val record = journal.history["a"]!!.single()
        assertTrue(record.usedFallback)
        assertEquals(SubscriptionFailure.TIMEOUT, record.reason)
        assertEquals(SubscriptionRefreshPhase.PARTIAL, record.phase)
        assertFalse(journal.set(owner, SubscriptionRefreshPhase.DONE))
    }

    @Test fun staleOwnerCannotOverwriteNewGenerationOrRecreateDeletedHistory() {
        val journal = SubscriptionRefreshJournal()
        val old = key()
        val next = key(epoch = 2)
        journal.begin(old)
        journal.clear("a")
        journal.begin(next)
        assertFalse(journal.set(old, SubscriptionRefreshPhase.FAILED))
        journal.finish(old)
        assertEquals(SubscriptionRefreshPhase.QUEUED, journal.states["a"]!!.phase)
        assertNull(journal.history["a"])
        journal.clear("a")
        journal.finish(next)
        assertNull(journal.states["a"])
        assertNull(journal.history["a"])
    }

    @Test fun releasingIncompleteLeaseRecordsCancellationOnce() {
        val journal = SubscriptionRefreshJournal()
        val owner = key()
        journal.begin(owner)
        journal.finish(owner)
        journal.finish(owner)
        assertEquals(SubscriptionRefreshPhase.CANCELLED, journal.history["a"]!!.single().phase)
        journal.begin(owner)
        journal.set(owner, SubscriptionRefreshPhase.DONE)
        journal.finish(owner)
        assertEquals(listOf(SubscriptionRefreshPhase.DONE, SubscriptionRefreshPhase.CANCELLED),
            journal.history["a"]!!.map { it.phase })
    }

    @Test fun historyBoundsRetainOnlyEightAttemptsAndBoundCompletedSubscriptions() {
        var clock = 0L
        val journal = SubscriptionRefreshJournal(now = { ++clock }, maxSubscriptions = 2)
        repeat(10) {
            val owner = key()
            journal.begin(owner)
            journal.set(owner, SubscriptionRefreshPhase.DONE)
        }
        assertEquals(8, journal.history["a"]!!.size)
        for (id in listOf("b", "c")) {
            val owner = key(id)
            journal.begin(owner)
            journal.set(owner, SubscriptionRefreshPhase.DONE)
        }
        assertEquals(setOf("b", "c"), journal.history.keys)
        assertNull(journal.states["a"])
    }
}
