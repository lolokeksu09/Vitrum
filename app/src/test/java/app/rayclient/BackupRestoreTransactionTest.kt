package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class BackupRestoreTransactionTest {
    private val keys = setOf("servers", "subs", "autoPlans")
    private val values = mapOf<String, Any>("servers" to "[]", "subs" to "[]",
        "autoPlans" to "{}", "theme" to 2, "lang" to "ru")

    @Test fun oneSealCallPreparesAllSensitiveFieldsAndPreservesTypes() {
        var calls = 0
        val prepared = BackupRestoreTransaction.prepare(values, keys) { fields ->
            calls++
            assertEquals(keys, fields.keys)
            fields.mapValues { "sealed:${it.value}" }
        }!!
        assertEquals(1, calls)
        assertEquals("sealed:[]", prepared["servers"])
        assertEquals("sealed:{}", prepared["autoPlans"])
        assertEquals(2, prepared["theme"])
        assertEquals("ru", prepared["lang"])
        assertEquals("[]", values["servers"])
    }

    @Test fun invalidSensitiveTypeDoesNotInvokeEncryption() {
        assertNull(BackupRestoreTransaction.prepare(values + ("servers" to 42), keys) {
            fail("Invalid field must not reach encryption"); null
        })
    }

    @Test fun failedOrIncompleteEncryptionCannotPrepareReplacement() {
        assertNull(BackupRestoreTransaction.prepare(values, keys) { null })
        assertNull(BackupRestoreTransaction.prepare(values, keys) { mapOf("servers" to "sealed") })
        assertNull(BackupRestoreTransaction.prepare(values, keys) { error("keystore") })
    }

    @Test fun successfulRestoreLeavesWritesFrozenUntilRestart() {
        val events = mutableListOf<String>()
        val old = mapOf("theme" to 0)
        val new = mapOf("theme" to 2)
        val result = BackupRestoreTransaction.replace(old, new, { events += "freeze:$it" }) {
            assertEquals(new, it)
            events += "write"
            true
        }
        assertEquals(BackupRestoreTransaction.Result.RESTORED, result)
        assertEquals(listOf("freeze:true", "write"), events)
    }

    @Test fun failedCommitReinstallsPreviousSnapshotBeforeUnfreezing() {
        var frozen = false
        var persisted: Map<String, *> = mapOf("theme" to 0)
        val previous = persisted
        var attempts = 0
        val result = BackupRestoreTransaction.replace(previous, values, { frozen = it }) {
            assertTrue(frozen)
            persisted = it
            ++attempts == 2
        }
        assertEquals(BackupRestoreTransaction.Result.ROLLED_BACK, result)
        assertEquals(previous, persisted)
        assertEquals(2, attempts)
        assertFalse(frozen)
    }

    @Test fun writeExceptionAlsoRollsBackButRollbackExceptionKeepsFrozen() {
        var frozen = false
        var attempts = 0
        val old = mapOf("theme" to 0)
        val result = BackupRestoreTransaction.replace(old, values, { frozen = it }) {
            assertTrue(frozen)
            if (++attempts == 1) error("replacement")
            assertEquals(old, it)
            error("rollback")
        }
        assertEquals(BackupRestoreTransaction.Result.ROLLBACK_FAILED, result)
        assertEquals(2, attempts)
        assertTrue(frozen)
    }
}
