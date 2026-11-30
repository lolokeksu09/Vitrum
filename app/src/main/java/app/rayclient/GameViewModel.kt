package app.rayclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class GameViewModel(private val repository: GameRepository,
    private val now: () -> Long = android.os.SystemClock::elapsedRealtime) : ViewModel() {
    // Snapshot changes cancel the previous expiry. No polling, probes or timer without a recommendation.
    val state = repository.snapshots.transformLatest { snapshot ->
        emit(snapshot.withoutExpiredRecommendation(now()))
        val expiresAt = snapshot.recommendationExpiresAt ?: return@transformLatest
        val remaining = expiresAt - now()
        if (remaining > 0) {
            delay(remaining)
            emit(snapshot.withoutExpiredRecommendation(expiresAt))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), repository.current().withoutExpiredRecommendation(now()))
    fun setMode(enabled: Boolean) = repository.setMode(enabled)
    fun setTarget(target: String) = repository.setTarget(target)
    val probeTasks = Pinger.taskState
    fun cancelProbe(id: Long) { Pinger.cancelTask(id) }
    fun test() = repository.test()
    fun canRecommend(row: GameRow) = repository.canRecommend(row)
    fun addGames(packages: List<String>) = repository.addGames(packages)
    fun setAppMode(mode: Int) = repository.setAppMode(mode)
}
