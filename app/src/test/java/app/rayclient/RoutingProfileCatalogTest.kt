package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class RoutingProfileCatalogTest {
    private val savedRule = Rule(0, "example.com", 0)
    private val draftRule = Rule(0, "example.org", 1)
    private val a = Profile("a", "A", listOf(savedRule), setOf("p"), false, false, 1)
    private val b = Profile("b", "B", emptyList(), emptySet(), false, false, 1)
    private val draft = RoutingProfileDraft(listOf(draftRule), setOf("q"), true, false, 2, 1)
    private val original = RoutingProfileCatalog(listOf(a, b), "a", draft)

    @Test fun switchingStagesOutgoingDraftAndKeepsRuleIdentity() {
        val next = original.activate("b", null)!!
        assertEquals("b", next.activeId)
        assertSame(draftRule, next.profiles.first().rules.single())
        assertSame(b, next.profiles.last())
        assertSame(savedRule, original.profiles.first().rules.single())
        assertTrue(next.draft.rules.isEmpty())
        assertNull(original.activate("missing", null))
        assertNull(original.activate("sub", null))
    }

    @Test fun copyingAndRenamingPreserveDraftAndDeletingActiveUsesRemainingProfile() {
        val copied = original.create("c", "Copy", true)
        assertEquals("c", copied.activeId)
        assertSame(draftRule, copied.draft.rules.single())
        assertEquals(draft, copied.draft)
        val renamed = copied.rename("c", "Renamed")!!
        assertEquals("Renamed", renamed.profiles.last().name)
        val deleted = renamed.delete("c")!!
        assertEquals("a", deleted.activeId)
        assertSame(draftRule, deleted.draft.rules.single())
        assertNull(original.delete("sub"))
        assertNull(RoutingProfileCatalog(listOf(a), "a", draft).delete("a"))
    }

    @Test fun rejectedTransitionRestoresCatalogAndDraftForRetry() {
        var current = original
        val next = original.activate("b", null)!!
        val change: SettingsEdit.() -> Unit = { set({ current }, { current = it }, next) }
        assertFalse(SettingsMutation.apply(false, change = change) { false })
        assertSame(original, current)
        assertSame(draftRule, current.draft.rules.single())
        assertTrue(SettingsMutation.apply(false, change = change) { true })
        assertEquals("b", current.activeId)
    }

    @Test fun subscriptionDraftDoesNotOverwriteLocalProfiles() {
        val sub = Profile("sub", "Subscription", emptyList(), emptySet(), false, false, 0)
        val current = original.activate("sub", sub)!!
        val back = current.activate("a", null)!!
        assertSame(draftRule, back.draft.rules.single())
        assertSame(current.profiles.first(), back.profiles.first())
    }
}
