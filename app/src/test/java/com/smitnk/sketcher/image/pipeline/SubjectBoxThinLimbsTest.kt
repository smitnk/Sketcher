package com.smitnk.sketcher.image.pipeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubjectBoxThinLimbsTest {
    // 256x141 = the 1024x565 drawing at downsample 4; arms are ~1 small px thick.
    private val sw = 256
    private val sh = 141

    private fun tpose(armThick: Int, noise: Boolean): BooleanArray {
        val fg = BooleanArray(sw * sh)
        fun rect(x0: Int, y0: Int, x1: Int, y1: Int) { for (y in y0..y1) for (x in x0..x1) fg[y * sw + x] = true }
        rect(95, 2, 160, 12)          // head+shoulders
        rect(95, 13, 160, 100)        // torso
        val ay = 28
        rect(59, ay, 94, ay + armThick - 1)    // left arm
        rect(161, ay, 188, ay + armThick - 1)  // right arm
        if (noise) rect(8, 120, 9, 121)        // tiny far speck
        return fg
    }

    @Test fun thinArmsKeepHandTips() {
        val b = SubjectCrop.subjectBox(tpose(1, false), sw, sh)
        assertNotNull(b)
        assertTrue("left hand cut: ${b!![0]}", b[0] <= 59)
        assertTrue("right hand cut: ${b[2]}", b[2] >= 188)
    }

    @Test fun thickArmsStillKept() {
        val b = SubjectCrop.subjectBox(tpose(5, false), sw, sh)!!
        assertEquals(59, b[0]); assertEquals(188, b[2])
    }

    @Test fun farTinySpeckIgnored() {
        val b = SubjectCrop.subjectBox(tpose(1, true), sw, sh)!!
        assertTrue("speck stretched box: ${b[0]}", b[0] >= 59)
        assertTrue(b[3] <= 101)
    }
}
