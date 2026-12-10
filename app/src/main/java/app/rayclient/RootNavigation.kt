package app.rayclient

/** Transient UI state only; query text is retained in memory, never written to the navigation Bundle. */
internal data class SettingsNavigationState(
    val destination: SettingsDestination? = null,
    val query: String = "",
    val queryRevision: Int = 0,
    val fromProtection: Boolean = false
) {
    fun withQuery(value: String): SettingsNavigationState =
        if (query == value) this else copy(query = value, queryRevision = queryRevision + 1)
}

internal data class RootNavigationState(
    val tab: Int = RootTabs.HOME,
    val servers: Boolean = false,
    val settings: SettingsNavigationState = SettingsNavigationState()
) {
    companion object {
        /** Only non-sensitive destination identifiers are restored after process death. */
        fun restore(tab: Int, pageId: String?, fromProtection: Boolean): RootNavigationState {
            val destination = SettingsCatalog.resolve(pageId)
            return RootNavigationState(
                tab = tab.takeIf(RootTabs::valid) ?: RootTabs.HOME,
                settings = SettingsNavigationState(destination = destination,
                    fromProtection = fromProtection && destination == SettingsDestination.DATA)
            )
        }
    }
}

/** Stable legacy indices and deterministic priority: sheet, nested page, page, search, root. */
internal object RootTabs {
    const val HOME = 0
    const val SETTINGS = 1
    const val SERVERS = 2
    const val ROUTING = 3
    val order = listOf(HOME, SERVERS, ROUTING, SETTINGS)
    fun valid(tab: Int) = tab in order

    fun select(state: RootNavigationState, tab: Int): RootNavigationState {
        require(valid(tab))
        return state.copy(tab = tab, servers = false)
    }

    fun openSettings(state: RootNavigationState, destination: SettingsDestination): RootNavigationState {
        if (state.tab != SETTINGS || state.servers) return state
        val current = state.settings.destination
        if (current == destination) return state
        val nested = current == SettingsDestination.PROTECT && destination == SettingsDestination.DATA
        if (current != null && !nested) return state
        return state.copy(settings = state.settings.copy(destination = destination,
            fromProtection = nested))
    }

    fun searchSettings(state: RootNavigationState, query: String): RootNavigationState =
        if (state.tab != SETTINGS || state.servers || state.settings.destination != null) state
        else state.copy(settings = state.settings.withQuery(query))

    fun handlesBack(state: RootNavigationState): Boolean = state.servers || state.tab != HOME

    fun back(state: RootNavigationState): RootNavigationState = when {
        state.servers -> state.copy(servers = false)
        state.tab != SETTINGS -> state.copy(tab = HOME)
        state.settings.destination == SettingsDestination.DATA && state.settings.fromProtection ->
            state.copy(settings = state.settings.copy(destination = SettingsDestination.PROTECT, fromProtection = false))
        state.settings.destination != null ->
            state.copy(settings = state.settings.copy(destination = null, fromProtection = false))
        state.settings.query.isNotBlank() ->
            state.copy(settings = state.settings.withQuery(""))
        else -> state.copy(tab = HOME)
    }
}
