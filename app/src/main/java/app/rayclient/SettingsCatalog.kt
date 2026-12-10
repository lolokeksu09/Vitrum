package app.rayclient

internal enum class SettingsGroup(val title: String) {
    CONNECTION("Подключение и сеть"), PROTECTION("Защита и маршруты"),
    PERSONAL("Персонализация и данные"), MAINTENANCE("Обслуживание и диагностика"),
    INFORMATION("Справка и информация")
}

/** Stable IDs, page headings, descriptions and grouping share one catalog. */
internal enum class SettingsDestination(val id: String, val title: String, val description: String, val group: SettingsGroup) {
    CONNECT("connect", "Подключение", "Запуск, подписки, мониторинг серверов", SettingsGroup.CONNECTION),
    AUTO("auto", "Автоматизация", "Сценарии по типу сети", SettingsGroup.CONNECTION),
    NETWORK("network", "Сеть и DNS", "Трафик, замер задержки, DNS", SettingsGroup.CONNECTION),
    PROTECT("protect", "Защита", "Kill switch, щит приватности, журнал соединений", SettingsGroup.PROTECTION),
    ROUTES("routes", "Маршруты", "Правила, профили, режим для РФ, игры напрямую", SettingsGroup.PROTECTION),
    LOOK("look", "Оформление", "Язык, тема, вибрация и уведомления", SettingsGroup.PERSONAL),
    DATA("data", "Данные и резервные копии", "Зашифрованная копия, восстановление и сброс", SettingsGroup.PERSONAL),
    TRAFFIC("traffic", "Статистика трафика", "Расход данных, приложения и лимиты", SettingsGroup.MAINTENANCE),
    DIAGNOSTICS("diagnostics", "Диагностика", "Тест скорости, проверка сервера, журнал Xray", SettingsGroup.MAINTENANCE),
    SERVICE("service", "Сервис", "Обновления и память Xray", SettingsGroup.MAINTENANCE),
    HELP("help", "Справка", "Что означают термины: Reality, DoH, kill switch и другие", SettingsGroup.INFORMATION),
    ABOUT("about", "О приложении", "Версия, лицензии компонентов, внешние службы", SettingsGroup.INFORMATION)
}

internal object SettingsCatalog {
    fun resolve(id: String?): SettingsDestination? = SettingsDestination.entries.firstOrNull { it.id == id }
    fun search(query: String, translate: (String) -> String): List<SettingsDestination> {
        if (query.isBlank()) return SettingsDestination.entries.toList()
        return SettingsDestination.entries.filter { page ->
            SettingsSearch.matches(query, page.title + " " + translate(page.title),
                page.description + " " + translate(page.description) + " " + SettingsSearchKeywords.forPage(page.id))
        }.sortedByDescending { SettingsSearch.titleRank(query, it.title, translate(it.title)) }
    }
}
