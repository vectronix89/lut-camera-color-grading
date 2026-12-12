package com.vectronix89.lutcamera

import android.graphics.Bitmap
import com.vectronix89.lutcamera.lut.CubeLutParser
import com.vectronix89.lutcamera.rendering.PhotoLutProcessor
import com.vectronix89.lutcamera.rendering.VideoLutExporter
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

    @Test
    fun normalizedDimensionsSwapsWidthAndHeightFor90And270() {
        assertEquals(Pair(1080, 1920), VideoLutExporter.normalizedDimensions(90, 1920, 1080))
        assertEquals(Pair(1080, 1920), VideoLutExporter.normalizedDimensions(270, 1920, 1080))
        assertEquals(Pair(1920, 1080), VideoLutExporter.normalizedDimensions(0, 1920, 1080))
        assertEquals(Pair(1920, 1080), VideoLutExporter.normalizedDimensions(180, 1920, 1080))
    }

    @Test
    fun zeroIntensityPreservesBitmapDimensions() {
        val sample = """
            TITLE "Identity 2x2x2"
            LUT_3D_SIZE 2
            0.0 0.0 0.0
            1.0 0.0 0.0
            0.0 1.0 0.0
            1.0 1.0 0.0
            0.0 0.0 1.0
            1.0 0.0 1.0
            0.0 1.0 1.0
            1.0 1.0 1.0
        """.trimIndent()
        val lut = CubeLutParser.parse(sample.byteInputStream())
        val src = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888)
        val out = PhotoLutProcessor.applyTrilinear(src, lut, 0f)
        assertEquals(4, out.width)
        assertEquals(2, out.height)
    }
}
