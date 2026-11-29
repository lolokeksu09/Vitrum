package app.rayclient

/** Opt-in Clone-only candidate; never selected by RayVpnService. */
internal object RustNativeCandidate {
    init {
        System.loadLibrary("vitrum_process")
        System.loadLibrary("spawn_rust_jni")
    }
    @JvmStatic external fun spawn(exe: String, cfg: String, assets: String, log: String, fd: Int): Int
    @JvmStatic external fun alive(handle: Int): Boolean
    @JvmStatic external fun stop(handle: Int)
}
