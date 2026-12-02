package com.smitnk.sketcher.image.pipeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GapFillTest {
    private val w = 64
    private val h = 64
    private val red = 0xFFC83C3C.toInt()
    private val blue = 0xFF3C3CC8.toInt()

    /** Left region 0 (x<30), line at x=30..31 (ink), right region 1; both flat-coloured. */
    private fun base(): Triple<IntArray, BooleanArray, IntArray> {
        val lab = IntArray(w * h) { if (it % w < 30) 0 else if (it % w < 32) -1 else 1 }
        val ink = BooleanArray(w * h) { it % w in 30..31 }
        val src = IntArray(w * h) { if (it % w < 32) red else blue }
        return Triple(lab, ink, src)
    }

    @Test fun specksAndSliverAreFilled() {
        val (lab, ink, src) = base()
        // 2-px sliver (label 2) inside region 0's top edge region, bordering region 0 by 6 px and region 1 never
        lab[5 * w + 10] = 2; lab[5 * w + 11] = 2
        // 5 isolated unlabeled non-ink pixels
        for (p in intArrayOf(10 * w + 3, 20 * w + 40, 30 * w + 50, 40 * w + 8, 50 * w + 60)) lab[p] = -1
        GapFill.fill(lab, ink, src, w, h, 3)
        for (i in lab.indices) if (!ink[i]) assertTrue("unlabeled at $i", lab[i] >= 0)
        assertEquals(0, lab[5 * w + 10]); assertEquals(0, lab[5 * w + 11])
        assertEquals(1, lab[20 * w + 40])
    }

    @Test fun sliverGoesToLongestBorder() {
        val (lab, ink, src) = base()
        // 1x2 sliver straddling the line side: 3 px border with region 0 (left), 1 with region 1? use x=28..29 vertical pair
        lab[10 * w + 29] = 2; lab[11 * w + 29] = 2
        for (i in 28 until 30) src[10 * w + i] = red
        GapFill.fill(lab, ink, src, w, h, 3)
        assertEquals(0, lab[10 * w + 29]); assertEquals(0, lab[11 * w + 29])
    }

    @Test fun linePixelsUnderLineTakeSurroundingRegion() {
        val lab = IntArray(w * h) { 0 }
        val ink = BooleanArray(w * h) { it % w == 20 && it / w in 10..40 }
        for (i in ink.indices) if (ink[i]) lab[i] = -1
        GapFill.fill(lab, ink, IntArray(w * h) { red }, w, h, 1)
        assertTrue(lab.all { it == 0 })
    }

    @Test fun lineBetweenTwoRegionsStaysUnfilled() {
        val (lab, ink, src) = base()
        for (y in 0 until h) { ink[y * w + 32] = true; ink[y * w + 33] = true; lab[y * w + 32] = -1; lab[y * w + 33] = -1 }
        GapFill.fill(lab, ink, src, w, h, 2)
        assertEquals(-1, lab[20 * w + 31]) // thick line core: no region reaches under it
    }

    @Test fun smallDistinctRegionIsKept() {
        val (lab, ink, src) = base()
        for (y in 20..22) for (x in 10..12) { lab[y * w + x] = 2; src[y * w + x] = 0xFFFFFF00.toInt() }
        GapFill.fill(lab, ink, src, w, h, 3)
        assertEquals(2, lab[21 * w + 11])
    }

    @Test fun regionsWithSourceKeepsFeatureAndLeavesNoGaps() {
        val ink = BooleanArray(w * h) { it % w == 32 }
        val src = IntArray(w * h) { if (it % w < 32) red else blue }
        for (y in 20..22) for (x in 10..12) src[y * w + x] = 0xFFFFFF00.toInt()
        for (y in 20..22) for (x in 10..12) ink[y * w + x] = (x == 10 || x == 12 || y == 20 || y == 22)
        val m = LineFill.regions(ink, w, h, GapClosing.SMALL, src)
        assertTrue(m.labels.all { it in 0 until m.count })
        assertTrue(m.labels[21 * w + 11] != m.labels[40 * w + 5])
    }
}
