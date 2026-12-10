package app.rayclient

internal enum class ConnectionIntervalUnit { MINUTES, HOURS, DAYS }
internal data class ConnectionInterval(val value: Int, val unit: ConnectionIntervalUnit)

internal object ConnectionIntervalPolicy {
    fun filter(input: String, maxDigits: Int): String = input.filter { it.isDigit() }.take(maxDigits)
    fun minutes(input: String): Int? = input.toIntOrNull()?.coerceAtLeast(15)

    // Display exact units, never round away a configured interval.
    fun display(minutes: Int): ConnectionInterval = when {
        minutes > 0 && minutes % 1440 == 0 -> ConnectionInterval(minutes / 1440, ConnectionIntervalUnit.DAYS)
        minutes > 0 && minutes % 60 == 0 -> ConnectionInterval(minutes / 60, ConnectionIntervalUnit.HOURS)
        else -> ConnectionInterval(minutes, ConnectionIntervalUnit.MINUTES)
    }
}
