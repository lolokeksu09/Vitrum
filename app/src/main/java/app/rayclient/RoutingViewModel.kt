package app.rayclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException

internal data class RuleEditorState(val target: RuleTarget, val checking: Boolean = false, val error: String = "")
internal class RoutingViewModel(private val repository: RoutingRepository) : ViewModel() {
    val state = repository.snapshots.stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), repository.current())
    private val editor = MutableStateFlow<RuleEditorState?>(null)
    val editing = editor.asStateFlow()
    private var validation: Job? = null
    fun openRule(target: RuleTarget) { validation?.cancel(); editor.value = RuleEditorState(target) }
    fun closeRule() { validation?.cancel(); editor.value = null }
    fun clearError() { editor.value?.let { editor.value = it.copy(error = "") } }
    fun saveRule(kind: Int, value: String, action: Int) {
        val current = editor.value ?: return
        if (current.checking || value.isBlank()) return
        val normalized = value.trim()
        val invalid = RuleCheck.invalid(kind, normalized)
        if (invalid.isNotEmpty()) {
            editor.value = current.copy(error = "Не разобрал запись: ${invalid.joinToString(", ")}. Проверьте формат.")
            return
        }
        val rule = Rule(kind, normalized, action, current.target.original?.enabled ?: true)
        editor.value = current.copy(checking = true, error = "")
        validation = viewModelScope.launch {
            try {
                val bad = repository.validateGeo(rule)
                if (editor.value?.target !== current.target) return@launch
                if (bad.isNotEmpty()) editor.value = current.copy(error = "Нет такой метки в базах: ${bad.joinToString(", ")}. Проверьте название.")
                else when (repository.commitRule(current.target, rule)) {
                    RuleCommit.APPLIED -> editor.value = null
                    RuleCommit.STALE -> editor.value = current.copy(error = "Профиль недоступен")
                    RuleCommit.SAVE_FAILED -> editor.value = current.copy(error = "Не удалось сохранить профиль: изменения отменены")
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (editor.value?.target === current.target) editor.value = current.copy(error = "Профиль недоступен") }
        }
    }
    fun activate(id: String) { closeRule(); repository.activate(id) }
    fun profileAction(profile: String, mode: String, name: String) { closeRule(); repository.profileAction(profile, mode, name) }
    fun deleteProfile(id: String) { closeRule(); repository.deleteProfile(id) }
    fun flag(flag: RoutingFlag, on: Boolean) = repository.setFlag(flag, on)
    fun appMode(mode: Int) = repository.setAppMode(mode)
    private val appDraft = MutableStateFlow<RoutingAppsDraft?>(null)
    val appsEditing = appDraft.asStateFlow()
    fun openApps(entry: AppsPickerEntry = AppsPickerEntry.ROUTING) {
        if (appDraft.value != null) return
        val current = repository.current()
        if (current.appMode in 0..2 && (entry == AppsPickerEntry.GAME || current.appMode != 0))
            appDraft.value = RoutingAppsDraft(current.appMode, current.apps.toList(), entry = entry)
    }
    fun closeApps() { appDraft.value = null }
    fun toggleApp(pkg: String, on: Boolean) {
        appDraft.value?.let { appDraft.value = it.toggle(pkg, on) }
    }
    fun saveApps() {
        val draft = appDraft.value ?: return
        when (repository.saveApps(draft)) {
            AppsCommit.APPLIED -> closeApps()
            AppsCommit.STALE -> appDraft.value = draft.copy(error = "Режим или список программ изменился. Откройте выбор заново.")
            AppsCommit.SAVE_FAILED -> appDraft.value = draft.copy(error = "Не удалось сохранить список программ. Повторите попытку.")
        }
    }
    fun preset(id: String, enabled: Boolean) = repository.setPreset(id, enabled)
    fun defaultAction(profile: String, action: Int) = repository.setDefault(profile, action)
    fun domainStrategy(strategy: Int) = repository.setDomainStrategy(strategy)
    fun balancerStrategy(strategy: Int) = repository.setBalancerStrategy(strategy)
    fun toggle(target: RuleTarget, enabled: Boolean) = repository.toggleRule(target, enabled)
    fun move(target: RuleTarget, direction: Int) = repository.moveRule(target, direction)
    fun delete(target: RuleTarget) = repository.deleteRule(target)
    fun bankPlan(installed: Set<String>) = repository.bankPlan(installed)
    fun applyBank(confirmation: BankConfirmation) = repository.applyBank(confirmation)
    fun openRuleDraft() = repository.openRuleDraft()
    suspend fun compareRuleDraft(draft: RoutingRuleDraft, target: String, port: Int?, protocol: String) =
        repository.compareRuleDraft(draft, target, port, protocol)
    suspend fun commitRuleDraft(draft: RoutingRuleDraft) = repository.commitRuleDraft(draft)
    fun explain(pkg: String, target: String, port: Int?, protocol: String) = repository.explain(pkg, target, port, protocol)
}
