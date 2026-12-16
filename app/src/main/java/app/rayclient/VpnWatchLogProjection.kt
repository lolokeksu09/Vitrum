package app.rayclient

/** One watcher owns one bounded projection; every poll still reads the actual log. */
internal class VpnWatchLogProjection(private val friendly: (String) -> String) {
    data class Projection(val tail: String, val hint: String)

    private var previousRaw: String? = null
    private var previous = Projection("", "")

    fun project(raw: String): Projection {
        if (raw == previousRaw) return previous
        val tail = raw.takeLast(1500)
        val errorWindow = raw.takeLast(800)
        val hint = if (MARKERS.any { it in errorWindow }) friendly(errorWindow) else ""
        val result = Projection(tail, hint)
        previousRaw = raw
        previous = result
        return result
    }

    private companion object {
        val MARKERS = listOf("i/o timeout", "connection refused", "REALITY", "no such host")
    }
}
