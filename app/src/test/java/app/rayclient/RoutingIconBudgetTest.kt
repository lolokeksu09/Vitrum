package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class RoutingIconBudgetTest {
    @Test fun smallIconsCannotExceedOriginalEntryBound() {
        assertEquals(96, RoutingIconBudget.MAX_BYTES / RoutingIconBudget.charge(36 * 36 * 4))
        assertEquals(96, RoutingIconBudget.MAX_BYTES / RoutingIconBudget.charge(0))
    }

    @Test fun largeIconsAreChargedByActualAllocationNotCount() {
        val bytes = 144 * 144 * 4
        assertEquals(bytes, RoutingIconBudget.charge(bytes))
        assertEquals(37, RoutingIconBudget.MAX_BYTES / RoutingIconBudget.charge(bytes))
        assertTrue(96L * bytes > RoutingIconBudget.MAX_BYTES)
        assertTrue(37L * bytes <= RoutingIconBudget.MAX_BYTES)
        assertTrue(38L * bytes > RoutingIconBudget.MAX_BYTES)
    }

    @Test fun paddedAllocationIsChargedInFull() {
        assertEquals(90_000, RoutingIconBudget.charge(90_000))
        assertTrue(RoutingIconBudget.charge(36 * 36 * 4) >= 36 * 36 * 4)
    }
}
