package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class SettingsMvvmPolicyTest {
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
