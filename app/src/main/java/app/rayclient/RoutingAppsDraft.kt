package app.rayclient

/** A picker never mutates the live app-routing list until an explicit accepted save. */
internal enum class AppsPickerEntry { ROUTING, GAME }

internal data class RoutingAppsDraft(
    val mode: Int,
    val original: List<String>,
    val selected: List<String> = original,
    val error: String = "",
    val entry: AppsPickerEntry = AppsPickerEntry.ROUTING
) {
    fun toggle(pkg: String, enabled: Boolean): RoutingAppsDraft {
        if (pkg.isBlank()) return this
        val next = if (enabled && pkg !in selected) selected + pkg
            else if (!enabled) selected.filterNot { it == pkg } else selected
        return copy(selected = next, error = "")
    }

    fun matches(currentMode: Int, currentApps: List<String>): Boolean =
        mode in 0..2 && mode == currentMode && original == currentApps
}

internal enum class AppsCommit { APPLIED, STALE, SAVE_FAILED }

internal object RoutingAppsCommit {
    fun apply(draft: RoutingAppsDraft, mode: Int, apps: List<String>, frozen: Boolean,
              persist: (List<String>) -> Boolean): AppsCommit {
        if (frozen || !draft.matches(mode, apps)) return AppsCommit.STALE
        if (draft.selected == apps) return AppsCommit.APPLIED
        return if (persist(draft.selected)) AppsCommit.APPLIED else AppsCommit.SAVE_FAILED
    }
}
