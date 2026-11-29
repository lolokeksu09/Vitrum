package app.rayclient

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Same-directory, fsynced candidate; never delete the live file before replacement. */
internal object SafeFileReplace {
    fun publish(candidate: File, target: File) {
        require(candidate.canonicalFile != target.canonicalFile)
        require(candidate.parentFile?.canonicalFile == target.parentFile?.canonicalFile)
        Files.move(candidate.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    fun write(target: File, bytes: ByteArray) {
        val temp = File.createTempFile(".write-", ".part", target.absoluteFile.parentFile)
        try {
            FileOutputStream(temp).use { out -> out.write(bytes); out.fd.sync() }
            publish(temp, target)
        } finally { temp.delete() }
    }
}
