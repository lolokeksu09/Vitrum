package app.rayclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

/** Traffic page owner; observes history only while the UI subscribes. */
internal class TrafficViewModel(private val repository: TrafficRepository) : ViewModel() {
    val state = repository.snapshots.stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), repository.current())
    fun setLimit(text: String) = repository.setLimit(TrafficInputPolicy.limitGb(text))
    fun setMobileOnly(enabled: Boolean) = repository.setMobileOnly(enabled)
    fun clearHistory() = repository.clearHistory()
}
