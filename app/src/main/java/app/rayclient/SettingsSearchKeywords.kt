package app.rayclient

/** Internal bilingual search index, not user-facing text. */
internal object SettingsSearchKeywords {
    private val byPage = mapOf(
        "protect" to "kill switch lockdown always-on vpn privacy shield journal leak protection secure screen private notifications reconnect hysteria2 app lock блокировка приложения блокировка экрана приватные уведомления скрывать экран скриншоты постоянный vpn автопереключение серверов проверять защиту смена сети перезапуск hysteria",
        "routes" to "routing rules profiles direct block bypass apps packages ipv4 ipv6 domain port country games rules priority маршрутизация правила профили напрямую блокировка обход приложения пакеты домен порт страна игры приоритет исключения",
        "connect" to "startup boot background battery optimization autostart subscriptions update monitor ping work запуск автозапуск фоновый режим батарея оптимизация батареи подписки обновление подписок мониторинг проверка серверов задержка",
        "auto" to "schedule timer trusted wifi ssid roaming mobile network automatic server selection scenarios расписание таймер доверенный wifi доверенные сети мобильная сеть роуминг автоматический выбор сервера сценарии",
        "network" to "dns doh fake dns tcp udp tls fingerprint fragmentation mtu ping latency traffic speed xray log поддельный dns шифрованный dns фрагментация длина куска пауза mtu пинг задержка трафик скорость журнал",
        "look" to "theme dark light system language english russian vibration haptics notification speed тема тёмная темная светлая системная язык русский английский вибрация тактильный отклик уведомления скорость",
        "data" to "backup restore export import encrypted copy password erase wipe reset резервная копия резервные копии бэкап восстановление экспорт импорт шифрование пароль удаление стереть сброс данных",
        "service" to "updates update url xray memory обновления адрес память ядро",
        "traffic" to "traffic usage apps limit mobile wifi трафик приложения лимит мобильная сеть",
        "diagnostics" to "diagnostics report logs speed test server ping ports диагностика отчёт отчет логи журнал проверка скорости порты",
        "help" to "glossary terms definitions reality doh dns vpn tun xray protocols глоссарий термины определения протоколы",
        "about" to "version licenses open source third party services certificate signature sha256 privacy версия лицензии открытый исходный код сторонние службы сертификат подпись конфиденциальность"
    )
    fun forPage(id: String): String = byPage[id].orEmpty()
}
