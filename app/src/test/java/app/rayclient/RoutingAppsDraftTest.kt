package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class RoutingAppsDraftTest {
    @Test fun togglesAreIsolatedAndPreserveUnlistedPackages() {
        val original = listOf("hidden.pkg", "one.pkg")
        val before = RoutingAppsDraft(2, original)
        val edited = before.toggle("one.pkg", false).toggle("two.pkg", true).toggle("two.pkg", true)
        assertEquals(listOf("hidden.pkg", "two.pkg"), edited.selected)
        assertEquals(original, before.selected)
        assertEquals(original, edited.original)
    }

    @Test fun changedModeOrConcurrentSelectionCannotApplyStaleDraft() {
        val draft = RoutingAppsDraft(1, listOf("one.pkg")).toggle("two.pkg", true)
        val forbidden: (List<String>) -> Boolean = { error("must not persist stale draft") }
        assertEquals(AppsCommit.STALE, RoutingAppsCommit.apply(draft, 2, draft.original, false, forbidden))
        assertEquals(AppsCommit.STALE, RoutingAppsCommit.apply(draft, 1, emptyList(), false, forbidden))
        assertEquals(AppsCommit.STALE, RoutingAppsCommit.apply(draft, 1, draft.original, true, forbidden))
        assertEquals(AppsCommit.STALE, RoutingAppsCommit.apply(draft.copy(mode = -1), -1, draft.original, false, forbidden))
    }

    @Test fun failedSubmissionRestoresLiveSelectionAndDraftCanRetry() {
        val draft = RoutingAppsDraft(2, listOf("one.pkg")).toggle("two.pkg", true)
        var live = draft.original
        fun save(accept: Boolean) = RoutingAppsCommit.apply(draft, 2, live, false) { next ->
            SettingsMutation.apply(false, change = { set({ live }, { live = it }, next) }) { accept }
        }
        assertEquals(AppsCommit.SAVE_FAILED, save(false))
        assertEquals(draft.original, live)
        assertEquals(AppsCommit.APPLIED, save(true))
        assertEquals(draft.selected, live)
    }

    @Test fun gamePickerCanPrepareSelectionInAllAppsMode() {
        val draft = RoutingAppsDraft(0, emptyList(), entry = AppsPickerEntry.GAME).toggle("game.pkg", true)
        assertEquals(AppsCommit.APPLIED, RoutingAppsCommit.apply(draft, 0, emptyList(), false) {
            it == listOf("game.pkg")
        })
        assertEquals(AppsPickerEntry.GAME, draft.entry)
    }

    @Test fun unchangedDraftDoesNotSubmit() {
        val draft = RoutingAppsDraft(2, listOf("one.pkg"))
        assertEquals(AppsCommit.APPLIED, RoutingAppsCommit.apply(draft, 2, draft.original, false) {
            error("unchanged draft must not save")
        })
    }
}
