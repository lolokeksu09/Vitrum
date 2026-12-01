package app.rayclient

import java.net.InetAddress
import java.util.concurrent.TimeUnit

/** ICMP measurement via the app-owned ping process, with the existing isReachable fallback when unavailable. */
object IcmpPing {
    sealed class Result {
        class Ok(val ms: Int) : Result()
        object NoReply : Result()
        object Unavailable : Result()
    }

    private val TIME = Regex("time\\s*[=<]\\s*([0-9]+(?:[.,][0-9]+)?)\\s*ms", RegexOption.IGNORE_CASE)
    private val CANNOT = Regex("permission|not permitted|denied|not found|no such|cannot|can't|inaccessible|unknown option|usage", RegexOption.IGNORE_CASE)

    /** Время ответа в мс из вывода `ping`, не меньше 1; null, если ответа нет. */
    fun parseTime(out: String): Int? {
        val v = TIME.find(out)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() ?: return null
        return Math.ceil(v).toInt().coerceAtLeast(1)
    }

    /** Разбор готового вывода: ответ есть / ответа нет / команду выполнить не удалось. */
    fun classify(out: String, exited: Boolean): Result {
        parseTime(out)?.let { return Result.Ok(it) }
        return if (!exited || CANNOT.containsMatchIn(out)) Result.Unavailable else Result.NoReply
    }

    private fun viaApp(ip: String): Result = try {
        val p = ProcessBuilder("ping", "-c", "1", "-W", "3", ip).redirectErrorStream(true).start()
        val text = StringBuilder()
        val reader = Thread { runCatching { p.inputStream.bufferedReader().useLines { ls -> ls.take(50).forEach { text.append(it).append('\n') } } } }.apply { isDaemon = true; start() }
        val done = p.waitFor(6, TimeUnit.SECONDS)
        if (!done) p.destroyForcibly()
        reader.join(500)
        classify(text.toString(), done)
    } catch (_: Exception) { Result.Unavailable }

    /** Latency in ms, or -1. */
    fun ping(addr: InetAddress): Int {
        val ip = addr.hostAddress ?: return -1
        val r = viaApp(ip)
        return when (r) {
            is Result.Ok -> r.ms
            Result.NoReply -> -1
            Result.Unavailable -> {
                val t0 = System.nanoTime()
                if (addr.isReachable(3000)) ((System.nanoTime() - t0) / 1_000_000).toInt().coerceAtLeast(1) else -1
            }
        }
    }
}
