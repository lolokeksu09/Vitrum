package app.rayclient

import androidx.compose.runtime.mutableStateListOf
import org.junit.Assert.*
import org.junit.Test

class HomeCatalogCacheTest {
    @Test fun repeatedTrafficSnapshotsReuseProjectionForLargeUnchangedCatalog() {
        val servers = mutableStateListOf<Server>().apply {
            addAll((0 until 1000).map { Server("id$it", "Server $it", "link$it", null) })
        }
        val cache = HomeCatalogCache()
        val snapshot = servers.toList()
        val first = cache.get(snapshot, "id999")
        assertEquals(servers.last(), first.selected)
        assertTrue(first.hasAlternative)
        repeat(60) {
            assertSame(snapshot, servers.toList())
            assertSame(first, cache.get(servers.toList(), "id999"))
        }
    }

    @Test fun replacementRenameAndRemovalInvalidateExactSnapshot() {
        val a = Server("a", "A", "same", null)
        val b = Server("b", "B", "same", null)
        val servers = mutableStateListOf(a, b)
        val cache = HomeCatalogCache()
        assertFalse(cache.get(servers.toList(), "a").hasAlternative)
        servers[1] = b.copy(link = "other")
        assertTrue(cache.get(servers.toList(), "a").hasAlternative)
        servers[0] = a.copy(name = "Renamed")
        assertEquals("Renamed", cache.get(servers.toList(), "a").selected?.name)
        servers.removeAt(0)
        val missing = cache.get(servers.toList(), "a")
        assertNull(missing.selected)
        assertTrue(missing.hasServers)
        assertFalse(missing.hasAlternative)
        servers.clear()
        assertFalse(cache.get(servers.toList(), "a").hasServers)
    }

    @Test fun selectionAndDuplicateLinksPreserveOriginalSemantics() {
        val a = Server("a", "A", "same", null)
        val b = Server("b", "B", "same", null)
        val c = Server("c", "C", "other", null)
        val cache = HomeCatalogCache()
        val servers = listOf(a, b, c)
        for (id in listOf("a", "b", "c", null, "missing")) {
            val selected = servers.firstOrNull { it.id == id }
            val result = cache.get(servers, id)
            assertEquals(selected, result.selected)
            assertEquals(selected != null && servers.any { it.id != selected.id && it.link != selected.link },
                result.hasAlternative)
        }
    }
}
