package app.rayclient

/** Selected by the common Native API only in the explicitly opted-in Clone build. */
internal object RustNativeCandidate {
    init {
        System.loadLibrary("vitrum_process")
        System.loadLibrary("spawn_rust_jni")
    }
    @JvmStatic external fun spawn(exe: String, cfg: String, assets: String, log: String, fd: Int): Int
    @JvmStatic external fun alive(handle: Int): Boolean
    @JvmStatic external fun stop(handle: Int)
}
