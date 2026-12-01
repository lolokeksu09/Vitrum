package app.rayclient

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.Flow

/** A manual HTTP response over the Xray Unix socket. NOT DNS/IPv6/leak validation. */
enum class ProbeOutcome { CHECKING, REACHABLE, NO_REPLY }

data class EvidenceSnapshot(
    val outcome: ProbeOutcome,
    val elapsedMs: Int,
    val atMs: Long,
    val serverId: String?,
    val session: Long,
    val token: Long,
    val symptom: ProbeSymptom = ProbeSymptom.UNKNOWN
)

object EvidencePolicy {
    private const val MAX_AGE_MS = 60_000L

    internal fun shouldClear(proof: EvidenceSnapshot?, invalidatedTo: Long, current: Long): Boolean =
        proof != null && invalidatedTo == current && proof.token != current

    /** Reject stale probes after any change of server, session, network or service generation. */
    fun isCurrent(
        proof: EvidenceSnapshot?,
        connected: Boolean,
        session: Long,
        serverId: String?,
        token: Long,
        now: Long
    ): Boolean = proof != null &&
        connected && session > 0 &&
        proof.session == session && proof.serverId == serverId &&
        proof.token == token &&
        now >= proof.atMs && now - proof.atMs <= MAX_AGE_MS
}

/**
 * A read-only, user-triggered check: no background or automatic HTTP requests.
 * The only outbound request goes via the existing Xray Unix-socket connector.
 */
object ConnectionEvidence {
    private val generation = EvidenceGeneration()
    private val requests = ManualProofOwnership(generation)
    private val main = Handler(Looper.getMainLooper())

    var snapshot by mutableStateOf<EvidenceSnapshot?>(null)
        private set

    val token: Long get() = generation.token

    internal fun <T> observe(snapshots: () -> Flow<T>): Flow<T> = generation.observe(snapshots)

    fun invalidate() {
        val next = generation.advance()
        main.post {
            if (EvidencePolicy.shouldClear(snapshot, next, generation.token)) snapshot = null
        }
    }

    fun check() {
        val token = generation.token
        val session = RayVpnService.since
        val server = AppState.selectedId
        val path = Pinger.probePath
        fun usable(): Boolean = RayVpnService.connected && !RayVpnService.busy &&
            !RayVpnService.blocked && !RayVpnService.switching &&
            RayVpnService.since == session && AppState.selectedId == server && Pinger.probePath == path &&
            !AppState.frozen && !Demo.active && session > 0L && path.isNotBlank()

        if (!usable()) return
        if (EvidencePolicy.isCurrent(snapshot, true, session, server, token,
                System.currentTimeMillis()) && snapshot?.outcome == ProbeOutcome.CHECKING) return

        val request = requests.begin(token) ?: return
        if (!usable() || !requests.isCurrent(request)) return
        snapshot = EvidenceSnapshot(ProbeOutcome.CHECKING, -1, System.currentTimeMillis(), server, session, token)
        fun finish(result: HeadResult?) {
            if (!requests.isCurrent(request)) return
            if (!usable()) {
                // Do not leave a current request stuck in CHECKING after an interrupted transition.
                if (snapshot?.token == token && snapshot?.outcome == ProbeOutcome.CHECKING) snapshot = null
                return
            }
            val outcome = if (result != null && result.ms >= 0) ProbeOutcome.REACHABLE
                          else ProbeOutcome.NO_REPLY
            snapshot = EvidenceSnapshot(outcome, result?.ms ?: -1,
                System.currentTimeMillis(), server, session, token, ProbeSymptom.from(result))
        }
        try {
            Thread({
                val result = runCatching {
                    HeadProbe.head("http://cp.cloudflare.com/generate_204", Pinger.connector(path), 5000, false,
                        allowed = { requests.isCurrent(request) })
                }.getOrNull()
                main.post { finish(result) }
            }, "VitrumManualProof").start()
        } catch (_: Exception) {
            finish(null)
        }
    }
}
