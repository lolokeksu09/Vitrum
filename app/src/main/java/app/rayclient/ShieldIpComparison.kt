package app.rayclient

/** Compare only literal addresses of the same family; never resolve hostnames.
 * Different addresses are limited observations, not proof of TUN isolation.
 */
internal object ShieldIpComparison {
    enum class Result { SAME, DIFFERENT, UNKNOWN }

    fun compare(direct: String?, exit: String?): Result {
        if (direct == null || exit == null) return Result.UNKNOWN
        val a = bytes(direct) ?: return Result.UNKNOWN
        val b = bytes(exit) ?: return Result.UNKNOWN
        if (a.size != b.size) return Result.UNKNOWN
        return if (a.contentEquals(b)) Result.SAME else Result.DIFFERENT
    }

    private fun bytes(value: String): ByteArray? =
        if (RuleCheck.isIpv4(value)) value.split('.').map { it.toInt().toByte() }.toByteArray()
        else RuleCheck.ipv6Bytes(value)
}
