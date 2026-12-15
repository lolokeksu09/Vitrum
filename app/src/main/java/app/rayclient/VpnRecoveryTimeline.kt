package app.rayclient

/** Finite observation categories only. Never capture addresses, IDs, logs or credentials. */
internal enum class VpnRecoveryReason(val title: String) {
    START("Подключение VPN"),
    NETWORK("Потеря основной сети"),
    NETWORK_CHANGE("Смена основной сети"),
    PROCESS_EXIT("Остановка процесса Xray"),
    RELOAD("Применение настроек VPN"),
    PERIODIC("Плановый перезапуск Xray"),
    MANUAL_SWITCH("Ручное переключение сервера"),
    POLICY_SWITCH("Переключение по сценарию"),
    FAILOVER("Автопереключение после отсутствия ответа");
}

internal enum class VpnRecoveryOutcome(val title: String) {
    PROCESS_STARTED("Процесс запущен; доступ не подтверждён"),
    NETWORK_SIGNAL("Получен сигнал о смене сети; доступ не подтверждён"),
    ROUTE_VERIFIED("Новый маршрут ответил на проверку"),
    PREVIOUS_VERIFIED("Прежний маршрут ответил на проверку"),
    FAILED("Операция завершилась ошибкой"),
    BLOCKED("VPN сообщил о блокировке трафика"),
    INTERRUPTED("Операция прервана или заменена"),
    NOT_RECORDED("Завершение не зафиксировано");
}

internal data class VpnRecoveryInterval(
    val reason: VpnRecoveryReason,
    val startedAtMs: Long,
    val outcome: VpnRecoveryOutcome,
    val durationMs: Long?
) {
    val guidance: String get() = when (outcome) {
        VpnRecoveryOutcome.BLOCKED -> "Проверьте сервер и журнал. Не отключайте VPN, если прямой доступ недопустим."
        VpnRecoveryOutcome.FAILED -> "Проверьте настройки сервера и доступность сети; при повторе откройте диагностику."
        VpnRecoveryOutcome.ROUTE_VERIFIED, VpnRecoveryOutcome.PREVIOUS_VERIFIED -> "Проверка относится только к служебному HTTP-запросу, а не ко всему трафику."
        VpnRecoveryOutcome.PROCESS_STARTED -> "Запустите проверку доступа на главном экране после подключения."
        VpnRecoveryOutcome.NETWORK_SIGNAL -> "Проверьте Wi-Fi или мобильную сеть; после восстановления проверьте доступ через VPN."
        VpnRecoveryOutcome.INTERRUPTED, VpnRecoveryOutcome.NOT_RECORDED -> "Недостаточно событий для вывода о восстановлении."
    }
}

/** Reconstruct only intervals with a retained opening event. No uptime or outage estimate.
 * Network observations and VPN operations are independent; their intervals can overlap.
 * Missing/evicted endpoints never invent durations. Wall time is for display only.
 */
internal object VpnRecoveryTimeline {
    private data class Pending(val index: Int, val reason: VpnRecoveryReason, val event: VpnEvent)

