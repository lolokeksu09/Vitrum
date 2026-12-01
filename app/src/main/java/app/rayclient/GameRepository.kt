package app.rayclient

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.Flow

internal data class GameUiState(val mode: Boolean, val target: String, val live: GameLive?,
    val results: List<GameRow>, val busy: Boolean, val hasServers: Boolean, val selectedId: String?,
    val connected: Boolean, val apps: List<String>, val appMode: Int, val recommendation: GameRow? = null,
    val recommendationExpiresAt: Long? = null) {
    fun withoutRecommendation(): GameUiState = copy(recommendation = null, recommendationExpiresAt = null)
    fun withoutExpiredRecommendation(now: Long): GameUiState =
        if (recommendationExpiresAt?.let { now >= it } == true) withoutRecommendation() else this
}
internal interface GameRepository {
    val snapshots: Flow<GameUiState>
    fun current(): GameUiState
    fun setMode(enabled: Boolean)
    fun setTarget(target: String)
    fun test()
    fun canRecommend(row: GameRow): Boolean
    fun addGames(packages: List<String>)
    fun setAppMode(mode: Int)
}
internal object GameAppSelection {
    fun merge(current: List<String>, discovered: List<String>): List<String> =
        current + discovered.filter { it.isNotBlank() && it !in current }.distinct()
}

internal object LegacyGameRepository : GameRepository {
    override val snapshots = ConnectionEvidence.observe { snapshotFlow { current() } }
    override fun current(): GameUiState {
        val recommendation = Pinger.gamingRecommendationSnapshot()
        return GameUiState(AppState.gameMode, AppState.gameTarget, AppState.gameLive,
            AppState.gameResults.toList(), AppState.gameBusy, AppState.servers.isNotEmpty(), AppState.selectedId,
            RayVpnService.connected, AppState.apps.toList(), AppState.appMode, recommendation?.row, recommendation?.expiresAt)
    }
    private fun edit(block: SettingsEdit.() -> Unit): Boolean = synchronized(AppState) {
        try {
            SettingsMutation.apply(AppState.frozen, Demo.active, block) { AppState.trySave() }
        } catch (_: Exception) {
            AppState.message = "Не удалось зашифровать список серверов: изменения не сохранены"
            false
        }
    }

    override fun setMode(enabled: Boolean) {
        if (edit { set(AppState::gameMode, enabled) } && !Demo.active && RayVpnService.connected)
            RayVpnService.requestReload()
    }

    override fun setTarget(target: String) {
        synchronized(AppState) {
            if (AppState.frozen || AppState.gameBusy || !DiagnosticPresentation.validGameTarget(target)) return
            if (edit { set(AppState::gameTarget, target) }) {
                // Preserve previous measurements when the new target was not accepted.
                AppState.gameLive = null
                AppState.gameResults = emptyList()
                Pinger.clearGamingRecommendation()
            }
        }
    }
    override fun test() {
        if (!AppState.frozen && !Demo.active && !AppState.gameBusy && AppState.servers.isNotEmpty()) Pinger.gameTest()
    }
    override fun canRecommend(row: GameRow): Boolean = Pinger.gamingRecommendation() === row
    override fun addGames(packages: List<String>) {
        synchronized(AppState) {
            if (AppState.frozen) return
            val old = AppState.apps.toList()
            val next = GameAppSelection.merge(old, packages)
            if (packages.isEmpty()) {
                AppState.message = I18n.tr("Игры с категорией «Игры» не найдены, выберите вручную")
            } else if (old == next) {
                AppState.message = I18n.tr("Новые игры не найдены")
            } else if (edit {
                set({ AppState.apps.toList() }, { AppState.apps.clear(); AppState.apps.addAll(it) }, next)
            }) {
                AppState.message = I18n.tr("Добавлено игр: ${next.size - old.size}")
            }
        }
    }
    override fun setAppMode(mode: Int) {
        if (mode in 0..2) edit { set(AppState::appMode, mode) }
    }
}
