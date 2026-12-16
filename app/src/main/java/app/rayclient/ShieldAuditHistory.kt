package app.rayclient

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Privacy-preserving summary: no IPs, ports, server IDs, domains, paths or Xray logs. */
internal enum class PortObservation(val label: String) {
    NONE_FOUND("типичные порты закрыты"), OPEN("обнаружены локальные порты"),
    UNKNOWN("не проверено")
}
internal enum class ProbeObservation(val label: String) {
    RESPONSE("получен ответ"), UNKNOWN("не подтверждено")
}
internal enum class ShieldAuditKind(val label: String) {
    FAMILY("Проверка IPv4 и IPv6"), NETWORK("Проверка подключения и портов"),
    DIRECT("Сравнение IP"), DNS("Проверка настроек DNS"), TRACE("Видимость VPN")
}
internal enum class AuditFinding(val label: String) {
    UNKNOWN("не подтверждено"), DIFFERENT("адреса различаются"), SAME("адреса совпадают"),
    CONFIG("настройки изучены"), DIRECT_ROUTE("возможен прямой маршрут"),
    MIXED_ROUTE("разные маршруты"),
    VISIBLE("признаки VPN обнаружены"), NOT_SEEN("в измеренных проверках признаки не обнаружены")
}
internal data class ShieldAuditEntry(
    val atMs: Long,
    val ports: PortObservation,
    val ipv4: ProbeObservation,
    val ipv6: ProbeObservation,
    val kind: ShieldAuditKind = ShieldAuditKind.FAMILY,
    val finding: AuditFinding = AuditFinding.UNKNOWN
)

internal object ShieldAuditPolicy {
    const val MAX_ITEMS = 12

    fun capture(proof: FamilyHttpSnapshot, network: ShieldNet?, now: Long): ShieldAuditEntry {
        val ports = when {
            !ShieldEvidencePolicy.isCurrent(network, proof.serverId, proof.session, proof.evidenceToken, now) ->
                PortObservation.UNKNOWN
            network!!.ports.isEmpty() -> PortObservation.NONE_FOUND
            else -> PortObservation.OPEN
        }
        return ShieldAuditEntry(
            atMs = proof.atMs,
            ports = ports,
            ipv4 = if (proof.ipv4?.status == FamilyHttpStatus.REACHABLE)
                ProbeObservation.RESPONSE else ProbeObservation.UNKNOWN,
            ipv6 = if (proof.ipv6?.status == FamilyHttpStatus.REACHABLE)
                ProbeObservation.RESPONSE else ProbeObservation.UNKNOWN
        )
    }

    fun captureNetwork(net: ShieldNet, compared: Boolean): ShieldAuditEntry = ShieldAuditEntry(
        net.at, if (net.ports.isEmpty()) PortObservation.NONE_FOUND else PortObservation.OPEN,
        ProbeObservation.UNKNOWN, ProbeObservation.UNKNOWN,
        if (compared) ShieldAuditKind.DIRECT else ShieldAuditKind.NETWORK,
        when (if (compared) ShieldIpComparison.compare(net.realIp, net.vpnIp) else ShieldIpComparison.Result.UNKNOWN) {
            ShieldIpComparison.Result.UNKNOWN -> AuditFinding.UNKNOWN
            ShieldIpComparison.Result.SAME -> AuditFinding.SAME
            ShieldIpComparison.Result.DIFFERENT -> AuditFinding.DIFFERENT
        })

    fun dnsFinding(value: DnsInspection): AuditFinding {
        val routes = listOfNotNull(value.plain?.udp, value.plain?.tcp, value.encrypted?.udp, value.encrypted?.tcp)
        return when {
            routes.any { it == DnsAuditKind.DIRECT } -> AuditFinding.DIRECT_ROUTE
            routes.any { it == DnsAuditKind.MIXED } -> AuditFinding.MIXED_ROUTE
            value.plain == null || value.encrypted == null || routes.any { it == DnsAuditKind.UNKNOWN } -> AuditFinding.UNKNOWN
            else -> AuditFinding.CONFIG
        }
    }

