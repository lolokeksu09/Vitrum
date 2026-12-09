package app.rayclient

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot

/** Скорость трафика Xray (байт в секунду) за последние 40 секунд. Считает служба VPN, главный экран только рисует. */
object Speed {
    const val WINDOW = 40
    val down = mutableStateListOf<Long>()
    val up = mutableStateListOf<Long>()
    var total by mutableLongStateOf(0L)

    @Synchronized fun reset() {
        Snapshot.withMutableSnapshot {
            down.clear(); up.clear(); total = 0L
        }
    }

    @Synchronized fun add(d: Long, u: Long, sessionTotal: Long) {
        Snapshot.withMutableSnapshot {
            // A full uniform idle window and unchanged total are already the exact next
            // chart state. Preserve the one-second sampler and all accounting.
            if (d == 0L && u == 0L && total == sessionTotal &&
                down.size == WINDOW && up.size == WINDOW &&
                down.all { it == 0L } && up.all { it == 0L }) return@withMutableSnapshot
            down.add(d); up.add(u); total = sessionTotal
            while (down.size > WINDOW) down.removeAt(0)
            while (up.size > WINDOW) up.removeAt(0)
        }
    }
}
