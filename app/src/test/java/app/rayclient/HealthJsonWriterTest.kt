package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class HealthJsonWriterTest {
    @Test fun invalidRawLinkCannotBeWrittenAsHistoryKey() {
        val output = StringBuilder()
        try {
            HealthJsonWriter.write(mapOf("synthetic://secret" to listOf(Sample(1, true, 2))), output)
            fail("raw link was accepted")
        } catch (_: IllegalArgumentException) {}
        assertFalse(output.contains("synthetic"))
    }

    @Test fun boundedAppendOperationsCoverAllSamplesWithoutWholeDocument() {
        val samples = List(200) { Sample(2_000_000_000_000L + it, it % 2 == 0,
            if (it % 2 == 0) it else -1, HealthMethod.entries[it % HealthMethod.entries.size]) }
        val buckets = (0 until 500).associate { it.toString(16).padStart(16, '0') to samples }
        val sink = object : Appendable {
            var bytes = 0L
            var maxChunk = 0
            override fun append(c: Char): Appendable { bytes++; maxChunk = maxOf(maxChunk, 1); return this }
            override fun append(csq: CharSequence?): Appendable {
                val value = csq ?: "null"
                return append(value, 0, value.length)
            }
            override fun append(csq: CharSequence?, start: Int, end: Int): Appendable {
                bytes += end - start
                maxChunk = maxOf(maxChunk, end - start)
                return this
            }
        }
        HealthJsonWriter.write(buckets, sink)
        assertTrue(sink.bytes > 1_000_000)
        assertTrue(sink.maxChunk <= 16)
    }
}
