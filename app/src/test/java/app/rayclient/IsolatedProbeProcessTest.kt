package app.rayclient

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IsolatedProbeProcessTest {
    @Rule @JvmField val folder = TemporaryFolder()

    @Test fun nestedProbesHaveSeparateDirectoriesAndStopOnlyTheirOwnHandles() {
        val root = folder.root
        val stopped = mutableListOf<Int>()
        var outer: File? = null
        assertTrue(IsolatedProbeProcess.run(root, { "outer" }, { cfg, _ ->
            outer = cfg.parentFile
            assertEquals("outer", cfg.readText())
            11
        }, { stopped += it }) { work, _, handle ->
            assertEquals(11, handle)
            assertTrue(IsolatedProbeProcess.run(root, { "inner" }, { cfg, _ ->
                assertNotEquals(work, cfg.parentFile)
                22
            }, { stopped += it }) { inner, _, _ ->
                assertTrue(work.exists())
                assertNotEquals(work, inner)
            })
            assertTrue(work.exists())
            assertEquals(listOf(22), stopped)
        })
        assertEquals(listOf(22, 11), stopped)
        assertFalse(outer!!.exists())
        assertTrue(root.listFiles()!!.isEmpty())
    }

    @Test fun failedSpawnDoesNotCallStopOrActionAndRemovesConfig() {
        assertFalse(IsolatedProbeProcess.run(folder.root, { "synthetic" }, { _, _ -> -1 },
            { fail("No handle") }, { _, _, _ -> fail("No process") }))
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test fun actionAndStopFailureStillRemovePrivateFiles() {
        var stopped = 0
        val result = runCatching {
            IsolatedProbeProcess.run(folder.root, { "synthetic" }, { _, _ -> 17 },
                { stopped = it; error("stop") }, { _, _, _ -> error("measurement") })
        }
        assertEquals("measurement", result.exceptionOrNull()?.message)
        assertEquals(17, stopped)
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test fun configFailureNeverStartsNativeProcessAndRemovesDirectory() {
        val result = runCatching {
            IsolatedProbeProcess.run(folder.root, { error("config") },
                { _, _ -> fail("No config"); 0 }, { fail("No handle") }, { _, _, _ -> fail("No process") })
        }
        assertEquals("config", result.exceptionOrNull()?.message)
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test fun cancellationStillStopsOnlyOwnedProcessAndDeletesPrivateFiles() {
        val stopped = mutableListOf<Int>()
        val result = runCatching {
            IsolatedProbeProcess.run(folder.root, { "synthetic" }, { _, _ -> 17 }, { stopped += it }) { _, _, _ ->
                requireDiagnosticActive { false }
            }
        }
        assertTrue(result.exceptionOrNull() is java.util.concurrent.CancellationException)
        assertEquals(listOf(17), stopped)
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }
}
