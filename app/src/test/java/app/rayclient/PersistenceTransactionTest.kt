package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class PersistenceTransactionTest {
    @Test fun encryptionFailureCannotProducePartialSnapshot() {
        val values = linkedMapOf("servers" to "a", "subs" to "b", "networkServerPolicy" to "c")
        assertNull(AppState.sealSnapshot(values, emptySet()) { if (it == "b") null else "sealed:$it" })
        assertNull(AppState.sealSnapshot(values, setOf("subs")) { fail("Locked snapshot must not be written"); it })
        assertEquals(mapOf("servers" to "sealed:a", "subs" to "sealed:b", "networkServerPolicy" to "sealed:c"),
            AppState.sealSnapshot(values, emptySet()) { "sealed:$it" })
    }

    @Test fun deletionOrModeToggleInvalidatesInFlightRefresh() {
        val epoch = SubscriptionEpoch()
        val old = epoch.token("s")
        val independent = epoch.token("other")
        epoch.invalidate("s")
        epoch.invalidate("s")
        assertFalse(epoch.isCurrent("s", old))
        assertTrue(epoch.isCurrent("s", epoch.token("s")))
        assertTrue(epoch.isCurrent("other", independent))
    }
}
