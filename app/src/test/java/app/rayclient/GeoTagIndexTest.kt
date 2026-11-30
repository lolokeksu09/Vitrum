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

    /** Independent copy of the pre-streaming index algorithm, used only in host tests. */
    private fun legacyLabels(data: ByteArray): Set<String> {
        fun read(p: IntArray): Long {
            var v = 0L
            for (shift in 0 until 64 step 7) {
                val x = data[p[0]++].toInt() and 255
                v = v or ((x and 127).toLong() shl shift)
                if (x < 128) return v
            }
            error("invalid varint")
        }
        val tags = HashSet<String>()
        val p = intArrayOf(0)
        while (p[0] < data.size) {
            read(p)
            val length = read(p)
            val end = p[0] + length
            require(end in p[0].toLong()..data.size.toLong())
            val q = intArrayOf(p[0])
            read(q)
            val n = read(q)
            require(n >= 0 && q[0] + n <= end)
            tags += String(data, q[0], n.toInt(), Charsets.UTF_8).lowercase()
            p[0] = end.toInt()
        }
        return tags
    }

    @Test fun verifiedBundledAssetsMatchLegacyIndex() {
        val dir = listOf(File("src/main/assets"), File("app/src/main/assets"))
            .firstOrNull { File(it, "geoip.dat").isFile && File(it, "geosite.dat").isFile }
        if (System.getenv("VITRUM_REQUIRE_GEO_ASSETS") == "true") assertNotNull("Verified assets must exist in PR CI", dir)
        org.junit.Assume.assumeTrue("Local assets not fetched", dir != null)
        val assets = requireNotNull(dir)
        for (name in listOf("geoip.dat", "geosite.dat")) {
            val file = File(assets, name)
            val old = legacyLabels(file.readBytes())
            assertTrue(old.isNotEmpty())
            assertEquals(name, old, GeoTags.parse(file))
        }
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
