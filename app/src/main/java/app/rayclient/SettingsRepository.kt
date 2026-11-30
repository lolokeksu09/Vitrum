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
    /** Equality is checked inside the caller's mutation boundary. */
    fun <T> replace(current: T, next: T, write: (T) -> Unit): Boolean {
        if (current == next) return false
        write(next)
        return true
    }

    /** Persist first; never schedule work for a rejected or unchanged edit. */
    fun apply(frozen: Boolean, change: () -> Boolean, persist: () -> Boolean): Boolean {
        if (frozen || !change()) return false
        return persist()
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
            SettingsMutation.apply(AppState.frozen, mutate) { AppState.trySave() }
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

    private fun <T> changeValue(property: kotlin.reflect.KMutableProperty0<T>, next: T, effect: SettingsEffect) {
        change(effect) { SettingsMutation.replace(property.get(), next, property::set) }
    }

    override fun setKillSwitch(value: Boolean) {
        val next = value
        changeValue(AppState::killSwitch, next, SettingsEffect.SAVE)
    }
    override fun setReconnectNet(value: Boolean) {
        val next = value
        changeValue(AppState::reconnectNet, next, SettingsEffect.SAVE)
    }
    override fun setHyRestart(value: Boolean) {
        val next = value
        changeValue(AppState::hyRestart, next, SettingsEffect.SAVE)
    }
    override fun setAutoSwitch(value: Boolean) {
        val next = value
        changeValue(AppState::autoSwitch, next, SettingsEffect.SAVE)
    }
    override fun setShieldAuto(value: Boolean) {
        val next = value
        changeValue(AppState::shieldAuto, next, SettingsEffect.SAVE)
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
        changeValue(AppState::privateNotif, next, SettingsEffect.SAVE)
    }
    override fun setSecureScreen(value: Boolean) {
        val next = value
        changeValue(AppState::secureScreen, next, SettingsEffect.SAVE)
    }
    override fun setAutoOpen(value: Boolean) {
        val next = value
        changeValue(AppState::autoOpen, next, SettingsEffect.SAVE)
    }
    override fun setAutoBoot(value: Boolean) {
        val next = value
        changeValue(AppState::autoBoot, next, SettingsEffect.SAVE)
    }
    override fun setAutoUpd(value: Boolean) {
        val next = value
        changeValue(AppState::autoUpd, next, SettingsEffect.SUBSCRIPTIONS)
    }
    override fun setMonitor(value: Boolean) {
        val next = value
        changeValue(AppState::monitor, next, SettingsEffect.MONITOR)
    }
    override fun setMonitorWifi(value: Boolean) {
        val next = value
        changeValue(AppState::monitorWifi, next, SettingsEffect.MONITOR)
    }
    override fun setSchedOn(value: Boolean) {
        val next = value
        changeValue(AppState::schedOn, next, SettingsEffect.SCHEDULE)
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
        changeValue(AppState::fragment, next, SettingsEffect.RELOAD)
    }
    override fun setDnsTcp(value: Boolean) {
        val next = value
        changeValue(AppState::dnsTcp, next, SettingsEffect.RELOAD)
    }
    override fun setDnsDoh(value: Boolean) {
        val next = value
        changeValue(AppState::dnsDoh, next, SettingsEffect.SAVE)
    }
    override fun setFakeDns(value: Boolean) {
        val next = value
        changeValue(AppState::fakeDns, next, SettingsEffect.RELOAD)
    }
    override fun setHaptics(value: Boolean) {
        val next = value
        changeValue(AppState::haptics, next, SettingsEffect.SAVE)
    }
    override fun setNotifSpeed(value: Boolean) {
        val next = value
        changeValue(AppState::notifSpeed, next, SettingsEffect.SAVE)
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
        changeValue(AppState::updAutoDefault, next, SettingsEffect.SAVE)
    }
    override fun setTrafficLimitMobileOnly(value: Boolean) {
        val next = value
        changeValue(AppState::trafficLimitMobileOnly, next, SettingsEffect.SAVE)
    }
    override fun setHyRestartMin(value: Int) {
        val next = HyRestart.clamp(value)
        changeValue(AppState::hyRestartMin, next, SettingsEffect.SAVE)
    }
    override fun setUpdMinutes(value: Int) {
        val next = value.coerceAtLeast(15)
        changeValue(AppState::updMinutes, next, SettingsEffect.SUBSCRIPTIONS)
    }
    override fun setMonitorMin(value: Int) {
        val next = value.coerceAtLeast(15)
        changeValue(AppState::monitorMin, next, SettingsEffect.MONITOR)
    }
    override fun setSchedFrom(value: Int) {
        val next = value.takeIf { it in 0..1439 } ?: return
        changeValue(AppState::schedFrom, next, SettingsEffect.SCHEDULE)
    }
    override fun setSchedTo(value: Int) {
        val next = value.takeIf { it in 0..1439 } ?: return
        changeValue(AppState::schedTo, next, SettingsEffect.SCHEDULE)
    }
    override fun setTransport(value: Int) {
        val next = value.takeIf { it in 0..2 } ?: return
        changeValue(AppState::transport, next, SettingsEffect.SAVE)
    }
    override fun setMtu(value: Int) {
        val next = value.takeIf(TunParams::valid) ?: return
        changeValue(AppState::mtu, next, SettingsEffect.SAVE)
    }
    override fun setPingMode(value: Int) {
        val next = value.takeIf { it in 0..3 } ?: return
        changeValue(AppState::pingMode, next, SettingsEffect.SAVE)
    }
    override fun setPingThreads(value: Int) {
        val next = value.takeIf { it in listOf(0, 1, 4, 8, 16) } ?: return
        changeValue(AppState::pingThreads, next, SettingsEffect.SAVE)
    }
    override fun setDnsPreset(value: Int) {
        val next = value.takeIf { it in 0..4 } ?: return
        changeValue(AppState::dnsPreset, next, SettingsEffect.SAVE)
    }
    override fun setDnsQuery(value: Int) {
        val next = value.takeIf { it in 0..2 } ?: return
        changeValue(AppState::dnsQuery, next, SettingsEffect.RELOAD)
    }
    override fun setTheme(value: Int) {
        val next = value.takeIf { it in 0..2 } ?: return
        changeValue(AppState::theme, next, SettingsEffect.SAVE)
    }
    override fun setTrafficLimitGb(value: Int) {
        val next = value.coerceAtLeast(0)
        changeValue(AppState::trafficLimitGb, next, SettingsEffect.SAVE)
    }
    override fun setMemLimit(value: Int) {
        val next = value.takeIf { it in MemLimit.CHOICES.indices } ?: return
        changeValue(AppState::memLimit, next, SettingsEffect.SAVE)
    }
    override fun setFragLength(value: String) {
        val next = value
        changeValue(AppState::fragLength, next, SettingsEffect.SAVE)
    }
    override fun setFragInterval(value: String) {
        val next = value
        changeValue(AppState::fragInterval, next, SettingsEffect.SAVE)
    }
    override fun setFingerprint(value: String) {
        val next = value.takeIf { it.isEmpty() || it in FragmentParams.FINGERPRINTS } ?: return
        changeValue(AppState::fingerprint, next, SettingsEffect.RELOAD)
    }
    override fun setPingUrl(value: String) {
        val next = value
        changeValue(AppState::pingUrl, next, SettingsEffect.SAVE)
    }
    override fun setDnsCustom(value: String) {
        val next = value
        changeValue(AppState::dnsCustom, next, SettingsEffect.SAVE)
    }
    override fun setLang(value: String) {
        val next = value.takeIf { it in listOf("auto", "ru", "en") } ?: return
        changeValue(AppState::lang, next, SettingsEffect.SAVE)
    }
    override fun setUpdateUrl(value: String) {
        val next = value
        changeValue(AppState::updateUrl, next, SettingsEffect.SAVE)
    }
    override fun setSpeedUrl(value: String) {
        val next = value
        changeValue(AppState::speedUrl, next, SettingsEffect.SAVE)
    }
    override fun setXrayLog(value: String) {
        val next = value.takeIf { it in XrayLog.LEVELS } ?: return
        changeValue(AppState::xrayLog, next, SettingsEffect.RELOAD)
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
