package app.rayclient

import android.content.Context
import java.io.File

/**
 * Owns one temporary process and its private config/log/socket directory.
 * No live VPN handle or TUN descriptor is accepted.
 */
internal object IsolatedProbeProcess {
    fun run(
        root: File,
        config: (File) -> String,
        start: (File, File) -> Int,
        stop: (Int) -> Unit,
        action: (File, File, Int) -> Unit
    ): Boolean {
        var dir: File? = null
        var handle = 0
        try {
            val work = java.nio.file.Files.createTempDirectory(root.toPath(), "pb-").toFile()
            dir = work
            val cfg = File(work, "config.json").apply { writeText(config(work)) }
            val log = File(work, "xray.log").apply { writeText("") }
            handle = start(cfg, log)
            if (handle <= 0) return false
            action(work, log, handle)
            return true
        } finally {
            runCatching { stopNativeProcessIfStarted(handle, stop) }
            runCatching { dir?.deleteRecursively() }
        }
    }

    fun run(context: Context, config: (File) -> String, action: (File, File, Int) -> Unit): Boolean =
        run(context.filesDir, config, { cfg, log ->
            Native.start(xrayPath(context), cfg.absolutePath, context.filesDir.absolutePath, log.absolutePath, -1)
        }, { Native.stop(it) }, action)

    fun awaitSocket(handle: Int, socket: File, allowed: () -> Boolean = { true }): Boolean {
        if (handle <= 0) return false
        repeat(40) {
            if (!allowed() || !Native.isRunning(handle)) return false
            if (socket.exists()) return true
            Thread.sleep(150)
        }
        return false
    }
}
