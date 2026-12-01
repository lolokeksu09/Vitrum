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
        checks.filter { it.st == St.BAD || it.st == St.WARN }.sortedBy { if (it.st == St.BAD) 0 else 1 }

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
        "dnsAudit" -> check.detail
        "alwayson" -> "Проверьте постоянный VPN и блокировку соединений без VPN."
        "battery" -> "Система может закрывать VPN в фоне."
        "ports" -> "Открытые порты сами по себе не доказывают утечку."
        "kill" -> "При сбое VPN трафик может идти напрямую."
        "reconnect" -> "После смены сети соединение может зависнуть."
        "subs" -> "Используйте подписки по HTTPS."
        "transport" -> "Проверьте настройки шифрования сервера."
        "build", "signature" -> "Проверьте источник установки Vitrum."
        "clock" -> "Проверьте автоматическую дату и время."
        "othervpn" -> "Проверьте, работает ли другой VPN."
        "ip" -> "Сравнение IP не доказывает отсутствие утечек."
        else -> "Откройте подробности проверки."
    }
}
