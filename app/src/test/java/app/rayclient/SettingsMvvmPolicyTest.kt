package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class SettingsMvvmPolicyTest {
    @Test fun unchangedAndFrozenEditsDoNotPersist() {
        var current = 4
        var attempts = 0
        assertFalse(SettingsMutation.apply(false, change = { set({ current }, { current = it }, 4) }) { attempts++; true })
        assertFalse(SettingsMutation.apply(true, change = { set({ current }, { current = it }, 8) }) { attempts++; true })
        assertEquals(4, current)
        assertEquals(0, attempts)
    }

    @Test fun rejectedSaveRestoresValueAndAllowsRetry() {
        var value = "old"
        var attempts = 0
        val edit: SettingsEdit.() -> Unit = { set({ value }, { value = it }, "new") }
        assertFalse(SettingsMutation.apply(false, change = edit) { attempts++; false })
        assertEquals("old", value)
        assertTrue(SettingsMutation.apply(false, change = edit) { attempts++; true })
        assertEquals("new", value)
        assertEquals(2, attempts)
    }

    @Test fun compoundEditRollsBackInReverseOrderOnException() {
        var a = true
        var b = 2
        val order = mutableListOf<String>()
        val edit: SettingsEdit.() -> Unit = {
            set({ a }, { a = it; order += "a=$it" }, false)
            set({ b }, { b = it; order += "b=$it" }, 0)
        }
        try {
            SettingsMutation.apply(false, change = edit) { error("save failed") }
            fail("exception expected")
        } catch (_: IllegalStateException) {}
        assertTrue(a)
        assertEquals(2, b)
        assertEquals(listOf("a=false", "b=0", "b=2", "a=true"), order)
    }

    @Test fun editExceptionAlsoRollsBackPreviousWrites() {
        var a = 1
        var attempts = 0
        try {
            SettingsMutation.apply(false, change = {
                set({ a }, { a = it }, 2)
                error("edit failed")
            }) { attempts++; true }
            fail("exception expected")
        } catch (_: IllegalStateException) {}
        assertEquals(1, a)
        assertEquals(0, attempts)
    }

    @Test fun previewKeepsMemoryWithoutPersistence() {
        var value = 1
        assertTrue(SettingsMutation.apply(false, preview = true, change = { set({ value }, { value = it }, 2) }) {
            error("preview must not persist")
        })
        assertEquals(2, value)
    }

    @Test fun successfulEditPrecedesSubmissionExactlyOnce() {
        var value = 1
        val order = mutableListOf<String>()
        assertTrue(SettingsMutation.apply(false, change = { set({ value }, { value = it; order += "edit" }, 2) }) {
            assertEquals(2, value)
            order += "save"
            true
        })
        assertEquals(listOf("edit", "save"), order)
    }

    @Test fun networkAssignmentPreservesOtherMappings() {
        val initial = NetworkServerPolicy(enabled = true, wifiServerId = "w", mobileServerId = "m",
            ssidRules = listOf(NetworkSsidServerRule("Home", "h")))
        val updated = SettingsNetworkEdit.assign(initial, NetworkAssignment.ROAMING, "r")
        assertEquals("w", updated.wifiServerId)
        assertEquals("m", updated.mobileServerId)
        assertEquals("r", updated.roamingServerId)
        assertEquals(initial.ssidRules, updated.ssidRules)
        assertTrue(updated.enabled)
    }

    @Test fun clearingOpenWifiAssignmentDoesNotChangeNormalWifi() {
        val initial = NetworkServerPolicy(wifiServerId = "w", openWifiServerId = "o")
        val updated = SettingsNetworkEdit.assign(initial, NetworkAssignment.OPEN_WIFI, null)
        assertEquals("w", updated.wifiServerId)
        assertNull(updated.openWifiServerId)
    }
}
