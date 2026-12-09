package app.rayclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class BackupPhase {
    IDLE, EXPORT_PASSWORD, WAIT_EXPORT, WAIT_IMPORT, EXPORTING, READING, IMPORT_PASSWORD,
    UNLOCKING, CONFIRM_RESTORE, RESTORING, RESTART_REQUIRED
}

internal data class BackupUiState(val phase: BackupPhase = BackupPhase.IDLE,
    val servers: Int = 0, val subscriptions: Int = 0) {
    val idle: Boolean get() = phase == BackupPhase.IDLE
}

/** Single operation owner. All events arrive on the UI thread; sensitive material is
 * process-local only and never placed in a StateFlow, SavedStateHandle or report. */
internal class BackupViewModel(private val repository: BackupRepository,
    testScope: CoroutineScope? = null) : ViewModel() {
    private val scope = testScope ?: viewModelScope
    private val mutableState = MutableStateFlow(BackupUiState())
    val state = mutableState.asStateFlow()
    private var exportPassword: String? = null
    private var encryptedFile: String? = null
    private var opened: BackupOpened? = null
    private val phase get() = mutableState.value.phase

    private fun set(phase: BackupPhase) { mutableState.value = BackupUiState(phase) }
    private fun clearSensitive() { exportPassword = null; encryptedFile = null; opened = null }
    private fun reset() { clearSensitive(); set(BackupPhase.IDLE) }

    fun beginExport() {
        if (phase == BackupPhase.IDLE && repository.allowed()) set(BackupPhase.EXPORT_PASSWORD)
    }

    fun submitExportPassword(password: String): Boolean {
        if (phase != BackupPhase.EXPORT_PASSWORD || !repository.allowed() ||
            password.length < Backup.MIN_PASSWORD) return false
        exportPassword = password
        set(BackupPhase.WAIT_EXPORT)
        return true
    }

    fun beginImport(): Boolean {
        if (phase != BackupPhase.IDLE || !repository.allowed()) return false
        set(BackupPhase.WAIT_IMPORT)
        return true
    }

    fun exportResult(document: String?) {
        if (phase != BackupPhase.WAIT_EXPORT) return
        val password = exportPassword
        exportPassword = null
        if (document == null || password == null || !repository.allowed()) { reset(); return }
        set(BackupPhase.EXPORTING)
        scope.launch {
            val result = try { repository.export(document, password) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { BackupExportResult.FAILED }
            reset()
            repository.notify(when (result) {
                BackupExportResult.SAVED -> "Копия сохранена"
                BackupExportResult.UNREADABLE -> "Не удалось прочитать серверы: копия не создана"
                BackupExportResult.FAILED -> "Не удалось сохранить копию"
            })
        }
    }

    fun importResult(document: String?) {
        if (phase != BackupPhase.WAIT_IMPORT) return
        if (document == null || !repository.allowed()) { reset(); return }
        set(BackupPhase.READING)
        scope.launch {
            val file = try { repository.read(document) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
            if (file == null || !repository.allowed()) {
                reset()
                repository.notify("Не удалось прочитать файл")
            } else {
                encryptedFile = file
                set(BackupPhase.IMPORT_PASSWORD)
            }
        }
    }

    fun pickerFailed() {
        val message = when (phase) {
            BackupPhase.WAIT_EXPORT -> "Не удалось сохранить копию"
            BackupPhase.WAIT_IMPORT -> "Не удалось прочитать файл"
            else -> return
        }
        reset()
        repository.notify(message)
    }

    fun unlock(password: String) {
        if (phase != BackupPhase.IMPORT_PASSWORD || password.isEmpty() || !repository.allowed()) return
        val file = encryptedFile ?: return
        set(BackupPhase.UNLOCKING)
        scope.launch {
            try {
                val result = repository.unlock(file, password)
                if (!repository.allowed()) { reset(); return@launch }
                if (result == null) {
                    set(BackupPhase.IMPORT_PASSWORD)
                    repository.notify("Неверный пароль или файл изменён")
                } else {
                    encryptedFile = null
                    opened = result
                    mutableState.value = BackupUiState(BackupPhase.CONFIRM_RESTORE, result.servers, result.subscriptions)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: BackupFormatException) { reset(); repository.notify(e.message ?: "Неверный файл") }
            catch (_: Exception) { reset(); repository.notify("Неверный файл") }
        }
    }

    fun confirmRestore() {
        if (phase != BackupPhase.CONFIRM_RESTORE) return
        val value = opened ?: return
        if (!repository.allowed()) { reset(); return }
        if (!repository.canRestore()) {
            reset()
            repository.notify("Сначала отключите VPN")
            return
        }
        opened = null
        set(BackupPhase.RESTORING)
        scope.launch {
            val restored = try { repository.restore(value) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { false }
            clearSensitive()
            if (restored) set(BackupPhase.RESTART_REQUIRED)
            else { reset(); repository.notify("Не удалось восстановить копию") }
        }
    }

    fun dismiss() {
        if (phase in setOf(BackupPhase.EXPORT_PASSWORD, BackupPhase.IMPORT_PASSWORD, BackupPhase.CONFIRM_RESTORE)) reset()
    }

    override fun onCleared() {
        clearSensitive()
        super.onCleared()
    }
}
