package app.rayclient

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AutoStoreStateTest {
    private fun ref(key: String) = AutoRef(key, key,
        AutoPlan(key, listOf(JSONObject().put("tag", "proxy").put("protocol", "vless")),
            listOf(JSONObject().put("tag", "bal").put("selector", JSONArray().put("proxy"))), null))

    @Test fun failedSaveKeepsPreviousSnapshot() {
        val s = AutoStoreState()
        assertTrue(s.replace("one", listOf(ref("old"))) { _, _ -> true })
        assertFalse(s.replace("one", listOf(ref("new"))) { _, _ -> false })
        assertEquals(setOf("old"), s.plans.keys)
        assertEquals("one", s.subOf["old"])
        assertFalse(s.plans.containsKey("new"))
    }

    @Test fun mapPublicationKeepsOldSnapshotAndFailureKeepsIdentity() {
        val store = AutoStoreState()
        assertTrue(store.replace("one", listOf(ref("old"))) { _, _ -> true })
        val oldPlans = store.plans
        val oldOwners = store.subOf
        assertFalse(store.replace("one", listOf(ref("rejected"))) { _, _ -> false })
        assertSame(oldPlans, store.plans)
        assertSame(oldOwners, store.subOf)
        assertTrue(store.replace("one", listOf(ref("new"))) { _, _ -> true })
        assertEquals(setOf("old"), oldPlans.keys)
        assertEquals(mapOf("old" to "one"), oldOwners)
        assertEquals(setOf("new"), store.plans.keys)
        assertEquals(mapOf("new" to "one"), store.subOf)
    }

    @Test fun successPublishesOnlyAfterPersistence() {
        val s = AutoStoreState()
        assertTrue(s.replace("one", listOf(ref("old"))) { _, _ -> true })
        assertTrue(s.replace("two", listOf(ref("other"))) { _, _ -> true })
        assertTrue(s.replace("one", listOf(ref("new"))) { plans, owners ->
            assertEquals(setOf("new", "other"), plans.keys)
            assertEquals("two", owners["other"])
            assertTrue("original memory should remain while writing", s.plans.containsKey("old"))
            true
        })
        assertEquals(setOf("new", "other"), s.plans.keys)
        assertEquals("two", s.subOf["other"])
    }

    @Test fun combinedCommitPublishesPlansOnlyAfterCatalogIsWritten() {
        val s = AutoStoreState()
        val old = ref("old")
        assertTrue(s.replace("one", listOf(old)) { _, _ -> true })
        val previous = mapOf("servers" to "old", "autoPlans" to "old plans", "selected" to "old")
        val next = mapOf("servers" to "new", "autoPlans" to "new plans", "selected" to "new")
        var persisted: Map<String, String?> = previous
        assertTrue(s.replace("one", listOf(ref("new"))) { _, _ ->
            CatalogCommit.write(previous, next) {
                assertSame(old.plan, s.plans["old"])
                persisted = it
                true
            } == CatalogCommit.Result.COMMITTED
        })
        assertEquals(next, persisted)
        assertEquals(setOf("new"), s.plans.keys)
    }

    @Test fun failedCombinedCommitRestoresOldPreferenceMemoryAndPlans() {
        val s = AutoStoreState()
        val old = ref("old")
        assertTrue(s.replace("one", listOf(old)) { _, _ -> true })
        val previous = mapOf("servers" to "old", "autoPlans" to null, "selected" to "old")
        val next = mapOf("servers" to "new", "autoPlans" to "new plans", "selected" to "new")
        var persisted: Map<String, String?> = previous
        var attempts = 0
        assertFalse(s.replace("one", listOf(ref("new"))) { _, _ ->
            CatalogCommit.write(previous, next) { persisted = it; ++attempts == 2 } == CatalogCommit.Result.COMMITTED
        })
        assertEquals(2, attempts)
        assertEquals(previous, persisted)
        assertSame(old.plan, s.plans["old"])
        assertFalse(s.plans.containsKey("new"))
    }

    @Test fun failedCommitAndRollbackAreNotAccepted() {
        val previous = mapOf("servers" to "old")
        val next = mapOf("servers" to "new")
        var attempts = 0
        assertEquals(CatalogCommit.Result.UNCERTAIN, CatalogCommit.write(previous, next) {
            attempts++
            error("storage failure")
        })
        assertEquals(2, attempts)
    }

    @Test fun catalogRefreshRetainsStableIdsAndRemovesInvalidNetworkAssignments() {
        val old = Server("old-id", "Old", "vitrum-auto://one/old", "one")
        val gone = Server("gone-id", "Gone", "vitrum-auto://one/gone", "one")
        val manual = Server("manual", "Manual", "manual-link", null)
        val sub = Sub("one", "https://example.com/sub", "One", 0).copy(json = true)
        val snapshot = AutoCatalogSnapshot(listOf(old, gone, manual), listOf(sub), old.id,
            NetworkServerPolicy(wifiServerId = old.id, mobileServerId = gone.id))
        val next = snapshot.refresh("one", listOf(ref(old.link), ref("vitrum-auto://one/new"))) { "new-id" }
        assertEquals(listOf("old-id", "new-id", "manual"), next.servers.map { it.id })
        assertEquals("old-id", next.selectedId)
        assertEquals("old-id", next.networkPolicy.wifiServerId)
        assertNull(next.networkPolicy.mobileServerId)
        assertEquals(listOf(old, gone, manual), snapshot.servers)
        assertEquals("gone-id", snapshot.networkPolicy.mobileServerId)
    }

    @Test fun disablingAndDeletingJsonStageCatalogWithoutMutatingOriginal() {
        val auto = Server("auto", "Auto", "vitrum-auto://one/old", "one")
        val ordinary = Server("ordinary", "Ordinary", "ordinary-link", "one")
        val manual = Server("manual", "Manual", "manual-link", null)
        val sub = Sub("one", "https://example.com/sub", "One", 0).copy(json = true)
        val snapshot = AutoCatalogSnapshot(listOf(auto, ordinary, manual), listOf(sub), auto.id, NetworkServerPolicy(wifiServerId = auto.id))
        val disabled = snapshot.remove("one", false)
        assertEquals(listOf(ordinary, manual), disabled.servers)
        assertEquals(ordinary.id, disabled.selectedId)
        assertFalse(disabled.subs.single().json)
        assertNull(disabled.networkPolicy.wifiServerId)
        val deleted = snapshot.remove("one", true)
        assertEquals(listOf(manual), deleted.servers)
        assertEquals(manual.id, deleted.selectedId)
        assertTrue(deleted.subs.isEmpty())
        assertTrue(snapshot.subs.single().json)
        assertEquals(auto.id, snapshot.selectedId)
    }

    @Test fun ordinaryRefreshKeepsAutoAndOtherSubscriptions() {
        val auto = Server("auto", "Auto", "vitrum-auto://one/a", "one")
        val old = Server("old", "Old", "old-link", "one")
        val other = Server("other", "Other", "other-link", "two")
        val sub = Sub("one", "https://example.com/sub", "One", 0).copy(json = true)
        val two = Sub("two", "https://example.com/other", "Two", 0)
        val before = AutoCatalogSnapshot(listOf(auto, old, other), listOf(sub, two), auto.id,
            NetworkServerPolicy(wifiServerId = auto.id, mobileServerId = old.id))
        val fresh = Server("fresh", "Fresh", "fresh-link", "one")
        val next = before.refreshOrdinary("one", listOf(fresh), sub.copy(updated = 100L))
        assertEquals(listOf(auto, other, fresh), next.servers)
        assertEquals(auto.id, next.selectedId)
        assertEquals(auto.id, next.networkPolicy.wifiServerId)
        assertNull(next.networkPolicy.mobileServerId)
        assertTrue(next.subs.first().json)
        assertEquals(two, next.subs.last())
        assertEquals(listOf(auto, old, other), before.servers)
    }

    @Test fun ordinaryRefreshPrefersRefreshedLinkWhenSelectionIdChanges() {
        val old = Server("old", "Old", "same-link", "one")
        val other = Server("other", "Other", "same-link", "two")
        val sub = Sub("one", "https://example.com/sub", "One", 0)
        val before = AutoCatalogSnapshot(listOf(old, other), listOf(sub), old.id, NetworkServerPolicy())
        val fresh = Server("new", "Fresh", old.link, "one")
        assertEquals("new", before.refreshOrdinary("one", listOf(fresh), sub).selectedId)
    }

    @Test fun ordinaryRefreshDoesNotSelectDuplicateFromAnotherSubscription() {
        val current = Server("selected", "Selected", "same-link", "two")
        val old = Server("old", "Old", "old-link", "one")
        val one = Sub("one", "https://example.com/one", "One", 0)
        val two = Sub("two", "https://example.com/two", "Two", 0)
        val before = AutoCatalogSnapshot(listOf(current, old), listOf(one, two), current.id,
            NetworkServerPolicy(wifiServerId = current.id))
        val fresh = Server("fresh", "Fresh", current.link, one.id)
        val next = before.refreshOrdinary(one.id, listOf(fresh), one)
        assertEquals(current.id, next.selectedId)
        assertEquals(current.id, next.networkPolicy.wifiServerId)
        assertEquals(listOf(current, fresh), next.servers)
    }

    @Test fun survivingSelectionWinsOverPreferredLinkEvenWithDuplicates() {
        val selected = Server("chosen", "Chosen", "same-link", null)
        val duplicate = Server("duplicate", "Duplicate", selected.link, "one")
        val before = AutoCatalogSnapshot(listOf(selected), emptyList(), selected.id, NetworkServerPolicy())
        assertEquals(selected.id, before.withCatalog(listOf(duplicate, selected),
            preferredLink = selected.link).selectedId)
    }

    @Test fun failedDeletionKeepsExistingServer() {
        val s = AutoStoreState()
        assertTrue(s.replace("one", listOf(ref("old"))) { _, _ -> true })
        assertFalse(s.replace("one", emptyList()) { _, _ -> false })
        assertEquals(setOf("old"), s.plans.keys)
    }
}
