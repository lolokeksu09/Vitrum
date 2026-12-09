package app.rayclient

/** UI-only wording: VPN running never means DNS, IPv6 or leak freedom was verified. */
internal data class HomeStatusUi(val title: String, val action: String, val subtitle: String)

internal enum class HomeVisualMode { OFF, SELECTING, BLOCKED, ERROR, SWITCHING, CONNECTING, RUNNING }

internal object HomeStatusPolicy {
    fun mode(connected: Boolean, busy: Boolean, blocked: Boolean, error: Boolean,
             selecting: Boolean, switching: Boolean = false): HomeVisualMode = when {
        selecting -> HomeVisualMode.SELECTING
        blocked -> HomeVisualMode.BLOCKED
        error -> HomeVisualMode.ERROR
        switching -> HomeVisualMode.SWITCHING
        busy -> HomeVisualMode.CONNECTING
        connected -> HomeVisualMode.RUNNING
        else -> HomeVisualMode.OFF
    }

    fun from(
        connected: Boolean,
        busy: Boolean,
        blocked: Boolean,
        error: Boolean,
        selecting: Boolean,
        switching: Boolean = false
    ): HomeStatusUi = when (mode(connected, busy, blocked, error, selecting, switching)) {
        HomeVisualMode.SELECTING -> HomeStatusUi("Подбираю сервер…", "Подбираю…", "Ищем отвечающий сервер")
        HomeVisualMode.BLOCKED -> HomeStatusUi("Трафик заблокирован", "Отключиться", "Соединение недоступно, трафик заблокирован")
        HomeVisualMode.ERROR -> HomeStatusUi("Ошибка", "Подключиться", "Не удалось установить VPN")
        HomeVisualMode.SWITCHING -> HomeStatusUi(
            "Переключение сервера…",
            "Отключиться",
            "Проверяем новый сервер. При сбое попробуем восстановить прежнее соединение."
        )
        HomeVisualMode.CONNECTING -> HomeStatusUi("Подключение…", "Отменить подключение", "Ожидается соединение с сервером")
        HomeVisualMode.RUNNING -> HomeStatusUi("VPN запущен", "Отключиться", "Xray работает, утечки проверяются отдельно")
        HomeVisualMode.OFF -> HomeStatusUi("Не подключено", "Подключиться", "VPN выключен")
    }
}
