package app.rayclient

import java.io.RandomAccessFile

/** End of the log at clear time. A partial old line must not become a new entry. */
internal data class ConnLogBoundary(val offset: Long, val discardPartial: Boolean)

/** One bounded streaming cursor per reader. Preserve incomplete lines across polls,
 * discard oversized lines through their newline, and advance only over bytes read.
 * Access log decoding remains ISO-8859-1, as in the previous reader.
 */
internal class ConnLogReadCursor(
    private val maxReadBytes: Int = 1_000_000,
    maxLineBytes: Int = 16_384
) {
    init { require(maxReadBytes > 0 && maxLineBytes > 0) }

    var position = 0L
        private set
    private var buffer = ByteArray(0)
    private val line = ByteArray(maxLineBytes)
    private var used = 0
    private var discard = false

    fun reset(boundary: ConnLogBoundary = ConnLogBoundary(0, false)) {
        position = boundary.offset
        used = 0
        discard = boundary.discardPartial
    }

    fun read(file: RandomAccessFile, emit: (String) -> Unit) {
        val length = file.length()
        if (length < position) reset()
        val wanted = (length - position).coerceIn(0L, maxReadBytes.toLong()).toInt()
        if (wanted == 0) return
        if (buffer.size < wanted) buffer = ByteArray(wanted)
        file.seek(position)
        val count = file.read(buffer, 0, wanted)
        if (count <= 0) return
        for (i in 0 until count) {
            val b = buffer[i]
            if (b == 10.toByte()) {
                if (!discard) emit(String(line, 0, used, Charsets.ISO_8859_1))
                used = 0
                discard = false
            } else if (!discard) {
                if (used < line.size) line[used++] = b
                else { used = 0; discard = true }
            }
        }
        position += count
    }

    companion object {
        fun end(file: RandomAccessFile): ConnLogBoundary {
            val length = file.length()
            if (length == 0L) return ConnLogBoundary(0, false)
            file.seek(length - 1)
            return ConnLogBoundary(length, file.read() != 10)
        }
    }
}
