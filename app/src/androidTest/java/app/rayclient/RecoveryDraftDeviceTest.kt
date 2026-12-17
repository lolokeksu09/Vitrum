package app.rayclient

import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Synthetic isolated Clone, invoked only by the existing guarded emulator harness. */
@RunWith(AndroidJUnit4::class)
class RecoveryDraftDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = instrumentation.targetContext
    private val prefs get() = ctx.getSharedPreferences("vpn_recovery_archive", Context.MODE_PRIVATE)
    private val archive = VpnRecoveryArchiveStore
    private val marker get() = File(ctx.cacheDir, "recovery-draft-phase")

    private fun initialize() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("recoveryDraftAcceptance") == "true")
        assertEquals("app.rayclient.clone", ctx.packageName)
        assertEquals(33, Build.VERSION.SDK_INT)
        assertTrue(Build.SUPPORTED_ABIS.contains("x86_64"))
        instrumentation.runOnMainSync { AppState.init(ctx) }
        assertFalse(Demo.active || AppState.frozen)
        assertFalse(RayVpnService.connected || RayVpnService.busy || RayVpnService.blocked || RayVpnService.switching)
    }

    private fun mark(phase: String) { marker.writeText("$phase:${Process.myPid()}") }

    private fun previous(phase: String) {
        assertTrue(marker.isFile)
        val fields = marker.readText().split(":")
        assertEquals(2, fields.size)
        assertEquals(phase, fields[0])
        assertNotEquals("Separate instrumentation process required", Process.myPid(), fields[1].toInt())
    }

    private fun awaitDisk() {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (archive.snapshots.value.saving && SystemClock.elapsedRealtime() < deadline) Thread.sleep(25)
        assertFalse("Archive write did not finish", archive.snapshots.value.saving)
        assertFalse("Archive write failed", archive.snapshots.value.error)
    }

    @Test fun saveOptInHistory() {
        initialize()
        assertFalse(marker.exists())
        assertFalse(prefs.contains("history"))
        archive.refresh(ctx)
        assertFalse(archive.snapshots.value.enabled)
        VpnEventHistory.record(VpnEventType.START_REQUEST)
        assertFalse(prefs.contains("history"))
        archive.setEnabled(ctx, true)
        awaitDisk()
        assertEquals("v1", prefs.getString("history", null))
        VpnEventHistory.record(VpnEventType.RECONNECTING, reason = VpnRecoveryReason.PROCESS_EXIT)
        VpnEventHistory.record(VpnEventType.RECONNECTED)
        awaitDisk()
        val raw = requireNotNull(prefs.getString("history", null))
        assertTrue(raw.contains("RECONNECTING"))
        assertTrue(raw.contains("RECONNECTED"))
        assertFalse(raw.contains("START_REQUEST"))
        val portable = requireNotNull(Backup.collect(ctx))
        assertFalse("Private archive must not enter portable backup", portable.containsKey("history"))
        assertFalse(portable.values.any { it?.toString()?.contains(raw) == true })
        mark("saved")
    }

    @Test fun restoreAndClearHistory() {
        initialize()
        previous("saved")
        archive.refresh(ctx)
        awaitDisk()
        val state = archive.snapshots.value
        assertTrue(state.enabled)
        val rows = state.previous.single()
        assertEquals(listOf(VpnEventType.RECONNECTING, VpnEventType.RECONNECTED), rows.map { it.type })
        assertEquals(VpnRecoveryOutcome.PROCESS_STARTED, VpnRecoveryArchivePolicy.recovery(rows).single().outcome)
        VpnEventHistory.record(VpnEventType.STOPPED)
        VpnEventHistory.clear()
        awaitDisk()
        assertTrue(archive.snapshots.value.enabled)
        assertTrue(archive.snapshots.value.previous.isEmpty())
        assertTrue(VpnEventHistory.entries.isEmpty())
        assertEquals("v1", prefs.getString("history", null))
        mark("cleared")
    }

    @Test fun verifyClearAndDisable() {
        initialize()
        previous("cleared")
        archive.refresh(ctx)
        assertTrue(archive.snapshots.value.enabled)
        assertTrue(archive.snapshots.value.previous.isEmpty())
        VpnEventHistory.record(VpnEventType.STOPPED)
        awaitDisk()
        archive.setEnabled(ctx, false)
        awaitDisk()
        assertFalse(prefs.contains("history"))
        VpnEventHistory.record(VpnEventType.START_REQUEST)
        assertFalse(archive.snapshots.value.enabled)
        assertFalse(prefs.contains("history"))
        mark("disabled")
    }

    @Test fun verifyDisableAndRoutingDraft() = runBlocking {
        initialize()
        previous("disabled")
        archive.refresh(ctx)
        assertFalse(archive.snapshots.value.enabled)
        assertFalse(prefs.contains("history"))
        val repository = LegacyRoutingRepository(ctx)
        val before = RoutingConfigSnapshot.capture()
        val draft = requireNotNull(repository.openRuleDraft())
        val proposed = draft.put(-1, Rule(0, "full:qa.example.org", 2))
        assertTrue(proposed.changed)
        val pair = repository.compareRuleDraft(proposed, "qa.example.org", 443, "tcp")
        assertNotNull(pair)
        assertEquals("Preview must not change active configuration", before, RoutingConfigSnapshot.capture())
        val next = requireNotNull(repository.openRuleDraft())
        assertEquals(before.rules, next.rules)
        val applied = next.put(-1, Rule(2, "54321", 2))
        assertEquals(RoutingDraftCommit.APPLIED, repository.commitRuleDraft(applied))
        assertEquals(before.rules.size + 1, AppState.rules.size)
        assertEquals(54321.toString(), AppState.rules.last().value)
        assertEquals(RoutingDraftCommit.STALE, repository.commitRuleDraft(proposed))
        assertEquals(before.rules.size + 1, AppState.rules.size)
        assertFalse(RayVpnService.connected || RayVpnService.busy)
        assertTrue(ctx.getSharedPreferences("ray", Context.MODE_PRIVATE).edit().commit())
        mark("draft-applied")
    }

    @Test fun verifyDraftAfterRestart() {
        initialize()
        previous("draft-applied")
        assertEquals(2, AppState.rules.last().kind)
        assertEquals("54321", AppState.rules.last().value)
        assertEquals(2, AppState.rules.last().action)
        assertTrue(AppState.rules.none { it.value == "full:qa.example.org" })
        assertFalse(prefs.contains("history"))
        mark("verified")
    }
}
