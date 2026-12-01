package app.rayclient

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class DnsInspection(val plain: DnsAuditResult?, val encrypted: EncryptedDnsRouteResult?, val privateDns: AndroidPrivateDnsMode)

/** Snapshot identity for visible routing settings and connection changes. No credentials. */
internal data class DnsInspectionKey(
    val profile: String,
    val rules: List<List<Any>>,
    val settings: List<Any>,
    val token: Long
)
internal data class OwnedDnsInspection(val value: DnsInspection, val key: DnsInspectionKey) {
    fun current(currentKey: DnsInspectionKey): DnsInspection? = value.takeIf { key == currentKey }
}
internal data class ShieldUiState(
    val checks: List<Check>, val score: ShieldScore, val family: FamilyHttpSnapshot?,
    val history: List<ShieldAuditEntry>, val busy: Boolean, val ready: Boolean, val connected: Boolean,
    val since: Long, val blockV6: Boolean, val routeDescription: String,
    val ports: Boolean, val rootOn: Boolean, val ownersBusy: Boolean, val owners: PortOwnersResult?,
    val traceBusy: Boolean, val trace: TraceResult?, val truthBusy: Boolean, val truth: TruthResult?
)
internal interface ShieldRepository {
    fun current(): ShieldUiState
    suspend fun inspectDns(): DnsInspection
    fun dnsKey(): DnsInspectionKey
    fun full()
    fun family()
    fun compareDirect()
    fun compareDirect(owner: ProbeSession) { if (ShieldProbePolicy.active(owner)) compareDirect() }
    fun clearHistory()
    fun owners()
    fun traces()
    fun truth()
    fun strengthen(acts: List<Act>)
}
internal class LegacyShieldRepository(context: Context) : ShieldRepository {
    private val app = context.applicationContext
    override fun current(): ShieldUiState {
        val checks = Shield.evaluate(app)
        val owner = ShieldProbePolicy.current()
        val now = System.currentTimeMillis()
        val net = AppState.shieldNet.takeIf { ShieldAuxEvidence.portsCurrent(it, owner, now) }
        val trace = AppState.traceResult.takeIf { ShieldAuxEvidence.traceCurrent(it, owner) }
        return ShieldUiState(checks, Shield.score(checks), FamilyHttpProbe.current(System.currentTimeMillis()),
            ShieldAuditHistory.entries.toList(), AppState.shieldBusy,
            RayVpnService.connected && !RayVpnService.busy && !RayVpnService.blocked && !RayVpnService.switching &&
                RayVpnService.since > 0L && Pinger.probePath.isNotBlank(),
            RayVpnService.connected, RayVpnService.since, AppState.blockV6,
            DnsRoutePolicy.describe(RoutingOptions(rules = AppState.rules.toList(), doh = AppState.dnsDoh,
                blockV6 = AppState.blockV6, fakeDns = AppState.fakeDns, defaultAction = AppState.defaultAction)),
            net?.ports?.isNotEmpty() == true, AppState.rootOn, AppState.ownersBusy,
            AppState.portOwners?.takeIf { AppState.rootOn && it.belongsTo(net) }, AppState.traceBusy, trace,
            AppState.truthBusy, AppState.truthResult?.takeIf { AppState.rootOn && it.belongsTo(trace) })
    }
    override fun dnsKey() = DnsInspectionKey(
        AppState.activeProfile,
        AppState.rules.map { listOf(it.kind, it.value, it.action, it.enabled) },
        listOf(AppState.presets.toSet(), AppState.exceptRu, AppState.useWhitelist,
            AppState.ruGeo, AppState.ruGeoAt, AsnUi.version, AppState.domainStrategy,
            AppState.transport, AppState.gameMode, AppState.dnsIps().toList(), AppState.dnsDoh,
            AppState.dnsTcp, AppState.dnsQuery, AppState.fakeDns, AppState.blockV6,
            AppState.blockAds, AppState.bypassLan, AppState.sniff, AppState.defaultAction,
            RayVpnService.connected, RayVpnService.busy, RayVpnService.blocked,
            RayVpnService.switching, RayVpnService.since, AndroidPrivateDnsObservation.read(app)),
        ConnectionEvidence.token
    )
    override suspend fun inspectDns(): DnsInspection = withContext(Dispatchers.IO) {
        val options = runCatching { AppState.routingOptions() }.getOrNull()
        val resolvers = AppState.dnsIps()
        DnsInspection(options?.let { DnsRouteAudit.inspect(it, resolvers) },
            options?.let { EncryptedDnsRouteAudit.inspect(it, resolvers) }, AndroidPrivateDnsObservation.read(app))
    }
    override fun full() { if (!AppState.frozen && !Demo.active && !AppState.shieldBusy) Shield.runFull() }
    override fun family() { if (!AppState.frozen && !Demo.active) FamilyHttpProbe.check() }
    override fun compareDirect() { if (!AppState.frozen && !Demo.active) Shield.runNet(compareDirectIp = true) }
    override fun compareDirect(owner: ProbeSession) = Shield.runNetOwned(owner, compareDirectIp = true)
    override fun clearHistory() = ShieldAuditHistory.clear()
    override fun owners() { if (!AppState.frozen && !Demo.active && AppState.rootOn && !AppState.ownersBusy) PortOwners.run(app) }
    override fun traces() { if (!AppState.frozen && !Demo.active && !AppState.traceBusy) VpnTraces.run(app) }
    override fun truth() { if (!AppState.frozen && !Demo.active && AppState.rootOn && !AppState.truthBusy) VpnTruth.run() }
    override fun strengthen(acts: List<Act>) {
        synchronized(AppState) {
            try {
                SettingsMutation.apply(AppState.frozen, Demo.active, {
                    if (Act.KILL in acts) set(AppState::killSwitch, true)
                    if (Act.DOH in acts) set(AppState::dnsDoh, true)
                    if (Act.RECONNECT in acts) set(AppState::reconnectNet, true)
                }) { AppState.trySave() }
            } catch (_: Exception) {
                AppState.message = "Не удалось зашифровать список серверов: изменения не сохранены"
            }
        }
    }
}
