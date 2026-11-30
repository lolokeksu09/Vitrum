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
    companion object {
        fun calculate(previousRx: Long, previousTx: Long, rx: Long, tx: Long,
                      startRx: Long, startTx: Long, elapsedNanos: Long): VpnTrafficSample {
            val sec = (elapsedNanos / 1e9).coerceAtLeast(0.2)
            val down = (rx - previousRx).coerceAtLeast(0)
            val up = (tx - previousTx).coerceAtLeast(0)
            return VpnTrafficSample((down / sec).toLong(), (up / sec).toLong(),
                (rx - startRx) + (tx - startTx), down, up,
                previousRx >= 0 && previousTx >= 0 && rx >= 0 && tx >= 0)
        }
    }
}
