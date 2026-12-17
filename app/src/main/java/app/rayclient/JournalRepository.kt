package app.rayclient

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

internal data class JournalSettings(
    val logging: Boolean,
    val connected: Boolean,
    val profileName: String
)

internal interface JournalRepository {
    val traffic: StateFlow<List<ConnEntry>>
    val events: StateFlow<List<VpnEvent>>
    val recoveryArchive: StateFlow<VpnRecoveryArchiveUi> get() = kotlinx.coroutines.flow.MutableStateFlow(VpnRecoveryArchiveUi())
    fun refreshRecoveryArchive() {}
    fun setRecoveryArchive(enabled: Boolean) {}
    val settings: Flow<JournalSettings>
    fun currentSettings(): JournalSettings
    fun setLogging(enabled: Boolean)
    fun clearTraffic()
    fun clearEvents()
    fun addRule(entry: ConnEntry, wholeDomain: Boolean, action: Int)
}

/** The sole adapter to legacy global settings and VPN reload for this feature.
 * Traffic records remain process-local. VPN event persistence is separately opt-in.
 */
internal object LegacyJournalRepository : JournalRepository {
    override val traffic = ConnLog.snapshots
    override val events = VpnEventHistory.snapshots
    override val recoveryArchive = VpnRecoveryArchiveStore.snapshots
    override fun refreshRecoveryArchive() { AppState.ctx?.let { VpnRecoveryArchiveStore.refresh(it) } }
    override fun setRecoveryArchive(enabled: Boolean) { AppState.ctx?.let { VpnRecoveryArchiveStore.setEnabled(it, enabled) } }
    override val settings = snapshotFlow { currentSettings() }

    override fun currentSettings() = JournalSettings(
        AppState.connLog, RayVpnService.connected, AppState.profileName(AppState.activeProfile)
    )

    override fun setLogging(enabled: Boolean) {
        if (AppState.frozen) return
        AppState.connLog = enabled
        AppState.save()
        if (RayVpnService.connected) RayVpnService.requestReload()
        else if (!enabled) ConnLog.clear()
    }

    override fun clearTraffic() = ConnLog.clear()
    override fun clearEvents() {
        refreshRecoveryArchive()
        VpnEventHistory.clear()
    }

    override fun addRule(entry: ConnEntry, wholeDomain: Boolean, action: Int) {
        require(action in 0..2)
        if (AppState.frozen) return
        if (AppState.activeProfile == "sub") {
            AppState.message = I18n.tr("Профиль из подписки менять нельзя: сделайте копию в «Маршрутах»")
            return
        }
        val value = if (!entry.isIp && wholeDomain) ConnLog.baseDomain(entry.host) else entry.host
        val kind = if (entry.isIp) 1 else 0
        AppState.rules.removeAll { it.kind == kind && it.value == value }
        AppState.rules += Rule(kind, value, action)
        AppState.save()
        if (RayVpnService.connected) RayVpnService.requestReload()
        AppState.message = I18n.tr("Правило добавлено: {0} · {1}".replace("{0}", value).replace("{1}", I18n.tr(listOf("через VPN", "напрямую", "блок")[action])))
    }
}
