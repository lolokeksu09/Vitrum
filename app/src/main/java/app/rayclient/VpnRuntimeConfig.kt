package app.rayclient

import android.content.Context
import java.io.File

/** Owns only the private Xray runtime artifacts. The service owns child PID,
 * TUN, routing admission and lifecycle; no file is published after retirement.
 */
internal class VpnRuntimeConfig(private val context: Context, private val sessions: VpnSessionGate) {
    private val filesDir: File get() = context.filesDir
    private lateinit var exe: String
    private lateinit var cfgPath: String
    private lateinit var logFile: File
    @Volatile var usesHysteria = false
        private set

    /** Called only by the owning generation under the existing session lock. */
    fun initializeLog() {
        logFile = File(filesDir, "xray.log")
        logFile.writeText("")
    }

    fun initializeExecutable() {
        exe = xrayPath(context)
        XrayOrphans.kill(exe)
    }

    fun readLog(): String = LogTail.read(logFile)

    private fun writeConfig(text: String): String = File(filesDir, "config.json").apply {
        SafeFileReplace.write(this, text.toByteArray(Charsets.UTF_8))
    }.absolutePath

    /** Preserve DNS/config construction outside the lock and atomic publication inside it. */
    fun prepare(g: Int, server: Server): ParsedLink {
        val sock = File(File(filesDir, "probe"), "main.sock")
        val access = File(filesDir, "access.log")
        val accessPath = if (AppState.connLog) access.absolutePath else null
        val prepared = VpnConfigPreparation.build(context, server, sock.absolutePath, accessPath) { AppState.routingOptions() }
        if (!sessions.commit(g) {
                sock.parentFile?.mkdirs()
                cfgPath = writeConfig(prepared.text)
                sock.delete()
                access.delete()
                Pinger.probePath = sock.absolutePath
                usesHysteria = prepared.hysteria
            }) throw ObsoleteVpnSession()
        return prepared.parsed
    }

    /** FD provided by the service; do not close or retain it here. */
    fun launch(tunFd: Int): Int {
        runCatching { MemLimit.env(AppState.memLimit)?.let { android.system.Os.setenv("GOMEMLIMIT", it, true) } ?: android.system.Os.unsetenv("GOMEMLIMIT") }
        return Native.start(exe, cfgPath, GeoData.assetDir(context), logFile.absolutePath, tunFd)
    }

    /** Cleanup stays in the terminal session-owned sequence. */
    fun removeConfig() { runCatching { File(filesDir, "config.json").delete() } }
}
