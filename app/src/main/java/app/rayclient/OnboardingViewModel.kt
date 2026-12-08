package app.rayclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal data class OnboardingCheckState(val busy: Boolean = false, val report: String? = null)

/** Owns explicit pre-connect checks and exposes only the current page's result. */
internal class OnboardingViewModel(
    private val repository: OnboardingRepository,
    testScope: CoroutineScope? = null
) : ViewModel() {
    private val scope = testScope ?: viewModelScope
    private val check = MutableStateFlow(OnboardingCheckState())
    val checkState = check.asStateFlow()
    private var job: Job? = null
    private var owner: Server? = null
    private var hasOwner = false

    val state = repository.snapshots.onEach { source ->
        if (hasOwner && source.selection != owner) cancelCheck()
    }.map { it.ui }.stateIn(scope, SharingStarted.WhileSubscribed(0), repository.current().ui)

    fun selectFirst() = repository.selectFirst()
    fun setKillSwitch(enabled: Boolean) = repository.setKillSwitch(enabled)
    fun notify(message: String) = repository.notify(message)

    fun finish(connect: Boolean) {
        if (repository.finish(connect)) cancelCheck()
    }

    fun checkNetwork() {
        if (!repository.canCheck() || job?.isCompleted == false) return
        val selected = repository.current().selection
        owner = selected
        hasOwner = true
        check.value = OnboardingCheckState(busy = true)
        fun stillCurrent(): Boolean =
            repository.canCheck() && repository.current().selection == selected

        // Enter the try/finally before returning, even if cancellation follows immediately.
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val report = repository.check(selected, ::stillCurrent)
                if (hasOwner && stillCurrent()) check.value = OnboardingCheckState(busy = true, report = report)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (hasOwner && stillCurrent()) check.value =
                    OnboardingCheckState(busy = true, report = "Ошибка")
            } finally {
                check.value = check.value.copy(busy = false)
            }
        }
    }

    fun cancelCheck() {
        owner = null
        hasOwner = false
        // Keep the busy flag until the cancelled IO call actually exits. Never start overlapping checks.
        val running = job?.isCompleted == false
        check.value = OnboardingCheckState(busy = running)
        job?.cancel()
    }
}
