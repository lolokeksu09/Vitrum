package app.rayclient

import java.net.InetAddress
import java.io.File
import java.io.RandomAccessFile
import java.io.IOException

/**
 * Проверка содержимого скачанного geoip.dat до того, как он заменит рабочую базу. Контрольная сумма из того же релиза доказывает
 * целостность, но не подлинность: подмена метки `private` на `0.0.0.0/0` пустила бы весь интернет мимо VPN («Локальная сеть» и «Кроме России»).
 * Проверяются только метки, которыми пользуется приложение; остальные страны могут быть любыми (у `us` бывает и /7).
 */
object GeoSanity {
    class Cidr(val ip: ByteArray, val prefix: Int)

    /** Метки с правилом «напрямую»: узкие диапазоны и небольшая доля адресного пространства. */
    private val GUARDED = setOf("ru", "ru-whitelist", "telegram")
    private val WANTED = GUARDED + "private"
    /** Доля IPv4 (в процентах) для метки; у `ru` сейчас около 1,1%, у `ru-whitelist` около 0,8%. */
    private const val MAX_SHARE = 3.0
    private const val MIN_V4_PREFIX = 8
    private const val MIN_V6_PREFIX = 16

    /** Зарезервированные диапазоны, из которых может состоять `private`. Любой другой диапазон в этой метке считается подменой. */
    private val RESERVED: List<Cidr> = listOf(
        "0.0.0.0/8", "10.0.0.0/8", "100.64.0.0/10", "127.0.0.0/8", "169.254.0.0/16", "172.16.0.0/12", "192.0.0.0/24", "192.0.2.0/24",
        "192.88.99.0/24", "192.168.0.0/16", "198.18.0.0/15", "198.51.100.0/24", "203.0.113.0/24", "224.0.0.0/3",
        "::/127", "::1/128", "fc00::/7", "fe80::/10", "ff00::/8", "2001:db8::/32", "100::/64",
    ).map { s -> Cidr(InetAddress.getByName(s.substringBefore('/')).address, s.substringAfter('/').toInt()) }

    private interface Source {
        val size: Long
        fun byte(at: Long): Int
        fun bytes(at: Long, length: Int): ByteArray
    }
    private class ArraySource(private val data: ByteArray) : Source {
        override val size = data.size.toLong()
        override fun byte(at: Long) = data[at.toInt()].toInt() and 255
        override fun bytes(at: Long, length: Int) = data.copyOfRange(at.toInt(), at.toInt() + length)
    }
    /** A small page cache avoids a disk seek per protobuf byte. */
    private class FileSource(private val file: RandomAccessFile) : Source {
        override val size = file.length()
        private val page = ByteArray(65536)
        private var start = -1L
        private var count = 0
        override fun byte(at: Long): Int {
            if (at < start || at >= start + count) {
                start = at
                file.seek(at)
                count = file.read(page)
                if (count <= 0) throw IOException("truncated")
            }
            return page[(at - start).toInt()].toInt() and 255
        }
        override fun bytes(at: Long, length: Int): ByteArray {
            if (length == 0) return ByteArray(0)
            if (at >= start && at + length <= start + count)
                return page.copyOfRange((at - start).toInt(), (at - start).toInt() + length)
            return ByteArray(length).also { file.seek(at); file.readFully(it) }
        }
    }
    private class Reader(private val source: Source, private val begin: Long = 0, private val end: Long = source.size) {
        private var p = begin
        fun more() = p < end
        fun varint(): Long {
            var value = 0L
            for (shift in 0..63 step 7) {
                if (p >= end) throw IOException("truncated")
                val c = source.byte(p++)
                if (shift == 63 && c > 1) throw IOException("varint overflow")
                value = value or ((c and 127).toLong() shl shift)
                if (c and 128 == 0) return value
            }
            throw IOException("varint overflow")
        }
        private fun advance(n: Long): Long {
            if (n < 0 || n > end - p) throw IOException("truncated")
            val at = p
            p += n
            return at
        }
        fun slice(): Reader {
            val n = varint()
            val at = advance(n)
            return Reader(source, at, at + n)
        }
        fun bytes(max: Int): ByteArray {
            val n = varint()
            if (n < 0 || n > max) throw IOException("field too large")
            return source.bytes(advance(n), n.toInt())
        }
        fun skip(wire: Int) {
            when (wire) {
                0 -> varint()
                1 -> advance(8)
                2 -> advance(varint())
                5 -> advance(4)
                else -> throw IOException("wire type")
            }
        }
        fun again() = Reader(source, begin, end)
    }

