package app.rayclient

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Explicit opt-in; three separate instrumentation processes on a fresh isolated CI Clone. */
@RunWith(AndroidJUnit4::class)
class BackupReliabilityDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = instrumentation.targetContext
    private val prefs get() = ctx.getSharedPreferences("ray", Context.MODE_PRIVATE)
    private val marker get() = File(ctx.cacheDir, "backup-reliability-phase")
    private val copy get() = File(ctx.cacheDir, "backup-reliability.vitrumbak")
    private val fixture = Server("qa-backup-server", "QA fixture",
        "vless://00000000-0000-4000-8000-000000000001@example.com:443", subId = null)

    private fun requireIsolatedClone() {
        assumeTrue("Requires explicit backupReliability=true",
            InstrumentationRegistry.getArguments().getString("backupReliability") == "true")
        assertEquals("app.rayclient.clone", ctx.packageName)
        assertTrue("Existing x86_64 emulator only", Build.SUPPORTED_ABIS.contains("x86_64"))
        assertEquals(33, Build.VERSION.SDK_INT)
        assertFalse(Demo.active)
        assertFalse(AppState.frozen)
        assertFalse(RayVpnService.connected || RayVpnService.busy || RayVpnService.blocked || RayVpnService.switching)
    }

    private fun initialize() {
        instrumentation.runOnMainSync { AppState.init(ctx) }
    }

    private fun checkRestored() {
        assertEquals(2, AppState.theme)
        assertEquals("en", AppState.lang)
        assertFalse(AppState.haptics)
        assertTrue(AppState.onboarded)
        assertEquals(listOf(fixture), AppState.servers.toList())
        assertEquals(fixture.id, AppState.selectedId)
        assertTrue(AppState.subs.isEmpty())
        assertEquals(2, prefs.getInt("theme", -1))
        assertEquals("en", prefs.getString("lang", null))
        assertFalse(prefs.getBoolean("haptics", true))
        val encrypted = requireNotNull(prefs.getString("servers", null))
        assertTrue("Server storage must remain sealed", encrypted.startsWith("v1:"))
        assertFalse("No plaintext server in preferences", encrypted.contains(fixture.link))
        assertEquals(listOf(fixture), AppStatePersistence.servers(requireNotNull(Vault.open(encrypted))))
        assertFalse(prefs.contains("rootOn"))
    }

    private fun writePhase(phase: String) {
        marker.writeText(phase + ":" + Process.myPid())
    }

    private fun requirePrevious(phase: String) {
        assertTrue("Prior phase marker missing", marker.isFile)
        val fields = marker.readText().split(":")
        assertEquals(2, fields.size)
        assertEquals(phase, fields[0])
        assertNotEquals("Must run in a new instrumentation process", Process.myPid(), fields[1].toInt())
    }

    @Test fun saveSettingsAndCatalog() {
        requireIsolatedClone()
        assertFalse("Do not reuse an existing backup test installation", marker.exists())
        assertTrue("Fresh Clone catalog required", prefs.all.isEmpty())
        initialize()
        instrumentation.runOnMainSync {
            AppState.theme = 2
            AppState.lang = "en"
            AppState.haptics = false
            AppState.onboarded = true
            AppState.servers.add(fixture)
            AppState.selectedId = fixture.id
            assertTrue(AppState.trySave())
        }
        // A synchronous commit waits for prior apply writes; do not rewrite tested values.
        assertTrue(prefs.edit().commit())
        checkRestored()
        writePhase("saved")
    }

    @Test fun exportRejectAndRestore() = runBlocking {
        requireIsolatedClone()
        requirePrevious("saved")
        initialize()
        checkRestored()
        val repository = LegacyBackupRepository(ctx)
        val password = UUID.randomUUID().toString()
        val document = Uri.fromFile(copy).toString()
        try {
            assertEquals(BackupExportResult.SAVED, repository.export(document, password))
            assertTrue(copy.isFile && copy.length() in 1L..Backup.MAX_FILE_BYTES.toLong())
            val file = requireNotNull(repository.read(document))
            assertFalse(file.contains(fixture.link))
            assertFalse(file.contains(password))
            val envelope = JSONObject(file)
            assertEquals("vitrum-backup", envelope.getString("magic"))
            assertEquals(2, envelope.getInt("v"))
            assertEquals(Backup.ITER, envelope.getInt("it"))
            val original = requireNotNull(repository.unlock(file, password))
            assertEquals(1, original.servers)
            assertEquals(0, original.subscriptions)
            assertEquals(2, original.values["theme"])
            assertEquals(listOf(fixture), AppStatePersistence.servers(original.values.getValue("servers") as String))

            instrumentation.runOnMainSync {
                AppState.theme = 1
                AppState.lang = "ru"
                AppState.haptics = true
                AppState.servers.clear()
                AppState.selectedId = null
                assertTrue(AppState.trySave())
            }
            assertTrue(prefs.edit().commit())
            val changed = prefs.all.toMap()
            assertEquals(1, prefs.getInt("theme", -1))
            assertEquals("ru", prefs.getString("lang", null))
            assertTrue(prefs.getBoolean("haptics", false))
            assertTrue(AppState.servers.isEmpty())
            assertNull(repository.unlock(file, "wrong-$password"))
            assertTrue("Wrong password changed preferences", changed == prefs.all)
            val ciphertext = envelope.getString("ct")
            envelope.put("ct", (if (ciphertext[0] == 'A') "B" else "A") + ciphertext.drop(1))
            assertNull(repository.unlock(envelope.toString(), password))
            assertTrue("Tampered backup changed preferences", changed == prefs.all)
            assertFalse(Backup.restore(ctx, mapOf("servers" to "not-json")))
            assertFalse(AppState.frozen)
            assertTrue("Malformed restore changed preferences", changed == prefs.all)

            val malformedSubscription = Backup.seal(
                original.values + ("subs" to """[{"id":"broken"}]"""), password)
            val malformedOpened = requireNotNull(repository.unlock(malformedSubscription, password))
            assertFalse("Unreadable subscription must not replace the catalog", repository.restore(malformedOpened))
            assertFalse("Rejected restore must not freeze saves", AppState.frozen)
            assertTrue("Rejected subscription restore changed preferences", changed == prefs.all)

            // Authenticated copies may still contain invalid routing selectors.
            // Neither the global setting nor any saved profile may index outside the three strategies.
            for (invalid in listOf(
                mapOf<String, Any>("ds" to 3),
                mapOf<String, Any>("profiles" to """[{"id":"broken","name":"Synthetic","rules":[],"presets":[],"ds":99}]""")
            )) {
                val malformed = Backup.seal(original.values + invalid, password)
                val opened = requireNotNull(repository.unlock(malformed, password))
                assertFalse("Invalid domain strategy must not be restored", repository.restore(opened))
                assertFalse("Rejected restore must not freeze saves", AppState.frozen)
                assertTrue("Rejected strategy restore changed preferences", changed == prefs.all)
            }

            assertTrue(repository.restore(original))
            assertTrue("Successful restore must freeze stale in-memory saves", AppState.frozen)
            assertEquals(2, prefs.getInt("theme", -1))
            assertEquals("en", prefs.getString("lang", null))
            val restored = prefs.all.toMap()
            assertFalse("Old process must not overwrite restored preferences", AppState.trySave())
            assertTrue("Frozen save changed preferences", restored == prefs.all)
            writePhase("restored")
        } finally {
            copy.delete()
        }
        Unit
    }

    @Test fun verifyRestoredAfterRestart() {
        requireIsolatedClone()
        requirePrevious("restored")
        initialize()
        checkRestored()
        assertFalse("No test backup left behind", copy.exists())
        writePhase("verified")
    }
}
