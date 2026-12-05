package io.github.NotWayOut.MIUINavBar.gesture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class HorizontalHandleDragTest {
    @Test
    fun `left and right displacement are relative to the initial contact`() {
        val drag = HorizontalHandleDrag()
        drag.start(pointerId = 2, downTime = 100L, rawX = 500f, limitPx = 120f)
        assertEquals(20f, drag.move(2, 100L, 600f))
        assertEquals(-20f, drag.move(2, 100L, 400f))
        assertEquals(0f, drag.move(2, 100L, 500f))
    }

    @Test
    fun `very long swipes are bounded in both directions`() {
        val drag = HorizontalHandleDrag()
        drag.start(0, 10L, 500f, 80f)
        assertEquals(80f, drag.move(0, 10L, 1400f))
        assertEquals(-80f, drag.move(0, 10L, 0f))
    }

    @Test
    fun `other fingers and unrelated streams do not move or complete the drag`() {
        val drag = HorizontalHandleDrag()
        drag.start(4, 10L, 500f, 80f)
        assertEquals(4, drag.activePointer(10L))
        assertEquals(-1, drag.activePointer(11L))
        assertFalse(drag.belongsTo(11L))
        assertNull(drag.move(5, 10L, 100f))
        assertNull(drag.move(4, 11L, 100f))
        assertEquals(0f, drag.offsetX, 0f)
    }

    @Test
    fun `release or cancellation clears the offset and rejects subsequent moves`() {
        val drag = HorizontalHandleDrag()
        drag.start(0, 20L, 600f, 120f)
        drag.move(0, 20L, 900f)
        drag.reset()
        assertFalse(drag.isActive)
        assertEquals(0f, drag.offsetX, 0f)
        assertNull(drag.move(0, 20L, 900f))
        drag.start(0, 30L, 900f, 120f)
        assertEquals(10f, drag.move(0, 30L, 950f))
    }

    @Test
    fun `invalid samples never corrupt the previous displacement`() {
        val drag = HorizontalHandleDrag()
        drag.start(1, 10L, 600f, 80f)
        drag.move(1, 10L, 700f)
        assertNull(drag.move(1, 10L, Float.NaN))
        assertEquals(20f, drag.offsetX, 0f)
        drag.start(1, 20L, Float.POSITIVE_INFINITY, 80f)
        assertFalse(drag.isActive)
        assertEquals(0f, horizontalFollowOffset(200f, -3f), 0f)
    }
}