    fun captureDns(value: DnsInspection, now: Long): ShieldAuditEntry = ShieldAuditEntry(
        now, PortObservation.UNKNOWN, ProbeObservation.UNKNOWN, ProbeObservation.UNKNOWN, ShieldAuditKind.DNS, dnsFinding(value))

    fun captureTrace(result: TraceResult): ShieldAuditEntry {
        val (seen, measured) = VpnTraces.summary(result.items)
        val finding = when {
            seen > 0 -> AuditFinding.VISIBLE
            measured > 0 -> AuditFinding.NOT_SEEN
            else -> AuditFinding.UNKNOWN
        }
        return ShieldAuditEntry(result.at, PortObservation.UNKNOWN, ProbeObservation.UNKNOWN, ProbeObservation.UNKNOWN, ShieldAuditKind.TRACE, finding)
    }

    fun summary(entry: ShieldAuditEntry): String = when (entry.kind) {
        ShieldAuditKind.FAMILY -> "IPv4: {0} · IPv6: {1}".replace("{0}", entry.ipv4.label).replace("{1}", entry.ipv6.label)
        ShieldAuditKind.NETWORK -> entry.ports.label
        ShieldAuditKind.DIRECT -> entry.finding.label
        ShieldAuditKind.DNS, ShieldAuditKind.TRACE -> entry.finding.label
    }

    fun append(events: List<ShieldAuditEntry>, entry: ShieldAuditEntry): List<ShieldAuditEntry> =
        (events + entry).takeLast(MAX_ITEMS)

    fun diff(previous: ShieldAuditEntry, current: ShieldAuditEntry): List<String> = buildList {
        if (previous.kind != current.kind) return@buildList
        if (previous.finding != current.finding) add(current.finding.label)
        if (previous.ports != current.ports) add("Локальные порты: ${current.ports.label}")
        if (previous.ipv4 != current.ipv4) add("IPv4: ${current.ipv4.label}")
        if (previous.ipv6 != current.ipv6) add("IPv6: ${current.ipv6.label}")
    }

    fun report(events: List<ShieldAuditEntry>): String {
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US)
        return buildString {
            appendLine("VITRUM — история проверок Щита приватности")
            appendLine("Только отметки времени и категории результатов.")
            appendLine("Не доказывает отсутствие DNS, IPv4/IPv6 или других утечек.")
            events.forEach {
                if (it.kind == ShieldAuditKind.FAMILY) appendLine("${date.format(Date(it.atMs))} | порты: ${it.ports.label} | IPv4: ${it.ipv4.label} | IPv6: ${it.ipv6.label} | DNS: UNKNOWN")
                else appendLine("${date.format(Date(it.atMs))} | ${it.kind.label} | ${summary(it)}")
            }
        }
    }
}

/** Process-only buffer; a clear also invalidates all previously started history writers. */
internal class ShieldAuditBuffer {
    private var generation = 0L
    var entries by mutableStateOf<List<ShieldAuditEntry>>(emptyList())
        private set

    @Synchronized fun begin(): Long = generation

    @Synchronized fun record(ticket: Long, entry: ShieldAuditEntry): Boolean {
        if (ticket != generation) return false
        entries = ShieldAuditPolicy.append(entries, entry)
        return true
    }

    @Synchronized fun clear() {
        generation++
        entries = emptyList()
    }
}

/** No file writes, networking, permission requests or telemetry. */
internal object ShieldAuditHistory {
    private val buffer = ShieldAuditBuffer()
    val entries: List<ShieldAuditEntry> get() = buffer.entries
    fun begin(): Long = buffer.begin()
    fun record(ticket: Long, entry: ShieldAuditEntry): Boolean = buffer.record(ticket, entry)
    fun clear() = buffer.clear()
}
