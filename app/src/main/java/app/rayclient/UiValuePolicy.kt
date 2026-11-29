package app.rayclient

internal object UiValuePolicy {
    fun fraction(value: Float): Float = if (value.isNaN()) 0f else value.coerceIn(0f, 1f)
}
