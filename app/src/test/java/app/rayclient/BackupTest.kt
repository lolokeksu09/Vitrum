package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    private val values = mapOf<String, Any?>("servers" to """[{"id":"a","name":"A","link":"vless://x@example.com:443"}]""", "subs" to "[]",
        "killSwitch" to true, "theme" to 2, "lastUpd" to 1_700_000_000_000L, "lang" to "ru", "ratio" to 0.5f, "skip" to setOf("x"))

    @Test fun roundTripKeepsValuesAndTypes() {
        val file = Backup.seal(values, "correct horse")
        val back = Backup.open(file, "correct horse")!!
        assertEquals(values["servers"], back["servers"]); assertEquals(true, back["killSwitch"]); assertEquals(2, back["theme"])
        assertEquals(1_700_000_000_000L, back["lastUpd"]); assertEquals("ru", back["lang"]); assertEquals(0.5f, back["ratio"])
        assertFalse("значения неподдерживаемого типа не попадают в копию", back.containsKey("skip"))
    }

    @Test fun integralPreferenceTypesRejectOverflowAndFractionalValues() {
        for ((type, value) in listOf("i" to "2147483648", "i" to "1.5", "l" to "9223372036854775808", "l" to "-1.5", "f" to "1e100")) {
            val payload = """{"app":"vitrum","fmt":2,"prefs":{"value":{"t":"$type","v":$value}}}"""
            try {
                Backup.fromPayload(payload)
                fail("invalid numeric preference accepted: $type")
            } catch (_: BackupFormatException) {}
        }
    }

    @Test fun exactIntegralBoundaryValuesAndFiniteFloatsRoundTrip() {
        val data = mapOf("minI" to Int.MIN_VALUE, "maxI" to Int.MAX_VALUE,
            "minL" to Long.MIN_VALUE, "maxL" to Long.MAX_VALUE, "float" to 0.125f)
        assertEquals(data, Backup.fromPayload(Backup.toPayload(data)))
    }

    @Test fun malformedStartupCollectionsAreRejectedBeforeRestore() {
        for ((key, value) in listOf("apps" to 7, "presets" to "{}", "rules" to "[{}]",
            "profiles" to "[{}]", "scen" to "[7]")) {
            assertTrue(runCatching { Backup.normalizeRestore(mapOf<String, Any>(key to value)) }.isFailure)
        }
    }

    @Test fun authenticatedBackupRejectsSubscriptionsUnreadableAtStartup() {
        for (raw in listOf(
            """[{"id":"s"}]""",
            """[{"id":"s","name":"Synthetic"}]""",
            """[{"id":"s","url":"https://example.invalid/sub"}]""",
            """[{"id":"","url":"https://example.invalid/sub","name":"Synthetic"}]"""
        )) {
            val file = Backup.seal(mapOf("subs" to raw), "correct horse", 100_000)
            val opened = requireNotNull(Backup.open(file, "correct horse"))
            assertTrue("Authenticated malformed subscription must not reach restore",
                runCatching { Backup.normalizeRestore(opened) }.isFailure)
        }
    }

    @Test fun authenticatedBackupRejectsOutOfRangeDomainStrategyBeforeRestore() {
        for (invalid in listOf(
            mapOf<String, Any>("ds" to -1),
            mapOf<String, Any>("ds" to 3),
            mapOf<String, Any>("ds" to "2"),
            mapOf<String, Any>("profiles" to """[{"id":"p","name":"Synthetic","rules":[],"presets":[],"ds":99}]"""),
            mapOf<String, Any>("profiles" to """[{"id":"p","name":"Synthetic","rules":[],"presets":[],"ds":-1}]""")
        )) {
            val file = Backup.seal(invalid, "correct horse", 100_000)
            val opened = requireNotNull(Backup.open(file, "correct horse"))
            assertTrue("Authenticated invalid domain strategy must not reach restore",
                runCatching { Backup.normalizeRestore(opened) }.isFailure)
        }
    }

    @Test fun validDomainStrategiesAndLegacyProfileDefaultArePreserved() {
        for (strategy in 0..2) {
            val profiles = """[{"id":"p","name":"Synthetic","rules":[],"presets":[],"ds":$strategy}]"""
            val normalized = Backup.normalizeRestore(mapOf("ds" to strategy, "profiles" to profiles))
            assertEquals(strategy, normalized["ds"])
            assertEquals(profiles, normalized["profiles"])
            assertEquals(strategy, AppStatePersistence.profiles(profiles).single().ds)
        }
        val legacy = """[{"id":"p","name":"Synthetic","rules":[],"presets":[]}]"""
        val file = Backup.sealVersion(mapOf("profiles" to legacy), "correct horse", 100_000, 1)
        val restored = Backup.normalizeRestore(requireNotNull(Backup.open(file, "correct horse")))
        assertFalse(restored.containsKey("ds"))
        assertEquals(1, AppStatePersistence.profiles(restored.getValue("profiles") as String).single().ds)
    }

    @Test fun validLegacySubscriptionRetainsStartupDefaultsAndMetadata() {
        val raw = """[{"id":"s","url":"https://example.invalid/sub","name":"Synthetic","updated":123,"announce":"notice"}]"""
        val file = Backup.sealVersion(mapOf("subs" to raw), "correct horse", 100_000, 1)
        val restored = Backup.normalizeRestore(requireNotNull(Backup.open(file, "correct horse")))
        assertEquals(AppStatePersistence.subscriptions(raw),
            AppStatePersistence.subscriptions(restored.getValue("subs") as String))
        assertEquals(123L, AppStatePersistence.subscriptions(restored.getValue("subs") as String).single().updated)
    }

    @Test fun portableBackupResealsAllProtectedFieldsWithIndependentDestinationKey() {
        val source = javax.crypto.spec.SecretKeySpec(ByteArray(32) { 1 }, "AES")
        val destination = javax.crypto.spec.SecretKeySpec(ByteArray(32) { 2 }, "AES")
        val plain = mapOf(
            "servers" to """[{"id":"a","name":"Synthetic","link":"vless://x@example.invalid:443","subId":"s"}]""",
            "subs" to """[{"id":"s","url":"https://example.invalid/sub","name":"Synthetic"}]""",
            "favs" to """["vless://x@example.invalid:443"]""",
            "ssids" to """["Synthetic"]""",
            "networkServerPolicy" to NetworkServerPolicy().toJson().toString(),
            AutoStore.PREF_KEY to "{}")
        assertEquals(AppStatePersistence.protectedKeys, plain.keys)
        val stored = plain.mapValues { Crypt.encrypt(source, it.value) } + ("theme" to 2)
        val portable = requireNotNull(AppStatePersistence.portableSnapshot(stored,
            { Crypt.decrypt(source, it) }) { error("must use persisted plans") })
        val file = Backup.seal(portable, "correct horse", 100_000)
        val normalized = Backup.normalizeRestore(requireNotNull(Backup.open(file, "correct horse")))
        val prepared = requireNotNull(BackupRestoreTransaction.prepare(normalized, plain.keys) { fields ->
            fields.mapValues { Crypt.encrypt(destination, it.value) }
        })
        for (key in plain.keys) {
            val sealed = prepared.getValue(key) as String
            assertEquals(normalized[key], Crypt.decrypt(destination, sealed))
            assertNull(Crypt.decrypt(source, sealed))
        }
        assertEquals(2, prepared["theme"])
        assertEquals(AppStatePersistence.subscriptions(plain.getValue("subs")),
            AppStatePersistence.subscriptions(normalized.getValue("subs") as String))
    }

    @Test fun legacyCollectionsKeepExistingDefaultsAndEncoding() {
        val data = mapOf<String, Any>(
            "apps" to """["app.example"]""",
            "presets" to "[]",
            "rules" to """[{"k":2,"v":"53","a":0}]""",
            "profiles" to "[]",
            "scen" to """[{"v":1}]""")
        val normalized = Backup.normalizeRestore(data)
        data.forEach { (key, value) -> assertEquals(value, normalized[key]) }
        assertEquals(listOf(Scen(vpn = 1)), AppStatePersistence.scenarios(normalized.getValue("scen") as String))
    }

    @Test fun fileDoesNotContainPlainData() {
        val file = Backup.seal(values, "correct horse")
        assertFalse(file.contains("example.com")); assertFalse(file.contains("vless")); assertFalse(file.contains("correct horse"))
    }

    @Test fun wrongPasswordAndTamperingGiveNull() {
        val file = Backup.seal(values, "correct horse")
        assertNull(Backup.open(file, "wrong password"))
        val o = org.json.JSONObject(file); val ct = o.getString("ct")
        o.put("ct", (if (ct.first() == 'A') "B" else "A") + ct.drop(1))
        assertNull("изменённый файл не открывается", Backup.open(o.toString(), "correct horse"))
    }

    @Test fun sameDataGivesDifferentFiles() {
        assertNotEquals(Backup.seal(values, "correct horse"), Backup.seal(values, "correct horse"))
    }

    @Test fun foreignFilesAreRejectedWithMessage() {
        for (bad in listOf("", "not json", "{}", """{"magic":"other"}""")) {
            try { Backup.open(bad, "x"); fail("принят: $bad") } catch (e: BackupFormatException) { assertTrue(e.message!!.isNotEmpty()) }
        }
        val o = org.json.JSONObject(Backup.seal(values, "correct horse")).put("it", 5)
        try { Backup.open(o.toString(), "correct horse"); fail("число итераций вне границ") } catch (e: BackupFormatException) { }
        val v2 = org.json.JSONObject(Backup.seal(values, "correct horse")).put("v", 3)
        try { Backup.open(v2.toString(), "correct horse"); fail("версия 2") } catch (e: BackupFormatException) { }
    }

    @Test fun countsServersAndSubs() {
        assertEquals(1 to 0, Backup.counts(Backup.open(Backup.seal(values, "correct horse"), "correct horse")!!))
        assertEquals(0 to 0, Backup.counts(emptyMap()))
    }

    @Test fun legacyPrivilegeToggleIsNeverRestored() {
        val legacy = mapOf<String, Any>("rootOn" to true, "servers" to "[]", "subs" to "[]", "theme" to 2)
        val restored = Backup.normalizeRestore(legacy)
        assertFalse(restored.containsKey("rootOn"))
        assertEquals(2, restored["theme"])
        assertEquals("[]", restored["servers"])
        assertEquals("[]", restored["subs"])
    }

    @Test fun legacyEnvelopeRemainsReadable() {
        val old = Backup.sealVersion(values, "correct horse", 100_000, 1)
        assertEquals(values["servers"], Backup.open(old, "correct horse")!!["servers"])
    }

    @Test fun legacyRestoreDropsUnportablePolicyAndDanglingAutoReferences() {
        val legacy = mapOf<String, Any>(
            "servers" to """[{"id":"a","name":"Auto","link":"vitrum-auto://s/a","subId":"s"},{"id":"b","name":"Normal","link":"vless://x@example.com:443","subId":""}]""",
            "subs" to """[{"id":"s","url":"https://example.invalid/sub","name":"Synthetic"}]""", "selected" to "a", "networkServerPolicy" to "v1:old:key",
            "favs" to """["vitrum-auto://s/a"]""")
        val restored = Backup.normalizeRestore(legacy)
        assertEquals(1, org.json.JSONArray(restored["servers"] as String).length())
        assertFalse(restored.containsKey("selected"))
        assertFalse(restored.containsKey("networkServerPolicy"))
        assertEquals("{}", restored[AutoStore.PREF_KEY])
        assertEquals("[]", restored["favs"])
    }

    @Test fun newBackupRejectsMissingAutoPlan() {
        val bad = mapOf<String, Any>("servers" to """[{"id":"a","name":"Auto","link":"vitrum-auto://s/a","subId":"s"}]""",
            "subs" to """[{"id":"s","url":"https://example.invalid/sub","name":"Synthetic"}]""", AutoStore.PREF_KEY to "{}")
        assertTrue(runCatching { Backup.normalizeRestore(bad) }.isFailure)
    }

    @Test fun backupKeepsAutoPlanAndReencryptsPortablePolicy() {
        val key = "vitrum-auto://s/a"
        val plan = AutoPlan("Auto", listOf(org.json.JSONObject().put("tag", "proxy")), listOf(org.json.JSONObject().put("tag", "bal")), null)
        val data = mapOf<String, Any>("servers" to """[{"id":"a","name":"Auto","link":"vitrum-auto://s/a","subId":"s"}]""",
            "subs" to """[{"id":"s","url":"https://example.invalid/sub","name":"Synthetic"}]""", AutoStore.PREF_KEY to AutoStore.encode(mapOf(key to plan), mapOf(key to "s")),
            "networkServerPolicy" to NetworkServerPolicy().toJson().toString(), "selected" to "a")
        val portable = Backup.open(Backup.seal(data, "correct horse"), "correct horse")!!
        val restored = Backup.normalizeRestore(portable)
        assertEquals(setOf(key), AutoStore.decode(restored[AutoStore.PREF_KEY] as String).first.keys)
        assertEquals("a", restored["selected"])
        val k1 = javax.crypto.KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val k2 = javax.crypto.KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val original = Crypt.encrypt(k1, restored["networkServerPolicy"] as String)
        val resealed = Crypt.encrypt(k2, Crypt.decrypt(k1, original)!!)
        assertEquals(restored["networkServerPolicy"], Crypt.decrypt(k2, resealed))
        assertNull(Crypt.decrypt(k1, resealed))
    }
}
