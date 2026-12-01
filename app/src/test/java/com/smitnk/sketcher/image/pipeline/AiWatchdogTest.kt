package com.smitnk.sketcher.image.pipeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiWatchdogTest {
    private val c = OnnxLineArtModel.Companion

    @Test fun coldTimeoutScalesWithPixels() {
        val small = c.watchdogMs(512L * 512, null)
        val big = c.watchdogMs(768L * 768, null)
        assertTrue(small < big)
        assertTrue(big > 45_000L) // the old fixed limit that the CI emulator hit (51-54 s runs)
    }

    @Test fun clampedBetweenFloorAndCap() {
        assertEquals(45_000L, c.watchdogMs(1L, 1L))
        assertEquals(120_000L, c.watchdogMs(4_000_000L, 90_000L))
    }

    @Test fun measuredSpeedUsed() {
        // slow device: 60 s/MP at 0.59 MP -> 30 s + 3 * 60 s * 0.59 = clamped 120 s
        assertEquals(120_000L, c.watchdogMs(768L * 768, 60_000L))
        // fast device: 2 s/MP -> floor
        assertEquals(45_000L, c.watchdogMs(768L * 768, 2_000L))
    }

    @Test fun plainTimeoutDoesNotTripBreaker() {
        assertFalse(c.shouldTripBreaker(BreakerCause.TIMEOUT, released = true))
        assertTrue(c.shouldTripBreaker(BreakerCause.TIMEOUT, released = false)) // genuinely hung
        assertFalse(c.shouldTripBreaker(BreakerCause.CANCEL, released = true))
    }

    @Test fun crashAlwaysTripsBreaker() {
        assertTrue(c.shouldTripBreaker(BreakerCause.CRASH, released = true))
    }
}
