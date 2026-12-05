package io.github.NotWayOut.MIUINavBar.ui

import org.junit.Assert.*
import org.junit.Test

class PreviewGeometryTest {
    private fun geometry(sx: Float = 1f, sy: Float = 1f, x: Float = 0f, y: Float = 0f) =
        previewGeometry(300f, 60f, 8f, 108f, 4f, sx, sy, x, y)

    @Test fun `x changes length and y changes thickness independently`() {
        assertEquals(216f, geometry(sx = 2f).width, 0.001f)
        assertEquals(4f, geometry(sx = 2f).height, 0.001f)
        assertEquals(108f, geometry(sy = 2f).width, 0.001f)
        assertEquals(8f, geometry(sy = 2f).height, 0.001f)
    }

    @Test fun `zero scale hides the corresponding dimension`() {
        assertEquals(0f, geometry(sx = 0f).width, 0f)
        assertEquals(0f, geometry(sy = 0f).height, 0f)
    }

    @Test fun `all configured scale and offset extremes stay inside padded viewport`() {
        for (sx in listOf(0f, 1f, 2f)) for (sy in listOf(0f, 1f, 2f))
            for (x in listOf(-1000f, 0f, 1000f)) for (y in listOf(-15f, 0f, 50f)) {
                val g = geometry(sx, sy, x, y)
                assertTrue(g.x >= 8f && g.y >= 8f)
                assertTrue(g.x + g.width <= 292f && g.y + g.height <= 52f)
            }
    }

    @Test fun `oversized resources and drag combined with offset cannot escape`() {
        val g = previewGeometry(100f, 40f, 8f, 500f, 100f, 2f, 2f, 1200f, -100f)
        assertEquals(84f, g.width, 0f)
        assertEquals(24f, g.height, 0f)
        assertEquals(8f, g.x, 0f)
        assertEquals(8f, g.y, 0f)
    }

    @Test fun `tiny zero and invalid viewports remain finite and bounded`() {
        for (w in listOf(0f, 1f, 12f, Float.NaN, Float.POSITIVE_INFINITY)) {
            val g = previewGeometry(w, 2f, 8f, 108f, 4f, 2f, 2f, Float.NaN, Float.NEGATIVE_INFINITY)
            assertTrue(listOf(g.width, g.height, g.x, g.y).all { it.isFinite() && it >= 0f })
            assertTrue(g.x + g.width <= if (w.isFinite()) w else 0f)
            assertTrue(g.y + g.height <= 2f)
        }
    }

    @Test fun `invalid dimensions and scales do not produce invalid drawing coordinates`() {
        val g = previewGeometry(300f, 60f, 8f, Float.NaN, -4f, Float.POSITIVE_INFINITY, -1f, 0f, 0f)
        assertEquals(0f, g.width, 0f)
        assertEquals(0f, g.height, 0f)
    }
}
