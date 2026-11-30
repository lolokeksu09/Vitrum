package app.rayclient

/**
 * Белый список доменов скачивается из чужого репозитория, а домены из него идут мимо VPN.
 * Поэтому оставляем только строки, похожие на домен (и комментарии), и не принимаем подозрительно короткий список.
 */
object Whitelist {
    private val DOMAIN = Regex("""^(?=.{4,253}$)([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9-]{2,63}$""")

    /** Очищенный текст списка или null, если годных доменов меньше 50 (ответ сломан или подменён). */
    fun clean(raw: String): String? {
        val good = StringBuilder()
        var domains = 0
        for (rawLine in raw.lineSequence()) {
            val line = rawLine.trim().lowercase()
            if (line.startsWith("#")) {
                good.append(line).append('\n')
            } else if (DOMAIN.matches(line)) {
                domains++
                good.append(line).append('\n')
            }
        }
        return if (domains < 50) null else good.toString()
    }
}
