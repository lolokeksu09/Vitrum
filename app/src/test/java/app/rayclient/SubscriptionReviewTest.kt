package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class SubscriptionReviewTest {
    private val sub = Sub("sub", "https://example.com/sub", "Test", 1)
    private fun server(id: String, name: String = id, subId: String = sub.id) =
        Server(id, name, "vless://synthetic-$id", subId)
    private val old = server("old")
    private val keep = server("keep")
    private val other = server("other", subId = "other")
    private val before = AutoCatalogSnapshot(listOf(old, keep, other), listOf(sub), old.id, NetworkServerPolicy())
    private val fresh = listOf(keep.copy(name = "Renamed"), server("new", "vless://redact-me"))
    private val next = before.refreshOrdinary(sub.id, fresh, sub.copy(total = 10, updated = 2))
    private fun proposal() = SubscriptionReviewProposal(sub, 1, before, next, null,
        SubscriptionImportCounts(2, 0), false)

    @Test fun diffUsesLinkIdentityAndDoesNotExposeRawLinks() {
        val diff = SubscriptionDiff.between(before, next, sub.id)
        assertEquals(1, diff.added)
        assertEquals(1, diff.removed)
        assertEquals(1, diff.retained)
        assertEquals(1, diff.renamed)
        assertEquals(listOf(""), diff.addedNames)
        assertEquals(listOf("old"), diff.removedNames)
        assertTrue(diff.metadataChanged)
        assertTrue(diff.selectedRemoved)
        assertFalse(diff.toString().contains("vless://"))
        assertTrue(other in next.servers)
        assertEquals(listOf(old, keep, other), before.servers)
    }

    @Test fun previewOnlyAllowsReadyNonConflictingApply() {
        val diff = SubscriptionDiff.between(before, next, sub.id)
        val ready = SubscriptionReviewUi(1L, "Test", false, diff)
        val downloading = ready.copy(diff = null)
        assertFalse(downloading.canApply(false))
        assertFalse(downloading.canApply(true))
        assertFalse(ready.canApply(true))
        assertTrue(ready.canApply(false))
        assertTrue(ready.copy(diff = diff.copy(selectedRemoved = false)).canApply(true))
    }

    @Test fun timestampOnlyIsNotMetadataChange() {
        val same = before.refreshOrdinary(sub.id, listOf(old, keep), sub.copy(updated = 2))
        assertFalse(SubscriptionDiff.between(before, same, sub.id).metadataChanged)
    }

    @Test fun cancelAndOldCallbacksCannotApplyOrRetireNewTicket() {
        val slot = SubscriptionReviewSlot()
        val first = slot.begin(sub, 10)!!
        assertNull(slot.begin(sub, 11))
        slot.cancel(first)
        val second = slot.begin(sub, 12)!!
        assertFalse(slot.stage(first, proposal(), 13))
        slot.finishDownload(first, 13)
        assertNull(slot.take(first, 14))
        assertTrue(slot.stage(second, proposal(), 15))
        assertNull(slot.take(second, 15)) // Download lease not yet released.
        slot.finishDownload(second, 15)
        assertNotNull(slot.take(second, 16))
        assertNull(slot.take(second, 17))
    }

    @Test fun expirationAndClockRollbackRejectProposal() {
        val slot = SubscriptionReviewSlot()
        val id = slot.begin(sub, 100)!!
        assertTrue(slot.stage(id, proposal(), 101))
        slot.finishDownload(id, 101)
        assertNull(slot.take(id, 100 + SubscriptionReviewSlot.TTL_MS))
        val nextId = slot.begin(sub, 200)!!
        assertFalse(slot.stage(nextId, proposal(), 199))
    }

    @Test fun delayedDownloadCompletionCannotPublishExpiredPreview() {
        val slot = SubscriptionReviewSlot()
        val id = slot.begin(sub, 100)!!
        assertTrue(slot.stage(id, proposal(), 101))
        // Simulate delayed timer delivery: no explicit expire() before completion.
        slot.finishDownload(id, 100 + SubscriptionReviewSlot.TTL_MS)
        assertNull(slot.ui)
        assertNull(slot.take(id, 100 + SubscriptionReviewSlot.TTL_MS))
        val nextId = slot.begin(sub, 100 + SubscriptionReviewSlot.TTL_MS + 1)!!
        assertTrue(slot.stage(nextId, proposal(), 100 + SubscriptionReviewSlot.TTL_MS + 2))
        slot.finishDownload(id, 100 + SubscriptionReviewSlot.TTL_MS + 3)
        assertEquals(nextId, slot.ui?.ticket)
        assertNull(slot.ui?.diff)
        slot.finishDownload(nextId, 100 + SubscriptionReviewSlot.TTL_MS + 4)
        assertNotNull(slot.ui?.diff)
    }

    @Test fun completionWithClockRollbackDoesNotPublishPreview() {
        val slot = SubscriptionReviewSlot()
        val id = slot.begin(sub, 100)!!
        assertTrue(slot.stage(id, proposal(), 101))
        slot.finishDownload(id, 99)
        assertNull(slot.ui)
    }

    @Test fun currentCatalogAndActiveRouteMustStillMatch() {
        val p = proposal()
        assertTrue(p.matches(before))
        assertFalse(p.matches(before.copy(selectedId = keep.id)))
        assertFalse(p.matches(before.copy(subs = listOf(sub.copy(updated = 3)))))
        assertFalse(p.mayApply(old, true))
        assertTrue(p.mayApply(old, false))
        assertTrue(p.mayApply(keep, true))
        assertTrue(p.mayApply(other, true))
    }

    @Test fun invalidatedAndUnreadyProposalsCannotCommit() {
        val slot = SubscriptionReviewSlot()
        val id = slot.begin(sub, 0)!!
        assertNull(slot.take(id, 1))
        slot.finishDownload(id, 1)
        assertNull(slot.ui)
        val second = slot.begin(sub, 2)!!
        assertTrue(slot.stage(second, proposal(), 3))
        slot.finishDownload(second, 3)
        slot.invalidate()
        assertNull(slot.take(second, 4))
    }
}
