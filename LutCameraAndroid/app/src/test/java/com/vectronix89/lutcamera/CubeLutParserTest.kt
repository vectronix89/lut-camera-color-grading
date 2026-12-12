package com.vectronix89.lutcamera

import com.vectronix89.lutcamera.lut.CubeLutParser
import org.junit.Assert.assertEquals
import org.junit.Test

class CubeLutParserTest {
    @Test
    fun parseValid2x2x2Cube() {
        val sample = """
            TITLE "Identity 2x2x2"
            LUT_3D_SIZE 2
            DOMAIN_MIN 0.0 0.0 0.0
            DOMAIN_MAX 1.0 1.0 1.0
            0.0 0.0 0.0
            1.0 0.0 0.0
            0.0 1.0 0.0
            1.0 1.0 0.0
            0.0 0.0 1.0
            1.0 0.0 1.0
            0.0 1.0 1.0
            1.0 1.0 1.0
        """.trimIndent()
        val parsed = CubeLutParser.parse(sample.byteInputStream())
        assertEquals(2, parsed.size)
        assertEquals(24, parsed.rgbBuffer.capacity())
    }
}
