package app.rayclient

import java.io.File
import java.io.RandomAccessFile
import java.io.IOException
import java.util.Locale

/**
 * Метки `geoip:xx` и `geosite:xx` из баз Xray (geoip.dat, geosite.dat). Если правило ссылается на метку, которой в базе нет,
 * Xray не запускается; поэтому такие метки проверяются при добавлении правила и пропускаются при сборке конфигурации.
 * В файле подряд идут записи; у каждой записи первое поле (номер 1) — название метки. Остальное содержимое записей не читается.
 */
object GeoTags {
    class Known(val geoip: Set<String>, val geosite: Set<String>)
    class Sanitized(val rule: Rule?, val dropped: List<String>)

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
    private class FileSource(private val file: RandomAccessFile) : Source {
        override val size = file.length()
        private val page = ByteArray(64 * 1024)
        private var pageStart = -1L
        private var count = 0
        override fun byte(at: Long): Int {
            if (at < pageStart || at >= pageStart + count) {
                file.seek(at)
                count = file.read(page)
                if (count <= 0) throw IOException("truncated")
                pageStart = at
            }
            return page[(at - pageStart).toInt()].toInt() and 255
        }
        override fun bytes(at: Long, length: Int): ByteArray = ByteArray(length).also {
            file.seek(at)
            file.readFully(it)
        }
    }

    private class Reader(private val source: Source, private var position: Long, private val end: Long) {
        fun more() = position < end
        fun varint(): Long {
            var value = 0L
            for (shift in 0..63 step 7) {
                if (!more()) throw IOException("truncated")
                val b = source.byte(position++)
                if (shift == 63 && b > 1) throw IOException("varint overflow")
                value = value or ((b and 127).toLong() shl shift)
                if (b and 128 == 0) return value
            }
            throw IOException("varint overflow")
        }
        private fun advance(length: Long): Long {
            if (length < 0 || length > end - position) throw IOException("invalid length")
            val start = position
            position += length
            return start
        }
        fun slice(): Reader {
            val length = varint()
            val start = advance(length)
            return Reader(source, start, start + length)
        }
        fun tag(): String {
            val length = varint()
            if (length !in 1..4096L) throw IOException("invalid tag length")
            return String(source.bytes(advance(length), length.toInt()), Charsets.UTF_8).lowercase(Locale.ROOT)
        }
        fun skip(wire: Int) {
            when (wire) {
                0 -> varint()
                1 -> advance(8)
                2 -> advance(varint())
                5 -> advance(4)
                else -> throw IOException("invalid wire type")
            }
        }
    }

    /** Read only the protobuf envelope and tag, skipping CIDR/domain payloads by offset.
     * An incomplete index is not authoritative: return no index rather than dropping valid rules.
     * This is not a replacement for GeoSanity or actual Xray validation.
     */
    private fun parseSource(source: Source): Set<String> {
        val tags = HashSet<String>()
        val all = Reader(source, 0, source.size)
        while (all.more()) {
            val key = all.varint()
            if (key == 0L) throw IOException("invalid field")
            if (key != 10L) { all.skip((key and 7).toInt()); continue }
            val entry = all.slice()
            while (entry.more()) {
                val field = entry.varint()
                if (field == 0L) throw IOException("invalid field")
                if (field == 10L) {
                    tags += entry.tag()
                    break
                }
                entry.skip((field and 7).toInt())
            }
        }
        return tags
    }

    fun parse(data: ByteArray): Set<String> = runCatching { parseSource(ArraySource(data)) }.getOrDefault(emptySet())
    internal fun parse(file: File): Set<String> =
        RandomAccessFile(file, "r").use { parseSource(FileSource(it)) }

    // Only the two live data directories are normally used. Bound other callers' cache growth.
    private val cache = LinkedHashMap<String, Pair<String, Set<String>>>(8, 0.75f, true)
    private fun signature(f: File) = "${f.length()}:${f.lastModified()}"

    private fun tagsOf(f: File): Set<String>? = synchronized(cache) {
        if (!f.isFile) return@synchronized null
        val path = f.absolutePath
        val key = signature(f)
        cache[path]?.let { if (it.first == key) return@synchronized it.second }
        val tags = runCatching { parse(f) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return@synchronized null
        if (!f.isFile || signature(f) != key) return@synchronized null
        cache[path] = key to tags
        if (cache.size > 4) cache.remove(cache.keys.first())
        tags
    }

    /** Метки баз, которыми пользуется Xray (каталог из [GeoData.assetDir]). null — базы не удалось прочитать: тогда ничего не отбрасывается. */
    fun load(dir: String): Known? {
        val ip = tagsOf(File(dir, "geoip.dat")) ?: return null
        val site = tagsOf(File(dir, "geosite.dat")) ?: return null
        return Known(ip, site)
    }

    private fun tokens(s: String) = s.split(',', '\n', ' ', ';').map { it.trim() }.filter { it.isNotEmpty() }

    /** Есть ли у записи вид `geoip:…`/`geosite:…` метка в базе. Остальные записи (домены, адреса, `ext:`) не проверяются. */
    fun known(token: String, k: Known): Boolean {
        val (set, rest) = when {
            token.startsWith("geoip:") -> k.geoip to token.removePrefix("geoip:")
            token.startsWith("geosite:") -> k.geosite to token.removePrefix("geosite:")
            else -> return true
        }
        return rest.trimStart('!').substringBefore('@').lowercase() in set
    }

    /** Правило без неизвестных меток; если ничего не осталось, rule = null. */
    fun sanitize(r: Rule, k: Known?): Sanitized {
        if (k == null || r.kind == 2) return Sanitized(r, emptyList())
        val all = tokens(r.value)
        val bad = all.filter { !known(it, k) }
        if (bad.isEmpty()) return Sanitized(r, emptyList())
        val keep = all - bad.toSet()
        return Sanitized(if (keep.isEmpty()) null else Rule(r.kind, keep.joinToString(", "), r.action, r.enabled), bad)
    }
}
