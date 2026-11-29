package app.rayclient

import android.content.Context
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.Flow

internal data class SettingsUiState(
    val killSwitch: Boolean,
    val reconnectNet: Boolean,
    val hyRestart: Boolean,
    val autoSwitch: Boolean,
    val shieldAuto: Boolean,
    val appLock: Boolean,
    val privateNotif: Boolean,
    val secureScreen: Boolean,
    val autoOpen: Boolean,
    val autoBoot: Boolean,
    val autoUpd: Boolean,
    val monitor: Boolean,
    val monitorWifi: Boolean,
    val schedOn: Boolean,
    val scenariosOn: Boolean,
    val fragment: Boolean,
    val dnsTcp: Boolean,
    val dnsDoh: Boolean,
    val fakeDns: Boolean,
    val haptics: Boolean,
    val notifSpeed: Boolean,
    val rootOn: Boolean,
    val updAutoDefault: Boolean,
    val trafficLimitMobileOnly: Boolean,
    val hyRestartMin: Int,
    val updMinutes: Int,
    val monitorMin: Int,
    val schedFrom: Int,
    val schedTo: Int,
    val transport: Int,
    val mtu: Int,
    val pingMode: Int,
    val pingThreads: Int,
    val dnsPreset: Int,
    val dnsQuery: Int,
    val theme: Int,
    val trafficLimitGb: Int,
    val memLimit: Int,
    val fragLength: String,
    val fragInterval: String,
    val fingerprint: String,
    val pingUrl: String,
    val dnsCustom: String,
    val lang: String,
    val updateUrl: String,
    val speedUrl: String,
    val xrayLog: String,
    val blockV6: Boolean,
    val dnsIps: List<String>,
    val connected: Boolean,
    val rootInfo: Boolean?,
    val rootChecking: Boolean,
    val bgRootBusy: Boolean,
    val bgRootInfo: String?,
    val historyCount: Int,
    val trustedSsids: List<String>,
    val scen: List<Scen>,
    val profiles: List<RoutingProfileLabel>,
    val hasSubProfile: Boolean,
    val networkPolicy: NetworkServerPolicy,
    val servers: List<Server>
)
internal enum class SettingsEffect { SAVE, RELOAD, SUBSCRIPTIONS, MONITOR, SCHEDULE, SCENARIOS, APPLY_NETWORK }
internal object SettingsMutation {
    /** Persist first; never schedule work for a rejected or unchanged edit. */
    fun apply(frozen: Boolean, change: () -> Boolean, persist: () -> Unit): Boolean {
        if (frozen || !change()) return false
        persist()
        return true
    }
}
internal enum class NetworkAssignment { WIFI, MOBILE, ROAMING, OPEN_WIFI }
internal object SettingsNetworkEdit {
    fun assign(policy: NetworkServerPolicy, kind: NetworkAssignment, id: String?) = when (kind) {
        NetworkAssignment.WIFI -> policy.copy(wifiServerId = id)
        NetworkAssignment.MOBILE -> policy.copy(mobileServerId = id)
        NetworkAssignment.ROAMING -> policy.copy(roamingServerId = id)
        NetworkAssignment.OPEN_WIFI -> policy.copy(openWifiServerId = id)
    }
}
internal interface SettingsRepository {
    val snapshots: Flow<SettingsUiState>
    fun current(): SettingsUiState
    fun setKillSwitch(value: Boolean)
    fun setReconnectNet(value: Boolean)
    fun setHyRestart(value: Boolean)
    fun setAutoSwitch(value: Boolean)
    fun setShieldAuto(value: Boolean)
    fun setAppLock(value: Boolean)
    fun setPrivateNotif(value: Boolean)
    fun setSecureScreen(value: Boolean)
    fun setAutoOpen(value: Boolean)
    fun setAutoBoot(value: Boolean)
    fun setAutoUpd(value: Boolean)
    fun setMonitor(value: Boolean)
    fun setMonitorWifi(value: Boolean)
    fun setSchedOn(value: Boolean)
    fun setScenariosOn(value: Boolean)
    fun setFragment(value: Boolean)
    fun setDnsTcp(value: Boolean)
    fun setDnsDoh(value: Boolean)
    fun setFakeDns(value: Boolean)
    fun setHaptics(value: Boolean)
    fun setNotifSpeed(value: Boolean)
    fun setRootOn(value: Boolean)
    fun setUpdAutoDefault(value: Boolean)
    fun setTrafficLimitMobileOnly(value: Boolean)
    fun setHyRestartMin(value: Int)
    fun setUpdMinutes(value: Int)
    fun setMonitorMin(value: Int)
    fun setSchedFrom(value: Int)
    fun setSchedTo(value: Int)
    fun setTransport(value: Int)
    fun setMtu(value: Int)
    fun setPingMode(value: Int)
    fun setPingThreads(value: Int)
    fun setDnsPreset(value: Int)
    fun setDnsQuery(value: Int)
    fun setTheme(value: Int)
    fun setTrafficLimitGb(value: Int)
    fun setMemLimit(value: Int)
    fun setFragLength(value: String)
    fun setFragInterval(value: String)
    fun setFingerprint(value: String)
    fun setPingUrl(value: String)
    fun setDnsCustom(value: String)
    fun setLang(value: String)
    fun setUpdateUrl(value: String)
    fun setSpeedUrl(value: String)
    fun setXrayLog(value: String)
    fun resetFragment()
    fun reload()
    fun clearHealth()
    fun showShield()
    fun showJournal()
    fun checkRoot()
    fun checkUpdate()
    fun setScenarioVpn(index: Int, value: Int)
    fun setScenarioProfile(index: Int, id: String)
    fun setScenarioKillSwitch(index: Int, value: Int)
    fun template()
    fun addTrustedWifi()
    fun removeTrustedWifi(name: String)
    fun setNetworkEnabled(enabled: Boolean)
    fun assignNetwork(kind: NetworkAssignment, id: String?)
    fun addCurrentWifiRule()
    fun setWifiRule(ssid: String, id: String?)
    fun syncScenarios()
}

