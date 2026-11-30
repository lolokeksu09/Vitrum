package app.rayclient

/** Conservative, bounded comparison of enabled user rules only. No geo lookup or network traffic. */
internal object RuleConflictAudit {
    const val MAX_RULES = 256
    const val MAX_TOKENS = 64
    const val MAX_COMPARISONS = 100_000
    data class Conflict(val earlier: Int, val later: Int)
    data class Result(val conflicts: List<Conflict>, val limited: Boolean)
    private data class Net(val bytes: ByteArray, val prefix: Int)
    private val domainPattern = Regex("[a-z0-9.-]+")

    fun inspect(rules: List<Rule>): Result {
        var limited = rules.size > MAX_RULES
        val tokens = rules.take(MAX_RULES).map { r ->
            if (!r.enabled) emptyList() else RuleCheck.tokens(r.value).let {
                if (it.size > MAX_TOKENS) limited = true
                it.take(MAX_TOKENS).filter { token -> RuleCheck.invalid(r.kind, token).isEmpty() }
            }
        }
        val conflicts = mutableListOf<Conflict>()
        var comparisons = 0
        for (later in tokens.indices) {
            if (tokens[later].isEmpty()) continue
            val r = rules[later]
            for (earlier in 0 until later) {
                val e = rules[earlier]
                if (e.kind != r.kind || e.action == r.action || tokens[earlier].isEmpty()) continue
                if (tokens[earlier].any { a -> tokens[later].any { b ->
                    if (++comparisons > MAX_COMPARISONS) return Result(conflicts, true)
                    overlaps(r.kind, a, b)
                } }) {
                    conflicts += Conflict(earlier, later)
                    break
                }
            }
        }
        return Result(conflicts, limited)
    }

    private fun overlaps(kind: Int, a: String, b: String): Boolean = when (kind) {
        0 -> domains(a, b)
        1 -> ips(a, b)
        2 -> {
            val x = ports(a)
            val y = ports(b)
            x != null && y != null && x.first <= y.last && y.first <= x.last
        }
        else -> false
    }

    private fun domains(a: String, b: String): Boolean {
        fun literal(s: String): Pair<String, String>? {
            val prefix = s.substringBefore(':', "domain")
            val value = s.substringAfter(':', s).lowercase(java.util.Locale.ROOT)
            if (prefix !in setOf("domain", "full") || !value.matches(domainPattern)) return null
            return prefix to value
        }
        val x = literal(a) ?: return false
        val y = literal(b) ?: return false
        if (x.second == y.second) return true
        return (x.first == "domain" && y.second.endsWith("." + x.second)) ||
            (y.first == "domain" && x.second.endsWith("." + y.second))
    }

    private fun ports(s: String): IntRange? {
        val first = s.substringBefore('-').toIntOrNull() ?: return null
        val last = s.substringAfter('-', s).toIntOrNull() ?: return null
        return first..last
    }

    private fun net(s: String): Net? {
        val addr = s.substringBefore('/')
        val bytes = when {
            RuleCheck.isIpv4(addr) -> addr.split('.').map { it.toInt().toByte() }.toByteArray()
            RuleCheck.isIpv6(addr) -> RuleCheck.ipv6Bytes(addr) ?: return null
            else -> return null
        }
        val prefix = if ('/' in s) s.substringAfter('/').toIntOrNull() ?: return null else bytes.size * 8
        if (prefix !in 0..bytes.size * 8) return null
        return Net(bytes, prefix)
    }

    private fun ips(a: String, b: String): Boolean {
        val x = net(a) ?: return false
        val y = net(b) ?: return false
        if (x.bytes.size != y.bytes.size) return false
        for (bit in 0 until minOf(x.prefix, y.prefix)) {
            val mask = 0x80 shr (bit % 8)
            if ((x.bytes[bit / 8].toInt() and mask) != (y.bytes[bit / 8].toInt() and mask)) return false
        }
        return true
    }
}
