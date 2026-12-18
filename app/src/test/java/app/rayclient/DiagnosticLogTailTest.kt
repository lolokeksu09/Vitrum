package app.rayclient

import java.io.RandomAccessFile
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DiagnosticLogTailTest {
    @Rule @JvmField val folder = TemporaryFolder()

    @Test fun smallLogRetainsLastEightNonblankLinesAndExistingFormatting() {
        val log = folder.newFile()
        assertEquals(DiagnosticLogTail.Excerpt("", false), DiagnosticLogTail.read(log))
        log.writeText("2026/12/18 начало\r\n\r\n" + (1..10).joinToString("\n") { "line-$it" })
        assertEquals(DiagnosticLogTail.Excerpt((3..10).joinToString("\n") { "line-$it" }, false),
            DiagnosticLogTail.read(log))
        log.writeText("2026/12/18 " + "ю".repeat(300))
        assertEquals("ю".repeat(220), DiagnosticLogTail.read(log).text)
    }

    @Test fun boundaryKeepsCompleteLineAndDiscardsPartialUtf8Line() {
        val log = folder.newFile()
        log.writeText("junk\nfirst\nпоследняя")
        val size = "first\nпоследняя".toByteArray().size
        assertEquals(DiagnosticLogTail.Excerpt("first\nпоследняя", true), DiagnosticLogTail.read(log, size))
        assertEquals(DiagnosticLogTail.Excerpt("последняя", true), DiagnosticLogTail.read(log, size - 1))
        log.writeText("начало\n" + "ю".repeat(400) + "\nконец")
        assertEquals(DiagnosticLogTail.Excerpt("конец", true), DiagnosticLogTail.read(log, 32))
    }

    @Test fun oversizedUnterminatedLineDoesNotBecomeAFalseCompleteRecord() {
        val log = folder.newFile()
        log.writeText("x".repeat(500))
        assertEquals(DiagnosticLogTail.Excerpt("", true), DiagnosticLogTail.read(log, 64))
    }

    @Test fun sparseLargeLogReadsBoundedTailRatherThanEntireFile() {
        val log = folder.newFile()
        RandomAccessFile(log, "rw").use { file ->
            file.setLength(64L * 1024 * 1024)
            file.seek(file.length())
            file.write("\nlast-1\nlast-2".toByteArray())
        }
        assertEquals(DiagnosticLogTail.Excerpt("last-1\nlast-2", true), DiagnosticLogTail.read(log))
    }
}
