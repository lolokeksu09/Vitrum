package app.rayclient

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class GameTest {
    @Test fun failedHandshakeClosesConnection() {
        var closed = 0
        val cn = object : Conn {
            override val input = java.io.ByteArrayInputStream(ByteArray(0))
            override val output = object : java.io.OutputStream() {
                override fun write(b: Int) { throw java.io.IOException("write failure") }
            }
            override fun close() { closed++ }
        }
        val tunnel = Tunnel({ cn }, "example.org", 80, "/")
        assertEquals(-1, tunnel.open())
        assertEquals(1, closed)
        tunnel.close()
        assertEquals(1, closed)
    }

    @Test fun truncatedHandshakeIsRejectedAndClosed() {
        var closed = 0
        val cn = object : Conn {
            override val input = java.io.ByteArrayInputStream("HTTP/1.1 200 OK\r\nX: incomplete\r\n".toByteArray())
            override val output = java.io.ByteArrayOutputStream()
            override fun close() { closed++ }
        }
        assertEquals(-1, Tunnel({ cn }, "example.org", 80, "/").open())
        assertEquals(1, closed)
    }

    @Test fun cancelledSeriesDoesNotOpenConnection() {
        val result = Series_.run({ error("must not connect") }, Target("example.org", 80, "/"), 12, allowed = { false })
        assertTrue(result.rtts.isEmpty())
        assertEquals("Отменено", result.note)
    }

    private fun responseConnection(reply: String, written: java.io.ByteArrayOutputStream) = object : Conn {
        override val input = java.io.ByteArrayInputStream(reply.toByteArray())
        override val output = written
        override fun close() = Unit
    }

    @Test fun failedSetupHasNoMeasuredLoss() {
        val result = Series_.run({ throw java.io.IOException("setup failed") },
            Target("example.org", 80, "/"), 12, gapMs = 0)
        assertTrue(result.rtts.isEmpty())
        assertFalse(SmartGamingPolicy.recordable(GameStats.row("a", "A", result)))
    }

    @Test fun failedReconnectDoesNotInventRemainingAttempts() {
        val out = java.io.ByteArrayOutputStream()
        var opens = 0
        val result = Series_.run({
            if (++opens == 1) responseConnection("HTTP/1.1 200 OK\r\n\r\nHTTP/1.1 204 No Content\r\n\r\n", out)
            else throw java.io.IOException("setup failed")
        }, Target("example.org", 80, "/"), 12, gapMs = 0)
        assertEquals(listOf(-1), result.rtts)
        assertEquals(2, opens)
        assertEquals(2, Regex("HEAD / HTTP/1.1").findAll(out.toString()).count())
        assertFalse(SmartGamingPolicy.recordable(GameStats.row("a", "A", result)))
    }

    @Test fun successfulReconnectMeasuresActualNextRequest() {
        val out = java.io.ByteArrayOutputStream()
        var opens = 0
        val reply = "HTTP/1.1 200 OK\r\n\r\nHTTP/1.1 204 No Content\r\n\r\n"
        val result = Series_.run({
            opens++
            responseConnection(reply, out)
        }, Target("example.org", 80, "/"), 2, gapMs = 0)
        assertEquals(2, opens)
        assertEquals(2, result.rtts.size)
        assertEquals(-1, result.rtts.first())
        assertTrue(result.rtts.last() >= 0)
        assertEquals(3, Regex("HEAD / HTTP/1.1").findAll(out.toString()).count())
    }

    @Test fun statsMath() {
        val l = GameStats.live(listOf(50, 60, 50, -1, 70))
        assertEquals(58, l.avg); assertEquals(20, l.loss); assertEquals(70, l.last)
        assertEquals(13, l.jitter)                       // (10+10+20)/3 = 13.3
        assertEquals(-1, GameStats.live(listOf(-1, -1)).avg); assertEquals(100, GameStats.live(listOf(-1, -1)).loss)
        assertEquals(0, GameStats.live(listOf(40)).jitter)
        val good = GameRow("a", "A", 60, 55, 70, 4, 0, 200, ""); val shaky = GameRow("b", "B", 45, 30, 150, 40, 10, 200, ""); val dead = GameRow("c", "C", -1, -1, -1, 0, 100, -1, "x")
        assertTrue(good.score < shaky.score); assertTrue(shaky.score < dead.score)
    }
    @Test fun targets() {
        val a = GameStats.parseTarget("http://cp.cloudflare.com/generate_204")!!
        assertEquals("cp.cloudflare.com", a.host); assertEquals(80, a.port); assertEquals("/generate_204", a.path)
        val s = GameStats.parseTarget("https://example.org/x")!!; assertEquals(80, s.port)     // https сводится к http
        val b = GameStats.parseTarget("game.example.net:8080")!!; assertEquals("game.example.net", b.host); assertEquals(8080, b.port); assertEquals("/", b.path)
        assertEquals(80, GameStats.parseTarget("example.org")!!.port)
        assertNull(GameStats.parseTarget("")); assertNull(GameStats.parseTarget("без-порта"))
    }
    @Test fun gameConfigs() {
        val dir = File("/tmp/vitrum-test/cfgtest9").apply { deleteRecursively(); mkdirs() }
        val src = File(System.getProperty("user.home"), "links.txt")
        assumeTrue("нет ~/links.txt (ссылки подписки): тест пропущен, а не пройден", src.exists())
        val links = src.readLines().filter { it.contains("://") }
        val seen = HashSet<String>()
        links.forEach { l ->
            val p = Links.parse(l); val st = p.outbound.optJSONObject("streamSettings")
            val key = p.proto + "-" + st?.optString("security") + "-" + st?.optString("network")
            if (seen.add(key)) File(dir, "$key.json").writeText(ConfigBuilder.build(p, Links.withAddress(p, "203.0.113.5"), RoutingOptions(transport = 1, game = true), "/tmp/x/main.sock"))
        }
    }
}
