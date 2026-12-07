package io.github.NotWayOut.MIUINavBar.ui

import io.github.NotWayOut.MIUINavBar.config.HomeHandleState
import io.github.NotWayOut.MIUINavBar.animation.HandleAnimationPolicy
import kotlin.math.abs

// Pure gesture/state/timer policy. No Android, Compose, coroutine or preference access.
internal const val HOME_PREVIEW_HOLD_MILLIS = 650L
internal fun previewDuration(value: Long): Int = HandleAnimationPolicy.duration(value).toInt()

/**
 * The first pointer owns the whole gesture; extra fingers never inherit it. A horizontal intent
 * locks out HOME. Otherwise release must still be >= the swipe threshold upward and 1.5x the
 * largest sideways excursion. Epochs protect every end/cancel/reset against a newer gesture.
 */
internal class PreviewGesturePolicy {
    private enum class Direction { Undecided, Horizontal, Vertical }
    var generation: Long = 0L
        private set
    var phase: HomeHandleState = HomeHandleState.NORMAL
        private set
    var primaryId: Long? = null
        private set
    var resetAtMillis: Long? = null
        private set
    private var startX = 0f
    private var startY = 0f
    private var dx = 0f
    private var dy = 0f
    private var maxSideways = 0f
    private var slop = 0f
    private var swipeDistance = 0f
    private var valid = true
    private var direction = Direction.Undecided

    fun down(id: Long, x: Float, y: Float, touchSlop: Float, minimumSwipe: Float): Long {
        require(touchSlop.isFinite() && touchSlop >= 0f)
        require(minimumSwipe.isFinite() && minimumSwipe > touchSlop)
        cancel()
        primaryId = id
        startX = x
        startY = y
        slop = touchSlop
        swipeDistance = minimumSwipe
        dx = 0f
        dy = 0f
        maxSideways = 0f
        valid = x.isFinite() && y.isFinite()
        direction = Direction.Undecided
        phase = HomeHandleState.PRESSED
        return generation
    }

    fun move(epoch: Long, id: Long, x: Float, y: Float): Float? {
        if (epoch != generation || id != primaryId) return null
        if (!x.isFinite() || !y.isFinite()) {
            valid = false
            return null
        }
        dx = x - startX
        dy = y - startY
        maxSideways = maxOf(maxSideways, abs(dx))
        if (direction == Direction.Undecided && maxOf(abs(dx), abs(dy)) > slop) {
            direction = when {
                abs(dx) > abs(dy) -> Direction.Horizontal
                abs(dy) >= abs(dx) * 1.5f -> Direction.Vertical
                else -> Direction.Undecided
            }
        }
        return dx
    }

    /** Only a genuine primary UP calls this. CANCEL uses cancel(), regardless of distance. */
    fun up(epoch: Long, id: Long, x: Float, y: Float): HomeHandleState? {
        if (epoch != generation || id != primaryId) return null
        move(epoch, id, x, y)
        phase = if (valid && direction != Direction.Horizontal &&
            -dy >= swipeDistance && -dy >= maxSideways * 1.5f) HomeHandleState.HOME else HomeHandleState.NORMAL
        primaryId = null
        return phase
    }

    /** Accessible demos use the same state machine, invalidating all old gesture/timer callbacks. */
    fun demo(state: HomeHandleState): Long {
        cancel()
        phase = state
        return generation
    }

    fun cancel(epoch: Long = generation): Boolean {
        if (epoch != generation) return false
        generation++
        primaryId = null
        resetAtMillis = null
        phase = HomeHandleState.NORMAL
        return true
    }

    /** Called by the animation join, not at UP; a repeated completion cannot extend the hold. */
    fun homeAnimationFinished(epoch: Long, nowMillis: Long): Boolean {
        if (epoch != generation || phase != HomeHandleState.HOME || primaryId != null || resetAtMillis != null) return false
        resetAtMillis = nowMillis + HOME_PREVIEW_HOLD_MILLIS
        return true
    }

    fun resetIfDue(epoch: Long, nowMillis: Long): Boolean {
        val due = resetAtMillis ?: return false
        if (epoch != generation || phase != HomeHandleState.HOME || primaryId != null || nowMillis < due) return false
        resetAtMillis = null
        phase = HomeHandleState.NORMAL
        return true
    }
}
