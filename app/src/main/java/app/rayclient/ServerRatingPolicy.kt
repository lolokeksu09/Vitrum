package app.rayclient

/** Observed HTTP responses, not a probability of future uptime or UDP game performance. */
data class ServerRatingEvidence(
    val count: Int,
    val recentCount: Int,
    val weightedAttempts: Double,
    val weightedSuccesses: Double,
    val latencyUtility: Double
) {
    /** Four neutral observations avoid overconfidence on sparse or aging evidence.
     * Latency utility is bounded before averaging, so one outlier cannot dominate.
     */
    fun score(freshHttpMs: Int? = null): Double {
        val availability = (2.0 + weightedSuccesses) / (4.0 + weightedAttempts)
        val latency = freshHttpMs?.takeIf { it > 0 }?.let(ServerRatingPolicy::latency)
            ?: ((2.0 + latencyUtility) / (4.0 + weightedSuccesses))
        return (0.7 * availability + 0.3 * latency).coerceIn(0.0, 1.0)
    }
}

internal object ServerRatingPolicy {
    const val RECENT_MS = 6 * 3_600_000L
    const val WINDOW_MS = 24 * 3_600_000L
    val unknown = ServerRatingEvidence(0, 0, 0.0, 0.0, 0.0)

    fun latency(ms: Int): Double = (1.0 - (ms - 50) / 450.0).coerceIn(0.0, 1.0)

    fun valid(sample: Sample, now: Long): Boolean =
        sample.t > 0 && sample.t <= now && now - sample.t <= WINDOW_MS &&
            (!sample.ok || sample.ms >= 0)

    fun evaluate(samples: Collection<Sample>, now: Long): ServerRatingEvidence {
        var count = 0
        var recent = 0
        var attempts = 0.0
        var successes = 0.0
        var utility = 0.0
        for (sample in samples) {
            if (!valid(sample, now) || !SmartConnectPolicy.comparable(sample.method)) continue
            val fresh = now - sample.t <= RECENT_MS
            val weight = if (fresh) 1.0 else 0.25
            count++
            if (fresh) recent++
            attempts += weight
            if (sample.ok) {
                successes += weight
                utility += weight * latency(sample.ms)
            }
        }
        return ServerRatingEvidence(count, recent, attempts, successes, utility)
    }

    /** Cache until the next inclusive-window boundary or future observation becomes eligible.
     * Future timestamps remain excluded until their actual arrival, even after clock rollback.
     */
    fun validThrough(samples: Collection<Sample>, now: Long): Long {
        var through = Long.MAX_VALUE
        fun boundary(t: Long, age: Long) = if (t > Long.MAX_VALUE - age) Long.MAX_VALUE else t + age
        for (sample in samples) {
            if (sample.t <= 0 || (sample.ok && sample.ms < 0)) continue
            if (sample.t > now) {
                through = minOf(through, sample.t - 1)
                continue
            }
            val age = now - sample.t
            if (age > WINDOW_MS) continue
            through = minOf(through, boundary(sample.t, WINDOW_MS))
            if (age <= RECENT_MS && SmartConnectPolicy.comparable(sample.method))
                through = minOf(through, boundary(sample.t, RECENT_MS))
        }
        return through
    }
}
