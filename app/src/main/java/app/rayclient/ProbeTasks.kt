package app.rayclient

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class ProbeKind { TCP, ICMP, HEAD, VPN, QUICK, MONITOR, GAME, SPEED }
internal enum class BatchProbeOutcome { SUCCESS, FAILURE, SKIPPED }
internal data class ProbeProgress(
    val id: Long, val kind: ProbeKind, val total: Int, val completed: Int = 0,
    val success: Int = 0, val failed: Int = 0, val skipped: Int = 0,
    val cancelling: Boolean = false, val startedAt: Long, val finishedAt: Long? = null
) {
    val running get() = finishedAt == null
}
internal data class ProbeTaskState(val active: ProbeProgress? = null, val recent: List<ProbeProgress> = emptyList())

/** A cancelled owner retains the lease until every worker and native process has cleaned up. */
internal class ProbeTasks(private val now: () -> Long = System::currentTimeMillis) {
    private val mutable = MutableStateFlow(ProbeTaskState())
    val state = mutable.asStateFlow()
    private var sequence = 0L
    private var expected = emptySet<String>()
    private val completed = HashSet<String>()

    @Synchronized fun begin(kind: ProbeKind, ids: Collection<String>): Long? {
        if (mutable.value.active != null || ids.isEmpty()) return null
        expected = ids.toSet()
        completed.clear()
        val id = ++sequence
        mutable.value = mutable.value.copy(active = ProbeProgress(id, kind, expected.size, startedAt = now()))
        return id
    }
    fun accepting(id: Long): Boolean = state.value.active?.let { it.id == id && !it.cancelling } == true

    @Synchronized fun cancel(id: Long): Boolean {
        val p = mutable.value.active ?: return false
        if (p.id != id || p.cancelling) return false
        mutable.value = mutable.value.copy(active = p.copy(cancelling = true))
        return true
    }

    /** Serialize result publication against cancellation; never publish twice or for another owner. */
    @Synchronized fun complete(id: Long, key: String, outcome: BatchProbeOutcome, publish: () -> Unit = {}): Boolean {
        val p = mutable.value.active ?: return false
        if (p.id != id || p.cancelling || key !in expected || key in completed) return false
        publish()
        completed.add(key)
        mutable.value = mutable.value.copy(active = p.copy(
            completed = p.completed + 1,
            success = p.success + if (outcome == BatchProbeOutcome.SUCCESS) 1 else 0,
            failed = p.failed + if (outcome == BatchProbeOutcome.FAILURE) 1 else 0,
            skipped = p.skipped + if (outcome == BatchProbeOutcome.SKIPPED) 1 else 0))
        return true
    }

    @Synchronized fun finish(id: Long): ProbeProgress? {
        val p = mutable.value.active ?: return null
        if (p.id != id) return null
        val last = p.copy(skipped = p.skipped + p.total - p.completed, finishedAt = now())
        mutable.value = ProbeTaskState(recent = (listOf(last) + mutable.value.recent).take(20))
        expected = emptySet()
        completed.clear()
        return last
    }
}
