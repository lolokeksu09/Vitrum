package app.rayclient

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.Reader
import java.net.SocketTimeoutException

/** Limit bytes before allocation, including streams with no Content-Length. */
internal object BoundedNetworkInput {
    fun readUtf8(input: InputStream, maxBytes: Int): String = readUtf8(input, maxBytes) {}

    fun readUtf8(input: InputStream, maxBytes: Int, check: () -> Unit): String {
        require(maxBytes > 0 && maxBytes < Int.MAX_VALUE)
        val out = ByteArrayOutputStream(minOf(maxBytes, 8192))
        val buffer = ByteArray(minOf(maxBytes, 8192))
        var remaining = maxBytes
        while (remaining > 0) {
            check()
            val n = input.read(buffer, 0, minOf(buffer.size, remaining))
            check()
            if (n < 0) return out.toString(Charsets.UTF_8.name())
            if (n == 0) throw IOException("empty network read")
            out.write(buffer, 0, n)
            remaining -= n
        }
        check()
        val extra = input.read()
        check()
        if (extra != -1) throw IOException("network response exceeds limit")
        return out.toString(Charsets.UTF_8.name())
    }

    /** Read no more than the displayed prefix; never buffer an entire IP response. */
    fun prefix(reader: Reader, maxChars: Int, check: () -> Unit = {}): String {
        require(maxChars > 0)
        val out = StringBuilder(minOf(maxChars, 512))
        val buffer = CharArray(minOf(maxChars, 512))
        while (out.length < maxChars) {
            check()
            val n = reader.read(buffer, 0, minOf(buffer.size, maxChars - out.length))
            if (n < 0) break
            if (n == 0) throw IOException("empty network read")
            out.append(buffer, 0, n)
        }
        check()
        return out.toString()
    }

    /** Bound an individual line and the aggregate header, with a monotonic deadline. */
    class HttpReader(private val reader: Reader, private val check: () -> Unit,
                     private val maxLine: Int = 8192, private val maxHeader: Int = 32768) {
        private var consumed = 0
        fun line(): String? {
            val out = StringBuilder()
            while (true) {
                check()
                val c = reader.read()
                if (c == -1) {
                    if (out.isEmpty()) return null
                    throw EOFException("incomplete HTTP line")
                }
                if (++consumed > maxHeader) throw IOException("HTTP header exceeds limit")
                if (c == '\n'.code) return out.toString().removeSuffix("\r")
                if (out.length >= maxLine) throw IOException("HTTP line exceeds limit")
                out.append(c.toChar())
            }
        }
        fun skipHeaders() {
            while (true) {
                val line = line() ?: throw EOFException("incomplete HTTP header")
                if (line.isEmpty()) return
            }
        }
    }

    fun deadline(startNanos: Long, timeoutMs: Int, now: () -> Long = System::nanoTime): () -> Unit = {
        if (now() - startNanos >= timeoutMs.toLong() * 1_000_000L) throw SocketTimeoutException("total timeout")
    }
}
