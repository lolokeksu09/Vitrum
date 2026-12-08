package app.rayclient

import android.content.Context
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Only presentation inputs cross into Compose; credentials stay in the data layer. */
internal data class OnboardingUiState(
    val serverCount: Int,
    val selectedName: String?,
    val hasServer: Boolean,
    val refreshing: Boolean,
    val hasSubscriptions: Boolean,
    val killSwitch: Boolean
) {
    fun readiness(vpnGranted: Boolean, notificationsGranted: Boolean) =
        OnboardingReadiness(hasServer, vpnGranted, notificationsGranted)
}

/** The exact selected server is an in-memory diagnostic owner, never a saved UI value. */
internal data class OnboardingSource(val ui: OnboardingUiState, val selection: Server?) {
    override fun toString(): String = "OnboardingSource"
}

internal interface OnboardingRepository {
    val snapshots: Flow<OnboardingSource>
    fun current(): OnboardingSource
    fun canCheck(): Boolean
    suspend fun check(server: Server?, allowed: () -> Boolean): String
    fun selectFirst()
    fun setKillSwitch(enabled: Boolean)
    fun finish(connect: Boolean): Boolean
    fun notify(message: String)
}

internal class LegacyOnboardingRepository(
    context: Context,
    private val settings: SettingsRepository
) : OnboardingRepository {
    private val app = context.applicationContext

    override val snapshots = snapshotFlow { current() }

    override fun current(): OnboardingSource {
        val servers = AppState.servers.toList()
        val selected = servers.firstOrNull { it.id == AppState.selectedId }
        return OnboardingSource(
            OnboardingUiState(servers.size, selected?.name, selected != null,
                AppState.subBusy > 0, AppState.subs.isNotEmpty(), AppState.killSwitch),
            selected
        )
    }

    override fun canCheck(): Boolean = !AppState.frozen && !Demo.active && !AppState.onboarded

    override suspend fun check(server: Server?, allowed: () -> Boolean): String =
        withContext(Dispatchers.IO) {
            val task = coroutineContext
            ConnWizard.run(app, server) { task.isActive && allowed() }
        }

    private fun edit(change: SettingsEdit.() -> Unit): Boolean = synchronized(AppState) {
        try {
            SettingsMutation.apply(AppState.frozen, Demo.active, change) { AppState.trySave() }
        } catch (_: Exception) {
            AppState.message = "Не удалось зашифровать список серверов: изменения не сохранены"
            false
        }
    }

    override fun selectFirst() {
        synchronized(AppState) {
            if (AppState.servers.any { it.id == AppState.selectedId }) return
            val first = AppState.servers.firstOrNull() ?: return
            edit { set(AppState::selectedId, first.id) }
        }
    }

    override fun setKillSwitch(enabled: Boolean) = settings.setKillSwitch(enabled)

    override fun finish(connect: Boolean): Boolean = synchronized(AppState) {
        if (!edit { set(AppState::onboarded, true) }) return@synchronized false
        // Recheck the selection at the actual commit boundary, not the last rendered frame.
        if (connect && !Demo.active && AppState.servers.any { it.id == AppState.selectedId }) {
            AppState.pendingConnect = true
        }
        true
    }

    override fun notify(message: String) { AppState.message = message }
}
