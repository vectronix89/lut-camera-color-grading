package com.vectronix89.lutcamera.lut

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.charset.Charset

data class CubeLutData(
    val title: String,
    val size: Int,
    val rgbBuffer: FloatBuffer,
    val domainMin: FloatArray = floatArrayOf(0f, 0f, 0f),
    val domainMax: FloatArray = floatArrayOf(1f, 1f, 1f)
) {
    val rgbArray: FloatArray by lazy {
        val arr = FloatArray(rgbBuffer.capacity())
        val dup = rgbBuffer.duplicate()
        dup.position(0)
        dup.get(arr)
        arr
    }
}

object CubeLutParser {
    fun parse(inputStream: InputStream, fallbackTitle: String = "Custom 3D LUT"): CubeLutData {
        val bytes = inputStream.readBytes()
        if (bytes.isEmpty()) {
            throw IllegalArgumentException("File .cube kosong.")
        }
        val text = decodeText(bytes)
        return parseText(text, fallbackTitle)
    }

    fun parseText(rawText: String, fallbackTitle: String = "Custom 3D LUT"): CubeLutData {
        val cleaned = if (rawText.startsWith("\uFEFF")) rawText.substring(1) else rawText
        val lines = cleaned.lineSequence()

        var title = fallbackTitle.ifBlank { "Custom 3D LUT" }
        var lutSize: Int? = null
        var lut1DSize: Int? = null
        var domainMin = floatArrayOf(0f, 0f, 0f)
        var domainMax = floatArrayOf(1f, 1f, 1f)
        val values = ArrayList<Float>()

        for (rawLine in lines) {
            val hashIdx = rawLine.indexOf('#')
            val withoutComment = if (hashIdx >= 0) rawLine.substring(0, hashIdx) else rawLine
            val line = withoutComment.trim()
            if (line.isEmpty()) continue

            val upper = line.uppercase()
            when {
                upper.startsWith("TITLE") -> {
                    val rest = line.substring(5).trim().trim('"', '\'')
                    if (rest.isNotEmpty()) title = rest
                }
                upper.startsWith("LUT_3D_SIZE") -> {
                    val parts = line.split(Regex("\\s+"))
                    require(parts.size >= 2) { "Header LUT_3D_SIZE tidak valid." }
                    val parsed = parts[1].toIntOrNull()
                        ?: throw IllegalArgumentException("Ukuran LUT_3D_SIZE tidak valid: ${parts[1]}")
                    require(parsed >= 2) { "Ukuran LUT_3D_SIZE tidak valid: $parsed" }
                    lutSize = parsed
                    values.ensureCapacity(parsed * parsed * parsed * 3)
                }
                upper.startsWith("LUT_1D_SIZE") -> {
                    val parts = line.split(Regex("\\s+"))
                    lut1DSize = parts.getOrNull(1)?.toIntOrNull()
                }
                upper.startsWith("DOMAIN_MIN") -> {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 4) {
                        val x = parts[1].toFloatOrNull()
                        val y = parts[2].toFloatOrNull()
                        val z = parts[3].toFloatOrNull()
                        if (x != null && y != null && z != null) {
                            domainMin = floatArrayOf(x, y, z)
                        }
                    }
                }
                upper.startsWith("DOMAIN_MAX") -> {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 4) {
                        val x = parts[1].toFloatOrNull()
                        val y = parts[2].toFloatOrNull()
                        val z = parts[3].toFloatOrNull()
                        if (x != null && y != null && z != null) {
                            domainMax = floatArrayOf(x, y, z)
                        }
                    }
                }
                else -> {
                    val parts = line.split(Regex("\\s+"))
                    val first = parts.firstOrNull()?.toFloatOrNull()
                    // Skip non-numeric metadata keywords (e.g. CREATED_BY, COPYRIGHT, LUT_3D_INPUT_RANGE)
                    if (first == null) continue
                    require(parts.size >= 3) { "Baris RGB tidak valid: $line" }
                    val r = parts[0].toFloatOrNull() ?: throw IllegalArgumentException("Baris RGB tidak valid: $line")
                    val g = parts[1].toFloatOrNull() ?: throw IllegalArgumentException("Baris RGB tidak valid: $line")
                    val b = parts[2].toFloatOrNull() ?: throw IllegalArgumentException("Baris RGB tidak valid: $line")
                    values.add(r.coerceIn(0f, 1f))
                    values.add(g.coerceIn(0f, 1f))
                    values.add(b.coerceIn(0f, 1f))
                }
            }
        }

        val size = lutSize ?: run {
            val s1d = lut1DSize
            if (s1d != null) {
                throw IllegalArgumentException("File ini adalah 1D LUT (LUT_1D_SIZE $s1d). Aplikasi membutuhkan 3D LUT (.cube).")
            }
            throw IllegalArgumentException("Header LUT_3D_SIZE tidak ditemukan.")
        }

        val expected = size * size * size * 3
        val finalValues = when {
            values.size == expected -> values
            lut1DSize != null && values.size == lut1DSize * 3 + expected -> {
                values.subList(lut1DSize * 3, values.size)
            }
            else -> throw IllegalArgumentException(
                "Jumlah entri RGB tidak sesuai: ekspektasi $expected, ditemukan ${values.size}"
            )
        }

        val buffer = ByteBuffer.allocateDirect(finalValues.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        for (v in finalValues) {
            buffer.put(v)
        }
        buffer.position(0)

        return CubeLutData(
            title = title,
            size = size,
            rgbBuffer = buffer,
            domainMin = domainMin,
            domainMax = domainMax
        )
    }

    private fun decodeText(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFF && b1 == 0xFE) return String(bytes, Charsets.UTF_16LE)
            if (b0 == 0xFE && b1 == 0xFF) return String(bytes, Charsets.UTF_16BE)
        }
        // Validate strict UTF-8 first, fallback to Windows-1252 / ISO-8859-1 for commercial .cube files
        return try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) {
            try {
                String(bytes, Charset.forName("windows-1252"))
            } catch (_: Exception) {
                String(bytes, Charsets.ISO_8859_1)
            }
        }
    }
}
