package app.rayclient

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Privacy-safe VPN lifecycle diagnostics. Only predefined event types and timestamps
 * are kept; no server names, URLs, domains, IP addresses, keys or traffic records.
 */
internal enum class VpnEventType(val title: String, val problem: Boolean = false) {
    START_REQUEST("Запрос подключения"),
    CONNECTED("Xray запущен"),
    STOP_REQUEST("Запрос отключения"),
    STOPPED("VPN отключён"),
    START_FAILED("Ошибка VPN", true),
    FAIL_CLOSED("Трафик заблокирован после ошибки", true),
    SWITCH_REQUEST("Запрос смены сервера"),
    SWITCHED("Сервер переключён"),
    SWITCH_RESTORED("Предыдущий сервер восстановлен", true),
    RECONNECTING("Перезапуск Xray"),
    RECONNECTED("Xray перезапущен"),
    NETWORK_LOST("Основная сеть недоступна", true),
    NETWORK_AVAILABLE("Основная сеть изменилась"),
    AUTO_SWITCHED("Автоматическая смена сервера"),
    AUTO_SWITCH_RESTORED("Автопереключение: прежний сервер восстановлен", true),
    AUTO_SWITCH_REQUEST("Запрос автоматического восстановления"),
    SWITCH_CANCELLED("Переключение отменено"),
    SESSION_ENDED("Служба VPN завершена")
}

internal data class VpnEvent(val type: VpnEventType, val atMs: Long, val count: Int = 1,
    val elapsedMs: Long? = null, val firstElapsedMs: Long? = elapsedMs,
    val reason: VpnRecoveryReason? = null, val firstAtMs: Long = atMs)
internal data class VpnEventSummary(val switches: Int, val problems: Int, val networkLosses: Int)

internal object VpnEventPolicy {
    const val MAX_ITEMS = 40
    private const val COALESCE_MS = 2_000L

    fun append(events: List<VpnEvent>, type: VpnEventType, atMs: Long,
               elapsedMs: Long? = null, reason: VpnRecoveryReason? = null): List<VpnEvent> {
        val last = events.lastOrNull()
        // Distinct operation boundaries must not coalesce. Repeated network/restart
        // observations retain their original monotonic opening time.
        val coalescible = type == VpnEventType.NETWORK_LOST || type == VpnEventType.NETWORK_AVAILABLE ||
            type == VpnEventType.RECONNECTING
        val close = if (last?.elapsedMs != null && elapsedMs != null)
            elapsedMs >= last.elapsedMs && elapsedMs - last.elapsedMs <= COALESCE_MS
        else last != null && atMs >= last.atMs && atMs - last.atMs <= COALESCE_MS
        if (coalescible && last != null && last.type == type && last.reason == reason && close) {
            return events.dropLast(1) + last.copy(atMs = atMs, count = last.count + 1, elapsedMs = elapsedMs)
        }
        return (events + VpnEvent(type, atMs, elapsedMs = elapsedMs, reason = reason)).takeLast(MAX_ITEMS)
    }

    fun summary(events: List<VpnEvent>) = VpnEventSummary(
        switches = events.filter { it.type == VpnEventType.SWITCHED || it.type == VpnEventType.AUTO_SWITCHED }.sumOf { it.count },
        problems = events.filter { it.type.problem }.sumOf { it.count },
        networkLosses = events.filter { it.type == VpnEventType.NETWORK_LOST }.sumOf { it.count }
    )

    /** Only enum labels, counts and times enter the report. No untrusted data is accepted. */
    fun report(events: List<VpnEvent>): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US)
        val summary = summary(events)
        return buildString {
            appendLine("VITRUM — события VPN (только память устройства)")
            appendLine("Нет адресов, доменов, подписок, ключей и сетевого трафика.")
            appendLine("Смен серверов: ${summary.switches}; проблем: ${summary.problems}; потерь сети: ${summary.networkLosses}")
            val intervals = VpnRecoveryTimeline.analyze(events)
            if (intervals.isNotEmpty()) {
                appendLine("Хронология восстановления VPN")
                appendLine("Длительность этапа, не измеренный простой интернета.")
                intervals.forEach { item ->
                    append(fmt.format(Date(item.startedAtMs)))
                    append(" | ")
                    append(item.reason.title)
                    append(" | ")
                    append(item.outcome.title)
                    item.durationMs?.let { append(" | "); append(it); append(" ms") }
                    appendLine()
                }
            }
            events.forEach { event ->
                append(fmt.format(Date(event.atMs)))
                append(" | ")
                append(event.type.title)
                if (event.count > 1) append(" ×${event.count}")
                appendLine()
            }
        }
    }
}

/** Process-lifetime ring buffer; an independent opt-in archive receives safe events only. */
internal object VpnEventHistory {
    private val published = MutableStateFlow<List<VpnEvent>>(emptyList())
    val snapshots = published.asStateFlow()
    val entries: List<VpnEvent> get() = snapshots.value

    @Synchronized fun record(type: VpnEventType, atMs: Long = System.currentTimeMillis(),
                             reason: VpnRecoveryReason? = null) {
        val elapsed = SystemClock.elapsedRealtime()
        published.value = VpnEventPolicy.append(published.value, type, atMs, elapsed, reason)
        VpnRecoveryArchiveStore.record(type, atMs, elapsed, reason)
    }

    // Explicit synthetic scene only, guarded by the existing debuggable Demo entry.
    @Synchronized fun seedDemo() {
        if (!Demo.active) return
        val t = 1_700_000_000_000L
        published.value = listOf(
            VpnEvent(VpnEventType.START_REQUEST, t, elapsedMs = 0),
            VpnEvent(VpnEventType.CONNECTED, t + 1800, elapsedMs = 1800),
            VpnEvent(VpnEventType.NETWORK_LOST, t + 4000, elapsedMs = 4000),
            VpnEvent(VpnEventType.NETWORK_AVAILABLE, t + 7000, elapsedMs = 7000),
            VpnEvent(VpnEventType.AUTO_SWITCH_REQUEST, t + 8000, elapsedMs = 8000),
            VpnEvent(VpnEventType.AUTO_SWITCH_RESTORED, t + 11000, elapsedMs = 11000)
        )
    }

    @Synchronized fun clear() {
        published.value = emptyList()
        VpnRecoveryArchiveStore.clear()
    }
}
