package app.rayclient

import org.junit.Assert.*
import org.junit.Test
import androidx.compose.runtime.snapshots.Snapshot

class SpeedWindowTest {
    @Test fun fullIdleWindowKeepsStateAndResumesOnNewTraffic() {
        Speed.reset()
        try {
            repeat(40) { Speed.add(0, 0, 0) }
            val down = Speed.down.toList()
            val up = Speed.up.toList()
            repeat(20) { Speed.add(0, 0, 0) }
            assertSame(down, Speed.down.toList())
            assertSame(up, Speed.up.toList())
            Speed.add(5, 0, 5)
            assertEquals(5L, Speed.down.last())
            assertEquals(5L, Speed.total)
            Speed.add(0, 0, 6)
            assertEquals(6L, Speed.total)
            assertEquals(40, Speed.down.size)
            assertEquals(5L, Speed.down[38])
            assertEquals(0L, Speed.down.last())
        } finally { Speed.reset() }
    }

    @Test fun boundedSpeedWindowKeepsBothDirectionsAndTotalInOneSnapshot() {
        Speed.reset()
        try {
            repeat(45) { index -> Speed.add(index.toLong(), index * 2L, index * 3L) }
            val snapshot = Snapshot.takeSnapshot()
            try {
                Speed.add(45, 90, 135)
                snapshot.enter {
                    assertEquals(40, Speed.down.size)
                    assertEquals(40, Speed.up.size)
                    assertEquals(5L, Speed.down.first())
                    assertEquals(44L, Speed.down.last())
                    assertEquals(88L, Speed.up.last())
                    assertEquals(132L, Speed.total)
                }
                assertEquals(45L, Speed.down.last())
                assertEquals(90L, Speed.up.last())
                assertEquals(135L, Speed.total)
            } finally { snapshot.dispose() }
            Speed.reset()
            assertTrue(Speed.down.isEmpty())
            assertTrue(Speed.up.isEmpty())
            assertEquals(0L, Speed.total)
        } finally { Speed.reset() }
    }
}
