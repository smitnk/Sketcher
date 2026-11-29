package com.smitnk.sketcher.image.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelSpecPinTest {
    @Test fun everyDownloadableSpecHasPinnedSha256() {
        val hex = Regex("[0-9a-fA-F]{64}")
        val downloads = ModelSpecs.EVERY.filter { it.downloadUrl != null }
        assertTrue(downloads.isNotEmpty())
        for (s in downloads) {
            assertNotNull("${s.id} sizeBytes", s.sizeBytes)
            assertTrue("${s.id} sha256", s.sha256 != null && hex.matches(s.sha256!!))
            assertTrue("${s.id} https", s.downloadUrl!!.startsWith("https://"))
        }
    }

    @Test fun pinnedSizesMatch() {
        assertEquals(108_869_804L, ModelSpecs.ANIME.sizeBytes)
        assertEquals(249_862L, ModelSpecs.MTEED.sizeBytes)
    }
}
