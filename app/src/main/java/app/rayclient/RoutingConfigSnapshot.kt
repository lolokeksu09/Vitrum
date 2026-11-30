package app.rayclient

import android.content.Context
import androidx.compose.runtime.snapshots.Snapshot
import java.io.File

/**
 * Immutable request inputs. Capture Compose state before reading geodata or ASN cache;
 * no file I/O, network access or mutation inside the read snapshot.
 */
internal data class RoutingConfigSnapshot(
    val rules: List<Rule>,
    val domainStrategy: Int,
    val presets: Set<String>,
    val useWhitelist: Boolean,
    val transport: Int,
    val exceptRu: Boolean,
    val dnsServers: List<String>,
    val dnsDoh: Boolean,
    val ruGeo: Boolean,
    val fragment: Boolean,
    val fakeDns: Boolean,
    val dnsTcp: Boolean,
    val dnsQuery: Int,
    val xrayLog: String,
    val blockAds: Boolean,
    val blockV6: Boolean,
    val bypassLan: Boolean,
    val sniff: Boolean,
    val defaultAction: Int,
    val balancerStrategy: Int,
    val mtu: Int,
    val fragLength: String,
    val fragInterval: String,
    val fingerprint: String,
    val gameMode: Boolean,
    val appMode: Int,
    val apps: Set<String>
) {
    internal data class Resolved(val options: RoutingOptions, val dropped: List<String>)

    /** Pure mapping from captured settings and independently loaded data. */
    fun resolve(known: GeoTags.Known?, whitelist: List<String>, presetIps: List<String>, geoReady: Boolean): Resolved {
        val dropped = mutableListOf<String>()
        val active = rules.filter { it.enabled }.mapNotNull { rule ->
            GeoTags.sanitize(rule, known).also { dropped += it.dropped }.rule
        }
        return Resolved(RoutingOptions(
            rules = active, domainStrategy = listOf("AsIs", "IPIfNonMatch", "IPOnDemand")[domainStrategy],
            bypassPresets = presets, whitelistDomains = if (useWhitelist) whitelist else emptyList(),
            transport = transport, exceptRu = exceptRu, dnsServers = dnsServers, doh = dnsDoh,
            presetIps = presetIps, whitelistOn = useWhitelist, geoRu = ruGeo && geoReady,
            fragment = fragment, fakeDns = fakeDns, dnsTcp = dnsTcp, dnsQuery = dnsQuery,
            logLevel = xrayLog, blockAds = blockAds, blockV6 = blockV6, bypassLan = bypassLan,
            sniff = sniff, defaultAction = defaultAction, balancerStrategy = balancerStrategy,
            mtu = mtu, fragLength = fragLength, fragInterval = fragInterval, fingerprint = fingerprint,
            game = gameMode
        ), dropped.distinct())
    }

    /** Existing local asset policy, applied only after state capture. */
    fun resolve(context: Context): Resolved {
        val whitelist = if (useWhitelist) runCatching {
            File(context.filesDir, "whitelist.txt").readLines()
                .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        }.getOrDefault(emptyList()) else emptyList()
        return resolve(GeoTags.load(GeoData.assetDir(context)), whitelist,
            AsnPrefixes.prefixes(context, presets), ruGeo && GeoData.ready(context))
    }

    companion object {
        fun capture(): RoutingConfigSnapshot {
            val snapshot = Snapshot.takeSnapshot()
            return try {
                snapshot.enter {
                    with(AppState) {
                        RoutingConfigSnapshot(
                            rules.toList(), domainStrategy, presets.toSet(), useWhitelist, transport,
                            exceptRu, dnsIps().toList(), dnsDoh, ruGeo, fragment, fakeDns, dnsTcp,
                            dnsQuery, xrayLog, blockAds, blockV6, bypassLan, sniff, defaultAction,
                            balancerStrategy, mtu, fragLength, fragInterval, fingerprint, gameMode,
                            appMode, apps.toSet()
                        )
                    }
                }
            } finally { snapshot.dispose() }
        }
    }
}
