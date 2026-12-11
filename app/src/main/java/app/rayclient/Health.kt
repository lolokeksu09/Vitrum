package app.rayclient

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Persist stable IDs, never enum ordinals or user-provided strings. */
enum class HealthMethod(val code: Int) {
    UNKNOWN(0), HEAD(1), QUICK(2), MONITOR(3), GAME(4);
    companion object {
        fun fromCode(code: Int): HealthMethod = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}
class Sample(val t: Long, val ok: Boolean, val ms: Int, val method: HealthMethod = HealthMethod.UNKNOWN)
data class MethodStat(val method: HealthMethod, val n: Int, val uptime: Double, val medianMs: Int, val lastAt: Long)
class Stat(val n: Int, val uptime: Double, val medianMs: Int, val dots: List<Boolean>,
    val methods: List<MethodStat> = emptyList())

/** Счётчик для перерисовки списков при изменении истории. */
object HealthUi { var version by mutableIntStateOf(0) }

/** История проверок серверов (по ссылке: id серверов меняются при обновлении подписки) и рейтинг стабильности. */
object Health {
    private const val MAX = 200
    private const val KEEP_MS = 7L * 24 * 3600 * 1000
    private const val DAY_MS = 24L * 3600 * 1000
    internal const val TOTAL_LIMIT = 100_000
    internal const val SERVER_LIMIT = 2_000
    private const val FILE_LIMIT = 8 * 1024 * 1024
    private val historyKey = Regex("[0-9a-f]{16}")
    private val map = LinkedHashMap<String, ArrayDeque<Sample>>()
    private var total = 0
    private val diskSnapshot = HealthDiskSnapshot()

    /** Derived catalog summaries only, keyed by the existing non-credential history hash.
     * Bounded by the history buckets; invalidated on writes, eviction and restore. */
    private data class CachedSummary(val computedAt: Long, val validThrough: Long, val value: Stat?)
    private val catalogCache = HashMap<String, CachedSummary>()

    /** Evict expired buckets periodically, then oldest recorded samples if the cap is reached. */
    private var lastPrune = Long.MIN_VALUE
    private fun prune(now: Long, force: Boolean = false) {
        if (force || lastPrune == Long.MIN_VALUE || now < lastPrune || now - lastPrune >= DAY_MS) {
            val it = map.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                val q = entry.value
                val before = q.size
                q.removeAll { sample -> sample.t < now - KEEP_MS }
                total -= before - q.size
                if (before != q.size) {
                    catalogCache.remove(entry.key)
                    diskSnapshot.invalidate()
                }
                if (q.isEmpty()) it.remove()
            }
            lastPrune = now
        }
        while (map.size > SERVER_LIMIT) {
            val oldest = map.minByOrNull { (_, q) -> q.maxOf { it.t } } ?: break
            total -= oldest.value.size
            diskSnapshot.invalidate()
            map.remove(oldest.key)
            catalogCache.remove(oldest.key)
        }
        while (total > TOTAL_LIMIT) {
            val oldest = map.minByOrNull { (_, q) -> q.first().t } ?: break
            oldest.value.removeFirst()
            diskSnapshot.invalidate()
            catalogCache.remove(oldest.key)
            total--
            if (oldest.value.isEmpty()) map.remove(oldest.key)
        }
    }

    /** В истории вместо ссылки хранится её хэш: ключи серверов не лежат на диске в открытом виде. */
    private fun k(link: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(link.toByteArray())
        val hex = "0123456789abcdef"
        return String(CharArray(16) { i ->
            val byte = digest[i / 2].toInt() and 0xff
            hex[if (i % 2 == 0) byte ushr 4 else byte and 15]
        })
    }
    @Volatile var onChange: (() -> Unit)? = null

