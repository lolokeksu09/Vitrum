package app.rayclient

/** Packaged Xray remains the production executable. */
fun xrayPath(ctx: android.content.Context): String = java.io.File(ctx.applicationInfo.nativeLibraryDir, "libxray.so").absolutePath

object Native {
    init { System.loadLibrary("spawn") }
    // Preserve the shipped JNI ABI. Only this object can access OS PIDs.
    @JvmStatic private external fun spawn(exe: String, cfg: String, assets: String, log: String, fd: Int): Int
    @JvmStatic private external fun kill(pid: Int)
    @JvmStatic private external fun alive(pid: Int): Boolean

    private val processes = ProcessOwnership(::alive, ::kill) { reap ->
        Thread({
            repeat(40) {
                if (!reap()) return@Thread
                Thread.sleep(50)
            }
        }, "VitrumXrayReaper").start()
    }

    /** Returns an opaque process handle, never an OS PID. */
    fun start(exe: String, cfg: String, assets: String, log: String, fd: Int): Int =
        processes.start { spawn(exe, cfg, assets, log, fd) }

    fun isRunning(handle: Int): Boolean = processes.isRunning(handle)
    fun stop(handle: Int) = processes.stop(handle)
}
