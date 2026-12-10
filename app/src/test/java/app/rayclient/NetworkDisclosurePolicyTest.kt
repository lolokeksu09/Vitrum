package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class NetworkDisclosurePolicyTest {
    @Test fun allFiveSectionsToggleIndependently() {
        var open = arrayListOf<String>()
        for (id in NetworkDisclosurePolicy.sections) open = NetworkDisclosurePolicy.toggle(open, id)
        assertEquals(NetworkDisclosurePolicy.sections, open.toSet())
        for (id in NetworkDisclosurePolicy.sections) open = NetworkDisclosurePolicy.toggle(open, id)
        assertTrue(open.isEmpty())
    }

    @Test fun disclosureDoesNotMutatePriorStateAndNormalizesInvalidIds() {
        val original = arrayListOf("dns", "dns", "unknown", "ping")
        assertEquals(listOf("dns", "ping", "tunnel"), NetworkDisclosurePolicy.toggle(original, "tunnel"))
        assertEquals(listOf("dns", "ping"), NetworkDisclosurePolicy.toggle(original, "other"))
        assertEquals(listOf("dns", "dns", "unknown", "ping"), original)
        assertEquals(listOf("ping"), NetworkDisclosurePolicy.toggle(original, "dns"))
    }
}
