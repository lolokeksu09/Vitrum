package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class RoutingRuleDraftTest {
    private val direct = Rule(0, "domain:example.org", 1)
    private val proxy = Rule(0, "full:api.example.org", 0)
    private val rules = listOf(direct, proxy)
    private val profile = Profile("main", "Test", rules, emptySet(), false, false, 0)
    private val base = RoutingConfigSnapshot(rules, 0, emptySet(), false, 0, false,
        listOf("1.1.1.1"), false, false, false, false, false, 0, "warning",
        false, false, false, true, 0, 0, 1500, "100-200", "10-20", "", false, 0, emptySet())
    private val draft = RoutingRuleDraft(profile, base)

    @Test fun reorderAndMultipleEditsDoNotMutateSource() {
        val changed = draft.move(1, -1).toggle(1).put(-1, Rule(2, "443", 2)).setDefault(2)
        assertSame(proxy, changed.rules[0])
        assertFalse(changed.rules[1].enabled)
        assertEquals(3, changed.rules.size)
        assertEquals(2, changed.defaultAction)
        assertEquals(rules, draft.rules)
        assertTrue(direct.enabled)
        assertEquals(0, draft.defaultAction)
    }

    @Test fun invalidInputAndIndicesAreRejected() {
        assertSame(draft, draft.put(-1, Rule(2, "70000", 1)))
        assertSame(draft, draft.put(-1, Rule(0, " , ", 1)))
        assertSame(draft, draft.put(-1, Rule(8, "example.org", 1)))
        assertSame(draft, draft.move(0, -1))
        assertSame(draft, draft.remove(3))
        assertSame(draft, draft.setDefault(3))
    }

    @Test fun compareUsesOrderedGeneratedRulesAndPreservesUnknown() {
        val changed = draft.move(1, -1)
        val pair = RoutingDraftPreview.compare(changed, null, emptyList(), emptyList(), false,
            "api.example.org", 443, "tcp")
        assertEquals(RouteVerdict.DIRECT, pair.saved.verdict)
        assertEquals(RouteVerdict.VPN, pair.proposed.verdict)
        val unknown = draft.put(-1, Rule(0, "geosite:telegram", 2)).move(2, -1).move(1, -1)
        val geoPair = RoutingDraftPreview.compare(unknown, null, emptyList(), emptyList(), false,
            "api.example.org", 443, "tcp")
        assertEquals(RouteVerdict.UNKNOWN, geoPair.proposed.verdict)
        assertEquals(RouteVerdict.UNKNOWN, RouteExplain.actualTraffic)
    }

    @Test fun staleIdentityRulesOrSettingsCannotCommit() {
        val changed = draft.remove(0)
        val replacement = Profile("main", "Test", rules, emptySet(), false, false, 0)
        var calls = 0
        fun apply(owner: Profile?, id: String, config: RoutingConfigSnapshot, frozen: Boolean) =
            RoutingDraftCommitPolicy.apply(changed, owner, id, config, frozen) { _, _ -> calls++; true }
        assertEquals(RoutingDraftCommit.STALE, apply(replacement, "main", base, false))
        assertEquals(RoutingDraftCommit.STALE, apply(profile, "sub", base, false))
        assertEquals(RoutingDraftCommit.STALE, apply(profile, "main", base.copy(rules = listOf(proxy)), false))
        assertEquals(RoutingDraftCommit.STALE, apply(profile, "main", base.copy(sniff = false), false))
        assertEquals(RoutingDraftCommit.STALE, apply(profile, "main", base, true))
        assertEquals(0, calls)
    }

    @Test fun explicitApplyPersistsExactlyOnceAndNoopDoesNotWrite() {
        val changed = draft.remove(0).setDefault(1)
        var calls = 0
        val result = RoutingDraftCommitPolicy.apply(changed, profile, "main", base, false) { saved, action ->
            calls++
            assertEquals(listOf(proxy), saved)
            assertEquals(1, action)
            true
        }
        assertEquals(RoutingDraftCommit.APPLIED, result)
        assertEquals(RoutingDraftCommit.APPLIED,
            RoutingDraftCommitPolicy.apply(draft, profile, "main", base, false) { _, _ -> calls++; true })
        assertEquals(1, calls)
    }

    @Test fun revertedEditsAreNotDirtyAndDoNotPersist() {
        val reverted = draft.toggle(0).toggle(0)
        assertNotSame(direct, reverted.rules[0])
        assertFalse(reverted.changed)
        assertFalse(draft.put(0, Rule(0, direct.value, 0))
            .put(0, Rule(direct.kind, direct.value, direct.action)).changed)
        assertFalse(draft.remove(1).put(-1, Rule(proxy.kind, proxy.value, proxy.action)).changed)
        assertFalse(draft.move(1, -1).move(0, 1).changed)
        assertFalse(draft.setDefault(2).setDefault(0).changed)
        assertEquals(RoutingDraftCommit.APPLIED,
            RoutingDraftCommitPolicy.apply(reverted, profile, "main", base, false) { _, _ ->
                error("Reverted draft must not persist")
            })
    }

    @Test fun actualOrderedContentChangesRemainDirty() {
        assertTrue(draft.toggle(0).changed)
        assertTrue(draft.move(1, -1).changed)
        assertTrue(draft.remove(0).changed)
        assertTrue(draft.put(-1, Rule(2, "443", 0)).changed)
        assertTrue(draft.put(0, Rule(1, "203.0.113.1", direct.action)).changed)
        assertTrue(draft.put(0, Rule(0, "domain:example.net", direct.action)).changed)
        assertTrue(draft.put(0, Rule(direct.kind, direct.value, 0)).changed)
        assertTrue(draft.setDefault(1).changed)
    }

    @Test fun equalContentDoesNotRelaxStaleOwnership() {
        val sameContents = base.copy(rules = listOf(Rule(direct.kind, direct.value, direct.action), proxy))
        assertEquals(RoutingDraftCommit.STALE,
            RoutingDraftCommitPolicy.apply(draft.toggle(0).toggle(0), profile, "main", sameContents, false) { _, _ ->
                error("Replaced live rule identity must remain stale")
            })
    }

    @Test fun failedPersistenceAndInvalidDraftAreNotAccepted() {
        val changed = draft.remove(0)
        assertEquals(RoutingDraftCommit.SAVE_FAILED,
            RoutingDraftCommitPolicy.apply(changed, profile, "main", base, false) { _, _ -> false })
        val invalid = draft.copy(rules = rules + Rule(2, "70000", 2))
        assertEquals(RoutingDraftCommit.INVALID,
            RoutingDraftCommitPolicy.apply(invalid, profile, "main", base, false) { _, _ -> error("must not persist") })
    }
}
