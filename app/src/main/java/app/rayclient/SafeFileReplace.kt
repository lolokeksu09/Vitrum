package app.rayclient

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.FilterOutputStream
import java.io.Writer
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

    /** Finish the UTF-8 encoder before fsync without closing the candidate descriptor. */
    fun writeUtf8(target: File, fill: (Writer) -> Unit) = writeCandidate(target) { out ->
        val nonClosing = object : FilterOutputStream(out) {
            override fun write(bytes: ByteArray, offset: Int, length: Int) = out.write(bytes, offset, length)
            override fun close() { flush() }
        }
        nonClosing.bufferedWriter(Charsets.UTF_8).use { fill(it) }
    }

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
