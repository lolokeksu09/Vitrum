package app.rayclient

import android.content.Context
import java.net.Inet4Address
import java.net.InetAddress

/** Builds config text without publishing files, sockets, process handles or session state. */
internal object VpnConfigPreparation {
    internal data class Prepared(val parsed: ParsedLink, val text: String, val hysteria: Boolean)

    fun build(context: Context, sv: Server, socketPath: String, accessPath: String?,
              routingOptions: () -> RoutingOptions): Prepared {
        val parsed: ParsedLink
        val cfgText: String
        val hysteria: Boolean
        if (sv.isAuto) {
            val plan = AutoStore.get(context, sv.link) ?: error("конфигурация авто-сервера не найдена, обновите подписку")
            val ips = AutoSub.resolveAll(AutoSub.domains(plan), 8000) { runCatching { hostIp(it) }.getOrNull() }
            val pinned = AutoSub.pinAddresses(plan) { ips[it] } ?: throw java.net.UnknownHostException()
            cfgText = ConfigBuilder.buildAuto(pinned, routingOptions(), socketPath, accessPath)
            parsed = ParsedLink(sv.name, "auto", "", 0, org.json.JSONObject())
            hysteria = HyRestart.usesHysteria("auto", cfgText)
        } else {
            parsed = Links.parse(sv.link)
            val ip = hostIp(parsed.host)
            cfgText = ConfigBuilder.build(parsed, Links.withAddress(parsed, ip), routingOptions(), socketPath, accessPath)
            hysteria = HyRestart.usesHysteria(parsed.proto, null)
        }
        return Prepared(parsed, cfgText, hysteria)
    }

    private fun hostIp(host: String): String = InetAddress.getAllByName(host).let { a -> (a.firstOrNull { it is Inet4Address } ?: a.first()).hostAddress!! }
}
