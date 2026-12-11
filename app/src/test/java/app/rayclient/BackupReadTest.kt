package app.rayclient

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

class BackupReadTest {
    @Test fun limitIsInclusive() {
        assertEquals("hello", Backup.readLimited(ByteArrayInputStream("hello".toByteArray()), 5))
        assertNull(Backup.readLimited(ByteArrayInputStream("hello!".toByteArray()), 5))
        assertEquals("", Backup.readLimited(ByteArrayInputStream(byteArrayOf()), 0))
    }

    @Test fun zeroLengthBulkReadsStillMakeProgress() {
        val bytes = "hello".toByteArray()
        var position = 0
        val stream = object : InputStream() {
            override fun read(): Int = if (position == bytes.size) -1 else bytes[position++].toInt() and 255
            override fun read(b: ByteArray, off: Int, len: Int): Int = 0
        }
        assertEquals("hello", Backup.readLimited(stream, 5))
        assertEquals(5, position)
    }

    @Test fun zeroLengthBulkReadsStillEnforceLimit() {
        var consumed = 0
        val stream = object : InputStream() {
            override fun read(): Int { consumed++; return 'A'.code }
            override fun read(b: ByteArray, off: Int, len: Int): Int = 0
        }
        assertNull(Backup.readLimited(stream, 3))
        assertEquals(4, consumed)
    }

    @Test fun largestIntLimitDoesNotOverflowReadSize() {
        assertEquals("hello", Backup.readLimited(ByteArrayInputStream("hello".toByteArray()), Int.MAX_VALUE))
    }

    @Test fun oversizedStreamIsNotFullyConsumed() {
        var consumed = 0
        val stream = object : InputStream() {
            override fun read(): Int { consumed++; return 'A'.code }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                java.util.Arrays.fill(b, off, off + len, 'A'.code.toByte())
                consumed += len
                return len
            }
        }
        assertNull(Backup.readLimited(stream, 16))
        assertEquals(17, consumed)
    }

    @Test fun truncatedReadWithIoFailureCannotReturnPartialBackup() {
        var calls = 0
        val stream = object : InputStream() {
            override fun read(): Int = throw java.io.IOException("synthetic failure")
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (++calls != 1) throw java.io.IOException("synthetic failure after partial data")
                b[off] = 'A'.code.toByte()
                return 1
            }
        }
        try {
            Backup.readLimited(stream, 16)
            fail("A failed read must not return partial data")
        } catch (_: java.io.IOException) {
            assertEquals(2, calls)
        }
    }

    @Test fun multibyteTextLimitIsMeasuredInBytes() {
        val value = "Привет"
        val bytes = value.toByteArray(Charsets.UTF_8)
        assertEquals(value, Backup.readLimited(ByteArrayInputStream(bytes), bytes.size))
        assertNull(Backup.readLimited(ByteArrayInputStream(bytes), bytes.size - 1))
    }
}
