package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class SettingsMvvmPolicyTest {
    @Test fun commonValueEditWritesOnlyChangedValue() {
        var current = 4
        var writes = 0
        assertFalse(SettingsMutation.replace(current, 4) { current = it; writes++ })
        assertTrue(SettingsMutation.replace(current, 8) { current = it; writes++ })
        assertEquals(8, current)
        assertEquals(1, writes)
    }

    @Test fun commonValueEditHonorsFrozenAndPersistenceBoundary() {
        var value = "old"
        var attempts = 0
        val edit = { SettingsMutation.replace(value, "new") { value = it } }
        assertFalse(SettingsMutation.apply(true, edit) { attempts++; true })
        assertEquals("old", value)
        assertFalse(SettingsMutation.apply(false, edit) { attempts++; false })
        assertEquals("new", value)
        assertEquals(1, attempts)
        // Existing contract: rejected persistence suppresses effects but does not roll back memory.
        assertFalse(SettingsMutation.apply(false, edit) { attempts++; true })
        assertEquals(1, attempts)
    }

    @Test fun frozenStateDoesNotMutateOrPersist() {
        var changed = false
        var persisted = false
        assertFalse(SettingsMutation.apply(true, { changed = true; true }, { persisted = true; true }))
        assertFalse(changed)
        assertFalse(persisted)
    }

    @Test fun unchangedValueDoesNotPersistOrReschedule() {
        var persisted = 0
        assertFalse(SettingsMutation.apply(false, { false }, { persisted++; true }))
        assertEquals(0, persisted)
    }

    @Test fun mutationPrecedesPersistenceExactlyOnce() {
        val order = mutableListOf<String>()
        assertTrue(SettingsMutation.apply(false, { order += "change"; true }, { order += "save"; true }))
        assertEquals(listOf("change", "save"), order)
    }

    @Test fun failedPersistenceDoesNotAuthorizeEffects() {
        var attempts = 0
        assertFalse(SettingsMutation.apply(false, { true }, { attempts++; false }))
        assertEquals(1, attempts)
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
