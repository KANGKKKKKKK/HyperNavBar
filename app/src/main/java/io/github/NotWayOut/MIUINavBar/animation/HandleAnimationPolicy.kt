package io.github.NotWayOut.MIUINavBar.animation

import kotlin.math.cos

/** Shared by the SystemUI animators and the in-app preview; configured milliseconds are literal. */
internal object HandleAnimationPolicy {
    const val POSITION_X1 = 0.39f
    const val POSITION_Y1 = 1.58f
    const val POSITION_X2 = 0.44f
    const val POSITION_Y2 = 1.07f

    fun duration(value: Long): Long = value.coerceIn(0L, 3000L)

    /** Equivalent to Android's AccelerateDecelerateInterpolator, with exact endpoints. */
    fun alphaFraction(fraction: Float): Float = when {
        !fraction.isFinite() || fraction <= 0f -> 0f
        fraction >= 1f -> 1f
        else -> ((1.0 - cos(Math.PI * fraction)) / 2.0).toFloat()
    }
}
