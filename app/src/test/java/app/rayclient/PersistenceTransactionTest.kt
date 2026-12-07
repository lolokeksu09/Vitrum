package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class PersistenceTransactionTest {
    @Test fun partialSaveCannotReplaceMissingKeyWhileAutoPlansExist() {
        val fields = mapOf("servers" to "[]")
        assertTrue(AppStatePersistence.requiresExistingKey(fields, mapOf(AutoStore.PREF_KEY to "v1:old:encrypted")))
        assertTrue(AppStatePersistence.requiresExistingKey(fields, mapOf("subs" to "v1:old:encrypted")))
        assertFalse(AppStatePersistence.requiresExistingKey(fields, mapOf("servers" to "[]", AutoStore.PREF_KEY to "{}")))
        assertFalse(AppStatePersistence.requiresExistingKey(fields, emptyMap<String, Any>()))
    }

    @Test fun backupUsesPersistedPlansInsteadOfCachedPlans() {
        val stored = mapOf("servers" to "sealed-servers", AutoStore.PREF_KEY to "sealed-empty", "theme" to 2)
        val snapshot = AppStatePersistence.portableSnapshot(stored, {
            when (it) {
                "sealed-servers" -> "[]"
                "sealed-empty" -> "{}"
                else -> null
            }
        }) { error("authoritative plans must not use legacy fallback") }
        assertEquals(mapOf("servers" to "[]", AutoStore.PREF_KEY to "{}", "theme" to 2), snapshot)
    }

    @Test fun corruptedAuthoritativePlansCannotFallBackToOldPlans() {
        assertNull(AppStatePersistence.portableSnapshot(mapOf(AutoStore.PREF_KEY to "v1:broken"), { null }) {
            error("unreadable authoritative value must not fall back")
        })
        assertNull(AppStatePersistence.portableSnapshot(mapOf(AutoStore.PREF_KEY to 3), { it }) {
            error("wrong type must not fall back")
        })
    }

    @Test fun backupFallsBackOnlyWhenPlanPreferenceIsAbsent() {
        assertEquals(mapOf("servers" to "[]", AutoStore.PREF_KEY to "{}"),
            AppStatePersistence.portableSnapshot(mapOf("servers" to "[]"), { it }) { "{}" })
        assertNull(AppStatePersistence.portableSnapshot(mapOf("servers" to "[]"), { it }) { null })
    }

    @Test fun encryptionFailureCannotProducePartialSnapshot() {
        val values = linkedMapOf("servers" to "a", "subs" to "b", "networkServerPolicy" to "c")
        assertNull(AppState.sealSnapshot(values, emptySet()) { if (it == "b") null else "sealed:$it" })
        assertNull(AppState.sealSnapshot(values, setOf("subs")) { fail("Locked snapshot must not be written"); it })
        assertEquals(mapOf("servers" to "sealed:a", "subs" to "sealed:b", "networkServerPolicy" to "sealed:c"),
            AppState.sealSnapshot(values, emptySet()) { "sealed:$it" })
    }

    @Test fun authenticatedUnchangedFieldsKeepCiphertextAndChangedFieldsReceiveNewIv() {
        val key = javax.crypto.spec.SecretKeySpec(ByteArray(32) { 7 }, "AES")
        val stored = mapOf("servers" to Crypt.encrypt(key, "same"), "subs" to Crypt.encrypt(key, "old"))
        val values = linkedMapOf("servers" to "same", "subs" to "new")
        var encryptions = 0
        val result = AppStatePersistence.prepareProtectedSave(values, stored, emptySet(),
            { Crypt.decrypt(key, it) }, { encryptions++; Crypt.encrypt(key, it) })!!
        assertEquals(stored["servers"], result["servers"])
        assertNotEquals(stored["subs"], result["subs"])
        assertEquals("new", Crypt.decrypt(key, result.getValue("subs")))
        assertEquals(1, encryptions)
    }

    @Test fun unreadableCiphertextAndWrongTypesRejectEvenWhenNewValueIsAvailable() {
        val key = javax.crypto.spec.SecretKeySpec(ByteArray(32) { 7 }, "AES")
        val other = javax.crypto.spec.SecretKeySpec(ByteArray(32) { 8 }, "AES")
        val values = mapOf("servers" to "new")
        for (old in listOf(Crypt.encrypt(other, "old"), "v1:broken", 123)) {
            assertNull(AppStatePersistence.prepareProtectedSave(values, mapOf("servers" to old), emptySet(),
                { Crypt.decrypt(key, it) }, { error("must not replace unreadable ciphertext") }))
        }
        assertNull(AppStatePersistence.prepareProtectedSave(values, emptyMap<String, String>(), setOf("subs"),
            { error("locked") }, { error("locked") }))
    }

    @Test fun missingAndLegacyFieldsAreEncryptedNotReused() {
        val key = javax.crypto.spec.SecretKeySpec(ByteArray(32) { 7 }, "AES")
        val values = mapOf("servers" to "same", "subs" to "[]")
        val result = AppStatePersistence.prepareProtectedSave(values, mapOf("servers" to "same"), emptySet(),
            { error("plaintext not ciphertext") }, { Crypt.encrypt(key, it) })!!
        assertTrue(result.values.all { it.startsWith("v1:") })
        assertEquals(values, result.mapValues { Crypt.decrypt(key, it.value) })
    }

    @Test fun failedNewEncryptionCannotReturnPartiallyPreparedSnapshot() {
        val key = javax.crypto.spec.SecretKeySpec(ByteArray(32) { 7 }, "AES")
        val stored = mapOf("servers" to Crypt.encrypt(key, "same"))
        assertNull(AppStatePersistence.prepareProtectedSave(linkedMapOf("servers" to "same", "subs" to "new"),
            stored, emptySet(), { Crypt.decrypt(key, it) }, { null }))
    }

    @Test fun malformedFieldIsNotPartiallyPublishedAndBlocksSnapshotReplacement() {
        val locked = mutableSetOf<String>()
        val broken = """[{"id":"a","name":"A","link":"synthetic"}, {"id":"broken"}]"""
        assertNull(AppStatePersistence.readField("servers", locked, { broken }, { it }, AppStatePersistence::servers))
        assertEquals(setOf("servers"), locked)
        assertEquals(listOf("other"), AppStatePersistence.readField("favs", locked, { """["other"]""" }, { it }, AppStatePersistence::strings))
        assertNull(AppStatePersistence.sealSnapshot(mapOf("subs" to "[]"), locked) { fail("Must not seal a partial snapshot"); it })
    }

    @Test fun unreadablePlainRuleFieldAlsoBlocksWholeSnapshot() {
        val locked = mutableSetOf<String>()
        assertNull(AppStatePersistence.readField("rules", locked, { "not-json" }, { it }, AppStatePersistence::rules))
        assertNull(AppState.sealSnapshot(mapOf("servers" to "[]"), locked) { it })
    }

    @Test fun oldCatalogSchemaAndAllSubscriptionFieldsRoundTrip() {
        val server = Server("s", "Synthetic", "synthetic", null)
        val sub = Sub("sub", "https://example.invalid", "Panel", 1, 2, 3, 4,
            "support", "announce", "routing", 5, 6, "page", "fallback", "declined", true)
        assertEquals(listOf(server), AppStatePersistence.servers(AppStatePersistence.encodeServers(listOf(server))))
        assertEquals(listOf(sub), AppStatePersistence.subscriptions(AppStatePersistence.encodeSubscriptions(listOf(sub))))
        assertEquals(null, AppStatePersistence.servers("""[{"id":"s","name":"S","link":"synthetic"}]""").single().subId)
        val old = AppStatePersistence.rules("""[{"k":2,"v":"53","a":0}]""").single()
        assertTrue(old.enabled)
    }

    @Test fun profileCodecRetainsNestedLegacyDefaultsAndRuleOrder() {
        val raw = """[{"id":"p","name":"Synthetic","rules":[{"k":2,"v":"53","a":0},{"k":0,"v":"example.invalid","a":1,"e":false}],"presets":["first","second"],"exRu":true,"df":9}]"""
        val original = AppStatePersistence.profiles(raw).single()
        val decoded = AppStatePersistence.profiles(AppStatePersistence.encodeProfiles(listOf(original))).single()
        assertEquals("p", decoded.id)
        assertEquals("Synthetic", decoded.name)
        assertEquals(listOf("53", "example.invalid"), decoded.rules.map { it.value })
        assertEquals(listOf(true, false), decoded.rules.map { it.enabled })
        assertEquals(setOf("first", "second"), decoded.presets)
        assertTrue(decoded.exceptRu)
        assertFalse(decoded.wl)
        assertEquals(1, decoded.ds)
        assertEquals(2, decoded.dflt)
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
