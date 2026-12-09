package app.rayclient

/** Presentation only: no positive claim about leak resistance or unmeasured checks. */
internal enum class ShieldCategory(val title: String) {
    CONNECTION("Защита подключения"),
    IP("IP и интернет"),
    DNS("DNS"),
    DEVICE("Безопасность устройства"),
    BACKGROUND("Работа в фоне")
}

internal object ShieldPresentation {
    fun category(key: String): ShieldCategory = when (key) {
        "ip", "ipv6", "direct" -> ShieldCategory.IP
        "doh", "dnsAudit" -> ShieldCategory.DNS
        "ports", "build", "signature", "installer", "clock", "othervpn", "vpnapps" -> ShieldCategory.DEVICE
        "battery" -> ShieldCategory.BACKGROUND
        else -> ShieldCategory.CONNECTION
    }

    // UI-only observation, never part of the numeric score or automated settings actions.
    fun overviewChecks(checks: List<Check>, dns: DnsInspection?): List<Check> {
        val finding = dns?.let(ShieldAuditPolicy::dnsFinding)
        val warning = finding == AuditFinding.DIRECT_ROUTE || finding == AuditFinding.MIXED_ROUTE
        return checks + Check("DNS", if (warning) St.WARN else St.UNKNOWN,
            if (warning) finding!!.label else "Утечки не проверены", 0, key = "dnsAudit")
    }

    fun attention(checks: List<Check>): List<Check> =
        checks.filter { it.st == St.BAD || it.st == St.WARN }.sortedWith(
            compareBy<Check> { if (it.st == St.BAD) 0 else 1 }.thenBy {
                when (it.key) {
                    "kill", "alwayson" -> 0
                    "ip", "dnsAudit", "signature" -> 1
                    "transport", "subs", "reconnect" -> 2
                    else -> 3
                }
            })

    fun unverified(checks: List<Check>): List<Check> = checks.filter { it.st == St.UNKNOWN }

    /** Evidence source, not a claim that the setting or observation proves protection. */
    fun evidenceLabel(check: Check): String = when (check.key) {
        "ip", "ports" -> "Ограниченная сетевая проверка"
        "dnsAudit" -> "Анализ настроек DNS"
        "ipv6" -> "Фактический маршрут не проверен"
        "clock" -> "Системные данные или свежий сетевой замер"
        "signature", "installer", "build", "battery", "othervpn", "vpnapps" -> "Локальные данные устройства"
        else -> "Настройки приложения и системы"
    }

    fun status(checks: List<Check>): St = when {
        checks.any { it.st == St.BAD } -> St.BAD
        checks.any { it.st == St.WARN } -> St.WARN
        checks.any { it.st == St.UNKNOWN } -> St.UNKNOWN
        checks.any { it.st == St.OK } -> St.OK
        else -> St.INFO
    }

    fun statusLabel(state: St): String = when (state) {
        St.BAD -> "Критичный пункт"
        St.WARN -> "Требует внимания"
        St.UNKNOWN -> "Не проверено"
        St.OK -> "В порядке"
        St.INFO -> "К сведению"
    }

    fun advice(check: Check): String = when (check.key) {
        "dnsAudit" -> if (check.st == St.WARN)
            "Проверьте правила DNS и исключения маршрутизации. Прямой маршрут по настройкам не доказывает утечку."
        else "Откройте раздел DNS и выполните анализ настроек. Он не подтверждает фактические DNS-утечки."
        "alwayson" -> "Проверьте постоянный VPN и блокировку соединений без VPN."
        "battery" -> "Система может закрывать VPN в фоне."
        "ports" -> if (check.st == St.UNKNOWN) "Запустите проверку подключения и портов."
        else "Открытые порты сами по себе не доказывают утечку. Проверьте, какие локальные службы вам необходимы."
        "kill" -> "При сбое VPN трафик может идти напрямую."
        "reconnect" -> "После смены сети соединение может зависнуть."
        "subs" -> "Используйте подписки по HTTPS."
        "transport" -> "Проверьте настройки шифрования сервера."
        "build", "signature" -> "Проверьте источник установки Vitrum."
        "clock" -> "Проверьте автоматическую дату и время."
        "othervpn" -> "Проверьте, работает ли другой VPN."
        "ip" -> if (check.st == St.UNKNOWN)
            "Откройте раздел IP. Сравнение с прямым IP выполняется только с отдельного согласия."
        else "Проверьте выбранный сервер и правила маршрутизации. Сравнение IP не доказывает отсутствие утечек."
        "ipv6" -> "Проверка доступности IPv6 через Xray не доказывает маршрут других приложений."
        else -> "Откройте подробности проверки."
    }
}
