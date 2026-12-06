package io.github.NotWayOut.MIUINavBar.ui

import io.github.NotWayOut.MIUINavBar.config.HomeHandleState
import org.junit.Assert.*
import org.junit.Test

class PreviewGesturePolicyTest {
    private val policy = PreviewGesturePolicy()
    private fun down(id: Long = 7L) = policy.down(id, 100f, 100f, touchSlop = 8f, minimumSwipe = 32f)
    private fun home(): Long = down().also { policy.up(it, 7L, 100f, 50f) }

    @Test fun `down enters pressed immediately without waiting for slop`() {
        val epoch = down()
        assertEquals(HomeHandleState.PRESSED, policy.phase)
        assertEquals(7L, policy.primaryId)
        assertEquals(epoch, policy.generation)
        assertNull(policy.resetAtMillis)
    }

    @Test fun `tap UP returns normal and cannot arm a home reset`() {
        val epoch = down()
        assertEquals(HomeHandleState.NORMAL, policy.up(epoch, 7L, 100f, 100f))
        assertNull(policy.primaryId)
        assertFalse(policy.homeAnimationFinished(epoch, 1000L))
    }

    @Test fun `upward UP uses final coordinates even without a preceding move`() {
        val epoch = down()
        assertEquals(HomeHandleState.HOME, policy.up(epoch, 7L, 100f, 68f))
        assertNull(policy.primaryId)
    }

    @Test fun `short upward swipe and jitter never reach home`() {
        for (distance in listOf(0f, 1f, 8f, 20f, 31.99f)) {
            val epoch = down()
            assertEquals(HomeHandleState.NORMAL, policy.up(epoch, 7L, 100f, 100f - distance))
        }
    }

    @Test fun `downward swipe is not home`() {
        val epoch = down()
        assertEquals(HomeHandleState.NORMAL, policy.up(epoch, 7L, 100f, 180f))
    }

    @Test fun `cancel after crossing home threshold still returns normal`() {
        val epoch = down()
        policy.move(epoch, 7L, 100f, 20f)
        assertTrue(policy.cancel(epoch))
        assertEquals(HomeHandleState.NORMAL, policy.phase)
        assertNull(policy.primaryId)
        assertNull(policy.up(epoch, 7L, 100f, 20f))
        assertFalse(policy.homeAnimationFinished(epoch, 0L))
    }

    @Test fun `horizontal intent is sticky even when the finger ends high above down`() {
        val epoch = down()
        policy.move(epoch, 7L, 140f, 95f)
        assertEquals(HomeHandleState.NORMAL, policy.up(epoch, 7L, 105f, 10f))
    }

    @Test fun `plain horizontal swipe returns normal`() {
        val epoch = down()
        policy.move(epoch, 7L, 180f, 99f)
        assertEquals(HomeHandleState.NORMAL, policy.up(epoch, 7L, 230f, 95f))
    }

    @Test fun `diagonal swipe must be at least one and a half times more upward`() {
        val epoch = down()
        assertEquals(HomeHandleState.NORMAL, policy.up(epoch, 7L, 130f, 60f))
        val next = down()
        assertEquals(HomeHandleState.HOME, policy.up(next, 7L, 120f, 60f))
    }

    @Test fun `minor horizontal jitter inside slop does not lock out an upward swipe`() {
        val epoch = down()
        policy.move(epoch, 7L, 105f, 99f)
        assertEquals(HomeHandleState.HOME, policy.up(epoch, 7L, 103f, 60f))
    }

    @Test fun `retracting before UP cancels an otherwise sufficient upward swipe`() {
        val epoch = down()
        policy.move(epoch, 7L, 100f, 20f)
        assertEquals(HomeHandleState.NORMAL, policy.up(epoch, 7L, 100f, 90f))
    }

    @Test fun `large sideways excursion cannot be hidden by returning near starting x`() {
        val epoch = down()
        policy.move(epoch, 7L, 100f, 60f)
        policy.move(epoch, 7L, 200f, -20f)
        assertEquals(HomeHandleState.NORMAL, policy.up(epoch, 7L, 110f, 20f))
    }

    @Test fun `secondary pointer moves and UP neither steal nor finish the primary`() {
        val epoch = down()
        assertNull(policy.move(epoch, 9L, 500f, -500f))
        assertNull(policy.up(epoch, 9L, 500f, -500f))
        assertEquals(HomeHandleState.PRESSED, policy.phase)
        assertEquals(7L, policy.primaryId)
        assertEquals(HomeHandleState.HOME, policy.up(epoch, 7L, 100f, 50f))
    }

