package io.github.NotWayOut.MIUINavBar.hook

import org.junit.Assert.*
import org.junit.Test

class HandleVisualStateTest {
    @Test fun completeSystemFadeCannotOverwriteConfiguredAlpha() {
        for (target in listOf(0f, 0.4f, 1f)) {
            val state = HandleVisualState()
            state.setModule(0, target)
            for (frame in listOf(0f, 0.1f, 0.5f, 1f)) {
                assertEquals(frame * target, state.setSystem(0, frame), 0.00001f)
            }
            assertEquals(target, state.combined(0), 0f)
            assertFalse(state.hidden)
        }
    }

    @Test fun systemAndModuleAnimationsComposeRegardlessOfWriteOrder() {
        val first = HandleVisualState()
        val second = HandleVisualState()
        for (axis in 0..2) {
            first.setModule(axis, 0.7f); first.setSystem(axis, 0.3f)
            second.setSystem(axis, 0.3f); second.setModule(axis, 0.7f)
            assertEquals(first.combined(axis), second.combined(axis), 0f)
        }
    }

    @Test fun configuredZeroNeverLatchesSystemHiding() {
        val state = HandleVisualState()
        for (axis in 0..2) state.setModule(axis, 0f)
        assertFalse(state.hidden)
        state.setSystem(1, 0f)
        assertTrue(state.hidden)
        state.setSystem(1, 1f)
        assertFalse(state.hidden)
    }

    @Test fun bypassRestoreClearsOnlyTheRestoredSystemAxis() {
        val state = HandleVisualState()
        state.setSystem(0, 0f); state.setSystem(1, 0f)
        assertTrue(state.reconcile(0, 0.5f))
        assertTrue(state.hidden)
        assertFalse(state.reconcile(1, Float.NaN))
        assertFalse(state.reconcile(1, 0f))
        assertTrue(state.reconcile(1, 1f))
        assertFalse(state.hidden)
    }

    @Test fun replacementViewResetsOldModuleAndSystemFactors() {
        val state = HandleVisualState()
        state.setModule(0, 0.4f); state.setSystem(1, 0f)
        state.reset(1f, 1f, 1f)
        assertFalse(state.hidden)
        for (axis in 0..2) assertEquals(1f, state.combined(axis), 0f)
    }

    @Test fun invalidValuesNeverReachTheView() {
        val state = HandleVisualState()
        assertEquals(0f, state.setSystem(0, Float.NaN), 0f)
        assertEquals(0f, state.setModule(1, Float.POSITIVE_INFINITY), 0f)
        assertEquals(0f, state.setModule(2, -1f), 0f)
        assertEquals(1f, state.setSystem(0, 3f), 0f)
    }
}
