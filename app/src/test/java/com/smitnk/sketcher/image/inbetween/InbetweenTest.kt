package com.smitnk.sketcher.image.inbetween

import com.smitnk.sketcher.image.Stroke
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class InbetweenTest {
    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, color: Int = 0xFF000000.toInt(), w: Float = 2f) =
        Stroke(floatArrayOf(x0, y0, x1, y1), color, w)

    @Test fun midpointOfShiftedStrokeIsHalfShift() {
        val r = Inbetween.layers(listOf(listOf(line(0f, 0f, 10f, 0f))), listOf(listOf(line(0f, 10f, 10f, 10f))))!!
        val p = r[0][0].points
        for (i in 0 until p.size / 2) assertEquals(5f, p[2 * i + 1], 1e-4f)
        assertEquals(0f, p[0], 1e-4f)
        assertEquals(10f, p[p.size - 2], 1e-4f)
    }

    @Test fun differentPointCountsAreResampledAndColourWidthLerp() {
        val a = Stroke(floatArrayOf(0f, 0f, 5f, 0f, 10f, 0f), 0xFF000000.toInt(), 2f)
        val b = Stroke(floatArrayOf(0f, 4f, 10f, 4f), 0xFFFFFFFF.toInt(), 6f)
        val s = Inbetween.lerpStroke(a, b, 0.5f)
        assertEquals(3, s.points.size / 2)
        assertEquals(2f, s.points[1], 1e-4f)
        assertEquals(4f, s.width, 1e-4f)
        assertEquals(0xFF808080.toInt(), s.color)
    }

    @Test fun resampleIsEvenlySpaced() {
        assertArrayEquals(floatArrayOf(0f, 0f, 5f, 0f, 10f, 0f), Inbetween.resample(floatArrayOf(0f, 0f, 10f, 0f), 3), 1e-4f)
    }

    @Test fun mismatchedStructureFallsBack() {
        val one = listOf(listOf(line(0f, 0f, 1f, 1f)))
        assertNull(Inbetween.layers(one, one + one))
        assertNull(Inbetween.layers(listOf(List(10) { line(0f, 0f, 1f, 1f) }), listOf(List(3) { line(0f, 0f, 1f, 1f) })))
        assertNull(Inbetween.layers(emptyList(), emptyList()))
        assertNotNull(Inbetween.layers(listOf(List(10) { line(0f, 0f, 1f, 1f) }), listOf(List(9) { line(0f, 0f, 1f, 1f) })))
    }
}
