package com.smitnk.sketcher.image.pipeline

import org.junit.Assert.assertTrue
import org.junit.Test

class CelBackdropLeakTest {
    private val w = 120
    private val h = 120

    /** Light disc (r=40) on a dark backdrop; outline ink has a 12 px gap, so trapped-ball fill leaks. */
    @Test fun lightFigureWithBrokenOutlineKeepsItsColourOnDarkBackdrop() {
        val inDisc = BooleanArray(w * h) { val dx = it % w - 60; val dy = it / w - 60; dx * dx + dy * dy <= 40 * 40 }
        val src = IntArray(w * h) { if (inDisc[it]) 0xFFE6E6E6.toInt() else 0xFF1E1E1E.toInt() }
        val ink = FloatArray(w * h) {
            val dx = it % w - 60; val dy = it / w - 60
            val r2 = dx * dx + dy * dy
            if (r2 in 38 * 38..41 * 41 && !(dx > 30 && dy in -6..6)) 1f else 0f
        }
        val bg = BooleanArray(w * h) { !inDisc[it] }
        val (_, plain) = SketchPipeline.celRegions(src, w, h, ink, GapClosing.SMALL)
        val (map, cols) = SketchPipeline.celRegions(src, w, h, ink, GapClosing.SMALL, 0, bg)
        assertTrue("leak reproduced without the mask", plain.size == 1 || plain.all { (it and 255) < 100 })
        assertTrue("figure got backdrop colour", (cols[map.labels[60 * w + 60]] and 255) > 200)
    }

    /** Big same-colour regions (sky split by lines/mask) must not take every palette seed from the small shapes. */
    @Test fun smallShapesKeepColoursWhenBigRegionsShareOneColour() {
        val W = 200; val H = 200
        val sky = 0xFF8DCDF0.toInt()
        val shapes = listOf(Triple(40, 40, 0xFFFFFFFF.toInt()), Triple(150, 40, 0xFFFADC3C.toInt()), Triple(40, 150, 0xFFD93930.toInt()))
        val src = IntArray(W * H) { sky }
        val ink = FloatArray(W * H)
        for (i in 0 until W * H) { val x = i % W; val y = i / W; if (x in 99..101 || y in 99..101) ink[i] = 1f } // cross splits the sky into 4
        for ((cx, cy, c) in shapes) for (y in cy - 12..cy + 12) for (x in cx - 12..cx + 12) {
            val r2 = (x - cx) * (x - cx) + (y - cy) * (y - cy)
            if (r2 <= 10 * 10) src[y * W + x] = c else if (r2 <= 12 * 12) ink[y * W + x] = 1f
        }
        val (map, cols) = SketchPipeline.celRegions(src, W, H, ink, GapClosing.SMALL, 6)
        for ((cx, cy, c) in shapes) assertTrue("shape lost its colour", cols[map.labels[cy * W + cx]] == c)
    }
}
