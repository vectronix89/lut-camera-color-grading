package com.vectronix89.lutcamera.rendering

import android.graphics.Bitmap
import android.graphics.Color
import com.vectronix89.lutcamera.lut.CubeLutData
import kotlin.math.floor

object PhotoLutProcessor {
    fun applyTrilinear(source: Bitmap, lut: CubeLutData?, intensity: Float): Bitmap {
        if (lut == null || intensity <= 0.001f) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        val n = lut.size
        val maxIdx = (n - 1).toFloat()
        val buf = lut.rgbBuffer
        val mixAmt = intensity.coerceIn(0f, 1f)

        fun sampleCube(ri: Int, gi: Int, bi: Int): Triple<Float, Float, Float> {
            val idx = ((bi * n + gi) * n + ri) * 3
            return Triple(buf.get(idx), buf.get(idx + 1), buf.get(idx + 2))
        }

        for (i in pixels.indices) {
            val px = pixels[i]
            val a = Color.alpha(px)
            val r = Color.red(px) / 255f
            val g = Color.green(px) / 255f
            val b = Color.blue(px) / 255f

            val rx = r * maxIdx
            val gx = g * maxIdx
            val bx = b * maxIdx

            val r0 = floor(rx).toInt().coerceIn(0, n - 1)
            val g0 = floor(gx).toInt().coerceIn(0, n - 1)
            val b0 = floor(bx).toInt().coerceIn(0, n - 1)
            val r1 = (r0 + 1).coerceAtMost(n - 1)
            val g1 = (g0 + 1).coerceAtMost(n - 1)
            val b1 = (b0 + 1).coerceAtMost(n - 1)

            val fr = rx - r0
            val fg = gx - g0
            val fb = bx - b0

            val c000 = sampleCube(r0, g0, b0)
            val c100 = sampleCube(r1, g0, b0)
            val c010 = sampleCube(r0, g1, b0)
            val c110 = sampleCube(r1, g1, b0)
            val c001 = sampleCube(r0, g0, b1)
            val c101 = sampleCube(r1, g0, b1)
            val c011 = sampleCube(r0, g1, b1)
            val c111 = sampleCube(r1, g1, b1)

            fun lerp(v0: Float, v1: Float, t: Float) = v0 + (v1 - v0) * t

            val r00 = lerp(c000.first, c100.first, fr)
            val r10 = lerp(c010.first, c110.first, fr)
            val r01 = lerp(c001.first, c101.first, fr)
            val r11 = lerp(c011.first, c111.first, fr)
            val rLut = lerp(lerp(r00, r10, fg), lerp(r01, r11, fg), fb)

            val g00 = lerp(c000.second, c100.second, fr)
            val g10 = lerp(c010.second, c110.second, fr)
            val g01 = lerp(c001.second, c101.second, fr)
            val g11 = lerp(c011.second, c111.second, fr)
            val gLut = lerp(lerp(g00, g10, fg), lerp(g01, g11, fg), fb)

            val b00 = lerp(c000.third, c100.third, fr)
            val b10 = lerp(c010.third, c110.third, fr)
            val b01 = lerp(c001.third, c101.third, fr)
            val b11 = lerp(c011.third, c111.third, fr)
            val bLut = lerp(lerp(b00, b10, fg), lerp(b01, b11, fg), fb)

            val outR = (lerp(r, rLut, mixAmt) * 255f).toInt().coerceIn(0, 255)
            val outG = (lerp(g, gLut, mixAmt) * 255f).toInt().coerceIn(0, 255)
            val outB = (lerp(b, bLut, mixAmt) * 255f).toInt().coerceIn(0, 255)
            pixels[i] = Color.argb(a, outR, outG, outB)
        }

        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }
}
