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
        val notices = mutableListOf<String>()
        override fun allowed() = permitted
        override fun canRestore() = permitted && vpnIdle
        override suspend fun export(document: String, password: String): BackupExportResult {
            exports++
            exportGate?.await()
            failure?.let { throw it }
            return BackupExportResult.SAVED
        }
        override suspend fun read(document: String): String? { reads++; return "synthetic" }
        override suspend fun unlock(file: String, password: String): BackupOpened? {
            unlocks++
            failure?.let { throw it }
            return result
        }
        override suspend fun restore(opened: BackupOpened): Boolean { restores++; return restoreOk }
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
}
