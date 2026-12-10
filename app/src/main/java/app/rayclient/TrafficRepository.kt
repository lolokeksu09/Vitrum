package app.rayclient

import android.content.Context
import androidx.compose.runtime.snapshotFlow
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/** Immutable presentation inputs; never expose the mutable accounting store to Compose. */
internal data class TrafficLimitSettings(val gb: Int, val mobileOnly: Boolean)

internal data class TrafficLimitPresentation(val settings: TrafficLimitSettings, val used: Long) {
    val enabled: Boolean get() = settings.gb > 0
    val text: String get() = if (enabled) settings.gb.toString() else ""
    val bytes: Long get() = settings.gb.toLong().coerceAtLeast(0) * 1024 * 1024 * 1024
    val level: Int get() = TrafficLimit.level(used, settings.gb)
    val progress: Float get() = if (!enabled) 0f else (used.toDouble() / bytes).coerceIn(0.0, 1.0).toFloat()
}

internal data class TrafficScreenState(val overview: TrafficOverview, val settings: TrafficLimitSettings) {
    val limit: TrafficLimitPresentation get() =
        TrafficLimitPresentation(settings, TrafficLimit.used(overview.month.total, overview.month.mobile, settings.mobileOnly))
    val peak: Long get() = (overview.rows.maxOfOrNull { it.second + it.third } ?: 0L).coerceAtLeast(1L)
    fun rowProgress(rx: Long, tx: Long): Float =
        ((rx.toDouble() + tx) / peak).coerceIn(0.0, 1.0).toFloat()
}

internal object TrafficInputPolicy {
    fun limitGb(text: String): Int = text.filter { it in '0'..'9' }.take(5).toIntOrNull() ?: 0
}

/** Separate data observation and settings observation. A limit edit never rereads the traffic history. */
internal interface TrafficRepository {
    val snapshots: Flow<TrafficScreenState>
    fun current(): TrafficScreenState
    fun setLimit(gb: Int)
    fun setMobileOnly(enabled: Boolean)
    fun clearHistory()
}

internal class LegacyTrafficRepository(context: Context, private val settings: SettingsRepository) : TrafficRepository {
    private val app = context.applicationContext

    private fun limits() = TrafficLimitSettings(AppState.trafficLimitGb, AppState.trafficLimitMobileOnly)
    private val dates = flow {
        while (true) {
            emit(LocalDate.now())
            delay(60_000)
        }
    }.distinctUntilChanged()
    private fun readOverview(date: LocalDate = LocalDate.now()): TrafficOverview =
        Demo.trafficOverview(date) ?: TrafficLog.overview(date)
    private val overview = combine(snapshotFlow { TrafficLog.tick }, dates) { _, date ->
        readOverview(date)
    }
    override val snapshots = combine(overview, snapshotFlow { limits() }) { history, limit ->
        TrafficScreenState(history, limit)
    }
    override fun current(): TrafficScreenState = TrafficScreenState(readOverview(), limits())
    override fun setLimit(gb: Int) = settings.setTrafficLimitGb(gb)
    override fun setMobileOnly(enabled: Boolean) = settings.setTrafficLimitMobileOnly(enabled)
    override fun clearHistory() {
        synchronized(AppState) {
            if (AppState.frozen || Demo.active) return
            synchronized(TrafficLog) {
                TrafficLog.clear()
                TrafficLog.save(app)
            }
        }
    }
}
