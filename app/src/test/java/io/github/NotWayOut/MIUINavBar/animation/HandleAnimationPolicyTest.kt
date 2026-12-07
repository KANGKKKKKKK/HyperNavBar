package io.github.NotWayOut.MIUINavBar.animation

import org.junit.Assert.*
import org.junit.Test

class HandleAnimationPolicyTest {
    @Test fun configuredDurationIsLiteralAndBounded() {
        for (ms in listOf(0L, 600L, 3000L)) assertEquals(ms, HandleAnimationPolicy.duration(ms))
        assertEquals(0L, HandleAnimationPolicy.duration(Long.MIN_VALUE))
        assertEquals(3000L, HandleAnimationPolicy.duration(Long.MAX_VALUE))
    }

    @Test fun alphaCurveHasExactEndpointsAndSymmetricMidpoint() {
        assertEquals(0f, HandleAnimationPolicy.alphaFraction(0f), 0f)
        assertEquals(1f, HandleAnimationPolicy.alphaFraction(1f), 0f)
        assertEquals(0.5f, HandleAnimationPolicy.alphaFraction(0.5f), 0.000001f)
        assertEquals(1f, HandleAnimationPolicy.alphaFraction(0.25f) + HandleAnimationPolicy.alphaFraction(0.75f), 0.000001f)
        assertEquals(0f, HandleAnimationPolicy.alphaFraction(Float.NaN), 0f)
    }

    @Test fun alphaCurveIsMonotonicAndBounded() {
        var previous = 0f
        for (i in 0..100) {
            val value = HandleAnimationPolicy.alphaFraction(i / 100f)
            assertTrue(value >= previous && value in 0f..1f)
            previous = value
        }
    }
}
