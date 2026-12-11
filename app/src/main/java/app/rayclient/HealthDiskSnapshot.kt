package app.rayclient

import java.io.File

/** A process-local write acknowledgement for Health's private file.
 * All calls are serialized by the Health monitor. Never infer a successful
 * write from loading a file, an attempted write, or the absence of changes.
 * File metadata is a conservative missing/replaced-file check, not an integrity hash.
 */
internal class HealthDiskSnapshot {
    private data class Stamp(val path: String, val size: Long, val modifiedAt: Long)
    private var confirmed: Stamp? = null

    fun invalidate() { confirmed = null }

    private fun stamp(target: File): Stamp? = if (target.isFile)
        Stamp(target.absolutePath, target.length(), target.lastModified()) else null

    fun persist(target: File, write: () -> Unit): Boolean {
        val existing = stamp(target)
        if (existing != null && existing == confirmed) return false
        // A failed attempt must not acknowledge even a previously clean file.
        confirmed = null
        write()
        confirmed = stamp(target)
        return true
    }
}
