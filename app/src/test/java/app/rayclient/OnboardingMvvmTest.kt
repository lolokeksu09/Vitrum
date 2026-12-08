package app.rayclient

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class OnboardingMvvmTest {
    private val server = Server("s1", "Test", "synthetic-link", null)

    private class Fake(private val initial: Server?) : OnboardingRepository {
        private fun source(server: Server?) = OnboardingSource(
            OnboardingUiState(if (server == null) 0 else 1, server?.name, server != null, false, false, true), server)
        override val snapshots = MutableStateFlow(source(initial))
        override fun current() = snapshots.value
        var checkAllowed = true
        var accepted = true
        var starts = 0
        var finished: Boolean? = null
        var selectedFirst = false
        var killSwitchValue = true
        var message = ""
        val answer = CompletableDeferred<String>()
        override fun canCheck() = checkAllowed
        override suspend fun check(server: Server?, allowed: () -> Boolean): String {
            starts++
            return answer.await()
        }
        fun select(server: Server?) { snapshots.value = source(server) }
        override fun selectFirst() { selectedFirst = true }
        override fun setKillSwitch(enabled: Boolean) { killSwitchValue = enabled }
        override fun finish(connect: Boolean): Boolean {
            finished = connect
            if (accepted) checkAllowed = false
            return accepted
        }
        override fun notify(message: String) { this.message = message }
    }

    @Test fun readinessAndActionsUseRepositoryWithoutActivity() = runBlocking<Unit> {
        val repo = Fake(server)
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val model = OnboardingViewModel(repo, scope)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { model.state.collect {} }
        try {
            assertTrue(model.state.value.readiness(false, false).canRequestConnection)
            model.selectFirst()
            model.setKillSwitch(false)
            model.notify("message")
            assertTrue(repo.selectedFirst)
            assertFalse(repo.killSwitchValue)
            assertEquals("message", repo.message)
            repo.select(null)
            withTimeout(3000) { model.state.first { !it.hasServer } }
            assertFalse(model.state.value.readiness(true, true).canRequestConnection)
        } finally { collector.cancel(); scope.cancel() }
    }

    @Test fun duplicateChecksAreIgnoredAndCurrentResultIsPublished() = runBlocking<Unit> {
        val repo = Fake(server)
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val model = OnboardingViewModel(repo, scope)
        try {
            model.checkNetwork()
            model.checkNetwork()
            assertEquals(1, repo.starts)
            assertTrue(model.checkState.value.busy)
            repo.answer.complete("result")
            withTimeout(3000) { model.checkState.first { !it.busy } }
            assertEquals("result", model.checkState.value.report)
            model.cancelCheck()
            assertNull(model.checkState.value.report)
        } finally { scope.cancel() }
    }

    @Test fun sameIdChangedLinkCannotPublishOldResult() = runBlocking<Unit> {
        val repo = Fake(server)
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val model = OnboardingViewModel(repo, scope)
        try {
            model.checkNetwork()
            repo.select(server.copy(link = "different-synthetic-link"))
            repo.answer.complete("stale")
            withTimeout(3000) { model.checkState.first { !it.busy } }
            assertNull(model.checkState.value.report)
        } finally { scope.cancel() }
    }

    @Test fun selectionChangeClearsAlreadyPublishedReport() = runBlocking<Unit> {
        val repo = Fake(server)
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val model = OnboardingViewModel(repo, scope)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { model.state.collect {} }
        try {
            model.checkNetwork()
            repo.answer.complete("old")
            withTimeout(3000) { model.checkState.first { !it.busy && it.report == "old" } }
            repo.select(server.copy(name = "New", link = "different-synthetic-link"))
            withTimeout(3000) { model.state.first { it.selectedName == "New" } }
            assertNull(model.checkState.value.report)
            repo.select(server)
            withTimeout(3000) { model.state.first { it.selectedName == "Test" } }
            assertNull(model.checkState.value.report)
        } finally { collector.cancel(); scope.cancel() }
    }

    @Test fun cancellationAndCompletionCannotLeaveAnOldReport() = runBlocking<Unit> {
        val repo = Fake(server)
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val model = OnboardingViewModel(repo, scope)
        try {
            model.checkNetwork()
            model.cancelCheck()
            repo.answer.complete("stale")
            withTimeout(3000) { model.checkState.first { !it.busy } }
            assertNull(model.checkState.value.report)
        } finally { scope.cancel() }
    }

    @Test fun blockedCheckDoesNotStartAndRejectedFinishDoesNotCancel() = runBlocking<Unit> {
        val repo = Fake(server)
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val model = OnboardingViewModel(repo, scope)
        try {
            repo.checkAllowed = false
            model.checkNetwork()
            assertEquals(0, repo.starts)
            repo.checkAllowed = true
            model.checkNetwork()
            repo.accepted = false
            model.finish(true)
            assertTrue(model.checkState.value.busy)
            assertEquals(true, repo.finished)
            repo.accepted = true
            model.finish(false)
            withTimeout(3000) { model.checkState.first { !it.busy } }
            assertEquals(false, repo.finished)
            assertNull(model.checkState.value.report)
        } finally { scope.cancel() }
    }
}