    fun parse(data: ByteArray, wanted: Set<String> = WANTED): Map<String, List<Cidr>> =
        parseSource(ArraySource(data), wanted)

    fun parse(file: File, wanted: Set<String> = WANTED): Map<String, List<Cidr>> =
        RandomAccessFile(file, "r").use { parseSource(FileSource(it), wanted) }

    private fun parseSource(source: Source, wanted: Set<String>): Map<String, List<Cidr>> {
        require(source.size in 1..120_000_000L)
        val out = HashMap<String, MutableList<Cidr>>()
        val all = Reader(source)
        var tags = 0
        var retained = 0
        while (all.more()) {
            val key = all.varint()
            val f = (key shr 3).toInt()
            val wire = (key and 7).toInt()
            if (f != 1 || wire != 2) { all.skip(wire); continue }
            val entry = all.slice()
            val header = entry.again()
            var code: String? = null
            while (header.more()) {
                val k = header.varint()
                val g = (k shr 3).toInt()
                val w = (k and 7).toInt()
                if (g == 1 && w == 2) code = String(header.bytes(256), Charsets.UTF_8).lowercase()
                else header.skip(w)
            }
            tags++
            if (code == null || code !in wanted) continue
            val list = out.getOrPut(code) { ArrayList() }
            while (entry.more()) {
                val k = entry.varint()
                val g = (k shr 3).toInt()
                val w = (k and 7).toInt()
                if (g != 2 || w != 2) { entry.skip(w); continue }
                val cidr = entry.slice()
                var ip: ByteArray? = null
                var prefix = 0L
                while (cidr.more()) {
                    val ck = cidr.varint()
                    val cf = (ck shr 3).toInt()
                    val cw = (ck and 7).toInt()
                    if (cf == 1 && cw == 2) ip = cidr.bytes(16)
                    else if (cf == 2 && cw == 0) prefix = cidr.varint()
                    else cidr.skip(cw)
                }
                if (ip == null || (ip.size != 4 && ip.size != 16) || prefix !in 0L..(ip.size * 8L))
                    throw IOException("invalid CIDR")
                if (++retained > 300_000) throw IOException("too many guarded CIDRs")
                list += Cidr(ip, prefix.toInt())
            }
        }
        if (tags < 50) throw IOException("too few tags")
        return out
    }

    /** Лежит ли диапазон a целиком внутри диапазона net. */
    internal fun inside(a: Cidr, net: Cidr): Boolean {
        if (a.ip.size != net.ip.size || a.prefix < net.prefix) return false
        for (bit in 0 until net.prefix) { val m = 0x80 shr (bit % 8); if ((a.ip[bit / 8].toInt() and m) != (net.ip[bit / 8].toInt() and m)) return false }
        return true
    }

    /** null — база годится; иначе причина отказа по-русски. */
    fun check(data: ByteArray): String? = checkParsed { parse(data) }
    fun check(file: File): String? = checkParsed { parse(file) }

    private fun checkParsed(parse: () -> Map<String, List<Cidr>>): String? {
        val m = try { parse() } catch (_: Exception) { return "файл не разобрался" }
        val priv = m["private"]; if (priv.isNullOrEmpty() || m["ru"].isNullOrEmpty()) return "нет меток private или ru"
        val outside = priv.firstOrNull { c -> RESERVED.none { inside(c, it) } }
        if (outside != null) return "метка private выходит за зарезервированные диапазоны: " + formatCidr(outside)
        for (t in GUARDED) {
            val list = m[t] ?: continue
            val broad = list.firstOrNull { (it.ip.size == 4 && it.prefix < MIN_V4_PREFIX) || (it.ip.size == 16 && it.prefix < MIN_V6_PREFIX) }
            if (broad != null) return "метка $t содержит слишком широкий диапазон: " + formatCidr(broad)
            val share = list.filter { it.ip.size == 4 }.sumOf { 2.0.pow(32 - it.prefix) } / 4294967296.0 * 100
            if (share > MAX_SHARE) return "метка $t занимает слишком большую долю адресов"
        }
        return null
    }

    /** Numeric only: no reverse DNS or untrusted protobuf tag text. Preserve IPv6 width. */
    private fun formatCidr(c: Cidr): String {
        val ip = if (c.ip.size == 4) c.ip.joinToString(".") { (it.toInt() and 255).toString() }
        else c.ip.toList().chunked(2).joinToString(":") { pair ->
            (((pair[0].toInt() and 255) shl 8) or (pair[1].toInt() and 255)).toString(16)
        }
        return "$ip/${c.prefix}"
    }

    private fun Double.pow(e: Int): Double = Math.pow(this, e.toDouble())
}