    @Synchronized fun add(link: String, ok: Boolean, ms: Int, now: Long = System.currentTimeMillis(),
        method: HealthMethod = HealthMethod.UNKNOWN) {
        val key = k(link)
        diskSnapshot.invalidate()
        catalogCache.remove(key)
        val q = map.getOrPut(key) { ArrayDeque() }
        q.addLast(Sample(now, ok, if (ok) ms else -1, method))
        total++
        while (q.size > MAX) { q.removeFirst(); total-- }
        while (q.isNotEmpty() && now - q.first().t > KEEP_MS) { q.removeFirst(); total-- }
        prune(now)
        onChange?.invoke()
    }

    /** Статистика за последние сутки или null, если замеров за сутки нет. */
    @Synchronized fun stats(link: String, now: Long = System.currentTimeMillis()): Stat? =
        map[k(link)]?.let { summarize(it, now, false) }

    @Synchronized fun catalogStats(link: String, now: Long = System.currentTimeMillis()): Stat? {
        val key = k(link)
        val samples = map[key] ?: return null
        catalogCache[key]?.let { cached ->
            if (now >= cached.computedAt && now <= cached.validThrough) return cached.value
        }
        // The existing 24-hour window includes the exact boundary. Recompute on
        // the first millisecond after the oldest included observation expires.
        val oldest = samples.asSequence().filter { now - it.t <= DAY_MS }.minOfOrNull { it.t }
        val through = oldest?.let { if (it > Long.MAX_VALUE - DAY_MS) Long.MAX_VALUE else it + DAY_MS }
            ?: Long.MAX_VALUE
        val value = summarize(samples, now, true)
        catalogCache[key] = CachedSummary(now, through, value)
        return value
    }

    @Synchronized internal fun smartSamples(link: String, now: Long): List<Sample> =
        map[k(link)]?.filter { it.t in (now - DAY_MS)..now && SmartConnectPolicy.comparable(it.method) }
            ?: emptyList()

    /** Read retained history only for explicit comparison. Does not alter ranking or disk format. */
    @Synchronized internal fun comparisonStats(link: String, period: CatalogHistoryPeriod, now: Long): List<ComparisonMethodStat> =
        CatalogComparison.summarize(map[k(link)].orEmpty(), period, now)

    private fun summarize(samples: Collection<Sample>, now: Long, includeMethods: Boolean): Stat? {
        val day = samples.filter { now - it.t <= DAY_MS }
        if (day.isEmpty()) return null
        fun median(rows: List<Sample>): Int = if (rows.isEmpty()) 0 else rows.map { it.ms }.sorted()[rows.size / 2]
        val oks = day.filter { it.ok }
        val methods = if (includeMethods) day.groupBy { it.method }.entries.sortedBy { it.key.code }.map { (method, rows) ->
            val good = rows.filter { it.ok }
            MethodStat(method, rows.size, good.size.toDouble() / rows.size, median(good), rows.maxOf { it.t })
        } else emptyList()
        return Stat(day.size, oks.size.toDouble() / day.size, median(oks), day.takeLast(12).map { it.ok }, methods)
    }

    /** Рейтинг 0..1: 70% доля успешных замеров за сутки (нужно хотя бы 3), 30% задержка. Нет данных — нейтральные 0.5. */
    @Synchronized fun rank(link: String, pingNow: Int? = null, now: Long = System.currentTimeMillis()): Double {
        val ping = pingNow?.takeIf { it > 0 }
        val samples = map[k(link)] ?: return rankFromValues(0.5, ping)
        // The ranking path needs neither timeline dots nor per-method summaries.
        // When an actual positive ping exists, the historical median is unused.
        val times = if (ping == null) IntArray(samples.size) else null
        var count = 0
        var good = 0
        for (sample in samples) {
            if (now - sample.t > DAY_MS) continue
            count++
            if (sample.ok) {
                times?.set(good, sample.ms)
                good++
            }
        }
        val uptime = if (count >= 3) good.toDouble() / count else 0.5
        val latency = ping ?: if (times != null && good > 0) {
            java.util.Arrays.sort(times, 0, good)
            times[good / 2].takeIf { it > 0 }
        } else null
        return rankFromValues(uptime, latency)
    }

