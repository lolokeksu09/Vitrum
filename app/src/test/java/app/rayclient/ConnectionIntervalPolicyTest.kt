package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class ConnectionIntervalPolicyTest {
    @Test fun exactIntervalSummary() {
        assertEquals(ConnectionInterval(1, ConnectionIntervalUnit.DAYS), ConnectionIntervalPolicy.display(1440))
        assertEquals(ConnectionInterval(2, ConnectionIntervalUnit.DAYS), ConnectionIntervalPolicy.display(2880))
        assertEquals(ConnectionInterval(2, ConnectionIntervalUnit.HOURS), ConnectionIntervalPolicy.display(120))
        assertEquals(ConnectionInterval(90, ConnectionIntervalUnit.MINUTES), ConnectionIntervalPolicy.display(90))
        assertEquals(ConnectionInterval(1441, ConnectionIntervalUnit.MINUTES), ConnectionIntervalPolicy.display(1441))
    }

    @Test fun editingPreservesExistingLimits() {
        assertEquals("12345", ConnectionIntervalPolicy.filter("1x23456", 5))
        assertEquals("1234", ConnectionIntervalPolicy.filter("1x23456", 4))
        assertEquals(15, ConnectionIntervalPolicy.minutes("0"))
        assertEquals(15, ConnectionIntervalPolicy.minutes("14"))
        assertEquals(15, ConnectionIntervalPolicy.minutes("15"))
        assertEquals(1440, ConnectionIntervalPolicy.minutes("1440"))
        assertNull(ConnectionIntervalPolicy.minutes(""))
        assertNull(ConnectionIntervalPolicy.minutes("999999999999999"))
    }
}
