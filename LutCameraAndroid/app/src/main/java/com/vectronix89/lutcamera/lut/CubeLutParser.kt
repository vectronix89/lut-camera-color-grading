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

        var title = fallbackTitle.ifBlank { "Custom 3D LUT" }
        var lutSize: Int? = null
        var lut1DSize: Int? = null
        var domainMin = floatArrayOf(0f, 0f, 0f)
        var domainMax = floatArrayOf(1f, 1f, 1f)
        var data: FloatArray? = null
        var dataCount = 0
        var fallbackValues: ArrayList<Float>? = null

        val len = cleaned.length
        var lineStart = 0
        while (lineStart < len) {
            var lineEnd = cleaned.indexOf('\n', lineStart)
            if (lineEnd < 0) lineEnd = len
            var end = lineEnd
            if (end > lineStart && cleaned[end - 1] == '\r') end--

            // Strip inline '#' comments without allocating full substring unless needed
            var start = lineStart
            lineStart = lineEnd + 1
            while (start < end && cleaned[start] <= ' ') start++
            if (start >= end || cleaned[start] == '#') continue

            var hashIdx = -1
            for (k in start until end) {
                if (cleaned[k] == '#') {
                    hashIdx = k
                    break
                }
            }
            if (hashIdx >= 0) end = hashIdx
            while (end > start && cleaned[end - 1] <= ' ') end--
            if (start >= end) continue

            val firstChar = cleaned[start]
            val isNumericLine = (firstChar in '0'..'9') || firstChar == '-' || firstChar == '+' || firstChar == '.'
            if (isNumericLine) {
                // Fast zero-regex parsing of 3 floats per line
                var idx = start
                val rEnd = scanTokenEnd(cleaned, idx, end)
                val r = parseFloatSlice(cleaned, idx, rEnd)
                    ?: throw IllegalArgumentException("Baris RGB tidak valid: ${cleaned.substring(start, end)}")
                idx = skipSpaces(cleaned, rEnd, end)
                val gEnd = scanTokenEnd(cleaned, idx, end)
                val g = parseFloatSlice(cleaned, idx, gEnd)
                    ?: throw IllegalArgumentException("Baris RGB tidak valid: ${cleaned.substring(start, end)}")
                idx = skipSpaces(cleaned, gEnd, end)
                val bEnd = scanTokenEnd(cleaned, idx, end)
                val b = parseFloatSlice(cleaned, idx, bEnd)
                    ?: throw IllegalArgumentException("Baris RGB tidak valid: ${cleaned.substring(start, end)}")

                val cr = r.coerceIn(0f, 1f)
                val cg = g.coerceIn(0f, 1f)
                val cb = b.coerceIn(0f, 1f)
                val arr = data
                if (arr != null && dataCount + 3 <= arr.size) {
                    arr[dataCount++] = cr
                    arr[dataCount++] = cg
                    arr[dataCount++] = cb
                } else {
                    val list = fallbackValues ?: ArrayList<Float>(if (arr != null) arr.size + 1024 else 4096).also { l ->
                        if (arr != null) {
                            for (j in 0 until dataCount) l.add(arr[j])
                            data = null
                        }
                        fallbackValues = l
                    }
                    list.add(cr)
                    list.add(cg)
                    list.add(cb)
                }
                continue
            }

            val line = cleaned.substring(start, end)
            val upper = line.uppercase()
            when {
                upper.startsWith("TITLE") -> {
                    val rest = line.substring(5).trim().trim('"', '\'')
                    if (rest.isNotEmpty()) title = rest
                }
                upper.startsWith("LUT_3D_SIZE") -> {
                    val parts = line.split(WHITESPACE_REGEX)
                    require(parts.size >= 2) { "Header LUT_3D_SIZE tidak valid." }
                    val parsed = parts[1].toIntOrNull()
                        ?: throw IllegalArgumentException("Ukuran LUT_3D_SIZE tidak valid: ${parts[1]}")
                    require(parsed >= 2) { "Ukuran LUT_3D_SIZE tidak valid: $parsed" }
                    lutSize = parsed
                    if (fallbackValues == null && data == null) {
                        data = FloatArray(parsed * parsed * parsed * 3)
                    }
                }
                upper.startsWith("LUT_1D_SIZE") -> {
                    val parts = line.split(WHITESPACE_REGEX)
                    lut1DSize = parts.getOrNull(1)?.toIntOrNull()
                }
                upper.startsWith("DOMAIN_MIN") -> {
                    val parts = line.split(WHITESPACE_REGEX)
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
                    val parts = line.split(WHITESPACE_REGEX)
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
                    // Skip non-numeric metadata keywords (e.g. CREATED_BY, COPYRIGHT, LUT_3D_INPUT_RANGE)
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
        val finalArray: FloatArray = if (data != null && fallbackValues == null) {
            if (dataCount != expected) {
                throw IllegalArgumentException(
                    "Jumlah entri RGB tidak sesuai: ekspektasi $expected, ditemukan $dataCount"
                )
            }
            data!!
        } else {
            val list = fallbackValues ?: emptyList()
            when {
                list.size == expected -> FloatArray(expected) { list[it] }
                lut1DSize != null && list.size == lut1DSize * 3 + expected -> {
                    val offset = lut1DSize * 3
                    FloatArray(expected) { list[offset + it] }
                }
                else -> throw IllegalArgumentException(
                    "Jumlah entri RGB tidak sesuai: ekspektasi $expected, ditemukan ${list.size}"
                )
            }
        }

        val buffer = ByteBuffer.allocateDirect(finalArray.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        buffer.put(finalArray)
        buffer.position(0)

        return CubeLutData(
            title = title,
            size = size,
            rgbBuffer = buffer,
            domainMin = domainMin,
            domainMax = domainMax
        )
    }

    private val WHITESPACE_REGEX = Regex("\\s+")

    private fun scanTokenEnd(s: String, start: Int, limit: Int): Int {
        var i = start
        while (i < limit && s[i] > ' ') i++
        return i
    }

    private fun skipSpaces(s: String, start: Int, limit: Int): Int {
        var i = start
        while (i < limit && s[i] <= ' ') i++
        return i
    }

    private fun parseFloatSlice(s: String, start: Int, end: Int): Float? {
        if (start >= end) return null
        return s.substring(start, end).toFloatOrNull()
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
