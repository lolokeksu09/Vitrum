package app.rayclient

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Счётчик для перерисовки журнала. */
object ConnLogUi { var version by mutableIntStateOf(0) }

class ParsedConn(val host: String, val port: Int, val proto: String, val out: Int, val viaRule: Boolean)

/** Запись журнала. out: 0 через VPN, 1 напрямую, 2 заблокировано. */
data class ConnEntry(val host: String, val isIp: Boolean, val port: Int, val proto: String, val out: Int, val count: Int, val last: Long, val viaRule: Boolean) {
    val key: String get() = "$host|$out"
}

/**
 * Журнал соединений: разбирает access-лог Xray и держит последние адреса в памяти. Сам Xray пишет access-лог во временный файл в filesDir
 * (обрезается на 2 МБ и стирается при отключении). Какое приложение сделало запрос, Xray не сообщает, поэтому журнал по адресам, а не по программам.
 */
object ConnLog {
    private const val MAX = 400
    private val entries = LinkedHashMap<String, ConnEntry>()
    private var reader: Thread? = null
    private var readerEpoch = 0L
    private var clearEpoch = 0L
    private val published = MutableStateFlow<List<ConnEntry>>(emptyList())
    val snapshots = published.asStateFlow()
    private val re = Regex("""accepted\s+(\S+)\s+\[([^\]\s]+)\s+(->|>>)\s+([^\]\s]+)\]""")
    private val ipv4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    /** Строка access-лога → соединение. Скрывает служебные входы (замеры, DNS самого Xray). Стрелка «->» — сработало правило, «>>» — выход по умолчанию. */
    fun parse(line: String): ParsedConn? {
        val m = re.find(line) ?: return null
        val inbound = m.groupValues[2]; val out = m.groupValues[4]
        if (inbound == "probe-in" || inbound == "dns-internal" || out == "dns-out") return null
        var tgt = m.groupValues[1]
        var proto = "tcp"
        for (p in listOf("tcp:", "udp:")) if (tgt.startsWith(p)) { proto = p.dropLast(1); tgt = tgt.removePrefix(p) }
        tgt = tgt.removePrefix("https://").removePrefix("http://").removePrefix("//")
        val i = tgt.lastIndexOf(':'); if (i <= 0) return null
        val port = tgt.substring(i + 1).toIntOrNull() ?: return null
        val host = tgt.substring(0, i).removePrefix("[").removeSuffix("]")
        if (host.isEmpty()) return null
        val o = when (out) { "proxy" -> 0; "direct" -> 1; "block" -> 2; else -> return null }
        return ParsedConn(host, port, proto, o, m.groupValues[3] == "->")
    }

    fun isIp(host: String) = host.contains(':') || ipv4.matches(host)

    @Synchronized fun add(p: ParsedConn, now: Long = System.currentTimeMillis()) {
        append(p, now)
        publish()
    }

    private fun append(p: ParsedConn, now: Long) {
        val key = "${p.host}|${p.out}"
        val previous = entries.remove(key)
        val e = previous?.copy(count = previous.count + 1, last = now, viaRule = p.viaRule)
            ?: ConnEntry(p.host, isIp(p.host), p.port, p.proto, p.out, 1, now, p.viaRule)
        entries[key] = e
        while (entries.size > MAX) entries.remove(entries.keys.first())
    }

    private fun publish() {
        published.value = entries.values.toList()
        ConnLogUi.version++
    }

    fun feed(line: String) { parse(line)?.let { add(it) } }

    /** Основной домен («rr1.sn-x.googlevideo.com» → «googlevideo.com»); для двухуровневых зон вроде co.uk берётся три метки. */
    fun baseDomain(host: String): String {
        if (isIp(host)) return host
        val l = host.split('.'); if (l.size <= 2) return host
        val sld = setOf("co", "com", "org", "net", "gov", "edu", "ac")
        return if (l.last().length == 2 && l[l.size - 2] in sld && l.size >= 3) l.takeLast(3).joinToString(".") else l.takeLast(2).joinToString(".")
    }

    /** Projection uses one immutable snapshot for rows and totals. */
    fun snapshot(group: Boolean): List<ConnEntry> = project(snapshots.value, group)

    fun project(src: List<ConnEntry>, group: Boolean): List<ConnEntry> {
        if (!group) return src.sortedByDescending { it.last }
        val grouped = LinkedHashMap<String, ConnEntry>()
        for (e in src) {
            val b = if (e.isIp) e.host else baseDomain(e.host)
            val key = "$b|${e.out}"
            val old = grouped[key]
            grouped[key] = if (old == null) e.copy(host = b)
            else old.copy(count = old.count + e.count, last = maxOf(old.last, e.last),
                viaRule = if (e.last > old.last) e.viaRule else old.viaRule)
        }
        return grouped.values.sortedByDescending { it.last }
    }

    fun totals(): IntArray = totals(snapshots.value)
    fun totals(src: List<ConnEntry>): IntArray =
        IntArray(3).also { t -> src.forEach { t[it.out] += it.count } }

    @Synchronized fun clear() {
        clearEpoch++
        entries.clear()
        publish()
    }

    /** An old reader cannot publish after STOP or clear, even if a read was already in progress. */
    internal fun mayPublish(reader: Long, currentReader: Long, cleared: Long, currentClear: Long): Boolean =
        reader == currentReader && cleared == currentClear

    @Synchronized fun startReader(file: File) {
        stopReader()
        val epoch = readerEpoch
        val t = Thread({
            var pos = 0L
            try {
                while (!Thread.currentThread().isInterrupted) {
                    val revision = synchronized(this) {
                        if (epoch != readerEpoch) return@Thread
                        clearEpoch
                    }
                    if (file.exists()) {
                        val batch = mutableListOf<ParsedConn>()
                        RandomAccessFile(file, "r").use { raf ->
                            val len = raf.length()
                            if (len < pos) pos = 0
                            if (len > pos) {
                                val buf = ByteArray((len - pos).coerceAtMost(1_000_000L).toInt())
                                raf.seek(pos); raf.readFully(buf)
                                val text = String(buf, Charsets.ISO_8859_1)
                                val nl = text.lastIndexOf('\n')
                                if (nl >= 0) {
                                    text.substring(0, nl).lineSequence().mapNotNull(::parse).forEach { batch += it }
                                    pos += nl + 1
                                }
                            }
                        }
                        synchronized(this) {
                            if (epoch != readerEpoch) return@Thread
                            if (mayPublish(epoch, readerEpoch, revision, clearEpoch) && batch.isNotEmpty()) {
                                val now = System.currentTimeMillis()
                                batch.forEach { append(it, now) }
                                publish()
                            }
                            if (file.length() > 2_000_000L) {
                                runCatching { RandomAccessFile(file, "rw").use { it.setLength(0) } }
                                pos = 0
                            }
                        }
                    }
                    Thread.sleep(800)
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (_: java.io.IOException) {
                // File may be replaced during Xray restart; next reader belongs to the new session.
            }
        }, "VitrumConnLog")
        t.isDaemon = true
        reader = t
        t.start()
    }

    @Synchronized fun stopReader() {
        readerEpoch++
        reader?.interrupt()
        reader = null
    }
}
