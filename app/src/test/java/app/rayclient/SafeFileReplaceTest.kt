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
    @Test fun interruptedAssetInstallLeavesNoPublishedFileAndCanRetry() {
        val dir = Files.createTempDirectory("safe-asset").toFile()
        try {
            val target = File(dir, "geoip.dat")
            val broken = object : java.io.InputStream() {
                private var reads = 0
                override fun read(): Int {
                    if (reads++ == 0) return 7
                    throw java.io.IOException("interrupted")
                }
            }
            try {
                SafeFileReplace.installIfMissing(target) { broken }
                fail("interrupted copy accepted")
            } catch (_: java.io.IOException) {}
            assertFalse(target.exists())
            assertTrue(dir.list()!!.isEmpty())
            SafeFileReplace.installIfMissing(target) { "complete".byteInputStream() }
            assertEquals("complete", target.readText())
            SafeFileReplace.installIfMissing(target) { error("must preserve installed asset") }
            assertEquals(listOf("geoip.dat"), dir.list()!!.toList())
        } finally { dir.deleteRecursively() }
    }

    @Test fun emptyAssetIsNotPublished() {
        val dir = Files.createTempDirectory("empty-asset").toFile()
        try {
            val target = File(dir, "geosite.dat")
            try {
                SafeFileReplace.installIfMissing(target) { ByteArray(0).inputStream() }
                fail("empty asset accepted")
            } catch (_: IllegalArgumentException) {}
            assertFalse(target.exists())
            assertTrue(dir.list()!!.isEmpty())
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
