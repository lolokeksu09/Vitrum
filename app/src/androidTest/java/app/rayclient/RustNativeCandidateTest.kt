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
