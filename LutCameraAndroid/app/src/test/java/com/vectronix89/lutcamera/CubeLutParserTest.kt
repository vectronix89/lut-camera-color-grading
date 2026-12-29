package com.vectronix89.lutcamera

import com.vectronix89.lutcamera.lut.CubeLutParser
import com.vectronix89.lutcamera.rendering.PhotoLutProcessor
import com.vectronix89.lutcamera.rendering.VideoExportResolution
import com.vectronix89.lutcamera.rendering.VideoLutExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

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
        assertEquals("Identity 2x2x2", parsed.title)
        assertEquals(2, parsed.size)
        assertEquals(24, parsed.rgbBuffer.capacity())
        assertEquals(24, parsed.rgbArray.size)
    }

    @Test
    fun parseCommercialCubeWithMetadataInlineCommentsAndWindows1252() {
        val sample = """
            # Created by Presetpro © 2026
            CREATED_BY "Presetpro"
            TITLE "4K Cinematic"
            LUT_3D_SIZE 2 # cube grid
            DOMAIN_MIN 0.1 0.1 0.1
            DOMAIN_MAX 0.9 0.9 0.9
            0.0 0.0 0.0 # black
            1.0 0.0 0.0
            0.0 1.0 0.0
            1.0 1.0 0.0
            0.0 0.0 1.0
            1.0 0.0 1.0
            0.0 1.0 1.0
            1.0 1.0 1.0
        """.trimIndent()
        val bytes = sample.toByteArray(Charset.forName("windows-1252"))
        val parsed = CubeLutParser.parse(bytes.inputStream(), fallbackTitle = "Fallback")
        assertEquals("4K Cinematic", parsed.title)
        assertEquals(2, parsed.size)
        assertEquals(0.1f, parsed.domainMin[0], 1e-5f)
        assertEquals(0.9f, parsed.domainMax[2], 1e-5f)
    }

    @Test
    fun normalizedDimensionsSwapsWidthAndHeightFor90And270() {
        assertEquals(Pair(1080, 1920), VideoLutExporter.normalizedDimensions(90, 1920, 1080))
        assertEquals(Pair(1080, 1920), VideoLutExporter.normalizedDimensions(270, 1920, 1080))
        assertEquals(Pair(1920, 1080), VideoLutExporter.normalizedDimensions(0, 1920, 1080))
        assertEquals(Pair(1920, 1080), VideoLutExporter.normalizedDimensions(180, 1920, 1080))
    }

    @Test
    fun targetDimensionsSupports720pThrough8K() {
        for (res in VideoExportResolution.entries) {
            val (w, h) = VideoLutExporter.targetDimensions(1920, 1080, res)
            assertEquals("Height must match short side for ${res.label}", res.shortSide, h)
            assertTrue("Width must be even for ${res.label}", w % 2 == 0)
            assertTrue("Height must be even for ${res.label}", h % 2 == 0)
            assertTrue("Landscape aspect preserved for ${res.label}", w > h)
        }
    }

    @Test
    fun trilinearPixelsAppliesLutAndRespectsIntensity() {
        // 2x2x2 LUT that swaps Red and Blue channels
        val swapRB = """
            TITLE "Swap RB"
            LUT_3D_SIZE 2
            0.0 0.0 0.0
            0.0 0.0 1.0
            0.0 1.0 0.0
            0.0 1.0 1.0
            1.0 0.0 0.0
            1.0 0.0 1.0
            1.0 1.0 0.0
            1.0 1.0 1.0
        """.trimIndent()
        val lut = CubeLutParser.parse(swapRB.byteInputStream())

        val pureRed = (0xFF shl 24) or (255 shl 16)
        val zeroPixels = intArrayOf(pureRed)
        PhotoLutProcessor.applyTrilinearPixels(zeroPixels, lut, 0f)
        assertEquals(pureRed, zeroPixels[0])

        val fullPixels = intArrayOf(pureRed)
        PhotoLutProcessor.applyTrilinearPixels(fullPixels, lut, 1f)
        val outR = (fullPixels[0] ushr 16) and 0xFF
        val outG = (fullPixels[0] ushr 8) and 0xFF
        val outB = fullPixels[0] and 0xFF
        assertEquals(0, outR)
        assertEquals(0, outG)
        assertEquals(255, outB)
    }
}
