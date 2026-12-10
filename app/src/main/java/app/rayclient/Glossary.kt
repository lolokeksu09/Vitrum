package app.rayclient

internal enum class HelpCategory(val title: String) {
    CONNECTION("Подключение"),
    PROTECTION("Защита"),
    ROUTING("Маршрутизация"),
    DIAGNOSTICS("Диагностика")
}

internal data class HelpTopic(val id: String, val category: HelpCategory, val term: String, val text: String)

/** One source of truth for the original definitions, categories and bilingual search. */
internal object HelpCatalog {
    val topics: List<HelpTopic> = listOf(
        HelpTopic("subscription", HelpCategory.CONNECTION, "Подписка", "Ссылка, по которой приложение получает от вашего VPN-сервиса список серверов и обновляет его. Её выдают в боте или личном кабинете сервиса."),
        HelpTopic("xray", HelpCategory.CONNECTION, "Xray", "Программа-ядро внутри приложения: она устанавливает защищённое соединение с выбранным сервером и пропускает через него трафик."),
        HelpTopic("protocols", HelpCategory.CONNECTION, "VLESS, VMess, Trojan, Shadowsocks, Hysteria2", "Протоколы: способы, которыми приложение «разговаривает» с сервером. В подписке их может быть несколько. Hysteria2 работает поверх UDP, остальные в основном поверх TCP."),
        HelpTopic("reality_tls", HelpCategory.CONNECTION, "Reality и TLS", "Способы замаскировать соединение под обычное посещение сайта. Reality повторяет поведение настоящего сайта и не требует собственного домена и сертификата, TLS использует обычный сертификат."),
        HelpTopic("transports", HelpCategory.CONNECTION, "XHTTP, WebSocket, gRPC", "Транспорт: в какой «упаковке» трафик едет до сервера. Его выбирает ваш VPN-сервис, менять ничего не нужно."),
        HelpTopic("bridge", HelpCategory.CONNECTION, "Мост (в названии сервера)", "Название вида «Россия → страна» обычно означает мост: соединение сначала идёт на узел в России, а оттуда в другую страну. Такие серверы помогают, когда провайдер ограничивает заграничный трафик."),
        HelpTopic("kill_switch", HelpCategory.PROTECTION, "Kill switch", "Защита от утечки: если соединение с VPN оборвалось, интернет блокируется, а не уходит напрямую, пока вы не нажмёте «Отключиться». Если приложение закроет система, защита пропадёт: для постоянной защиты включите «Постоянный VPN» в настройках Android."),
        HelpTopic("split_tunnel", HelpCategory.ROUTING, "Раздельное туннелирование", "Часть трафика идёт через VPN, часть напрямую: по приложениям, по доменам и адресам или режимом «Все, кроме РФ»."),
        HelpTopic("profile", HelpCategory.ROUTING, "Профиль маршрутизации", "Набор правил: что пускать через VPN, что напрямую, что блокировать. Можно держать несколько профилей и переключать их, в том числе автоматически сценариями."),
        HelpTopic("dns", HelpCategory.ROUTING, "DNS и DoH", "DNS переводит имя сайта в адрес. DoH шифрует эти запросы, поэтому по дороге их нельзя подсмотреть или подменить."),
        HelpTopic("geo", HelpCategory.ROUTING, "geosite и geoip", "Готовые списки доменов (geosite) и IP-адресов (geoip) по странам и сервисам, например geoip:ru или geosite:telegram. Их можно использовать в правилах."),
        HelpTopic("latency", HelpCategory.DIAGNOSTICS, "Пинг, джиттер, потери", "Пинг: за сколько миллисекунд приходит ответ. Джиттер: насколько он «прыгает» от замера к замеру. Потери: доля запросов без ответа. Для игр важны все три."),
        HelpTopic("head", HelpCategory.DIAGNOSTICS, "Замер HEAD", "Приложение отправляет сквозь сервер маленький запрос и меряет время ответа. Это честнее, чем просто проверить, открыт ли порт сервера."),
        HelpTopic("stability", HelpCategory.DIAGNOSTICS, "Рейтинг стабильности", "Доля успешных проверок за сутки (70%) плюс задержка (30%). Нужно хотя бы три замера. По нему работают «Авто-выбор» и автопереключение."),
        HelpTopic("shield", HelpCategory.PROTECTION, "Щит приватности", "Оценка защиты по вашим настройкам и по проверке сети, с советами. Показывает, что можно усилить."),
        HelpTopic("log", HelpCategory.PROTECTION, "Журнал соединений", "Список адресов, куда ходил трафик, и что с ними сделал Xray: через VPN, напрямую или блокировка. Пока VPN включён, лежит во временном файле в закрытой папке приложения; при отключении стирается."),
    )

    fun search(query: String, translate: (String) -> String): List<HelpTopic> {
        if (query.isBlank()) return topics
        return topics.filter {
            SettingsSearch.matches(query, it.term + " " + translate(it.term),
                it.text + " " + translate(it.text))
        }.sortedByDescending { SettingsSearch.titleRank(query, it.term, translate(it.term)) }
    }

    fun toggle(current: String?, id: String): String? = if (current == id) null else id
}

// Preserve the original glossary API and definition order.
val GLOSSARY: List<Pair<String, String>> = HelpCatalog.topics.map { it.term to it.text }
