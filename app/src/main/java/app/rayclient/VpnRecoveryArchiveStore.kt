package app.rayclient

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

internal data class VpnRecoveryArchiveUi(
    val enabled: Boolean = false,
    val previous: List<List<VpnEvent>> = emptyList(),
    val saving: Boolean = false,
    val error: Boolean = false
)

/** Private preferences outside the portable backup. VPN callers only submit a
 * bounded immutable snapshot; disk commits run on one worker, never under a
 * VPN/session lock. A single replaceable pending write prevents queue growth. */
internal object VpnRecoveryArchiveStore {
    private const val PREFS = "vpn_recovery_archive"
    private const val KEY = "history"
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "VitrumRecoveryArchive").apply { isDaemon = true }
    }
    private data class Write(val generation: Long, val prefs: SharedPreferences, val encoded: String?)
    private var prefs: SharedPreferences? = null
    private var state = VpnRecoveryArchiveState()
    private var generation = 0L
    private var pending: Write? = null
    private var running = false
    private var saving = false
    private var failed = false
    private val published = MutableStateFlow(VpnRecoveryArchiveUi())
    val snapshots = published.asStateFlow()

    private fun publish() {
        published.value = VpnRecoveryArchiveUi(state.enabled, state.previous, saving, failed)
    }

    @Synchronized fun refresh(context: Context, now: Long = System.currentTimeMillis()) {
        if (Demo.active) return
        if (prefs == null) {
            val storage = runCatching { context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
                .getOrElse { failed = true; publish(); return }
            val raw = try { storage.getString(KEY, null) } catch (_: ClassCastException) { "invalid" }
                catch (_: Exception) { failed = true; publish(); return }
            prefs = storage
            state = VpnRecoveryArchivePolicy.restore(raw, now)
            if (VpnRecoveryArchivePolicy.encode(state) != raw) queue()
            else { failed = false; publish() }
            return
        }
        val next = VpnRecoveryArchivePolicy.prune(state, now)
        if (next != state) { state = next; queue() }
    }

    @Synchronized fun setEnabled(context: Context, enabled: Boolean) {
        if (Demo.active || AppState.frozen) return
        refresh(context)
        if (prefs == null) return
        val next = state.withEnabled(enabled)
        if (next != state || failed) { state = next; queue() }
    }

    @Synchronized fun record(type: VpnEventType, at: Long, elapsed: Long, reason: VpnRecoveryReason?) {
        if (Demo.active || AppState.frozen || !state.enabled || prefs == null) return
        val next = VpnRecoveryArchivePolicy.append(state, type, at, elapsed, reason, System.currentTimeMillis())
        if (next != state) { state = next; queue() }
    }

    @Synchronized fun clear() {
        if (Demo.active || prefs == null) return
        if (state.enabled || failed || saving) { state = state.clear(); queue() }
    }

    /** Called with this object's monitor. No disk operation in this path. */
    private fun queue() {
        val storage = prefs ?: return
        pending = Write(++generation, storage, VpnRecoveryArchivePolicy.encode(state))
        saving = true
        failed = false
        publish()
        if (!running) {
            running = true
            try { worker.execute(::drain) }
            catch (_: Exception) {
                pending = null; running = false; saving = false; failed = true; publish()
            }
        }
    }

    private fun drain() {
        while (true) {
            val write = synchronized(this) {
                val next = pending
                if (next == null) { running = false; return }
                pending = null
                next
            }
            val ok = runCatching {
                val editor = write.prefs.edit()
                if (write.encoded == null) editor.remove(KEY) else editor.putString(KEY, write.encoded)
                editor.commit()
            }.getOrDefault(false)
            synchronized(this) {
                if (write.generation == generation) {
                    saving = false
                    failed = !ok
                    publish()
                }
            }
        }
    }
}
