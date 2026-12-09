package app.rayclient

/** One palette for the main application. Colors use opaque ARGB. */
internal object VitrumPalette {
    const val DARK_BG = 0xFF08090BL
    const val DARK_SURFACE = 0xFF141619L
    const val DARK_TEXT = 0xFFF2F4F5L
    const val DARK_MUTED = 0xFFA8B0B6L
    const val DARK_ACCENT = 0xFF56D6A0L
    const val DARK_ACTION = 0xFF146346L
    const val DARK_ON_ACCENT = 0xFF08291CL
    const val DARK_SELECTED = 0xFF16352AL
    const val LIGHT_BG = 0xFFF5F6F5L
    const val LIGHT_SURFACE = 0xFFFFFFFFL
    const val LIGHT_TEXT = 0xFF17211DL
    const val LIGHT_MUTED = 0xFF4F6058L
    const val LIGHT_ACCENT = 0xFF146346L
    const val LIGHT_ON_ACCENT = 0xFFFFFFFFL
    const val LIGHT_SELECTED = 0xFFDCEFE4L
}

/** Shared V23 geometry: controls use these tokens rather than per-screen radii. */
internal object VitrumVisualTokens {
    const val HERO_RADIUS = 30
    const val PANEL_RADIUS = 20
    const val ACTION_RADIUS = 16
    const val PAGE_GUTTER = 16
    const val CONTENT_PADDING = 14
    const val SECTION_GAP = 12
    const val INLINE_GAP = 8
    const val TOUCH_MIN = 48
    const val ORB_MAX = 156
    const val ORB_COMPACT_MAX = 112

    /** The OFF title already states the disconnected status; other explanations matter. */
    fun showConnectionSubtitle(mode: HomeVisualMode): Boolean = mode != HomeVisualMode.OFF

    /** Respect measured width and reserve space for larger status text. */
    fun orbDiameter(widthDp: Float, fontScale: Float): Float =
        widthDp.coerceAtLeast(0f).coerceAtMost(
            if (fontScale >= 1.3f || widthDp < 256f) ORB_COMPACT_MAX.toFloat() else ORB_MAX.toFloat()
        )
}

/** Stable legacy indices keep demo and existing state compatible. */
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
    fun back(state: RootNavigationState): RootNavigationState =
        if (state.servers) state.copy(servers = false)
        else state.copy(tab = HOME)
}

/** Use actual available width, not the device's nominal screen width. */
internal object VitrumAdaptiveLayout {
    const val HOME_MAX_WIDTH_DP = 680

    fun twoRowNavigation(widthDp: Float, fontScale: Float): Boolean =
        widthDp < 320f || (fontScale >= 1.3f && widthDp < 280f * fontScale.coerceAtLeast(1f)) ||
            (fontScale >= 1.8f && widthDp < 600f)

    fun stackTraffic(widthDp: Float, fontScale: Float): Boolean =
        widthDp < 320f || fontScale >= 1.3f

    fun stackActions(widthDp: Float, fontScale: Float): Boolean = widthDp < 300f || fontScale >= 1.3f

    /** Leave at least 84dp per option, growing the budget with system font scale. */
    fun stackOptions(widthDp: Float, fontScale: Float, count: Int): Boolean =
        count > 1 && ((fontScale >= 1.3f && count > 2) ||
            (widthDp - 8f) / count < 84f * fontScale.coerceAtLeast(1f))
}
