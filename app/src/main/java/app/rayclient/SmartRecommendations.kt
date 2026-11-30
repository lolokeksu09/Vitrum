package app.rayclient

internal enum class RecommendationKind { CHECK_DEVICE_NETWORK, INSPECT_LOCAL_PROBE, RECHECK_HTTP, RECHECK_MIXED, COMPARE_SERVERS, RECHECK_DEGRADED }
internal enum class RecommendationAction { NONE, OPEN_JOURNAL, RECHECK, OPEN_SERVERS }

/** Bound a recommendation to the evidence that produced it; no links or diagnostic text. */
internal data class SmartRecommendation(
    val kind: RecommendationKind, val action: RecommendationAction,
    val session: Long, val serverId: String?, val token: Long,
    val manualAt: Long?, val monitorAt: Long?
)

internal object SmartRecommendations {
    fun evaluate(connection: HomeConnection, proof: EvidenceSnapshot?, advisory: FailoverAdvisory?,
                 hasAlternative: Boolean, now: Long): SmartRecommendation? {
        if (!connection.canProbe) return null
        val p = proof?.takeIf {
            EvidencePolicy.isCurrent(it, true, connection.since, connection.selectedId, connection.evidenceToken, now)
        }
        if (p?.outcome == ProbeOutcome.CHECKING) return null
        val a = advisory?.takeIf {
            it.isCurrent(connection.since, connection.selectedId, connection.evidenceToken, now)
        }
        val analysis = ConnectionIntelligence.evaluate(connection, p, a, now)
        val (kind, action) = when (analysis.finding) {
            ConnectionFinding.UNKNOWN, ConnectionFinding.OBSERVING, ConnectionFinding.HTTP_RESPONSE -> return null
            ConnectionFinding.NETWORK_UNAVAILABLE -> RecommendationKind.CHECK_DEVICE_NETWORK to RecommendationAction.NONE
            ConnectionFinding.LOCAL_PROBE_UNAVAILABLE -> RecommendationKind.INSPECT_LOCAL_PROBE to RecommendationAction.OPEN_JOURNAL
            ConnectionFinding.HTTP_NO_REPLY, ConnectionFinding.HTTP_TIMEOUT, ConnectionFinding.HTTP_CLOSED,
            ConnectionFinding.HTTP_ERROR -> RecommendationKind.RECHECK_HTTP to RecommendationAction.RECHECK
            ConnectionFinding.MIXED -> RecommendationKind.RECHECK_MIXED to RecommendationAction.RECHECK
            ConnectionFinding.DEGRADED -> if (hasAlternative)
                RecommendationKind.COMPARE_SERVERS to RecommendationAction.OPEN_SERVERS
            else RecommendationKind.RECHECK_DEGRADED to RecommendationAction.RECHECK
        }
        return SmartRecommendation(kind, action, connection.since, connection.selectedId,
            connection.evidenceToken, p?.atMs, a?.atMs)
    }
}
