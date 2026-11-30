package app.rayclient

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Same-directory, fsynced candidate; never delete the live file before replacement. */
internal object SafeFileReplace {
    fun publish(candidate: File, target: File) {
        require(candidate.canonicalFile != target.canonicalFile)
        require(candidate.parentFile?.canonicalFile == target.parentFile?.canonicalFile)
        Files.move(candidate.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    fun write(target: File, bytes: ByteArray) = writeCandidate(target) { it.write(bytes) }

    /** Stream bundled assets without loading their entire contents into memory. */
    fun installIfMissing(target: File, open: () -> InputStream) {
        if (target.exists()) return
        writeCandidate(target) { out ->
            open().use { input -> require(input.copyTo(out) > 0) }
        }
    }

    private fun writeCandidate(target: File, fill: (FileOutputStream) -> Unit) {
        val temp = File.createTempFile(".write-", ".part", target.absoluteFile.parentFile)
        try {
            FileOutputStream(temp).use { out -> fill(out); out.fd.sync() }
            publish(temp, target)
        } finally { temp.delete() }
    }
}
