package io.github.NotWayOut.MIUINavBar.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandleIntensityCacheTest {
    private open class CachedHandle {
        private var mDarkIntensity = 0.4f
        var paints = 0
        fun setDarkIntensity(value: Float) {
            if (mDarkIntensity == value) return
            mDarkIntensity = value
            paints++
        }
    }
    private class InheritedHandle : CachedHandle()
    private class UncachedHandle {
        var paints = 0
        fun setDarkIntensity(@Suppress("UNUSED_PARAMETER") value: Float) { paints++ }
    }
    private class WrongTypeHandle {
        @JvmField var mDarkIntensity = 7
    }
    private class FinalHandle {
        @JvmField val mDarkIntensity = 0.4f
    }
    private class StaticHandle {
        companion object { @JvmField var mDarkIntensity = 0.4f }
    }

    @Test
    fun unchangedIntensityStillRepaintsAfterCacheInvalidation() {
        val cache = HandleIntensityCache()
        val handle = CachedHandle()
        repeat(2) {
            assertTrue(cache.invalidate(handle))
            handle.setDarkIntensity(0.4f)
        }
        assertEquals(2, handle.paints)
    }

    @Test
    fun privateCacheInSuperclassIsSupported() {
        val handle = InheritedHandle()
        assertTrue(HandleIntensityCache().invalidate(handle))
        handle.setDarkIntensity(0.4f)
        assertEquals(1, handle.paints)
    }

    @Test
    fun missingOptionalCacheDoesNotPreventRepeatedRepaints() {
        val cache = HandleIntensityCache()
        val handle = UncachedHandle()
        repeat(3) {
            assertFalse(cache.invalidate(handle))
            handle.setDarkIntensity(0.4f)
        }
        assertEquals(3, handle.paints)
    }

    @Test
    fun incompatibleFieldIsNotWritten() {
        val handle = WrongTypeHandle()
        assertFalse(HandleIntensityCache().invalidate(handle))
        assertEquals(7, handle.mDarkIntensity)
    }

    @Test
    fun finalOrStaticFieldIsNotWritten() {
        val cache = HandleIntensityCache()
        val finalHandle = FinalHandle()
        assertFalse(cache.invalidate(finalHandle))
        assertFalse(cache.invalidate(StaticHandle()))
        assertEquals(0.4f, finalHandle.mDarkIntensity, 0f)
        assertEquals(0.4f, StaticHandle.mDarkIntensity, 0f)
    }

    @Test
    fun cachedMissForOneClassDoesNotHideAnotherClassField() {
        val cache = HandleIntensityCache()
        assertFalse(cache.invalidate(UncachedHandle()))
        assertTrue(cache.invalidate(CachedHandle()))
        assertFalse(cache.invalidate(UncachedHandle()))
    }
}
