package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class VitrumMotionPolicyTest {
    @Test fun decorativeMotionIsFiniteAndCanSnap() {
        listOf(VitrumMotionPolicy.SELECTION_MS, VitrumMotionPolicy.PRESS_MS,
            VitrumMotionPolicy.RELEASE_MS).forEach {
            assertTrue(it in 1..200)
            assertEquals(0, VitrumMotionPolicy.duration(it, true))
            assertEquals(it, VitrumMotionPolicy.duration(it, false))
        }
        assertEquals(0, VitrumMotionPolicy.duration(-1, false))
    }

    @Test fun pressDoesNotShrinkWhenMotionIsDisabledOrReleased() {
        assertEquals(1f, VitrumMotionPolicy.pressScale(true, true), 0f)
        assertEquals(1f, VitrumMotionPolicy.pressScale(false, false), 0f)
        assertEquals(0.96f, VitrumMotionPolicy.pressScale(true, false), 0f)
    }

    @Test fun selectionFeedbackOnlyForChangedDestination() {
        assertFalse(VitrumMotionPolicy.selectionFeedback(RootTabs.HOME, RootTabs.HOME))
        assertTrue(VitrumMotionPolicy.selectionFeedback(RootTabs.HOME, RootTabs.SERVERS))
    }
}
