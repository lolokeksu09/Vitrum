package app.rayclient

internal enum class FailoverQuality { OBSERVING, RESPONSIVE, DEGRADED, NETWORK_UNAVAILABLE, PROBE_UNAVAILABLE }
internal data class FailoverObservationOwner(val session: Long, val serverId: String?, val token: Long, val process: Int)
internal data class FailoverAdvisory(val owner: FailoverObservationOwner, val quality: FailoverQuality,
    val latencyMs: Int?, val atMs: Long) {
    fun isCurrent(session: Long, serverId: String?, token: Long, now: Long): Boolean =
        owner.session > 0 && session == owner.session && serverId == owner.serverId &&
            token == owner.token && now >= atMs && now - atMs <= 35_000L
}

/** Observes the existing watcher only. Never requests a route change or schedules a probe. */
internal class SmartFailoverWatch {
    private var owner: FailoverObservationOwner? = null
    private var bad = 0
    private var good = 0
    private var quality = FailoverQuality.OBSERVING

    fun reset() {
        owner = null
        bad = 0
        good = 0
        quality = FailoverQuality.OBSERVING
    }

    fun observe(current: FailoverObservationOwner, ms: Int, note: String, hasNetwork: Boolean,
                now: Long): FailoverAdvisory {
        if (owner != current) { reset(); owner = current }
        val unknown = when {
            !hasNetwork -> FailoverQuality.NETWORK_UNAVAILABLE
            note == HeadProbe.PROXY_UNAVAILABLE -> FailoverQuality.PROBE_UNAVAILABLE
            else -> null
        }
        if (unknown != null) {
            bad = 0; good = 0; quality = unknown
        } else {
            if (quality == FailoverQuality.NETWORK_UNAVAILABLE || quality == FailoverQuality.PROBE_UNAVAILABLE)
                quality = FailoverQuality.OBSERVING
            if (ms < 0 || ms >= 500) {
                bad = (bad + 1).coerceAtMost(2); good = 0
                if (bad >= 2) quality = FailoverQuality.DEGRADED
            } else {
                good = (good + 1).coerceAtMost(2); bad = 0
                if (good >= 2) quality = FailoverQuality.RESPONSIVE
            }
        }
        return FailoverAdvisory(current, quality, ms.takeIf { unknown == null && it >= 0 }, now)
    }
}
