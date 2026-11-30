package app.rayclient

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile

class GeoTagIndexTest {
    private fun varint(input: Int): ByteArray {
        var n = input
        val out = ArrayList<Byte>()
        while (n >= 128) { out += ((n and 127) or 128).toByte(); n = n ushr 7 }
        out += n.toByte()
        return out.toByteArray()
    }
    private fun field(value: ByteArray) = byteArrayOf(10) + varint(value.size) + value
    private fun record(tag: String) = field(field(tag.toByteArray()) + byteArrayOf(18, 1, 0))

    @Test fun arrayAndFileReadSameLabelsIncludingUnknownFieldBeforeTag() {
        val raw = record("RU") + field(byteArrayOf(24, 1) + field("PRIVATE".toByteArray()))
        val file = File.createTempFile("tags", ".dat")
        try {
            file.writeBytes(raw)
            assertEquals(setOf("ru", "private"), GeoTags.parse(raw))
            assertEquals(GeoTags.parse(raw), GeoTags.parse(file))
        } finally { file.delete() }
    }

    @Test fun truncatedEnvelopeAndOverflowDoNotPublishPartialIndex() {
        assertTrue(GeoTags.parse(record("RU") + byteArrayOf(10, 100, 10, 1, 65)).isEmpty())
        assertTrue(GeoTags.parse(record("RU") + byteArrayOf(10) + ByteArray(10) { 0xff.toByte() }).isEmpty())
    }

    @Test fun sparsePayloadIsSkippedAndFollowingTagIsRead() {
        val file = File.createTempFile("large-tags", ".dat")
        val tag = field("RU".toByteArray())
        val payload = 32 * 1024 * 1024
        try {
            RandomAccessFile(file, "rw").use { f ->
                val dataHeader = byteArrayOf(18) + varint(payload)
                val entrySize = tag.size + dataHeader.size + payload
                f.write(byteArrayOf(10) + varint(entrySize) + tag + dataHeader)
                f.seek(f.filePointer + payload)
                f.write(record("PRIVATE"))
            }
            assertTrue(file.length() > payload)
            assertEquals(setOf("ru", "private"), GeoTags.parse(file))
        } finally { file.delete() }
    }

    @Test fun cacheRechecksChangedFilesAndDoesNotUsePartialData() {
        val dir = java.nio.file.Files.createTempDirectory("geo-index").toFile()
        try {
            val ip = File(dir, "geoip.dat")
            val site = File(dir, "geosite.dat")
            ip.writeBytes(record("RU"))
            site.writeBytes(record("CATEGORY-RU"))
            assertEquals(setOf("ru"), GeoTags.load(dir.path)?.geoip)
            ip.writeBytes(record("PRIVATE"))
            assertEquals(setOf("private"), GeoTags.load(dir.path)?.geoip)
            ip.writeBytes(record("RU") + byteArrayOf(10, 99))
            assertNull(GeoTags.load(dir.path))
        } finally { dir.deleteRecursively() }
    }
}
