package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class ShieldPresentationTest {
    @Test fun severityDoesNotConvertUnknownToSuccess() {
        val ok = Check("synthetic", St.OK, "", key = "kill")
        val unknown = Check("synthetic", St.UNKNOWN, "", key = "ip")
        val warning = Check("synthetic", St.WARN, "", key = "ports")
        val bad = Check("synthetic", St.BAD, "", key = "signature")
        assertEquals(St.UNKNOWN, ShieldPresentation.status(listOf(ok, unknown)))
        assertEquals(St.WARN, ShieldPresentation.status(listOf(ok, unknown, warning)))
        assertEquals(St.BAD, ShieldPresentation.status(listOf(warning, bad)))
        assertEquals(listOf(bad, warning), ShieldPresentation.attention(listOf(ok, warning, unknown, bad)))
        assertEquals(St.INFO, ShieldPresentation.status(emptyList()))
    }

    @Test fun recommendationsPrioritizeProtectionAndKeepUnknownSeparate() {
        val ports = Check("synthetic", St.WARN, "", key = "ports")
        val kill = Check("synthetic", St.WARN, "", key = "kill")
        val dns = Check("synthetic", St.WARN, "", key = "dnsAudit")
        val unknown = Check("synthetic", St.UNKNOWN, "", key = "ip")
        val critical = Check("synthetic", St.BAD, "", key = "build")
        val checks = listOf(ports, dns, unknown, kill, critical)
        assertEquals(listOf(critical, kill, dns, ports), ShieldPresentation.attention(checks))
        assertEquals(listOf(unknown), ShieldPresentation.unverified(checks))
        assertTrue(ShieldPresentation.advice(unknown).contains("согласия"))
        assertTrue(ShieldPresentation.advice(dns).contains("не доказывает"))
    }

    @Test fun evidenceLabelsDistinguishSettingsFromMeasurements() {
        fun label(key: String) = ShieldPresentation.evidenceLabel(Check("", St.UNKNOWN, "", key = key))
        assertNotEquals(label("dnsAudit"), label("ip"))
        assertNotEquals(label("ipv6"), label("kill"))
        assertNotEquals(label("signature"), label("ports"))
    }

    @Test fun allExistingChecksHaveReachableCategories() {
        val expected = mapOf(
            ShieldCategory.CONNECTION to listOf("kill", "alwayson", "reconnect", "transport", "subs"),
            ShieldCategory.IP to listOf("ip", "ipv6", "direct"),
            ShieldCategory.DNS to listOf("doh"),
            ShieldCategory.DEVICE to listOf("ports", "build", "signature", "installer", "clock", "othervpn", "vpnapps"),
            ShieldCategory.BACKGROUND to listOf("battery")
        )
        expected.forEach { (category, keys) -> keys.forEach { assertEquals(category, ShieldPresentation.category(it)) } }
    }

    @Test fun networkHistoryDoesNotInferReachabilityOrDirectComparison() {
        val net = ShieldNet(listOf(5555), "192.0.2.1", "198.51.100.1", "synthetic", 1000)
        val ordinary = ShieldAuditPolicy.captureNetwork(net, false)
        val compared = ShieldAuditPolicy.captureNetwork(net, true)
        assertEquals(ShieldAuditKind.NETWORK, ordinary.kind)
        assertEquals(AuditFinding.UNKNOWN, ordinary.finding)
        assertEquals(ProbeObservation.UNKNOWN, ordinary.ipv4)
        assertEquals(ShieldAuditKind.DIRECT, compared.kind)
        assertEquals(AuditFinding.DIFFERENT, compared.finding)
        val report = ShieldAuditPolicy.report(listOf(ordinary, compared))
        listOf("192.0.2.1", "198.51.100.1", "5555", "synthetic").forEach { assertFalse(report.contains(it)) }
        assertTrue(ShieldAuditPolicy.diff(ordinary, compared).isEmpty())
    }

    @Test fun dnsHistoryIsSettingsOnlyAndUnknownRemainsUnknown() {
        val unknown = DnsInspection(null, null, AndroidPrivateDnsMode.UNKNOWN)
        val direct = unknown.copy(plain = DnsAuditResult(DnsAuditKind.DIRECT, DnsAuditKind.PROXY, DnsAuditKind.MIXED, 1))
        val mixed = unknown.copy(plain = DnsAuditResult(DnsAuditKind.MIXED, DnsAuditKind.PROXY, DnsAuditKind.MIXED, 1))
        assertEquals(AuditFinding.UNKNOWN, ShieldAuditPolicy.captureDns(unknown, 1000).finding)
        assertEquals(AuditFinding.DIRECT_ROUTE, ShieldAuditPolicy.captureDns(direct, 1000).finding)
        assertEquals(AuditFinding.MIXED_ROUTE, ShieldAuditPolicy.captureDns(mixed, 1000).finding)
        assertEquals(ProbeObservation.UNKNOWN, ShieldAuditPolicy.captureDns(direct, 1000).ipv4)
    }

    @Test fun traceHistoryKeepsOnlyCategories() {
        val unknown = TraceResult(listOf(TraceItem("synthetic", "private", TraceState.UNKNOWN, "private-details")), 1000, 17)
        val seen = TraceResult(listOf(TraceItem("synthetic", "private", TraceState.SEEN, "private-details")), 1001, 17)
        assertEquals(AuditFinding.UNKNOWN, ShieldAuditPolicy.captureTrace(unknown).finding)
        assertEquals(AuditFinding.VISIBLE, ShieldAuditPolicy.captureTrace(seen).finding)
        assertFalse(ShieldAuditPolicy.report(listOf(ShieldAuditPolicy.captureTrace(seen))).contains("private"))
    }

    @Test fun overviewIncludesDnsObservationWithoutChangingWeightedScore() {
        val ok = Check("synthetic", St.OK, "", 2, key = "kill")
        val missing = ShieldPresentation.overviewChecks(listOf(ok), null)
        assertEquals(St.UNKNOWN, ShieldPresentation.status(missing))
        assertEquals(St.UNKNOWN, missing.last().st)
        assertEquals(0, missing.last().weight)
        val direct = DnsInspection(
            DnsAuditResult(DnsAuditKind.DIRECT, DnsAuditKind.PROXY, DnsAuditKind.MIXED, 1),
            null, AndroidPrivateDnsMode.UNKNOWN)
        val warnings = ShieldPresentation.overviewChecks(listOf(ok), direct)
        assertEquals(St.WARN, ShieldPresentation.status(warnings))
        assertEquals(listOf("dnsAudit"), ShieldPresentation.attention(warnings).map { it.key })
        assertEquals(ShieldCategory.DNS, ShieldPresentation.category(warnings.last().key))
        val before = Shield.score(listOf(ok))
        val after = Shield.score(warnings)
        assertEquals(before.value, after.value)
        assertEquals(before.scored, after.scored)
        assertEquals(before.verified, after.verified)
        assertEquals(before.preliminary, after.preliminary)
        assertEquals(before.capReason, after.capReason)
    }

    @Test fun incompleteDnsSettingsAreNotPresentedAsCompletedInspection() {
        val plain = DnsAuditResult(DnsAuditKind.PROXY, DnsAuditKind.PROXY, DnsAuditKind.PROXY, 1)
        val partial = DnsInspection(plain, null, AndroidPrivateDnsMode.UNKNOWN)
        assertEquals(AuditFinding.UNKNOWN, ShieldAuditPolicy.dnsFinding(partial))
        val encrypted = EncryptedDnsRouteResult(DnsAuditKind.PROXY, DnsAuditKind.PROXY, DnsAuditKind.PROXY, 1)
        val complete = partial.copy(encrypted = encrypted)
        assertEquals(AuditFinding.CONFIG, ShieldAuditPolicy.dnsFinding(complete))
        assertEquals(St.UNKNOWN, ShieldPresentation.overviewChecks(emptyList(), complete).single().st)
    }
}
