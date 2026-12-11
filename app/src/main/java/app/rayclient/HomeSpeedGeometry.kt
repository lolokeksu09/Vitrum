package app.rayclient

/** Keep the existing sparkline coordinates; path creation belongs to the drawing cache. */
internal object HomeSpeedGeometry {
    inline fun points(history: List<Long>, width: Float, height: Float, emit: (Int, Float, Float) -> Unit) {
        if (history.size < 2) return
        val mx = (history.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
        val dx = width / (history.size - 1)
        history.forEachIndexed { index, value ->
            val x = index * dx
            val y = height - (value.coerceAtLeast(0L) / mx).coerceIn(0f, 1f) * height
            emit(index, x, y)
        }
    }
}
