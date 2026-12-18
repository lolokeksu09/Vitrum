package app.rayclient

import java.io.File
import java.io.RandomAccessFile

/** Bounded UTF-8 excerpt from the isolated probe log; never reads the whole large file. */
internal object DiagnosticLogTail {
    const val MAX_BYTES = 64 * 1024
    data class Excerpt(val text: String, val cropped: Boolean)

    fun read(file: File, maxBytes: Int = MAX_BYTES): Excerpt {
        require(maxBytes in 1..MAX_BYTES)
        return RandomAccessFile(file, "r").use { input ->
            val end = input.length()
            val start = (end - maxBytes).coerceAtLeast(0L)
            // Inspect the preceding byte to keep a complete first line at the boundary.
            val partial = if (start == 0L) false else {
                input.seek(start - 1)
                input.read() != '\n'.code
            }
            input.seek(start)
            val bytes = ByteArray((end - start).toInt())
            input.readFully(bytes)
            val first = if (partial) bytes.indexOf('\n'.code.toByte()).let {
                if (it < 0) bytes.size else it + 1
            } else 0
            val lines = String(bytes, first, bytes.size - first, Charsets.UTF_8)
                .lineSequence().filter { it.isNotBlank() }.toList().takeLast(8)
                .joinToString("\n") { it.replace(Regex("^\\d{4}/\\d\\d/\\d\\d "), "").take(220) }
            Excerpt(lines, start > 0)
        }
    }
}
