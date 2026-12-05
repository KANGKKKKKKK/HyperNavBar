package io.github.NotWayOut.MIUINavBar.gesture

/** The 20% horizontal response matches the normal (non-boost) MIUI Extra gesture. */
internal fun horizontalFollowOffset(distancePx: Float, limitPx: Float): Float =
    if (distancePx.isFinite() && limitPx.isFinite() && limitPx > 0f) {
        (distancePx * 0.2f).coerceIn(-limitPx, limitPx)
    } else {
        0f
    }

/** Tracks only the finger that started inside the navigation area. No Android event is retained. */
internal class HorizontalHandleDrag {
    private var pointerId = -1
    private var downTime = 0L
    private var startX = 0f
    private var maxOffset = 0f

    val isActive: Boolean get() = pointerId >= 0

    var offsetX: Float = 0f
        private set

    fun start(pointerId: Int, downTime: Long, rawX: Float, limitPx: Float) {
        reset()
        if (pointerId < 0 || !rawX.isFinite()) return
        this.pointerId = pointerId
        this.downTime = downTime
        startX = rawX
        maxOffset = limitPx
    }

    fun belongsTo(downTime: Long): Boolean = isActive && this.downTime == downTime

    fun activePointer(downTime: Long): Int = if (belongsTo(downTime)) pointerId else -1

    /** Returns null for a different stream or finger; a valid move may return zero. */
    fun move(pointerId: Int, downTime: Long, rawX: Float): Float? {
        if (!belongsTo(downTime) || this.pointerId != pointerId || !rawX.isFinite()) return null
        return horizontalFollowOffset(rawX - startX, maxOffset).also { offsetX = it }
    }

    fun reset() {
        pointerId = -1
        offsetX = 0f
    }
}
