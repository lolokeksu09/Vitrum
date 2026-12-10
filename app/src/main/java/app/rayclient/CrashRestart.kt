package app.rayclient

internal enum class CrashRestartOutcome { STARTED, EXHAUSTED, CANCELLED }
internal data class CrashRestartResult(val outcome: CrashRestartOutcome, val attempts: Int)

/** Only the existing crash-recovery watcher owns this budget.
 * A failed spawn consumes an attempt, just like a child that dies after launch.
 * A replacement session cancels the loop before another launch or terminal failure.
 */
internal object CrashRestart {
    const val MAX_ATTEMPTS = 3

    fun run(used: Int, current: () -> Boolean, attempt: (Int) -> Boolean): CrashRestartResult {
        var count = used
        while (count < MAX_ATTEMPTS) {
            if (!current()) return CrashRestartResult(CrashRestartOutcome.CANCELLED, count)
            count++
            val started = attempt(count)
            if (!current()) return CrashRestartResult(CrashRestartOutcome.CANCELLED, count)
            if (started) return CrashRestartResult(CrashRestartOutcome.STARTED, count)
        }
        return CrashRestartResult(
            if (current()) CrashRestartOutcome.EXHAUSTED else CrashRestartOutcome.CANCELLED, count)
    }
}
