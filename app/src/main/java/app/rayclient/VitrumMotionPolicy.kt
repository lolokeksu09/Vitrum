package app.rayclient

/** One finite motion vocabulary for user-initiated transitions.
 * A request for reduced motion snaps decorative values immediately. */
internal object VitrumMotionPolicy {
    const val SELECTION_MS = 160
    const val PRESS_MS = 90
    const val RELEASE_MS = 150
    const val PRESSED_SCALE = 0.96f

    fun duration(base: Int, still: Boolean): Int =
        if (still) 0 else base.coerceAtLeast(0)

    fun pressScale(pressed: Boolean, still: Boolean): Float =
        if (pressed && !still) PRESSED_SCALE else 1f

    fun selectionFeedback(previous: Int, next: Int): Boolean = previous != next
}
