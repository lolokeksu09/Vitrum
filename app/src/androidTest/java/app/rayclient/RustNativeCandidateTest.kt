package app.rayclient

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Explicit opt-in; regular startup smoke must not pretend to run ARM64 native code. */
@RunWith(AndroidJUnit4::class)
class RustNativeCandidateTest {
    private fun requireArm64Candidate() {
        assumeTrue("Requires explicit rustCandidate=true", InstrumentationRegistry.getArguments().getString("rustCandidate") == "true")
        assertTrue("Requires a 64-bit Android process", android.os.Process.is64Bit())
        assertEquals("Requires an ARM64 kernel, not x86 translation", "aarch64", android.system.Os.uname().machine)
        assertTrue("Install the Rust-enabled Clone APK", Native.usesRust)
    }

    @Test fun candidateRunsOnRequestedPageSize() {
        requireArm64Candidate()
        val actual = android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE)
        assertTrue("Unexpected kernel page size: $actual", actual == 4096L || actual == 16384L)
        val requested = InstrumentationRegistry.getArguments().getString("expectedPageSize")
        if (requested != null) {
            assertTrue("Expected 4096 or 16384", requested == "4096" || requested == "16384")
            assertEquals("Wrong kernel page size for the requested acceptance gate", requested.toLong(), actual)
        }
    }

    @Test fun androidPipeDescriptorSurvivesExecAndParentFlagsRemain() {
        requireArm64Candidate()
        runDescriptorRoundTrip()
    }

    private fun runDescriptorRoundTrip(previous: Int = -1): Int {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val exe = File(ctx.applicationInfo.nativeLibraryDir, "libvitrum_fd_probe.so")
        assertTrue("Install the instrumented Rust Clone with FD fixture", exe.isFile)
        val dir = java.nio.file.Files.createTempDirectory(ctx.cacheDir.toPath(), "rust-fd-").toFile()
        val log = File(dir, "probe.log")
        val pipe = android.os.ParcelFileDescriptor.createPipe()
        var handle = -1
        try {
            val read = pipe[0]
            val flags = android.system.Os.fcntlInt(read.fileDescriptor, android.system.OsConstants.F_GETFD, 0)
            android.system.Os.fcntlInt(read.fileDescriptor, android.system.OsConstants.F_SETFD,
                flags or android.system.OsConstants.FD_CLOEXEC)
            val before = android.system.Os.fcntlInt(read.fileDescriptor, android.system.OsConstants.F_GETFD, 0)
            assertTrue(before and android.system.OsConstants.FD_CLOEXEC != 0)
            android.os.ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use {
                it.write("VITRUM_FD_TEST\n".toByteArray(Charsets.US_ASCII))
            }
            handle = Native.start(exe.absolutePath, File(dir, "unused").absolutePath,
                ctx.filesDir.absolutePath, log.absolutePath, read.fd)
            assertTrue("FD probe spawn failed", handle > 0)
            assertTrue("Opaque handle must not be reused", handle > previous)
            Native.stop(previous)
            val deadline = android.os.SystemClock.elapsedRealtime() + 5000
            while (Native.isRunning(handle) && android.os.SystemClock.elapsedRealtime() < deadline) {
                Thread.sleep(20)
            }
            assertFalse("FD probe did not exit", Native.isRunning(handle))
            assertEquals("FD_PROBE_PASS", log.readText().trim())
            assertEquals("Parent FD flags changed", before,
                android.system.Os.fcntlInt(read.fileDescriptor, android.system.OsConstants.F_GETFD, 0))
            return handle
        } finally {
            Native.stop(handle)
            pipe.forEach { runCatching { it.close() } }
            dir.deleteRecursively()
        }
    }

    @Test fun repeatedDescriptorRoundsRecoverAfterFailedSpawn() {
        requireArm64Candidate()
        var previous = -1
        repeat(6) {
            invalidDescriptorRejectsSpawnBeforeExec()
            previous = runDescriptorRoundTrip(previous)
            assertFalse(Native.isRunning(previous))
        }
    }

    @Test fun invalidDescriptorRejectsSpawnBeforeExec() {
        requireArm64Candidate()
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val exe = File(ctx.applicationInfo.nativeLibraryDir, "libvitrum_fd_probe.so")
        assertTrue(exe.isFile)
        val dir = java.nio.file.Files.createTempDirectory(ctx.cacheDir.toPath(), "rust-bad-fd-").toFile()
        val log = File(dir, "probe.log")
        var handle = -1
        try {
            handle = Native.start(exe.absolutePath, File(dir, "unused").absolutePath,
                ctx.filesDir.absolutePath, log.absolutePath, Int.MAX_VALUE)
            assertTrue("Invalid descriptor must fail before exec", handle <= 0)
            assertFalse(log.exists() && log.readText().contains("FD_PROBE_PASS"))
        } finally {
            Native.stop(handle)
            dir.deleteRecursively()
        }
    }

    @Test fun isolatedXrayHandlesRemainIndependent() {
        val i = InstrumentationRegistry.getInstrumentation()
        requireArm64Candidate()
        val ctx = i.targetContext
        val dir = java.nio.file.Files.createTempDirectory(ctx.cacheDir.toPath(), "rust-parity-").toFile()
        val cfg = File(dir, "config.json").apply {
            writeText("""{"log":{"loglevel":"warning"},"inbounds":[],"outbounds":[{"protocol":"blackhole","tag":"block"}]}""")
        }
        fun spawn(name: String) = Native.start(xrayPath(ctx), cfg.absolutePath,
            ctx.filesDir.absolutePath, File(dir, name).absolutePath, -1)
        var a = -1
        var b = -1
        try {
            a = spawn("a.log")
            b = spawn("b.log")
            assertTrue(a > 0 && b > 0 && a != b)
            Thread.sleep(1000)
            assertTrue(Native.isRunning(a))
            assertTrue(Native.isRunning(b))
            Native.stop(a)
            assertFalse(Native.isRunning(a))
            assertTrue(Native.isRunning(b))
            Native.stop(a)
            assertTrue(Native.isRunning(b))
        } finally {
            Native.stop(a)
            Native.stop(b)
            dir.deleteRecursively()
        }
    }

    @Test fun packagedXrayStartsAndStopsThroughRustJni() {
        val i = InstrumentationRegistry.getInstrumentation()
        requireArm64Candidate()
        val ctx = i.targetContext
        val dir = File(ctx.cacheDir, "rust-native-probe").apply { mkdirs() }
        val cfg = File(dir, "config.json").apply {
            writeText("""{"log":{"loglevel":"warning"},"inbounds":[],"outbounds":[{"protocol":"blackhole","tag":"block"}]}""")
        }
        val log = File(dir, "xray.log")
        var handle = -1
        try {
            handle = Native.start(xrayPath(ctx), cfg.absolutePath, ctx.filesDir.absolutePath, log.absolutePath, -1)
            assertTrue("Candidate spawn failed", handle > 0)
            Thread.sleep(1000)
            assertTrue("Xray exited before stop", Native.isRunning(handle))
            Native.stop(handle)
            assertFalse(Native.isRunning(handle))
            val old = handle
            handle = Native.start(xrayPath(ctx), cfg.absolutePath, ctx.filesDir.absolutePath, log.absolutePath, -1)
            assertTrue(handle > 0 && handle != old)
            Native.stop(old)
            assertTrue(Native.isRunning(handle))
            assertTrue(Native.start(File(dir, "missing-xray").absolutePath, cfg.absolutePath, ctx.filesDir.absolutePath, log.absolutePath, -1) <= 0)
        } finally {
            Native.stop(handle)
            dir.deleteRecursively()
        }
    }
}
