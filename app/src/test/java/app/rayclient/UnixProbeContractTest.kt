package app.rayclient

import java.io.IOException
import java.net.ProtocolFamily
import java.net.StandardProtocolFamily
import java.net.SocketAddress
import java.nio.channels.Channels
import java.nio.channels.ServerSocketChannel
import java.nio.file.Files
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

/**
 * Real local Unix-domain stream exchange with a scripted synthetic peer.
 * No DNS, TCP listener, external endpoint, Xray process or real subscription.
 * These are JVM transport contracts, not Android LocalSocket or tunnel acceptance.
 */
class UnixProbeContractTest {
    private data class Exchange(val request: String, val host: String, val response: String)
    private val url = "http://example.test/check"
    private val ok = "HTTP/1.1 204 No Content\r\n\r\n"

    private fun fixture(connections: List<List<Exchange>>, body: (Connector) -> Unit) {
        val dir = Files.createTempDirectory("vitrum-unix-")
        val socket = dir.resolve("p.sock")
        try {
            // The host-JDK overload is also absent from the Android compile stubs.
            val listener = ServerSocketChannel::class.java
                .getMethod("open", ProtocolFamily::class.java)
                .invoke(null, StandardProtocolFamily.UNIX) as ServerSocketChannel
            listener.use { server ->
                // Android's compile stubs omit this host-JDK type; resolve it only on the JVM.
                // Missing support fails the test rather than skipping the real socket exchange.
                val address = Class.forName("java.net.UnixDomainSocketAddress")
                    .getMethod("of", String::class.java)
                    .invoke(null, socket.toString()) as SocketAddress
                server.bind(address)
                val peer = FutureTask<Unit> {
                    for (exchanges in connections) {
                        server.accept().use { channel ->
                            val reader = Channels.newReader(channel, Charsets.US_ASCII).buffered()
                            val writer = Channels.newOutputStream(channel)
                            for (exchange in exchanges) {
                                val http = BoundedNetworkInput.HttpReader(reader, {}, 4096, 8192)
                                assertEquals(exchange.request, http.line())
                                val headers = ArrayList<String>()
                                while (true) {
                                    val line = http.line() ?: throw IOException("request ended before headers")
                                    if (line.isEmpty()) break
                                    headers += line
                                }
                                assertTrue(headers.contains("Host: " + exchange.host))
                                writer.write(exchange.response.toByteArray(Charsets.US_ASCII))
                                writer.flush()
                            }
                        }
                    }
                }
                val thread = Thread(peer, "VitrumUnixFixture").apply { isDaemon = true; start() }
                var calls = 0
                try {
                    body(Connector { timeout ->
                        calls++
                        // An extra request is a test failure, not a blocking accept.
                        assertTrue("Unexpected connection " + calls, calls <= connections.size)
                        NioConn(socket.toString(), timeout)
                    })
                    assertEquals(connections.size, calls)
                    peer.get(10, TimeUnit.SECONDS)
                } finally {
                    peer.cancel(true)
                    server.close()
                    thread.join(3000)
                    assertFalse("Fixture worker did not terminate", thread.isAlive)
                }
            }
        } finally {
            Files.deleteIfExists(socket)
            Files.deleteIfExists(dir)
        }
    }

    private fun head(response: String = ok) =
        Exchange("HEAD http://example.test/check HTTP/1.1", "example.test", response)

    @Test fun headTraversesSocketAndUsesAbsoluteRequestTarget() {
        fixture(listOf(listOf(head()))) { connector ->
            val result = HeadProbe.head(url, connector, timeout = 5000, retry = false)
            assertTrue(result.ms >= 0)
            assertEquals("", result.note)
        }
    }

    @Test fun successfulWarmupUsesExactlyOneAdditionalConnection() {
        fixture(listOf(listOf(head()), listOf(head()))) { connector ->
            assertTrue(HeadProbe.head(url, connector, timeout = 5000, retry = true).ms >= 0)
        }
    }

    @Test fun serverErrorDoesNotBecomeSuccessOrTriggerExtraRequests() {
        fixture(listOf(listOf(head("HTTP/1.1 503 Service Unavailable\r\n\r\n")))) { connector ->
            val result = HeadProbe.head(url, connector, timeout = 5000, retry = true)
            assertEquals(-1, result.ms)
            assertEquals("сервер ответил кодом 503", result.note)
        }
    }

    @Test fun truncatedStatusLineIsNotAReply() {
        fixture(listOf(listOf(head("HTTP/1.1 204 No Content")))) { connector ->
            val result = HeadProbe.head(url, connector, timeout = 5000, retry = false)
            assertEquals(-1, result.ms)
            assertEquals("сервер закрыл соединение", result.note)
        }
    }

    @Test fun getReadsSyntheticBodyThroughTheSameSocketBoundary() {
        val reply = Exchange("GET http://example.test/check HTTP/1.1", "example.test",
            "HTTP/1.1 200 OK\r\nContent-Length: 11\r\n\r\n203.0.113.1")
        fixture(listOf(listOf(reply))) { connector ->
            val result = HeadProbe.get(url, connector)
            assertTrue(result.ms >= 0)
            assertEquals("203.0.113.1", result.body)
        }
    }

    @Test fun absentSocketIsLocalProxyFailureAndCancelledProbeNeverConnects() {
        val dir = Files.createTempDirectory("vitrum-no-socket-")
        try {
            var calls = 0
            val connector = Connector { timeout -> calls++; NioConn(dir.resolve("absent.sock").toString(), timeout) }
            val missing = HeadProbe.head(url, connector, timeout = 5000, retry = false)
            assertEquals(-1, missing.ms)
            assertEquals(HeadProbe.PROXY_UNAVAILABLE, missing.note)
            assertEquals(1, calls)
            val cancelled = HeadProbe.head(url, connector, allowed = { false })
            assertEquals("Отменено", cancelled.note)
            assertEquals(1, calls)
        } finally { Files.deleteIfExists(dir) }
    }

    @Test fun gamingSeriesReusesConnectionAndExcludesWarmupSample() {
        val handshake = Exchange("CONNECT example.test:80 HTTP/1.1", "example.test:80",
            "HTTP/1.1 200 Connection Established\r\n\r\n")
        val sample = Exchange("HEAD /check HTTP/1.1", "example.test", ok)
        fixture(listOf(listOf(handshake, sample, sample, sample, sample))) { connector ->
            val result = Series_.run(connector, Target("example.test", 80, "/check"), 3, 5000, 0)
            assertTrue(result.connectMs >= 0)
            assertEquals(3, result.rtts.size)
            assertTrue(result.rtts.all { it >= 0 })
            assertEquals(0, GameStats.live(result.rtts).loss)
        }
    }

    @Test fun gamingHandshakeRejectionDoesNotInventMeasuredLoss() {
        val handshake = Exchange("CONNECT example.test:80 HTTP/1.1", "example.test:80",
            "HTTP/1.1 503 Service Unavailable\r\n\r\n")
        fixture(listOf(listOf(handshake))) { connector ->
            val result = Series_.run(connector, Target("example.test", 80, "/check"), 3, 5000, 0)
            assertEquals(-1, result.connectMs)
            assertTrue(result.rtts.isEmpty())
            assertFalse(SmartGamingPolicy.recordable(GameStats.row("qa", "QA", result)))
        }
    }
}