    internal fun rankFromStats(st: Stat?, pingNow: Int?): Double =
        rankFromValues(st?.takeIf { it.n >= 3 }?.uptime ?: 0.5,
            pingNow?.takeIf { it > 0 } ?: st?.medianMs?.takeIf { it > 0 })

    private fun rankFromValues(up: Double, ms: Int?): Double {
        val lat = if (ms == null) 0.5 else (1.0 - (ms - 50) / 450.0).coerceIn(0.0, 1.0)
        return 0.7 * up + 0.3 * lat
    }

    @Synchronized fun count(): Int = total

    @Synchronized fun clear() {
        diskSnapshot.invalidate()
        map.clear(); catalogCache.clear(); total = 0; lastPrune = Long.MIN_VALUE; onChange?.invoke()
    }

    /** Backups still need a string, but share the same streaming encoder as disk saves. */
    @Synchronized fun toJson(): String = buildString { HealthJsonWriter.write(map, this) }

    /** Serialize the existing coherent history directly into a buffered atomic candidate. */
    @Synchronized internal fun writeSnapshot(target: File) {
        SafeFileReplace.writeUtf8(target) { writer -> HealthJsonWriter.write(map, writer) }
    }

    @Synchronized fun fromJson(s: String, now: Long? = null) {
        require(s.length <= FILE_LIMIT)
        val o = JSONObject(s)
        val loaded = LinkedHashMap<String, ArrayDeque<Sample>>()
        var newest = Long.MIN_VALUE
        o.keys().forEach { raw ->
            val key = if ("://" in raw) k(raw) else raw
            if (!historyKey.matches(key)) return@forEach
            val a = o.getJSONArray(raw)
            val q = ArrayDeque<Sample>()
            var ordered = true
            for (i in maxOf(0, a.length() - MAX) until a.length()) {
                val row = a.getJSONArray(i)
                val t = row.getLong(0)
                val ok = row.getInt(1) == 1
                val ms = if (ok) row.getInt(2) else -1
                if (t <= 0 || (ok && ms < 0)) continue
                if (q.lastOrNull()?.let { it.t > t } == true) ordered = false
                q.addLast(Sample(t, ok, ms, HealthMethod.fromCode(row.optInt(3, 0))))
                newest = maxOf(newest, t)
            }
            // Normal saves already preserve chronological order. Legacy/out-of-order
            // rows still take the same stable sorting path.
            if (q.isNotEmpty()) loaded[key] = if (ordered) q else ArrayDeque(q.sortedBy { it.t })
        }
        diskSnapshot.invalidate()
        map.clear()
        map.putAll(loaded)
        catalogCache.clear()
        total = map.values.sumOf { it.size }
        lastPrune = Long.MIN_VALUE
        prune(now ?: newest.takeIf { it != Long.MIN_VALUE } ?: System.currentTimeMillis(), true)
    }

    fun load(ctx: Context) {
        runCatching {
            File(ctx.filesDir, "health.json").takeIf { it.exists() }?.inputStream()?.use {
                fromJson(BoundedNetworkInput.readUtf8(it, FILE_LIMIT), System.currentTimeMillis())
            }
        }
        onChange?.invoke()
    }
    /** Pruning must run even on a clean revision; it may itself change persisted history.
     * Return true only if a replacement was actually written. */
    @Synchronized internal fun saveIfChanged(target: File, now: Long): Boolean {
        prune(now, true)
        return diskSnapshot.persist(target) { writeSnapshot(target) }
    }

    @Synchronized fun save(ctx: Context) {
        if (AppState.frozen) return
        runCatching { saveIfChanged(File(ctx.filesDir, "health.json"), System.currentTimeMillis()) }
    }
}
