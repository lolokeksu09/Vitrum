package app.rayclient

/** Local evidence-based ranking. Never choose an unmeasured or failed route. */
internal data class SmartConnectDecision(val serverId: String, val pingMs: Int,
    val historyCount: Int, val availability: Double, val score: Double)

internal object SmartConnectPolicy {
    private const val HOUR = 3_600_000L
    fun comparable(method: HealthMethod) = method == HealthMethod.HEAD ||
        method == HealthMethod.QUICK || method == HealthMethod.MONITOR

    fun evaluate(id: String, pingMs: Int, history: List<Sample>, now: Long): SmartConnectDecision? {
        if (pingMs <= 0) return null
        // Four neutral pseudo-samples avoid overconfidence from a single success or failure.
        var weight = 4.0
        var success = 2.0
        var count = 0
        for (sample in history) {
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

    fun choose(rows: List<SmartConnectDecision>): SmartConnectDecision? = rows.minWithOrNull(
        compareByDescending<SmartConnectDecision> { it.score }.thenBy { it.pingMs }.thenBy { it.serverId })
}

/** Captured plan identity is deliberately not included in logs or decision text. */
internal class SmartConnectResult(val decision: SmartConnectDecision,
    val target: ServerProbeEngine.Target, val strategy: Int) {
    fun matches(server: Server?, plan: AutoPlan?, currentStrategy: Int): Boolean =
        server?.id == target.server.id && server.link == target.server.link &&
            (!server.isAuto || (target.plan != null && target.plan === plan && strategy == currentStrategy))
}
