package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class AsnCacheRefreshTest {
    @Test fun freshEntriesAreNotFetchedOrWritten() {
        val old = mapOf("AS1" to (90L to listOf("203.0.113.0/24")))
        val result = AsnCacheRefresh.prepare(old, listOf("AS1"), false, { 100L }, 20) { error("must not fetch") }
        assertTrue(AsnCacheRefresh.commit(old, result.next, { fail("must not write") }, { fail("must not publish") }))
        assertNull(result.error)
    }

    @Test fun failedDownloadRetainsPriorEntryAndSuccessfulDownloadStagesNewData() {
        val old = mapOf("AS1" to (1L to listOf("203.0.113.0/24")))
        val result = AsnCacheRefresh.prepare(old, listOf("AS1", "AS2", "AS2"), false, { 100L }, 20) {
            if (it == "AS1") error("failed") else listOf("198.51.100.0/24")
        }
        assertEquals(old["AS1"], result.next["AS1"])
        assertEquals(100L to listOf("198.51.100.0/24"), result.next["AS2"])
        assertNull(result.error)
        assertFalse(old.containsKey("AS2"))
    }

    @Test fun rejectedDiskWriteDoesNotPublishNewCache() {
        val old = emptyMap<String, Pair<Long, List<String>>>()
        val next = mapOf("AS1" to (1L to listOf("203.0.113.0/24")))
        assertFalse(AsnCacheRefresh.commit(old, next, { throw java.io.IOException() }, { fail("must not publish") }))
        var published = false
        assertTrue(AsnCacheRefresh.commit(old, next, { assertFalse(published) }, { assertEquals(next, it); published = true }))
        assertTrue(published)
    }

    @Test fun missingAndFailedEntryIsReportedWithoutDestroyingOtherEntries() {
        val old = mapOf("AS1" to (1L to listOf("203.0.113.0/24")))
        val result = AsnCacheRefresh.prepare(old, listOf("AS2"), true, { 100L }, 20) { emptyList() }
        assertNotNull(result.error)
        assertEquals(old, result.next)
    }
}
