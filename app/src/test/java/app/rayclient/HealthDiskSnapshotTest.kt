package app.rayclient

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class HealthDiskSnapshotTest {
    @Test fun missingOrChangedFileIsRecreatedAndDifferentTargetIsNotSkipped() {
        val dir = Files.createTempDirectory("health-disk").toFile()
        try {
            val a = File(dir, "a")
            val b = File(dir, "b")
            val gate = HealthDiskSnapshot()
            fun save(file: File) = gate.persist(file) { file.writeText("complete") }
            assertTrue(save(a))
            assertFalse(save(a))
            assertTrue(a.delete())
            assertTrue(save(a))
            a.writeText("short")
            assertTrue(save(a))
            assertEquals("complete", a.readText())
            assertTrue(save(b))
            assertFalse(save(b))
            assertTrue(save(a))
        } finally { dir.deleteRecursively() }
    }

    @Test fun failureNeverAcknowledgesDirtyRevisionAndNextAttemptRetries() {
        val dir = Files.createTempDirectory("health-disk-fail").toFile()
        try {
            val target = File(dir, "health.json")
            val gate = HealthDiskSnapshot()
            assertTrue(gate.persist(target) { target.writeText("old") })
            gate.invalidate()
            try {
                gate.persist(target) { throw IOException("synthetic write failure") }
                fail("failed write accepted")
            } catch (_: IOException) {}
            assertEquals("old", target.readText())
            assertTrue(gate.persist(target) { target.writeText("new") })
            assertFalse(gate.persist(target) { error("clean snapshot rewritten") })
        } finally { dir.deleteRecursively() }
    }

    @Test fun existingFileWithoutProcessAcknowledgementIsWrittenOnce() {
        val dir = Files.createTempDirectory("health-disk-first").toFile()
        try {
            val target = File(dir, "health.json").apply { writeText("old") }
            val gate = HealthDiskSnapshot()
            assertTrue(gate.persist(target) { target.writeText("new") })
            assertFalse(gate.persist(target) { error("clean snapshot rewritten") })
        } finally { dir.deleteRecursively() }
    }
}
