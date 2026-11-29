package com.smitnk.sketcher.export

import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.io.ByteArrayOutputStream

class GifLzwTest {
    @Test fun emptyInputEmitsClearAndEoiOnly() {
        val out = ByteArrayOutputStream()
        GifLzw(out).encode(ByteArray(0))
        // min code size 8; one block: CLEAR(256) EOI(257) as 9-bit codes = 00 01 | 0B 02 -> 0x00 0x03 0x02; then terminator
        assertArrayEquals(byteArrayOf(8, 3, 0x00, 0x03, 0x02, 0), out.toByteArray())
    }
}
