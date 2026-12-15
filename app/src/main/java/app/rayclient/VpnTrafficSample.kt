package app.rayclient

/** Existing UID counter arithmetic, separated from Android reads and session-owned publication. */
internal data class VpnTrafficSample(
    val downPerSecond: Long,
    val upPerSecond: Long,
    val sessionTotal: Long,
    val rxDelta: Long,
    val txDelta: Long,
    val accountable: Boolean
) {
    /** Zero deltas never entered the daily log; avoid even resolving the date for them. */
    val hasTrafficDelta: Boolean get() = accountable && (rxDelta > 0L || txDelta > 0L)

    companion object {
        fun calculate(previousRx: Long, previousTx: Long, rx: Long, tx: Long,
                      startRx: Long, startTx: Long, elapsedNanos: Long): VpnTrafficSample {
            val valid = previousRx >= 0 && previousTx >= 0 && rx >= 0 && tx >= 0
            if (!valid) return VpnTrafficSample(0, 0, 0, 0, 0, false)
            val sec = (elapsedNanos / 1e9).coerceAtLeast(0.2)
            val down = (rx - previousRx).coerceAtLeast(0)
            val up = (tx - previousTx).coerceAtLeast(0)
            return VpnTrafficSample((down / sec).toLong(), (up / sec).toLong(),
                sumTrafficBytes(if (startRx >= 0) (rx - startRx).coerceAtLeast(0) else 0,
                    if (startTx >= 0) (tx - startTx).coerceAtLeast(0) else 0), down, up, true)
        }
    }
}

/** Inputs are nonnegative counters/deltas; saturate instead of wrapping a long-running total. */
private fun sumTrafficBytes(a: Long, b: Long): Long =
    if (Long.MAX_VALUE - a < b) Long.MAX_VALUE else a + b

/** UID counters may reset or temporarily become unsupported. Never count the gap. */
internal class VpnTrafficSampler(rx: Long, tx: Long, atNanos: Long) {
    private var previousRx = rx
    private var previousTx = tx
    private var previousAt = atNanos
    private var total = 0L

    fun sample(rx: Long, tx: Long, atNanos: Long): VpnTrafficSample {
        val value = VpnTrafficSample.calculate(previousRx, previousTx, rx, tx,
            previousRx, previousTx, atNanos - previousAt)
        previousRx = rx
        previousTx = tx
        previousAt = atNanos
        if (value.accountable) {
            total = sumTrafficBytes(total, sumTrafficBytes(value.rxDelta, value.txDelta))
        }
        return value.copy(sessionTotal = total)
    }
}

/** Periodic maintenance uses the same monotonic clock as traffic samples. */
internal class VpnTrafficMaintenance(startNanos: Long) {
    private var last = startNanos
    fun due(nowNanos: Long): Boolean {
        if (nowNanos - last < 60_000_000_000L) return false
        last = nowNanos
        return true
    }
}

/** Session-local network attribution cache. Active accounting retains a maximum
 * five-second observation age; idle/unsupported samples never query connectivity.
 * Classification is approximate, as in the previous periodic network check.
 */
internal class VpnTrafficNetworkSampling {
    private var at: Long? = null
    private var mobile = false

    fun mobileFor(sample: VpnTrafficSample, nowNanos: Long, read: () -> Boolean): Boolean {
        if (!sample.hasTrafficDelta) return false
        val previous = at
        if (previous == null || nowNanos < previous || nowNanos - previous >= 5_000_000_000L) {
            mobile = read()
            at = nowNanos
        }
        return mobile
    }
}
