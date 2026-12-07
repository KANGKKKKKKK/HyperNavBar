package io.github.NotWayOut.MIUINavBar.hook

import org.junit.Assert.*
import org.junit.Test

class HookPolicyTest {
    @Test fun configuredZeroTransformsDoNotBlockPressButSystemHidingDoes() {
        assertTrue(HookPolicy.canPress(true, true, true, false, true))
        assertFalse(HookPolicy.canPress(true, true, true, true, true))
        assertFalse(HookPolicy.canPress(false, true, true, false, true))
        assertFalse(HookPolicy.canPress(true, false, true, false, true))
        assertFalse(HookPolicy.canPress(true, true, false, false, true))
        assertFalse(HookPolicy.canPress(true, true, true, false, false))
    }

    @Test fun onlyKnownPrimaryDisplayOwnsTheHandleAndMonitor() {
        assertTrue(HookPolicy.supportsDisplay(0))
        for (id in listOf(null, -1, 1, 2, 100)) assertFalse(HookPolicy.supportsDisplay(id))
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
