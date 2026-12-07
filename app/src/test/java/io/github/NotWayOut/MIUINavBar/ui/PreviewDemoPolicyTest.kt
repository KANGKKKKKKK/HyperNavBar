package io.github.NotWayOut.MIUINavBar.ui

import io.github.NotWayOut.MIUINavBar.config.HomeHandleState
import org.junit.Assert.*
import org.junit.Test

class PreviewDemoPolicyTest {
    @Test fun buttonDemoInvalidatesAnOldPointerAndItsRelease() {
        val policy = PreviewGesturePolicy()
        val old = policy.down(1, 0f, 0f, 2f, 32f)
        val current = policy.demo(HomeHandleState.HOME)
        assertTrue(current > old)
        assertNull(policy.primaryId)
        assertNull(policy.up(old, 1, 0f, -100f))
        assertFalse(policy.cancel(old))
        assertEquals(HomeHandleState.HOME, policy.phase)
    }

    @Test fun homeButtonUsesTheSameAnimationThenHoldReset() {
        val policy = PreviewGesturePolicy()
        val epoch = policy.demo(HomeHandleState.HOME)
        assertNull(policy.resetAtMillis)
        assertTrue(policy.homeAnimationFinished(epoch, 3000))
        assertFalse(policy.resetIfDue(epoch, 3000 + HOME_PREVIEW_HOLD_MILLIS - 1))
        assertTrue(policy.resetIfDue(epoch, 3000 + HOME_PREVIEW_HOLD_MILLIS))
        assertEquals(HomeHandleState.NORMAL, policy.phase)
    }

    @Test fun newDemoAndStopCancelOldHomeTimers() {
        val policy = PreviewGesturePolicy()
        val old = policy.demo(HomeHandleState.HOME)
        policy.homeAnimationFinished(old, 0)
        policy.demo(HomeHandleState.PRESSED)
        assertFalse(policy.resetIfDue(old, 10000))
        assertNull(policy.resetAtMillis)
        assertEquals(HomeHandleState.PRESSED, policy.phase)
        policy.cancel()
        assertEquals(HomeHandleState.NORMAL, policy.phase)
    }
}
