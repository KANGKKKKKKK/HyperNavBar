package io.github.NotWayOut.MIUINavBar.hook

import org.junit.Assert.*
import org.junit.Test

class HookPolicyTest {
    @Test fun configuredZeroTransformsDoNotBlockPressButSystemHidingDoes() {
        // No module alpha/scale argument: those values never define system visibility.
        assertTrue(HookPolicy.canPress(true, true, true, false, true))
        assertFalse(HookPolicy.canPress(true, true, true, true, true))
        assertFalse(HookPolicy.canPress(false, true, true, false, true))
        assertFalse(HookPolicy.canPress(true, false, true, false, true))
        assertFalse(HookPolicy.canPress(true, true, false, false, true))
        assertFalse(HookPolicy.canPress(true, true, true, false, false))
    }

    @Test fun externalPositiveTransformsClearOnlyExistingSystemHideLatches() {
        for (actual in listOf(0.001f, 0.5f, 1f, 2f)) {
            assertFalse(HookPolicy.reconcileSystemHidden(true, actual))
            assertFalse(HookPolicy.reconcileSystemHidden(false, actual))
        }
        for (actual in listOf(0f, -1f, Float.NaN)) {
            assertTrue(HookPolicy.reconcileSystemHidden(true, actual))
            assertFalse(HookPolicy.reconcileSystemHidden(false, actual))
        }
        // One restored axis must not clear another axis that is still system-hidden.
        val remaining = listOf(
            HookPolicy.reconcileSystemHidden(true, 1f),
            HookPolicy.reconcileSystemHidden(true, 0f),
            HookPolicy.reconcileSystemHidden(false, 0f),
        )
        assertTrue(remaining.any { it })
        assertFalse(HookPolicy.canPress(true, true, true, remaining.any { it }, true))
    }

    @Test fun durationClampsBeforeMultiplication() {
        assertEquals(0L, HookPolicy.duration(Long.MIN_VALUE, true))
        assertEquals(6000L, HookPolicy.duration(Long.MAX_VALUE, true))
        assertEquals(0L, HookPolicy.duration(0))
        assertEquals(600L, HookPolicy.duration(600))
        assertEquals(1200L, HookPolicy.duration(600, true))
        assertEquals(3000L, HookPolicy.duration(3000))
    }

    @Test fun allBlurGatesAreRequired() {
        assertTrue(HookPolicy.useBlur(true, true, 0, false, false))
        assertFalse(HookPolicy.useBlur(false, true, 0, false, false))
        assertFalse(HookPolicy.useBlur(true, false, 0, false, false))
        assertFalse(HookPolicy.useBlur(true, true, 1, false, false))
        assertFalse(HookPolicy.useBlur(true, true, 0, true, false))
        assertFalse(HookPolicy.useBlur(true, true, 0, false, true))
    }

    @Test fun unknownProxyMethodsHaveTypeCorrectDefaults() {
        assertEquals(false, HookPolicy.defaultReturn(java.lang.Boolean.TYPE))
        assertEquals(0, HookPolicy.defaultReturn(java.lang.Integer.TYPE))
        assertEquals(0L, HookPolicy.defaultReturn(java.lang.Long.TYPE))
        assertEquals(0f, HookPolicy.defaultReturn(java.lang.Float.TYPE))
        assertNull(HookPolicy.defaultReturn(java.lang.Void.TYPE))
        assertNull(HookPolicy.defaultReturn(String::class.java))
    }
}
