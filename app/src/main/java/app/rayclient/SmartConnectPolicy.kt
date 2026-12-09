package app.rayclient

/** Local evidence-based ranking. Never choose an unmeasured or failed route. */
internal data class SmartConnectDecision(val serverId: String, val pingMs: Int,
    val historyCount: Int, val availability: Double, val score: Double)

internal object SmartConnectPolicy {
    private const val HOUR = 3_600_000L
    fun comparable(method: HealthMethod) = method == HealthMethod.HEAD ||
        method == HealthMethod.QUICK || method == HealthMethod.MONITOR

    fun evaluate(id: String, pingMs: Int, history: List<Sample>, now: Long,
                 autoPlan: Boolean = false): SmartConnectDecision? {
        if (pingMs <= 0) return null
        // Four neutral pseudo-samples avoid overconfidence from a single success or failure.
        var weight = 4.0
        var success = 2.0
        var count = 0
        // Auto-plan links can survive replacement of the actual route. Their stored
        // history has no plan identity: only the current success is comparable.
        val comparableHistory = if (autoPlan) listOf(Sample(now, true, pingMs, HealthMethod.QUICK)) else history
        for (sample in comparableHistory) {
            if (!comparable(sample.method) || sample.t <= 0 || sample.t > now) continue
            val age = now - sample.t
            if (age > 24 * HOUR || (sample.ok && sample.ms < 0)) continue
            val w = if (age <= 6 * HOUR) 1.0 else 0.25
            weight += w
            if (sample.ok) success += w
            count++
        }
        val availability = success / weight
        val latency = (1.0 - (pingMs - 50) / 450.0).coerceIn(0.0, 1.0)
        return SmartConnectDecision(id, pingMs, count, availability, 0.65 * availability + 0.35 * latency)
    }

    // Match the existing Smart Gaming five-minute monotonic freshness window.
    fun fresh(measuredAt: Long, now: Long): Boolean =
        measuredAt >= 0 && now >= measuredAt && now - measuredAt <= 300_000L

    fun choose(rows: List<SmartConnectDecision>): SmartConnectDecision? = rows.minWithOrNull(
        compareByDescending<SmartConnectDecision> { it.score }.thenBy { it.pingMs }.thenBy { it.serverId })
}

/** Captured probe context is in memory only, never printed in logs. */
internal class SmartConnectEvidence(private val url: String, private val measuredAt: Long) {
    fun matches(currentUrl: String, now: Long): Boolean =
        url == currentUrl && SmartConnectPolicy.fresh(measuredAt, now)
}

internal class SmartConnectResult(val decision: SmartConnectDecision,
    val target: ServerProbeEngine.Target, val strategy: Int, val evidence: SmartConnectEvidence) {
    fun matches(server: Server?, plan: AutoPlan?, currentStrategy: Int, url: String, now: Long): Boolean =
        evidence.matches(url, now) && server?.id == target.server.id && server.link == target.server.link &&
            (!server.isAuto || (target.plan != null && target.plan === plan && strategy == currentStrategy))
}
