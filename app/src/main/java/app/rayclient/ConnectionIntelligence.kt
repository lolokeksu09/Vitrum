package app.rayclient

/** Keep only known symptom categories; never retain raw exceptions, links or response bodies. */
enum class ProbeSymptom {
    NONE, LOCAL_SOCKET, TIMEOUT, CLOSED, HTTP_ERROR, UNKNOWN;

    companion object {
        internal fun from(result: HeadResult?): ProbeSymptom = when {
            result == null -> UNKNOWN
            result.ms >= 0 -> NONE
            result.note == HeadProbe.PROXY_UNAVAILABLE -> LOCAL_SOCKET
            result.note == "таймаут" -> TIMEOUT
            result.note == "сервер закрыл соединение" -> CLOSED
            result.note.startsWith("сервер ответил кодом ") -> HTTP_ERROR
            else -> UNKNOWN
        }
    }
}

internal enum class ConnectionFinding {
    UNKNOWN, OBSERVING, HTTP_RESPONSE, HTTP_NO_REPLY, HTTP_TIMEOUT, HTTP_CLOSED, HTTP_ERROR,
    NETWORK_UNAVAILABLE, LOCAL_PROBE_UNAVAILABLE, DEGRADED, MIXED
}

internal data class ConnectionAnalysis(val finding: ConnectionFinding, val manual: Boolean = false,
    val monitor: Boolean = false)

/** Derive explanations only from current, bounded evidence, never from a raw log or a security score. */
internal object ConnectionIntelligence {
    fun evaluate(connection: HomeConnection, proof: EvidenceSnapshot?, advisory: FailoverAdvisory?,
                 now: Long): ConnectionAnalysis {
        if (!connection.canProbe) return ConnectionAnalysis(ConnectionFinding.UNKNOWN)
        val p = proof?.takeIf {
            it.outcome != ProbeOutcome.CHECKING && EvidencePolicy.isCurrent(it, true, connection.since,
                connection.selectedId, connection.evidenceToken, now)
        }
        val a = advisory?.takeIf {
            it.isCurrent(connection.since, connection.selectedId, connection.evidenceToken, now)
        }
        val manualFinding = p?.let {
            if (it.outcome == ProbeOutcome.REACHABLE) ConnectionFinding.HTTP_RESPONSE
            else when (it.symptom) {
                ProbeSymptom.LOCAL_SOCKET -> ConnectionFinding.LOCAL_PROBE_UNAVAILABLE
                ProbeSymptom.TIMEOUT -> ConnectionFinding.HTTP_TIMEOUT
                ProbeSymptom.CLOSED -> ConnectionFinding.HTTP_CLOSED
                ProbeSymptom.HTTP_ERROR -> ConnectionFinding.HTTP_ERROR
                else -> ConnectionFinding.HTTP_NO_REPLY
            }
        }
        val monitorFinding = when (a?.quality) {
            FailoverQuality.OBSERVING -> ConnectionFinding.OBSERVING
            FailoverQuality.RESPONSIVE -> ConnectionFinding.HTTP_RESPONSE
            FailoverQuality.DEGRADED -> ConnectionFinding.DEGRADED
            FailoverQuality.NETWORK_UNAVAILABLE -> ConnectionFinding.NETWORK_UNAVAILABLE
            FailoverQuality.PROBE_UNAVAILABLE -> ConnectionFinding.LOCAL_PROBE_UNAVAILABLE
            null -> null
        }
        val finding = when {
            manualFinding == null -> monitorFinding ?: ConnectionFinding.UNKNOWN
            monitorFinding == null || monitorFinding == ConnectionFinding.OBSERVING -> manualFinding
            (manualFinding == ConnectionFinding.HTTP_RESPONSE) !=
                (monitorFinding == ConnectionFinding.HTTP_RESPONSE) -> ConnectionFinding.MIXED
            a != null && p != null && a.atMs > p.atMs -> monitorFinding
            else -> manualFinding
        }
        return ConnectionAnalysis(finding, p != null, a != null)
    }
}
