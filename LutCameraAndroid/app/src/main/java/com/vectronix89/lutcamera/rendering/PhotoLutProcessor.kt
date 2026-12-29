package com.vectronix89.lutcamera.rendering

import android.graphics.Bitmap
import com.vectronix89.lutcamera.lut.CubeLutData

object PhotoLutProcessor {
    /**
     * Zero-allocation trilinear 3D LUT processor supporting custom DOMAIN_MIN/DOMAIN_MAX.
     */
    fun applyTrilinear(source: Bitmap, lut: CubeLutData?, intensity: Float): Bitmap {
        if (lut == null || intensity <= 0.001f) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        applyTrilinearPixels(pixels, lut, intensity)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }

    /**
     * In-place ARGB pixel trilinear LUT grading (also directly testable on JVM without Android Bitmap).
     */
    fun applyTrilinearPixels(pixels: IntArray, lut: CubeLutData?, intensity: Float) {
        if (lut == null || intensity <= 0.001f) return

        val n = lut.size
        val nMinus1 = n - 1
        val maxIdx = nMinus1.toFloat()
        val strideG = n
        val strideB = n * n
        val table = lut.rgbArray
        val mixAmt = intensity.coerceIn(0f, 1f)
        val invMix = 1f - mixAmt

        val minR = lut.domainMin[0]
        val minG = lut.domainMin[1]
        val minB = lut.domainMin[2]
        val invSpanR = 1f / (lut.domainMax[0] - minR).coerceAtLeast(1e-5f)
        val invSpanG = 1f / (lut.domainMax[1] - minG).coerceAtLeast(1e-5f)
        val invSpanB = 1f / (lut.domainMax[2] - minB).coerceAtLeast(1e-5f)
        val inv255 = 1f / 255f

        for (i in pixels.indices) {
            val px = pixels[i]
            val a = px and (0xFF shl 24)
            val r = ((px ushr 16) and 0xFF) * inv255
            val g = ((px ushr 8) and 0xFF) * inv255
            val b = (px and 0xFF) * inv255

            val nr = ((r - minR) * invSpanR).coerceIn(0f, 1f)
            val ng = ((g - minG) * invSpanG).coerceIn(0f, 1f)
            val nb = ((b - minB) * invSpanB).coerceIn(0f, 1f)

            val rx = nr * maxIdx
            val gx = ng * maxIdx
            val bx = nb * maxIdx

            val r0 = rx.toInt().coerceIn(0, nMinus1)
            val g0 = gx.toInt().coerceIn(0, nMinus1)
            val b0 = bx.toInt().coerceIn(0, nMinus1)
            val r1 = if (r0 < nMinus1) r0 + 1 else nMinus1
            val g1 = if (g0 < nMinus1) g0 + 1 else nMinus1
            val b1 = if (b0 < nMinus1) b0 + 1 else nMinus1

            val fr = rx - r0
            val fg = gx - g0
            val fb = bx - b0

            val b0Offset = b0 * strideB
            val b1Offset = b1 * strideB
            val g0Offset = g0 * strideG
            val g1Offset = g1 * strideG

            val i000 = (b0Offset + g0Offset + r0) * 3
            val i100 = (b0Offset + g0Offset + r1) * 3
            val i010 = (b0Offset + g1Offset + r0) * 3
            val i110 = (b0Offset + g1Offset + r1) * 3
            val i001 = (b1Offset + g0Offset + r0) * 3
            val i101 = (b1Offset + g0Offset + r1) * 3
            val i011 = (b1Offset + g1Offset + r0) * 3
            val i111 = (b1Offset + g1Offset + r1) * 3

            val r00 = table[i000] + (table[i100] - table[i000]) * fr
            val r10 = table[i010] + (table[i110] - table[i010]) * fr
            val r01 = table[i001] + (table[i101] - table[i001]) * fr
            val r11 = table[i011] + (table[i111] - table[i011]) * fr
            val rLut = (r00 + (r10 - r00) * fg).let { low -> low + ((r01 + (r11 - r01) * fg) - low) * fb }

            val g00 = table[i000 + 1] + (table[i100 + 1] - table[i000 + 1]) * fr
            val g10 = table[i010 + 1] + (table[i110 + 1] - table[i010 + 1]) * fr
            val g01 = table[i001 + 1] + (table[i101 + 1] - table[i001 + 1]) * fr
            val g11 = table[i011 + 1] + (table[i111 + 1] - table[i011 + 1]) * fr
            val gLut = (g00 + (g10 - g00) * fg).let { low -> low + ((g01 + (g11 - g01) * fg) - low) * fb }

            val b00 = table[i000 + 2] + (table[i100 + 2] - table[i000 + 2]) * fr
            val b10 = table[i010 + 2] + (table[i110 + 2] - table[i010 + 2]) * fr
            val b01 = table[i001 + 2] + (table[i101 + 2] - table[i001 + 2]) * fr
            val b11 = table[i011 + 2] + (table[i111 + 2] - table[i011 + 2]) * fr
            val bLut = (b00 + (b10 - b00) * fg).let { low -> low + ((b01 + (b11 - b01) * fg) - low) * fb }

            val outR = ((r * invMix + rLut * mixAmt) * 255f + 0.5f).toInt().coerceIn(0, 255)
            val outG = ((g * invMix + gLut * mixAmt) * 255f + 0.5f).toInt().coerceIn(0, 255)
            val outB = ((b * invMix + bLut * mixAmt) * 255f + 0.5f).toInt().coerceIn(0, 255)
            pixels[i] = a or (outR shl 16) or (outG shl 8) or outB
        }
    }
}
