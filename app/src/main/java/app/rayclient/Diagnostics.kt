package app.rayclient

import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

/** Пошаговая проверка одного сервера: где именно обрывается цепочка. */
object Diagnostics {
    /** A JSSE socket handshake is TCP, not QUIC/Hysteria2 evidence. */
    internal fun shouldProbeTcpTls(protocol: String, security: String): Boolean =
        protocol != "hysteria2" && (security == "tls" || security == "reality")

    fun run(sv: Server, allowed: () -> Boolean = { true }): String {
        requireDiagnosticActive(allowed)
        val out = StringBuilder()
        fun line(s: String) { out.append(s).append('\n') }
        val ctx = AppState.context()
        line("Сервер: ${sv.name}")
        line("Время устройства: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date()))
        if (sv.isAuto) return out.append("Авто-сервер: сервер выбирает балансировщик Xray из конфигурации панели, проверка одной ссылки недоступна. Подключитесь и запустите «Проверка портов и IP».").toString()
        val p = try { Links.parse(sv.link) } catch (e: Exception) { return out.append("Ссылка не разобрана: ${e.message}").toString() }
        val net = p.outbound.optJSONObject("streamSettings")
        val security = net?.optString("security") ?: "none"
        val network = net?.optString("network") ?: "tcp"
        line("Протокол: ${p.proto}, сеть: $network, защита: $security")
        val ip = try { java.net.InetAddress.getAllByName(p.host).let { a -> (a.firstOrNull { it is java.net.Inet4Address } ?: a.first()).hostAddress!! } }
            catch (e: Exception) { line("1. Адрес ${p.host}: не найден (${e.javaClass.simpleName})"); return out.toString() }
        requireDiagnosticActive(allowed)
        line("1. Адрес ${p.host} → $ip")
        // 2. TCP
        if (p.proto != "hysteria2") {
            val t0 = System.nanoTime()
            line(try { Socket().use { it.connect(InetSocketAddress(ip, p.port), 4000) }; "2. TCP ${p.port}: открыт, ${(System.nanoTime() - t0) / 1_000_000} мс" }
                catch (e: Exception) { "2. TCP ${p.port}: ${e.javaClass.simpleName} ${e.message ?: ""}" })
        } else line("2. TCP пропущен: Hysteria2 работает по UDP")
        requireDiagnosticActive(allowed)
        // 3. TCP/TLS-рукопожатие не проверяет QUIC.
        if (p.proto == "hysteria2") line("3. TCP/TLS пропущен: Hysteria2 использует QUIC/UDP; доступность проверяется через Xray.")
        else if (shouldProbeTcpTls(p.proto, security)) {
            val sni = net?.optJSONObject(if (security == "tls") "tlsSettings" else "realitySettings")?.optString("serverName") ?: p.host
            val t0 = System.nanoTime()
            line(try {
                val sc = SSLContext.getInstance("TLS").apply { init(null, null, null) }   // системные сертификаты: чужие и самоподписанные покажутся ошибкой, это тоже полезно знать
                Socket().use { raw ->
                    raw.connect(InetSocketAddress(ip, p.port), 4000); raw.soTimeout = 5000
                    (sc.socketFactory.createSocket(raw, sni, p.port, true) as SSLSocket).use { tls ->
                        tls.sslParameters = tls.sslParameters.apply { serverNames = listOf(SNIHostName(sni)) }
                        tls.startHandshake()
                        val cert = (tls.session.peerCertificates.firstOrNull() as? X509Certificate)?.subjectX500Principal?.name?.take(70) ?: "?"
                        "3. TLS с SNI $sni: рукопожатие прошло (${tls.session.protocol}, ${(System.nanoTime() - t0) / 1_000_000} мс), сертификат: $cert"
                    }
                }
            } catch (e: Exception) { "3. TLS с SNI $sni: ${e.javaClass.simpleName} ${e.message?.take(80) ?: ""}" })
        }
        requireDiagnosticActive(allowed)
        // 4. Xray: HEAD строго через этот сервер (через сокет в приватной папке, без портов)
        try {
            val started = IsolatedProbeProcess.run(ctx, { dir ->
                ConfigBuilder.buildProbe(listOf(p to ip), dir.absolutePath, "info")
            }) { dir, log, handle ->
                val sock = File(dir, "p0.sock")
                if (!IsolatedProbeProcess.awaitSocket(handle, sock, allowed)) line("4. Xray не запустился или сокет не создан") else {
                    val url = AppState.pingUrl
                    val r = HeadProbe.head(url, Pinger.connector(sock.absolutePath), allowed = allowed)
                    requireDiagnosticActive(allowed)
                    line("4. HEAD ${HeadProbe.plain(url)} через сервер: " + if (r.ms >= 0) "${r.ms} мс" else "нет ответа (${r.note})")
                }
                requireDiagnosticActive(allowed)
                val excerpt = runCatching { DiagnosticLogTail.read(log) }.getOrNull()
                if (excerpt?.cropped == true) line("Показан ограниченный хвост журнала Xray (до 64 КиБ).")
                if (excerpt != null && excerpt.text.isNotBlank()) { line("Лог Xray:"); line(excerpt.text) }
            }
            if (!started) line("4. Xray не запустился или сокет не создан")
        } catch (e: java.util.concurrent.CancellationException) { throw e }
        catch (e: Exception) { line("4. Ошибка: ${e.message}") }
        requireDiagnosticActive(allowed)
        return out.toString()
    }
}
