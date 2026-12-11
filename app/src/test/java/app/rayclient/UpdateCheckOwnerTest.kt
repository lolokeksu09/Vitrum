package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class UpdateCheckOwnerTest {
    private val now = 200_000_000L
    private fun UpdateCheckOwner.start(source: String = "", silent: Boolean = false,
                                      auto: Boolean = true, last: Long = 0, allowed: Boolean = true) =
        begin(source, silent, auto, last, now, allowed)

    @Test fun repeatedManualAndAutomaticRequestsShareOnePhysicalSlot() {
        val owner = UpdateCheckOwner()
        val first = requireNotNull(owner.start())
        assertNull(owner.start())
        assertNull(owner.start(silent = true))
        assertTrue(owner.running)
        assertTrue(owner.finish(first, "", true, true))
        assertFalse(owner.running)
        assertNotNull(owner.start())
    }

    @Test fun changingSourceRetiresOldResultButKeepsIoSlot() {
        val owner = UpdateCheckOwner()
        val first = requireNotNull(owner.start("https://a.example/update.json"))
        owner.sourceChanged()
        assertNull(owner.start("https://b.example/update.json"))
        assertFalse(owner.finish(first, "https://b.example/update.json", true, true))
        val next = requireNotNull(owner.start("https://b.example/update.json"))
        assertTrue(owner.finish(next, next.source, true, true))
    }

    @Test fun changingSourceAwayAndBackDoesNotReviveOldRequest() {
        val owner = UpdateCheckOwner()
        val first = requireNotNull(owner.start())
        owner.sourceChanged()
        owner.sourceChanged()
        assertFalse(owner.finish(first, "", true, true))
    }

    @Test fun duplicateLateCompletionCannotRetireNewRequest() {
        val owner = UpdateCheckOwner()
        val first = requireNotNull(owner.start())
        assertTrue(owner.finish(first, "", true, true))
        val next = requireNotNull(owner.start())
        assertFalse(owner.finish(first, "", true, true))
        assertTrue(owner.running)
        assertTrue(owner.finish(next, "", true, true))
    }

    @Test fun disablingAutomaticDefaultRetiresAutomaticRequestEvenIfReenabled() {
        val owner = UpdateCheckOwner()
        val first = requireNotNull(owner.start(silent = true))
        owner.automaticDisabled()
        assertFalse(owner.finish(first, "", true, true))
        val manual = requireNotNull(owner.start(auto = false))
        owner.automaticDisabled()
        assertTrue(owner.finish(manual, "", false, true))
    }

    @Test fun customAutomaticUsesExistingOptInAndDailyThrottle() {
        val owner = UpdateCheckOwner()
        val source = "https://example.com/update.json"
        assertNull(owner.start(silent = true, auto = false))
        assertNull(owner.start(source, silent = true, auto = false, last = now - UpdateCheckOwner.DAY))
        val first = requireNotNull(owner.start(source, silent = true, auto = false, last = now - UpdateCheckOwner.DAY - 1))
        owner.automaticDisabled()
        assertTrue(owner.finish(first, source, false, true))
    }

    @Test fun manualIgnoresThrottleAndBackwardClockDoesNotTriggerAutomatic() {
        val owner = UpdateCheckOwner()
        assertNull(owner.start(silent = true, last = now + 100))
        val first = requireNotNull(owner.start(last = now))
        assertTrue(owner.finish(first, "", true, true))
    }

    @Test fun frozenOrPreviewCannotStartOrPublish() {
        val owner = UpdateCheckOwner()
        assertNull(owner.start(allowed = false))
        val first = requireNotNull(owner.start())
        assertFalse(owner.finish(first, "", true, false))
        assertFalse(owner.running)
    }

    @Test fun currentSourceAndAutoEligibilityRecheckedAtCompletion() {
        val owner = UpdateCheckOwner()
        val first = requireNotNull(owner.start())
        assertFalse(owner.finish(first, "https://example.com/update.json", true, true))
        val second = requireNotNull(owner.start(silent = true))
        assertFalse(owner.finish(second, "", false, true))
        assertFalse(owner.running)
    }
}
