package app.rayclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

internal class GameViewModel(private val repository: GameRepository) : ViewModel() {
    val state = repository.snapshots.stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), repository.current())
    fun setMode(enabled: Boolean) = repository.setMode(enabled)
    fun setTarget(target: String) = repository.setTarget(target)
    val probeTasks = Pinger.taskState
    fun cancelProbe(id: Long) { Pinger.cancelTask(id) }
    fun test() = repository.test()
    fun canRecommend(row: GameRow) = repository.canRecommend(row)
    fun addGames(packages: List<String>) = repository.addGames(packages)
    fun setAppMode(mode: Int) = repository.setAppMode(mode)
}
