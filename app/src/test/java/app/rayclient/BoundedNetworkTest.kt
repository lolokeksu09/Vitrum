package app.rayclient

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test

class BoundedNetworkTest {
    @Test fun exactByteLimitAcceptedAndExtraByteRejected() {
        assertEquals("abcd", BoundedNetworkInput.readUtf8(ByteArrayInputStream("abcd".toByteArray()), 4))
        try {
            BoundedNetworkInput.readUtf8(ByteArrayInputStream("abcde".toByteArray()), 4)
            fail("over-limit response accepted")
        } catch (_: IOException) {}
    }
    @Test fun endlessResponseReadsOnlyLimitPlusOne() {
        val count = AtomicInteger()
        val input = object : InputStream() {
            override fun read(): Int { count.incrementAndGet(); return 65 }
        }
        try { BoundedNetworkInput.readUtf8(input, 4096); fail("unbounded response accepted") }
        catch (_: IOException) {}
        assertEquals(4097, count.get())
    }
    @Test fun prefixDoesNotReadEntireBody() {
        val reader = StringReader("123456789")
        assertEquals("1234", BoundedNetworkInput.prefix(reader, 4))
        assertEquals('5'.code, reader.read())
    }
    @Test fun lineAndAggregateHeadersAreBounded() {
        try {
            BoundedNetworkInput.HttpReader(StringReader("12345\r\n"), {}, 4, 20).line()
            fail("long line accepted")
        } catch (_: IOException) {}
        val reader = BoundedNetworkInput.HttpReader(StringReader("a\r\nb\r\n\r\n"), {}, 8, 6)
        try { reader.skipHeaders(); fail("long headers accepted") } catch (_: IOException) {}
    }
    @Test fun monotonicDeadlineRejectsSlowStream() {
        var now = 0L
        val check = BoundedNetworkInput.deadline(0, 100) { now }
        check()
        now = 100_000_000L
        try { check(); fail("deadline exceeded") } catch (_: SocketTimeoutException) {}
    }
    private fun response(text: String): Connector = Connector {
        object : Conn {
            override val input = ByteArrayInputStream(text.toByteArray())
            override val output = ByteArrayOutputStream()
            override fun close() { input.close(); output.close() }
        }
    }
    @Test fun getPreservesValidResponseAndRejectsOversizeHeader() {
        val ok = HeadProbe.get("http://example.test", response("HTTP/1.1 200 OK\r\nX-Test: ok\r\n\r\n203.0.113.1"))
        assertTrue(ok.ms >= 0)
        assertEquals("203.0.113.1", ok.body)
        val bad = HeadProbe.get("http://example.test", response("HTTP/1.1 200 OK\r\nX-Test: " + "x".repeat(9000) + "\r\n\r\n203.0.113.1"))
        assertEquals(-1, bad.ms)
    }
    @Test fun malformedUrlDoesNotEscapeProbe() {
        assertEquals(-1, HeadProbe.head("invalid", response(""), retry = false).ms)
    }
    @Test fun portInventoryVisitsEveryPortExactlyOnce() {
        val visits = java.util.concurrent.atomic.AtomicIntegerArray(2048)
        val result = BoundedPortScan.scan((1..2047).toList(), 4) {
            visits.incrementAndGet(it)
            it in setOf(22, 443, 2047)
        }
        assertEquals(listOf(22, 443, 2047), result)
        assertTrue((1..2047).all { visits.get(it) == 1 })
    }
}
