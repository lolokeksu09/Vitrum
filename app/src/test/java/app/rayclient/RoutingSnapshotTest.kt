package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class RoutingSnapshotTest {
    private val first = Rule(0, "geosite:steam", 1)
    private val disabled = Rule(2, "53", 2, false)
    private val missing = Rule(0, "geosite:missing", 2)
    private val last = Rule(2, "443", 0)

    private fun input() = RoutingConfigSnapshot(
        rules = listOf(first, disabled, missing, last), domainStrategy = 2,
        presets = setOf("steam"), useWhitelist = true, transport = 2, exceptRu = true,
        dnsServers = listOf("9.9.9.9"), dnsDoh = true, ruGeo = true, fragment = true,
        fakeDns = true, dnsTcp = true, dnsQuery = 2, xrayLog = "info", blockAds = true,
        blockV6 = true, bypassLan = false, sniff = false, defaultAction = 2,
        balancerStrategy = 3, mtu = 1280, fragLength = "10-20", fragInterval = "20-30",
        fingerprint = "chrome", gameMode = true, appMode = 2, apps = setOf("example.app")
    )

    @Test fun resolvesCapturedInputsWithoutChangingRuleOrderOrFlags() {
        val input = input()
        val resolved = input.resolve(GeoTags.Known(emptySet(), setOf("steam")),
            listOf("example.invalid"), listOf("203.0.113.0/24"), true)
        val opt = resolved.options
        assertEquals(listOf(first.value, last.value), opt.rules.map { it.value })
        assertEquals(listOf("geosite:missing"), resolved.dropped)
        assertEquals("IPOnDemand", opt.domainStrategy)
        assertEquals(input.presets, opt.bypassPresets)
        assertEquals(listOf("example.invalid"), opt.whitelistDomains)
        assertEquals(listOf("203.0.113.0/24"), opt.presetIps)
        assertEquals(input.transport, opt.transport)
        assertEquals(input.dnsServers, opt.dnsServers)
        assertTrue(opt.exceptRu && opt.doh && opt.whitelistOn && opt.geoRu && opt.fragment &&
            opt.fakeDns && opt.dnsTcp && opt.blockAds && opt.blockV6 && opt.game)
        assertFalse(opt.bypassLan || opt.sniff)
        assertEquals(input.dnsQuery, opt.dnsQuery)
        assertEquals(input.xrayLog, opt.logLevel)
        assertEquals(input.defaultAction, opt.defaultAction)
        assertEquals(input.balancerStrategy, opt.balancerStrategy)
        assertEquals(input.mtu, opt.mtu)
        assertEquals(input.fragLength, opt.fragLength)
        assertEquals(input.fragInterval, opt.fragInterval)
        assertEquals(input.fingerprint, opt.fingerprint)
    }

    @Test fun unavailableIndexDoesNotDropEnabledRulesAndDisabledWhitelistStaysEmpty() {
        val result = input().copy(useWhitelist = false).resolve(null,
            listOf("example.invalid"), emptyList(), false)
        assertEquals(listOf(first.value, missing.value, last.value), result.options.rules.map { it.value })
        assertTrue(result.dropped.isEmpty())
        assertTrue(result.options.whitelistDomains.isEmpty())
        assertFalse(result.options.whitelistOn || result.options.geoRu)
    }

    @Test fun unchangedProfileRetainsIdentityAndChangedDraftKeepsRuleReferences() {
        val original = Profile("p", "Synthetic", listOf(first, last), setOf("steam"), true, false, 1, 0)
        val draft = RoutingProfileDraft(listOf(first, last), setOf("steam"), true, false, 1, 0)
        assertSame(original, draft.snapshot(original))
        val updated = draft.copy(rules = listOf(last, first), defaultAction = 2).snapshot(original)
        assertNotSame(original, updated)
        assertEquals(original.id, updated.id)
        assertEquals(original.name, updated.name)
        assertSame(last, updated.rules[0])
        assertSame(first, updated.rules[1])
        assertEquals(2, updated.dflt)
    }
}
