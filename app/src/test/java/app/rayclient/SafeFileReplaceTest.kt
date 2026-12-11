package app.rayclient

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class SafeFileReplaceTest {
    @Test fun utf8StreamingCandidateFinishesEncoderAndReplacesFile() {
        val dir = Files.createTempDirectory("utf8-stream").toFile()
        try {
            val target = File(dir, "live").apply { writeText("old") }
            val value = "История " + String(Character.toChars(0x1F680))
            SafeFileReplace.writeUtf8(target) { writer ->
                value.forEach { writer.append(it) }
            }
            assertArrayEquals(value.toByteArray(Charsets.UTF_8), target.readBytes())
            assertEquals(listOf("live"), dir.list()!!.toList())
        } finally { dir.deleteRecursively() }
    }

    @Test fun partialUtf8WriteNeverReplacesLiveFileAndCanRetry() {
        val dir = Files.createTempDirectory("utf8-fail").toFile()
        try {
            val target = File(dir, "live").apply { writeText("old") }
            try {
                SafeFileReplace.writeUtf8(target) { writer ->
                    repeat(20_000) { writer.append('a') }
                    throw java.io.IOException("synthetic write failure")
                }
                fail("partial candidate accepted")
            } catch (_: java.io.IOException) {}
            assertEquals("old", target.readText())
            assertEquals(listOf("live"), dir.list()!!.toList())
            SafeFileReplace.writeUtf8(target) { it.append("new") }
            assertEquals("new", target.readText())
        } finally { dir.deleteRecursively() }
    }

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