internal class LegacySettingsRepository(context: Context) : SettingsRepository {
    private val app = context.applicationContext
    override val snapshots = snapshotFlow { current() }
    override fun current() = SettingsUiState(
        killSwitch = AppState.killSwitch,
        reconnectNet = AppState.reconnectNet,
        hyRestart = AppState.hyRestart,
        autoSwitch = AppState.autoSwitch,
        shieldAuto = AppState.shieldAuto,
        appLock = AppState.appLock,
        privateNotif = AppState.privateNotif,
        secureScreen = AppState.secureScreen,
        autoOpen = AppState.autoOpen,
        autoBoot = AppState.autoBoot,
        autoUpd = AppState.autoUpd,
        monitor = AppState.monitor,
        monitorWifi = AppState.monitorWifi,
        schedOn = AppState.schedOn,
        scenariosOn = AppState.scenariosOn,
        fragment = AppState.fragment,
        dnsTcp = AppState.dnsTcp,
        dnsDoh = AppState.dnsDoh,
        fakeDns = AppState.fakeDns,
        haptics = AppState.haptics,
        notifSpeed = AppState.notifSpeed,
        rootOn = AppState.rootOn,
        updAutoDefault = AppState.updAutoDefault,
        trafficLimitMobileOnly = AppState.trafficLimitMobileOnly,
        hyRestartMin = AppState.hyRestartMin,
        updMinutes = AppState.updMinutes,
        monitorMin = AppState.monitorMin,
        schedFrom = AppState.schedFrom,
        schedTo = AppState.schedTo,
        transport = AppState.transport,
        mtu = AppState.mtu,
        pingMode = AppState.pingMode,
        pingThreads = AppState.pingThreads,
        dnsPreset = AppState.dnsPreset,
        dnsQuery = AppState.dnsQuery,
        theme = AppState.theme,
        trafficLimitGb = AppState.trafficLimitGb,
        memLimit = AppState.memLimit,
        fragLength = AppState.fragLength,
        fragInterval = AppState.fragInterval,
        fingerprint = AppState.fingerprint,
        pingUrl = AppState.pingUrl,
        dnsCustom = AppState.dnsCustom,
        lang = AppState.lang,
        updateUrl = AppState.updateUrl,
        speedUrl = AppState.speedUrl,
        xrayLog = AppState.xrayLog,
        blockV6 = AppState.blockV6,
        dnsIps = AppState.dnsIps(),
        connected = RayVpnService.connected,
        rootInfo = AppState.rootInfo,
        rootChecking = AppState.rootChecking,
        bgRootBusy = AppState.bgRootBusy,
        bgRootInfo = AppState.bgRootInfo,
        historyCount = HealthUi.version.let { Health.count() },
        trustedSsids = AppState.trustedSsids.toList(),
        scen = AppState.scen.toList(),
        profiles = AppState.profiles.map { RoutingProfileLabel(it.id, it.name) },
        hasSubProfile = AppState.subProfile() != null,
        networkPolicy = AppState.networkServerPolicy,
        servers = AppState.servers.toList()
    )
    private fun change(effect: SettingsEffect = SettingsEffect.SAVE, mutate: () -> Boolean) {
        val changed = synchronized(AppState) {
            SettingsMutation.apply(AppState.frozen, mutate) { AppState.save() }
        }
        if (!changed || Demo.active) return
        when (effect) {
            SettingsEffect.SAVE -> Unit
            SettingsEffect.RELOAD -> reload()
            SettingsEffect.SUBSCRIPTIONS -> Scheduler.apply(app)
            SettingsEffect.MONITOR -> Scheduler.applyMonitor(app)
            SettingsEffect.SCHEDULE -> VpnSchedule.enqueue(app)
            SettingsEffect.SCENARIOS -> Scenarios.syncService(app)
            SettingsEffect.APPLY_NETWORK -> Scenarios.syncService(app, apply = true)
        }
    }

