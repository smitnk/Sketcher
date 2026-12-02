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
}
