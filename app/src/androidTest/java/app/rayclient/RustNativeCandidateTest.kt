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
    @Test fun packagedXrayStartsAndStopsThroughRustJni() {
        val i = InstrumentationRegistry.getInstrumentation()
        assumeTrue("Requires explicit rustCandidate=true", InstrumentationRegistry.getArguments().getString("rustCandidate") == "true")
        assertTrue(android.os.Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a"))
        val ctx = i.targetContext
        val dir = File(ctx.cacheDir, "rust-native-probe").apply { mkdirs() }
        val cfg = File(dir, "config.json").apply {
            writeText("""{"log":{"loglevel":"warning"},"inbounds":[],"outbounds":[{"protocol":"blackhole","tag":"block"}]}""")
        }
        val log = File(dir, "xray.log")
        var handle = -1
        try {
            handle = RustNativeCandidate.spawn(xrayPath(ctx), cfg.absolutePath, ctx.filesDir.absolutePath, log.absolutePath, -1)
            assertTrue("Candidate spawn failed", handle > 0)
            Thread.sleep(1000)
            assertTrue("Xray exited before stop", RustNativeCandidate.alive(handle))
            RustNativeCandidate.stop(handle)
            assertFalse(RustNativeCandidate.alive(handle))
        } finally {
            RustNativeCandidate.stop(handle)
            dir.deleteRecursively()
        }
    }
}