    @Test fun `primary UP finishes once and remaining fingers cannot inherit the gesture`() {
        val epoch = down()
        assertEquals(HomeHandleState.NORMAL, policy.up(epoch, 7L, 100f, 100f))
        assertNull(policy.move(epoch, 9L, 100f, 0f))
        assertNull(policy.up(epoch, 9L, 100f, 0f))
        assertNull(policy.up(epoch, 7L, 100f, 0f))
        assertEquals(HomeHandleState.NORMAL, policy.phase)
        // The Compose adapter drains this preview's tracked pointers before the next down().
    }

    @Test fun `new down invalidates old moves UP cancel and animation completion`() {
        val old = home()
        val next = down(id = 9L)
        assertTrue(next > old)
        assertNull(policy.move(old, 7L, 100f, 0f))
        assertNull(policy.up(old, 7L, 100f, 0f))
        assertFalse(policy.cancel(old))
        assertFalse(policy.homeAnimationFinished(old, 0L))
        assertEquals(HomeHandleState.PRESSED, policy.phase)
        assertEquals(9L, policy.primaryId)
    }

    @Test fun `home hold is not timed from UP and waits for all animations to complete`() {
        val epoch = home()
        assertNull(policy.resetAtMillis)
        assertFalse(policy.resetIfDue(epoch, 100000L))
        assertEquals(HomeHandleState.HOME, policy.phase)
        // Model completion of the slowest (up to 3000 ms) animation, not an early fixed delay.
        assertTrue(policy.homeAnimationFinished(epoch, 3000L))
        assertEquals(3000L + HOME_PREVIEW_HOLD_MILLIS, policy.resetAtMillis)
        assertFalse(policy.resetIfDue(epoch, 3000L + HOME_PREVIEW_HOLD_MILLIS - 1))
        assertTrue(policy.resetIfDue(epoch, 3000L + HOME_PREVIEW_HOLD_MILLIS))
        assertEquals(HomeHandleState.NORMAL, policy.phase)
        assertNull(policy.resetAtMillis)
    }

    @Test fun `zero-duration home animation still receives the full hold`() {
        val epoch = home()
        assertTrue(policy.homeAnimationFinished(epoch, 0L))
        assertFalse(policy.resetIfDue(epoch, HOME_PREVIEW_HOLD_MILLIS - 1))
        assertTrue(policy.resetIfDue(epoch, HOME_PREVIEW_HOLD_MILLIS))
        assertFalse(policy.resetIfDue(epoch, HOME_PREVIEW_HOLD_MILLIS + 1))
    }

    @Test fun `duplicate animation completion cannot extend the home hold`() {
        val epoch = home()
        assertTrue(policy.homeAnimationFinished(epoch, 100L))
        assertFalse(policy.homeAnimationFinished(epoch, 500L))
        assertEquals(100L + HOME_PREVIEW_HOLD_MILLIS, policy.resetAtMillis)
    }

    @Test fun `old delayed reset cannot overwrite a new pressed gesture`() {
        val old = home()
        policy.homeAnimationFinished(old, 0L)
        down()
        assertNull(policy.resetAtMillis)
        assertFalse(policy.resetIfDue(old, 10000L))
        assertEquals(HomeHandleState.PRESSED, policy.phase)
    }

    @Test fun `old delayed reset cannot overwrite a newer home hold either`() {
        val old = home()
        policy.homeAnimationFinished(old, 0L)
        val next = home()
        policy.homeAnimationFinished(next, 1000L)
        assertFalse(policy.resetIfDue(old, 10000L))
        assertEquals(HomeHandleState.HOME, policy.phase)
        assertTrue(policy.resetIfDue(next, 10000L))
    }

    @Test fun `stop for lifecycle or geometry changes invalidates pending home reset`() {
        val epoch = home()
        policy.homeAnimationFinished(epoch, 1000L)
        policy.cancel()
        assertNull(policy.resetAtMillis)
        assertEquals(HomeHandleState.NORMAL, policy.phase)
        assertFalse(policy.resetIfDue(epoch, 10000L))
        assertFalse(policy.homeAnimationFinished(epoch, 10000L))
        assertEquals(HomeHandleState.PRESSED, policy.run { down(); phase })
    }

    @Test fun `invalid coordinates never qualify for home`() {
        val epoch = down()
        policy.move(epoch, 7L, Float.NaN, 20f)
        assertEquals(HomeHandleState.NORMAL, policy.up(epoch, 7L, 100f, 0f))
    }

    @Test fun `animation durations retain the existing zero to three second bounds`() {
        assertEquals(0, previewDuration(-1L))
        assertEquals(0, previewDuration(0L))
        assertEquals(600, previewDuration(600L))
        assertEquals(3000, previewDuration(3000L))
        assertEquals(3000, previewDuration(Long.MAX_VALUE))
    }
}
