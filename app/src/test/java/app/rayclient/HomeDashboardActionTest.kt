package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class HomeDashboardActionTest {
    private fun connection(connected: Boolean = false, busy: Boolean = false,
                           blocked: Boolean = false, switching: Boolean = false,
                           selecting: Boolean = false) =
        HomeConnection(connected, busy, blocked, switching, selecting, 0L, null, 0L, "")

    private fun check(connection: HomeConnection, hasServers: Boolean, selected: Boolean,
                      action: HomePowerAction, label: String) {
        assertEquals(action, HomeActionPolicy.power(connection, hasServers, selected))
        assertEquals(label, HomeActionPolicy.label(action, connection))
    }

    @Test fun idleActionsReflectCatalogState() {
        check(connection(), false, false, HomePowerAction.ADD, "Добавить сервер")
        check(connection(), true, false, HomePowerAction.CHOOSE, "Выбрать сервер")
        check(connection(), true, true, HomePowerAction.START, "Подключиться")
    }

    @Test fun activeAndTransitionalActionsNeverOfferAnOppositeOperation() {
        check(connection(connected = true), true, true, HomePowerAction.STOP, "Отключиться")
        check(connection(busy = true), true, true, HomePowerAction.STOP, "Отменить подключение")
        check(connection(blocked = true), false, false, HomePowerAction.STOP, "Отключиться")
        check(connection(switching = true), true, true, HomePowerAction.STOP, "Отключиться")
    }

    @Test fun selectionHasPriorityAndIsNotClickableEvenWithOverlappingFlags() {
        check(connection(selecting = true), false, false, HomePowerAction.IGNORE, "Подбираю…")
        check(connection(connected = true, busy = true, blocked = true, switching = true,
            selecting = true), true, true, HomePowerAction.IGNORE, "Подбираю…")
    }

    @Test fun transientErrorPresentationCannotRelabelAnActiveStopAsConnect() {
        val c = connection(connected = true)
        val presentation = HomeStatusPolicy.from(true, false, false, true, false)
        assertEquals("Ошибка", presentation.title)
        val action = HomeActionPolicy.power(c, true, true)
        assertEquals(HomePowerAction.STOP, action)
        assertEquals("Отключиться", HomeActionPolicy.label(action, c))
    }
}
