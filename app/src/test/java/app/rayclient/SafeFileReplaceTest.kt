package app.rayclient

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class SafeFileReplaceTest {
    @Test fun verifiedCandidateReplacesExistingFile() {
        val dir = Files.createTempDirectory("safe-file").toFile()
        try {
            val target = File(dir, "live").apply { writeText("old") }
            SafeFileReplace.write(target, "new".toByteArray())
            assertEquals("new", target.readText())
            assertEquals(listOf("live"), dir.list()!!.toList())
        } finally { dir.deleteRecursively() }
    }
    @Test fun missingCandidateLeavesLiveFileUntouched() {
        val dir = Files.createTempDirectory("safe-file").toFile()
        try {
            val target = File(dir, "live").apply { writeText("old") }
            try { SafeFileReplace.publish(File(dir, "missing"), target); fail("missing file accepted") } catch (_: java.io.IOException) {}
            assertEquals("old", target.readText())
        } finally { dir.deleteRecursively() }
    }
}
