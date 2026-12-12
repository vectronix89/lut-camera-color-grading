package com.vectronix89.lutcamera.lut

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

data class CubeLutData(
    val title: String,
    val size: Int,
    val rgbBuffer: FloatBuffer
)

object CubeLutParser {
    fun parse(inputStream: InputStream): CubeLutData {
        val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8))
        var title = "Custom 3D LUT"
        var lutSize: Int? = null
        val values = ArrayList<Float>()

        reader.forEachLine { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachLine
            when {
                line.startsWith("TITLE") -> {
                    title = line.removePrefix("TITLE").trim().trim('"')
                }
                line.startsWith("LUT_3D_SIZE") -> {
                    val parts = line.split(Regex("\\s+"))
                    require(parts.size == 2) { "Header LUT_3D_SIZE tidak valid." }
                    lutSize = parts[1].toInt()
                }
                line.startsWith("DOMAIN_MIN") || line.startsWith("DOMAIN_MAX") -> Unit
                else -> {
                    val parts = line.split(Regex("\\s+"))
                    require(parts.size == 3) { "Baris RGB tidak valid: $line" }
                    values.add(parts[0].toFloat().coerceIn(0f, 1f))
                    values.add(parts[1].toFloat().coerceIn(0f, 1f))
                    values.add(parts[2].toFloat().coerceIn(0f, 1f))
                }
            }
        }

        val size = lutSize ?: throw IllegalArgumentException("Header LUT_3D_SIZE tidak ditemukan.")
        val expected = size * size * size * 3
        require(values.size == expected) {
            "Jumlah entri RGB tidak sesuai: ekspektasi $expected, ditemukan ${values.size}"
        }

        val buffer = ByteBuffer.allocateDirect(values.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        values.forEach { buffer.put(it) }
        buffer.position(0)

        return CubeLutData(title = title, size = size, rgbBuffer = buffer)
    }
}