    override fun setKillSwitch(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.killSwitch == next) false else {
                AppState.killSwitch = next
                true
            }
        }
    }
    override fun setReconnectNet(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.reconnectNet == next) false else {
                AppState.reconnectNet = next
                true
            }
        }
    }
    override fun setHyRestart(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.hyRestart == next) false else {
                AppState.hyRestart = next
                true
            }
        }
    }
    override fun setAutoSwitch(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.autoSwitch == next) false else {
                AppState.autoSwitch = next
                true
            }
        }
    }
    override fun setShieldAuto(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.shieldAuto == next) false else {
                AppState.shieldAuto = next
                true
            }
        }
    }
    override fun setAppLock(value: Boolean) {
        if (value && !AppLock.available(app)) { AppState.message = I18n.tr("Сначала задайте блокировку экрана в настройках телефона"); return }
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.appLock == next) false else {
                AppState.appLock = next
                true
            }
        }
    }
    override fun setPrivateNotif(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.privateNotif == next) false else {
                AppState.privateNotif = next
                true
            }
        }
    }
    override fun setSecureScreen(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.secureScreen == next) false else {
                AppState.secureScreen = next
                true
            }
        }
    }
    override fun setAutoOpen(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.autoOpen == next) false else {
                AppState.autoOpen = next
                true
            }
        }
    }
    override fun setAutoBoot(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.autoBoot == next) false else {
                AppState.autoBoot = next
                true
            }
        }
    }
    override fun setAutoUpd(value: Boolean) {
        val next = value
        change(SettingsEffect.SUBSCRIPTIONS) {
            if (AppState.autoUpd == next) false else {
                AppState.autoUpd = next
                true
            }
        }
    }
    override fun setMonitor(value: Boolean) {
        val next = value
        change(SettingsEffect.MONITOR) {
            if (AppState.monitor == next) false else {
                AppState.monitor = next
                true
            }
        }
    }
    override fun setMonitorWifi(value: Boolean) {
        val next = value
        change(SettingsEffect.MONITOR) {
            if (AppState.monitorWifi == next) false else {
                AppState.monitorWifi = next
                true
            }
        }
    }
    override fun setSchedOn(value: Boolean) {
        val next = value
        change(SettingsEffect.SCHEDULE) {
            if (AppState.schedOn == next) false else {
                AppState.schedOn = next
                true
            }
        }
    }
    override fun setScenariosOn(value: Boolean) {
        val next = value
        change(SettingsEffect.SCENARIOS) {
            if (AppState.scenariosOn == next) false else {
                AppState.scenariosOn = next
                if (!next) AppState.scenarioKs = 0
                true
            }
        }
    }
    override fun setFragment(value: Boolean) {
        val next = value
        change(SettingsEffect.RELOAD) {
            if (AppState.fragment == next) false else {
                AppState.fragment = next
                true
            }
        }
    }
    override fun setDnsTcp(value: Boolean) {
        val next = value
        change(SettingsEffect.RELOAD) {
            if (AppState.dnsTcp == next) false else {
                AppState.dnsTcp = next
                true
            }
        }
    }
    override fun setDnsDoh(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.dnsDoh == next) false else {
                AppState.dnsDoh = next
                true
            }
        }
    }
    override fun setFakeDns(value: Boolean) {
        val next = value
        change(SettingsEffect.RELOAD) {
            if (AppState.fakeDns == next) false else {
                AppState.fakeDns = next
                true
            }
        }
    }
    override fun setHaptics(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.haptics == next) false else {
                AppState.haptics = next
                true
            }
        }
    }
    override fun setNotifSpeed(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.notifSpeed == next) false else {
                AppState.notifSpeed = next
                true
            }
        }
    }
    override fun setRootOn(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.rootOn == next) false else {
                AppState.rootOn = next
                if (!next) AppState.rootInfo = null
                true
            }
        }
    }
    override fun setUpdAutoDefault(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.updAutoDefault == next) false else {
                AppState.updAutoDefault = next
                true
            }
        }
    }
    override fun setTrafficLimitMobileOnly(value: Boolean) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.trafficLimitMobileOnly == next) false else {
                AppState.trafficLimitMobileOnly = next
                true
            }
        }
    }
    override fun setHyRestartMin(value: Int) {
        val next = HyRestart.clamp(value)
        change(SettingsEffect.SAVE) {
            if (AppState.hyRestartMin == next) false else {
                AppState.hyRestartMin = next
                true
            }
        }
    }
    override fun setUpdMinutes(value: Int) {
        val next = value.coerceAtLeast(15)
        change(SettingsEffect.SUBSCRIPTIONS) {
            if (AppState.updMinutes == next) false else {
                AppState.updMinutes = next
                true
            }
        }
    }
    override fun setMonitorMin(value: Int) {
        val next = value.coerceAtLeast(15)
        change(SettingsEffect.MONITOR) {
            if (AppState.monitorMin == next) false else {
                AppState.monitorMin = next
                true
            }
        }
    }
    override fun setSchedFrom(value: Int) {
        val next = value.takeIf { it in 0..1439 } ?: return
        change(SettingsEffect.SCHEDULE) {
            if (AppState.schedFrom == next) false else {
                AppState.schedFrom = next
                true
            }
        }
    }
    override fun setSchedTo(value: Int) {
        val next = value.takeIf { it in 0..1439 } ?: return
        change(SettingsEffect.SCHEDULE) {
            if (AppState.schedTo == next) false else {
                AppState.schedTo = next
                true
            }
        }
    }
    override fun setTransport(value: Int) {
        val next = value.takeIf { it in 0..2 } ?: return
        change(SettingsEffect.SAVE) {
            if (AppState.transport == next) false else {
                AppState.transport = next
                true
            }
        }
    }
    override fun setMtu(value: Int) {
        val next = value.takeIf(TunParams::valid) ?: return
        change(SettingsEffect.SAVE) {
            if (AppState.mtu == next) false else {
                AppState.mtu = next
                true
            }
        }
    }
    override fun setPingMode(value: Int) {
        val next = value.takeIf { it in 0..3 } ?: return
        change(SettingsEffect.SAVE) {
            if (AppState.pingMode == next) false else {
                AppState.pingMode = next
                true
            }
        }
    }
    override fun setPingThreads(value: Int) {
        val next = value.takeIf { it in listOf(0, 1, 4, 8, 16) } ?: return
        change(SettingsEffect.SAVE) {
            if (AppState.pingThreads == next) false else {
                AppState.pingThreads = next
                true
            }
        }
    }
    override fun setDnsPreset(value: Int) {
        val next = value.takeIf { it in 0..4 } ?: return
        change(SettingsEffect.SAVE) {
            if (AppState.dnsPreset == next) false else {
                AppState.dnsPreset = next
                true
            }
        }
    }
    override fun setDnsQuery(value: Int) {
        val next = value.takeIf { it in 0..2 } ?: return
        change(SettingsEffect.RELOAD) {
            if (AppState.dnsQuery == next) false else {
                AppState.dnsQuery = next
                true
            }
        }
    }
    override fun setTheme(value: Int) {
        val next = value.takeIf { it in 0..2 } ?: return
        change(SettingsEffect.SAVE) {
            if (AppState.theme == next) false else {
                AppState.theme = next
                true
            }
        }
    }
    override fun setTrafficLimitGb(value: Int) {
        val next = value.coerceAtLeast(0)
        change(SettingsEffect.SAVE) {
            if (AppState.trafficLimitGb == next) false else {
                AppState.trafficLimitGb = next
                true
            }
        }
    }
    override fun setMemLimit(value: Int) {
        val next = value.takeIf { it in MemLimit.CHOICES.indices } ?: return
        change(SettingsEffect.SAVE) {
            if (AppState.memLimit == next) false else {
                AppState.memLimit = next
                true
            }
        }
    }
    override fun setFragLength(value: String) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.fragLength == next) false else {
                AppState.fragLength = next
                true
            }
        }
    }
    override fun setFragInterval(value: String) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.fragInterval == next) false else {
                AppState.fragInterval = next
                true
            }
        }
    }
    override fun setFingerprint(value: String) {
        val next = value.takeIf { it.isEmpty() || it in FragmentParams.FINGERPRINTS } ?: return
        change(SettingsEffect.RELOAD) {
            if (AppState.fingerprint == next) false else {
                AppState.fingerprint = next
                true
            }
        }
    }
    override fun setPingUrl(value: String) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.pingUrl == next) false else {
                AppState.pingUrl = next
                true
            }
        }
    }
    override fun setDnsCustom(value: String) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.dnsCustom == next) false else {
                AppState.dnsCustom = next
                true
            }
        }
    }
    override fun setLang(value: String) {
        val next = value.takeIf { it in listOf("auto", "ru", "en") } ?: return
        change(SettingsEffect.SAVE) {
            if (AppState.lang == next) false else {
                AppState.lang = next
                true
            }
        }
    }
    override fun setUpdateUrl(value: String) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.updateUrl == next) false else {
                AppState.updateUrl = next
                true
            }
        }
    }
    override fun setSpeedUrl(value: String) {
        val next = value
        change(SettingsEffect.SAVE) {
            if (AppState.speedUrl == next) false else {
                AppState.speedUrl = next
                true
            }
        }
    }
    override fun setXrayLog(value: String) {
        val next = value.takeIf { it in XrayLog.LEVELS } ?: return
        change(SettingsEffect.RELOAD) {
            if (AppState.xrayLog == next) false else {
                AppState.xrayLog = next
                true
            }
        }
    }
    override fun resetFragment() {
        change(SettingsEffect.RELOAD) {
            AppState.fragLength = FragmentParams.DEFAULT_LENGTH
            AppState.fragInterval = FragmentParams.DEFAULT_INTERVAL
            true
        }
    }
    override fun reload() {
        if (!AppState.frozen && !Demo.active && RayVpnService.connected) RayVpnService.requestReload()
    }
    override fun clearHealth() {
        if (!AppState.frozen && !Demo.active) { Health.clear(); Health.save(app) }
    }
    override fun showShield() { AppState.showShield = true }
    override fun showJournal() { AppState.showJournal = true }
    override fun checkRoot() { if (!AppState.frozen && AppState.rootOn && !AppState.rootChecking && !Demo.active) RootShell.checkAsync() }
    override fun checkUpdate() { if (!AppState.frozen && !Demo.active) AppState.checkUpdate(false) }

    private fun scenario(index: Int, transform: (Scen) -> Scen) {
        change {
            val current = AppState.scen.getOrNull(index) ?: return@change false
            val next = transform(current)
            if (current == next) false else { AppState.scen[index] = next; true }
        }
    }
    override fun setScenarioVpn(index: Int, value: Int) { if (value in 0..2) scenario(index) { it.copy(vpn = value) } }
    override fun setScenarioProfile(index: Int, id: String) {
        scenario(index) { s ->
            if (id.isEmpty() || AppState.profiles.any { it.id == id } || (id == "sub" && AppState.subProfile() != null)) s.copy(profile = id) else s
        }
    }
    override fun setScenarioKillSwitch(index: Int, value: Int) { if (value in 0..2) scenario(index) { it.copy(ks = value) } }
    override fun template() { synchronized(AppState) { if (!AppState.frozen) Scenarios.template() } }
    override fun syncScenarios() { if (!AppState.frozen && !Demo.active) Scenarios.syncService(app) }
    override fun addTrustedWifi() {
        val ssid = Scenarios.currentWifiSsid(app)
        if (ssid == null) { AppState.message = I18n.tr("Название сети недоступно: подключитесь к Wi-Fi и включите геолокацию в настройках телефона"); return }
        change(SettingsEffect.APPLY_NETWORK) {
            if (ssid in AppState.trustedSsids) { AppState.message = I18n.tr("Эта сеть уже в списке"); false }
            else { AppState.trustedSsids += ssid; true }
        }
    }
    override fun removeTrustedWifi(name: String) { change { AppState.trustedSsids.remove(name) } }
    private fun network(transform: (NetworkServerPolicy) -> NetworkServerPolicy) {
        change(SettingsEffect.APPLY_NETWORK) {
            val old = AppState.networkServerPolicy
            val updated = transform(old)
            if (old == updated) false else { AppState.networkServerPolicy = updated; true }
        }
    }
    override fun setNetworkEnabled(enabled: Boolean) = network { it.copy(enabled = enabled) }
    override fun assignNetwork(kind: NetworkAssignment, id: String?) = network { old ->
        if (id == null || AppState.servers.any { it.id == id }) SettingsNetworkEdit.assign(old, kind, id) else old
    }
    override fun addCurrentWifiRule() {
        val ssid = Scenarios.currentWifiSsid(app)
        network { old ->
            val target = AppState.selectedId ?: old.wifiServerId
            when {
                ssid == null -> { AppState.message = I18n.tr("Название сети недоступно. Подключитесь к обычной Wi-Fi и включите геолокацию."); old }
                target == null || AppState.servers.none { it.id == target } -> { AppState.message = I18n.tr("Сначала выберите сервер для этой Wi-Fi."); old }
                old.ssidRules.any { it.ssid == ssid } -> { AppState.message = I18n.tr("Для этой Wi-Fi уже есть правило."); old }
                else -> old.setSsid(ssid, target)
            }
        }
    }
    override fun setWifiRule(ssid: String, id: String?) = network { old ->
        if (old.ssidRules.none { it.ssid == ssid }) old
        else if (id == null) old.removeSsid(ssid)
        else if (AppState.servers.any { it.id == id }) old.setSsid(ssid, id) else old
    }
}
