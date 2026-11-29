package app.rayclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

internal class SettingsViewModel(private val repository: SettingsRepository) : ViewModel(), SettingsRepository by repository {
    val state = repository.snapshots.stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), repository.current())
}
