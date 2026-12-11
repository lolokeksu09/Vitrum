package app.rayclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Successful maintenance is remembered for this retained Activity owner, not persisted across process death. */
internal class StartupMaintenance {
    private var completed = false
    @Synchronized fun run(action: () -> Unit) {
        if (completed) return
        action()
        completed = true
    }
}

/** Retains non-sensitive navigation and startup submission state across Activity recreation. */
internal class RootViewModel(initial: RootNavigationState = RootNavigationState()) : ViewModel() {
    val qrImageImport = QrImageImport(viewModelScope)
    private val maintenance = StartupMaintenance()
    private val rootEntry = StartupMaintenance()
    fun runStartupMaintenance(action: () -> Unit) = maintenance.run(action)
    fun runRootEntryMaintenance(action: () -> Unit) = rootEntry.run(action)
    private val navigation = MutableStateFlow(initial)
    val state = navigation.asStateFlow()
    fun selectTab(tab: Int) {
        navigation.update { RootTabs.select(it, tab) }
    }
    fun openSettings(destination: SettingsDestination) { navigation.update { RootTabs.openSettings(it, destination) } }
    fun searchSettings(query: String) { navigation.update { RootTabs.searchSettings(it, query) } }
    fun back() { navigation.update(RootTabs::back) }
    fun showServers(show: Boolean) { navigation.update { it.copy(servers = show) } }
}
