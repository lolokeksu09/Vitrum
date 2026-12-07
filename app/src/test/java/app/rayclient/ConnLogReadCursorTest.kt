package app.rayclient

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import org.junit.Assert.*
import org.junit.Test

class ConnLogReadCursorTest {
    private fun withLog(content: String, work: (File) -> Unit) {
        val file = File.createTempFile("vitrum-log-", ".txt")
        try {
            file.writeText(content, Charsets.ISO_8859_1)
            work(file)
        } finally { file.delete() }
    }

    private fun read(file: File, cursor: ConnLogReadCursor, lines: MutableList<String>) {
        RandomAccessFile(file, "r").use { cursor.read(it) { line -> lines += line } }
    }

    private fun end(file: File): ConnLogBoundary =
        RandomAccessFile(file, "r").use { ConnLogReadCursor.end(it) }

    @Test fun splitLinesAreEmittedOnlyWhenComplete() = withLog("one\npar") { file ->
        val cursor = ConnLogReadCursor(maxReadBytes = 4)
        val lines = mutableListOf<String>()
        read(file, cursor, lines)
        read(file, cursor, lines)
        assertEquals(listOf("one"), lines)
        assertEquals(7L, cursor.position)
        file.appendText("tial\n")
        read(file, cursor, lines)
        assertEquals(listOf("one"), lines)
        read(file, cursor, lines)
        assertEquals(listOf("one", "partial"), lines)
    }

    @Test fun oversizedLineCannotStallOrBecomeAnEntry() = withLog("123456789012345\nok\n") { file ->
        val cursor = ConnLogReadCursor(maxReadBytes = 4, maxLineBytes = 8)
        val lines = mutableListOf<String>()
        repeat(5) { read(file, cursor, lines) }
        assertEquals(file.length(), cursor.position)
        assertEquals(listOf("ok"), lines)
    }

    @Test fun lineAtLimitIsStillAccepted() = withLog("12345678\n") { file ->
        val cursor = ConnLogReadCursor(maxReadBytes = 3, maxLineBytes = 8)
        val lines = mutableListOf<String>()
        repeat(3) { read(file, cursor, lines) }
        assertEquals(listOf("12345678"), lines)
    }

    @Test fun clearSkipsUnreadOldBacklog() = withLog("old1\nold2\nold3\n") { file ->
        val cursor = ConnLogReadCursor(maxReadBytes = 5)
        val lines = mutableListOf<String>()
        read(file, cursor, lines)
        assertEquals(listOf("old1"), lines)
        lines.clear()
        val boundary = end(file)
        file.appendText("new\n")
        cursor.reset(boundary)
        read(file, cursor, lines)
        assertEquals(listOf("new"), lines)
    }

    @Test fun clearDiscardsSuffixOfPartialOldLine() = withLog("old-part") { file ->
        val cursor = ConnLogReadCursor()
        val lines = mutableListOf<String>()
        read(file, cursor, lines)
        cursor.reset(end(file))
        file.appendText("-suffix\nnew\n")
        read(file, cursor, lines)
        assertEquals(listOf("new"), lines)
    }

    @Test fun fileTruncationDropsBufferedPartialLine() = withLog("first\nold-partial") { file ->
        val cursor = ConnLogReadCursor()
        val lines = mutableListOf<String>()
        read(file, cursor, lines)
        file.writeText("new\n")
        read(file, cursor, lines)
        assertEquals(listOf("first", "new"), lines)
        assertEquals(4L, cursor.position)
    }

    @Test fun noNewBytesDoesNotRepeatEntries() = withLog("one\n") { file ->
        val cursor = ConnLogReadCursor()
        val lines = mutableListOf<String>()
        repeat(4) { read(file, cursor, lines) }
        assertEquals(listOf("one"), lines)
        assertEquals(file.length(), cursor.position)
    }

    @Test fun readFailureLeavesCursorAvailableForRetry() = withLog("one\ntwo\n") { file ->
        val cursor = ConnLogReadCursor(maxReadBytes = 4)
        val lines = mutableListOf<String>()
        read(file, cursor, lines)
        val closed = RandomAccessFile(file, "r")
        closed.close()
        try {
            cursor.read(closed) { lines += it }
            fail("closed file must fail")
        } catch (_: IOException) {}
        assertEquals(4L, cursor.position)
        read(file, cursor, lines)
        assertEquals(listOf("one", "two"), lines)
    }
}
