package app.rayclient

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal data class RootNavigationState(val tab: Int = 0, val servers: Boolean = false)

/** Retains only non-sensitive navigation across Activity recreation. No global Activity reference. */
internal class RootViewModel(initial: RootNavigationState = RootNavigationState()) : ViewModel() {
    private val navigation = MutableStateFlow(initial)
    val state = navigation.asStateFlow()
    fun selectTab(tab: Int) {
        require(tab in 0..1)
        navigation.update { it.copy(tab = tab) }
    }
    fun showServers(show: Boolean) { navigation.update { it.copy(servers = show) } }
}
