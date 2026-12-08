package app.rayclient

internal object UiValuePolicy {
    fun fraction(value: Float): Float = if (value.isNaN()) 0f else value.coerceIn(0f, 1f)

    /** Keep the headline readable instead of forcing it beside several action buttons. */
    fun stackHeaderActions(widthDp: Float, fontScale: Float): Boolean =
        widthDp < 360f || fontScale >= 1.3f

    fun detailLines(fontScale: Float, normalLines: Int): Int =
        if (fontScale >= 1.3f) Int.MAX_VALUE else normalLines
}
