package app.rayclient

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class BackupMvvmTest {
    private class Fake : BackupRepository {
        var permitted = true
        var vpnIdle = true
        var exports = 0
        var reads = 0
        var unlocks = 0
        var restores = 0
        var result: BackupOpened? = BackupOpened(emptyMap(), 4, 2)
        var failure: Exception? = null
        var restoreOk = true
        var exportGate: CompletableDeferred<Unit>? = null
        var readGate: CompletableDeferred<Unit>? = null
        var unlockGate: CompletableDeferred<Unit>? = null
        var restoreGate: CompletableDeferred<Unit>? = null
        var readFailure: Exception? = null
        var restoreFailure: Exception? = null
        var readValue: String? = "synthetic"
        var exportOutcome = BackupExportResult.SAVED
        val readEntered = CompletableDeferred<Unit>()
        val unlockEntered = CompletableDeferred<Unit>()
        val restoreEntered = CompletableDeferred<Unit>()
        val notices = mutableListOf<String>()
        override fun allowed() = permitted
        override fun canRestore() = permitted && vpnIdle
        override suspend fun export(document: String, password: String): BackupExportResult {
            exports++
            exportGate?.await()
            failure?.let { throw it }
            return exportOutcome
        }
        override suspend fun read(document: String): String? {
            reads++
            readEntered.complete(Unit)
            readGate?.await()
            readFailure?.let { throw it }
            return readValue
        }
        override suspend fun unlock(file: String, password: String): BackupOpened? {
            unlocks++
            unlockEntered.complete(Unit)
            unlockGate?.await()
            failure?.let { throw it }
            return result
        }
        override suspend fun restore(opened: BackupOpened): Boolean {
            restores++
            restoreEntered.complete(Unit)
            restoreGate?.await()
            restoreFailure?.let { throw it }
            return restoreOk
        }
        override fun notify(message: String) { notices += message }
    }

    private suspend fun BackupViewModel.await(phase: BackupPhase) {
        withTimeout(3000) { state.first { it.phase == phase } }
    }

    @Test fun exportOwnsPickerResultAndRejectsDuplicateOperations() = runBlocking<Unit> {
        val fake = Fake()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val vm = BackupViewModel(fake, scope)
            vm.beginExport()
            assertFalse(vm.submitExportPassword("short"))
            assertTrue(vm.submitExportPassword("synthetic-password"))
            assertFalse(vm.beginImport())
            fake.exportGate = CompletableDeferred()
            vm.exportResult("test-document")
            vm.exportResult("duplicate")
            assertEquals(BackupPhase.EXPORTING, vm.state.value.phase)
            fake.exportGate!!.complete(Unit)
            vm.await(BackupPhase.IDLE)
            assertEquals(1, fake.exports)
            assertFalse(vm.state.value.toString().contains("synthetic-password"))
            vm.exportResult("late")
            assertEquals(1, fake.exports)
        } finally { scope.cancel() }
    }

    @Test fun cancelledOrFailedPickerReleasesOwnerWithoutReadingOrWriting() = runBlocking<Unit> {
        val fake = Fake()
        val vm = BackupViewModel(fake, this)
        assertTrue(vm.beginImport())
        vm.importResult(null)
        vm.importResult("late")
        assertTrue(vm.state.value.idle)
        assertEquals(0, fake.reads)
        vm.beginExport()
        assertTrue(vm.submitExportPassword("synthetic-password"))
        vm.pickerFailed()
        vm.exportResult("late")
        assertTrue(vm.state.value.idle)
        assertEquals(0, fake.exports)
    }

    @Test fun wrongPasswordCanRetryButRestoreRequiresExplicitConfirmation() = runBlocking<Unit> {
        val fake = Fake()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val vm = BackupViewModel(fake, scope)
            assertTrue(vm.beginImport())
            vm.importResult("test-document")
            vm.await(BackupPhase.IMPORT_PASSWORD)
            fake.result = null
            vm.unlock("wrong")
            vm.await(BackupPhase.IMPORT_PASSWORD)
            fake.result = BackupOpened(emptyMap(), 4, 2)
            vm.unlock("correct")
            vm.await(BackupPhase.CONFIRM_RESTORE)
            assertEquals(4, vm.state.value.servers)
            assertEquals(2, vm.state.value.subscriptions)
            assertEquals(0, fake.restores)
            vm.confirmRestore()
            vm.confirmRestore()
            vm.await(BackupPhase.RESTART_REQUIRED)
            assertEquals(1, fake.restores)
            vm.dismiss()
            assertEquals(BackupPhase.RESTART_REQUIRED, vm.state.value.phase)
        } finally { scope.cancel() }
    }

    @Test fun activeVpnOrDismissedConfirmationCannotRestore() = runBlocking<Unit> {
        val fake = Fake()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val vm = BackupViewModel(fake, scope)
            repeat(2) { index ->
                assertTrue(vm.beginImport())
                vm.importResult("test-document")
                vm.await(BackupPhase.IMPORT_PASSWORD)
                vm.unlock("synthetic-password")
                vm.await(BackupPhase.CONFIRM_RESTORE)
                if (index == 0) {
                    fake.vpnIdle = false
                    vm.confirmRestore()
                } else {
                    vm.dismiss()
                    vm.confirmRestore()
                }
                assertTrue(vm.state.value.idle)
                assertEquals(0, fake.restores)
            }
        } finally { scope.cancel() }
    }

    @Test fun formatFailureAndDisallowedOperationDoNotRetainConfirmation() = runBlocking<Unit> {
        val fake = Fake()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val vm = BackupViewModel(fake, scope)
            fake.permitted = false
            assertFalse(vm.beginImport())
            vm.beginExport()
            assertTrue(vm.state.value.idle)
            fake.permitted = true
            assertTrue(vm.beginImport())
            vm.importResult("test-document")
            vm.await(BackupPhase.IMPORT_PASSWORD)
            fake.failure = BackupFormatException("Неверный файл")
            vm.unlock("synthetic-password")
            vm.await(BackupPhase.IDLE)
            vm.confirmRestore()
            assertEquals(0, fake.restores)
            assertEquals(1, fake.unlocks)
        } finally { scope.cancel() }
    }

    private suspend fun BackupViewModel.openConfirmation() {
        assertTrue(beginImport())
        importResult("fixture")
        await(BackupPhase.IMPORT_PASSWORD)
        unlock("fixture-password")
        await(BackupPhase.CONFIRM_RESTORE)
    }

    private fun BackupViewModel.assertBusy(phase: BackupPhase) {
        assertEquals(phase, state.value.phase)
        beginExport()
        assertFalse(beginImport())
        assertFalse(submitExportPassword("fixture-password"))
        exportResult("unexpected")
        importResult("unexpected")
        unlock("unexpected")
        confirmRestore()
        pickerFailed()
        dismiss()
        assertEquals(phase, state.value.phase)
    }

    @Test fun failedOrUnavailableReadReturnsToIdleAndAllowsRetry() = runBlocking<Unit> {
        val fake = Fake()
        val vm = BackupViewModel(fake, this)
        fake.readFailure = java.io.IOException("synthetic read failure")
        assertTrue(vm.beginImport())
        vm.importResult("fixture")
        vm.await(BackupPhase.IDLE)
        assertEquals(1, fake.reads)
        assertEquals(listOf("Не удалось прочитать файл"), fake.notices)
        fake.readFailure = null
        fake.readValue = null
        assertTrue(vm.beginImport())
        vm.importResult("fixture")
        vm.await(BackupPhase.IDLE)
        assertEquals(2, fake.reads)
        assertEquals(0, fake.unlocks)
        assertEquals(0, fake.restores)
        fake.readValue = "synthetic"
        vm.openConfirmation()
        assertEquals(3, fake.reads)
        assertEquals(1, fake.unlocks)
        vm.dismiss()
        assertTrue(vm.state.value.idle)
    }

    @Test fun repeatedActionsDuringPendingReadCannotStartAnotherOperation() = runBlocking<Unit> {
        val fake = Fake()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val vm = BackupViewModel(fake, scope)
            fake.readGate = CompletableDeferred()
            assertTrue(vm.beginImport())
            vm.importResult("fixture")
            withTimeout(3000) { fake.readEntered.await() }
            repeat(3) { vm.assertBusy(BackupPhase.READING) }
            assertEquals(1, fake.reads)
            assertEquals(0, fake.exports)
            assertEquals(0, fake.unlocks)
            assertEquals(0, fake.restores)
            fake.readGate!!.complete(Unit)
            vm.await(BackupPhase.IMPORT_PASSWORD)
            vm.dismiss()
            assertTrue(vm.state.value.idle)
        } finally { scope.cancel() }
    }

    @Test fun permissionRevokedDuringReadDiscardsFileAndReleasesOwner() = runBlocking<Unit> {
        val fake = Fake()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val vm = BackupViewModel(fake, scope)
            fake.readGate = CompletableDeferred()
            assertTrue(vm.beginImport())
            vm.importResult("fixture")
            withTimeout(3000) { fake.readEntered.await() }
            fake.permitted = false
            fake.readGate!!.complete(Unit)
            vm.await(BackupPhase.IDLE)
            vm.unlock("unexpected")
            vm.confirmRestore()
            assertEquals(0, fake.unlocks)
            assertEquals(0, fake.restores)
            assertFalse(vm.beginImport())
            fake.permitted = true
            vm.openConfirmation()
            assertEquals(2, fake.reads)
            vm.dismiss()
        } finally { scope.cancel() }
    }

    @Test fun permissionRevokedDuringUnlockCannotPublishConfirmation() = runBlocking<Unit> {
        val fake = Fake()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val vm = BackupViewModel(fake, scope)
            assertTrue(vm.beginImport())
            vm.importResult("fixture")
            vm.await(BackupPhase.IMPORT_PASSWORD)
            fake.unlockGate = CompletableDeferred()
            vm.unlock("fixture-password")
            withTimeout(3000) { fake.unlockEntered.await() }
            repeat(3) { vm.assertBusy(BackupPhase.UNLOCKING) }
            assertEquals(1, fake.unlocks)
            fake.permitted = false
            fake.unlockGate!!.complete(Unit)
            vm.await(BackupPhase.IDLE)
            vm.confirmRestore()
            assertEquals(0, fake.restores)
            fake.permitted = true
            vm.openConfirmation()
            assertEquals(2, fake.unlocks)
            vm.dismiss()
        } finally { scope.cancel() }
    }

    @Test fun duplicateConfirmAndOtherActionsCannotOverlapPendingRestore() = runBlocking<Unit> {
        val fake = Fake()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val vm = BackupViewModel(fake, scope)
            vm.openConfirmation()
            fake.restoreGate = CompletableDeferred()
            vm.confirmRestore()
            withTimeout(3000) { fake.restoreEntered.await() }
            repeat(3) { vm.assertBusy(BackupPhase.RESTORING) }
            assertEquals(1, fake.restores)
            assertEquals(1, fake.reads)
            assertEquals(1, fake.unlocks)
            assertEquals(0, fake.exports)
            fake.restoreGate!!.complete(Unit)
            vm.await(BackupPhase.RESTART_REQUIRED)
            vm.assertBusy(BackupPhase.RESTART_REQUIRED)
            assertEquals(1, fake.restores)
        } finally { scope.cancel() }
    }

    @Test fun failedRestoreRequiresFreshImportAndConfirmation() = runBlocking<Unit> {
        val fake = Fake()
        val vm = BackupViewModel(fake, this)
        fake.restoreOk = false
        vm.openConfirmation()
        vm.confirmRestore()
        vm.await(BackupPhase.IDLE)
        vm.confirmRestore()
        assertEquals(1, fake.restores)
        fake.restoreOk = true
        fake.restoreFailure = java.io.IOException("synthetic restore failure")
        vm.openConfirmation()
        vm.confirmRestore()
        vm.await(BackupPhase.IDLE)
        vm.confirmRestore()
        assertEquals(2, fake.restores)
        assertEquals(listOf("Не удалось восстановить копию", "Не удалось восстановить копию"), fake.notices)
        fake.restoreFailure = null
        vm.openConfirmation()
        vm.confirmRestore()
        vm.await(BackupPhase.RESTART_REQUIRED)
        assertEquals(3, fake.restores)
        assertEquals(3, fake.reads)
        assertEquals(3, fake.unlocks)
    }

    @Test fun failedExportRequiresNewPasswordAndPicker() = runBlocking<Unit> {
        val fake = Fake()
        val vm = BackupViewModel(fake, this)
        for (outcome in listOf(BackupExportResult.UNREADABLE, BackupExportResult.FAILED, BackupExportResult.SAVED)) {
            fake.exportOutcome = outcome
            vm.beginExport()
            assertTrue(vm.submitExportPassword("fixture-password"))
            vm.exportResult("fixture")
            vm.await(BackupPhase.IDLE)
            vm.exportResult("duplicate")
            assertFalse(vm.submitExportPassword("fixture-password"))
        }
        assertEquals(3, fake.exports)
        assertEquals(listOf("Не удалось прочитать серверы: копия не создана",
            "Не удалось сохранить копию", "Копия сохранена"), fake.notices)
    }

    @Test fun cancellingOwnerWhileReadSuspendedDoesNotPublishResultOrNotice() = runBlocking<Unit> {
        val fake = Fake()
        val owner = SupervisorJob()
        val scope = CoroutineScope(coroutineContext + owner)
        try {
            val vm = BackupViewModel(fake, scope)
            fake.readGate = CompletableDeferred()
            assertTrue(vm.beginImport())
            vm.importResult("fixture")
            withTimeout(3000) { fake.readEntered.await() }
            owner.cancel()
            fake.readGate!!.complete(Unit)
            withTimeout(3000) { owner.join() }
            assertEquals(BackupPhase.READING, vm.state.value.phase)
            assertTrue(fake.notices.isEmpty())
            assertEquals(0, fake.unlocks)
            assertEquals(0, fake.restores)
        } finally { scope.cancel() }
    }
}