    fun analyze(events: List<VpnEvent>): List<VpnRecoveryInterval> {
        val rows = mutableListOf<Pair<Int, VpnRecoveryInterval>>()
        var operation: Pending? = null
        var network: Pending? = null

        fun finish(p: Pending?, end: VpnEvent?, outcome: VpnRecoveryOutcome) {
            if (p == null) return
            val start = p.event.firstElapsedMs
            val stop = end?.elapsedMs
            val duration = if (start != null && stop != null && start >= 0 && stop >= start)
                stop - start else null
            rows += p.index to VpnRecoveryInterval(p.reason, p.event.firstAtMs, outcome, duration)
        }
        fun endOperation(event: VpnEvent, outcome: VpnRecoveryOutcome) {
            finish(operation, event, outcome)
            operation = null
        }
        fun endNetwork(event: VpnEvent, outcome: VpnRecoveryOutcome) {
            finish(network, event, outcome)
            network = null
        }
        fun begin(index: Int, event: VpnEvent, reason: VpnRecoveryReason) {
            // Repeated launch phases are not additional recoveries.
            if (operation?.reason == reason) return
            endOperation(event, VpnRecoveryOutcome.INTERRUPTED)
            operation = Pending(index, reason, event)
        }
        for ((index, event) in events.withIndex()) when (event.type) {
            VpnEventType.START_REQUEST -> {
                endOperation(event, VpnRecoveryOutcome.INTERRUPTED)
                endNetwork(event, VpnRecoveryOutcome.INTERRUPTED)
                begin(index, event, VpnRecoveryReason.START)
            }
            VpnEventType.NETWORK_LOST -> if (network == null)
                network = Pending(index, VpnRecoveryReason.NETWORK, event)
            VpnEventType.NETWORK_AVAILABLE -> endNetwork(event, VpnRecoveryOutcome.NETWORK_SIGNAL)
            VpnEventType.SWITCH_REQUEST -> begin(index, event, event.reason ?: VpnRecoveryReason.MANUAL_SWITCH)
            VpnEventType.AUTO_SWITCH_REQUEST -> begin(index, event, VpnRecoveryReason.FAILOVER)
            VpnEventType.RECONNECTING -> event.reason?.let { begin(index, event, it) }
            VpnEventType.CONNECTED -> if (operation?.reason == VpnRecoveryReason.START)
                endOperation(event, VpnRecoveryOutcome.PROCESS_STARTED)
            VpnEventType.RECONNECTED -> if (operation?.reason in setOf(VpnRecoveryReason.NETWORK_CHANGE,
                    VpnRecoveryReason.PROCESS_EXIT, VpnRecoveryReason.RELOAD, VpnRecoveryReason.PERIODIC))
                endOperation(event, VpnRecoveryOutcome.PROCESS_STARTED)
            VpnEventType.SWITCHED, VpnEventType.SWITCH_RESTORED -> if (operation?.reason in
                setOf(VpnRecoveryReason.MANUAL_SWITCH, VpnRecoveryReason.POLICY_SWITCH))
                endOperation(event, if (event.type == VpnEventType.SWITCHED)
                    VpnRecoveryOutcome.ROUTE_VERIFIED else VpnRecoveryOutcome.PREVIOUS_VERIFIED)
            VpnEventType.AUTO_SWITCHED, VpnEventType.AUTO_SWITCH_RESTORED ->
                if (operation?.reason == VpnRecoveryReason.FAILOVER)
                    endOperation(event, if (event.type == VpnEventType.AUTO_SWITCHED)
                        VpnRecoveryOutcome.ROUTE_VERIFIED else VpnRecoveryOutcome.PREVIOUS_VERIFIED)
            VpnEventType.SWITCH_CANCELLED -> if (operation?.reason in
                setOf(VpnRecoveryReason.MANUAL_SWITCH, VpnRecoveryReason.POLICY_SWITCH))
                endOperation(event, VpnRecoveryOutcome.INTERRUPTED)
            VpnEventType.START_FAILED -> endOperation(event, VpnRecoveryOutcome.FAILED)
            VpnEventType.FAIL_CLOSED -> {
                endOperation(event, VpnRecoveryOutcome.BLOCKED)
                endNetwork(event, VpnRecoveryOutcome.INTERRUPTED)
            }
            VpnEventType.STOP_REQUEST, VpnEventType.STOPPED, VpnEventType.SESSION_ENDED -> {
                endOperation(event, VpnRecoveryOutcome.INTERRUPTED)
                endNetwork(event, VpnRecoveryOutcome.INTERRUPTED)
            }
        }
        finish(operation, null, VpnRecoveryOutcome.NOT_RECORDED)
        finish(network, null, VpnRecoveryOutcome.NOT_RECORDED)
        return rows.sortedByDescending { it.first }.map { it.second }
    }
}
