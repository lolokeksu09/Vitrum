package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class VpnCommandDispatchTest {
    @Test fun acknowledgedCallDoesNotRepeat() {
        var calls = 0
        assertEquals(VpnDispatchResult.DISPATCHED, VpnCommandDispatch.attempt { calls++; true })
        assertEquals(1, calls)
    }

    @Test fun nullServiceAcknowledgementIsNotSuccess() {
        assertEquals(VpnDispatchResult.SERVICE_NOT_FOUND, VpnCommandDispatch.attempt { false })
    }

    @Test fun platformStateRejectionDoesNotEscapeOrRetry() {
        var calls = 0
        val result = VpnCommandDispatch.attempt { calls++; throw IllegalStateException("fixture") }
        assertEquals(VpnDispatchResult.SYSTEM_REJECTED, result)
        assertEquals(1, calls)
    }

    @Test fun permissionDenialDoesNotEscapeOrRetry() {
        var calls = 0
        val result = VpnCommandDispatch.attempt { calls++; throw SecurityException("fixture") }
        assertEquals(VpnDispatchResult.PERMISSION_DENIED, result)
        assertEquals(1, calls)
    }

    @Test fun subsequentExplicitRequestCanSucceedAfterRejection() {
        assertEquals(VpnDispatchResult.SYSTEM_REJECTED,
            VpnCommandDispatch.attempt { throw IllegalStateException() })
        assertEquals(VpnDispatchResult.DISPATCHED, VpnCommandDispatch.attempt { true })
    }

    @Test fun unexpectedProgrammingErrorsAreNotMasked() {
        val error = IllegalArgumentException("fixture")
        try {
            VpnCommandDispatch.attempt { throw error }
            fail("Unexpected programming errors must remain visible")
        } catch (e: IllegalArgumentException) {
            assertSame(error, e)
        }
    }

    @Test fun startAndStopKeepTheirExistingDeliveryMode() {
        assertEquals(RayVpnService.ACTION_START, VpnCommand.START.action)
        assertTrue(VpnCommand.START.foreground)
        assertEquals(RayVpnService.ACTION_STOP, VpnCommand.STOP.action)
        assertFalse(VpnCommand.STOP.foreground)
    }
}
