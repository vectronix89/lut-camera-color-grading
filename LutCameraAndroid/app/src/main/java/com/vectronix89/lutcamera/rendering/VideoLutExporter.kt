package com.vectronix89.lutcamera.rendering

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.vectronix89.lutcamera.lut.CubeLutData
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer

enum class VideoExportResolution(
    val label: String,
    val shortSide: Int,
    val bitRate: Int
) {
    RES_720P("720p", 720, 5_000_000),
    RES_1080P("1080p", 1080, 10_000_000),
    RES_2K("2K (1440p)", 1440, 20_000_000),
    RES_4K("4K (2160p)", 2160, 45_000_000),
    RES_8K("8K (4320p)", 4320, 95_000_000)
}

object VideoLutExporter {
    fun normalizedDimensions(rotationDegrees: Int, width: Int, height: Int): Pair<Int, Int> {
        val norm = ((rotationDegrees % 360) + 360) % 360
        return if (norm == 90 || norm == 270) {
            Pair(height.coerceAtLeast(2), width.coerceAtLeast(2))
        } else {
            Pair(width.coerceAtLeast(2), height.coerceAtLeast(2))
        }
    }

    fun targetDimensions(
        baseWidth: Int,
        baseHeight: Int,
        resolution: VideoExportResolution
    ): Pair<Int, Int> {
        val w = baseWidth.coerceAtLeast(2)
        val h = baseHeight.coerceAtLeast(2)
        val targetShort = resolution.shortSide.coerceAtLeast(2)
        val (scaledW, scaledH) = if (w <= h) {
            val ratio = targetShort.toDouble() / w.toDouble()
            Pair(targetShort, (h * ratio).toInt().coerceAtLeast(2))
        } else {
            val ratio = targetShort.toDouble() / h.toDouble()
            Pair((w * ratio).toInt().coerceAtLeast(2), targetShort)
        }
        val evenW = if (scaledW % 2 == 0) scaledW else scaledW - 1
        val evenH = if (scaledH % 2 == 0) scaledH else scaledH - 1
        return Pair(evenW.coerceAtLeast(2), evenH.coerceAtLeast(2))
    }

    private fun isEncoderSupported(mimeType: String, width: Int, height: Int): Boolean {
        val codecList = MediaCodecList(MediaCodecList.ALL_CODECS)
        return codecList.codecInfos.any { info ->
            if (!info.isEncoder) return@any false
            try {
                val caps = info.getCapabilitiesForType(mimeType)
                caps.videoCapabilities?.isSizeSupported(width, height) == true
            } catch (_: IllegalArgumentException) {
                false
            }
        }
    }

    fun exportGradedVideoToGallery(
        context: Context,
        sourceUri: Uri,
        lut: CubeLutData?,
        intensity: Float,
        resolution: VideoExportResolution = VideoExportResolution.RES_1080P,
        onProgress: (Float) -> Unit = {}
    ): Boolean {
        val tempFile = File(context.cacheDir, "lut_export_${System.currentTimeMillis()}.mp4")
        val retriever = MediaMetadataRetriever()
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var encoder: MediaCodec? = null

        return try {
            retriever.setDataSource(context, sourceUri)
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1280
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 720
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(1000L) ?: 1000L

            val (normW, normH) = normalizedDimensions(rotation, rawW, rawH)
            val (evenW, evenH) = targetDimensions(normW, normH, resolution)
            val mimeType = MediaFormat.MIMETYPE_VIDEO_AVC
            if (!isEncoderSupported(mimeType, evenW, evenH)) {
                return false
            }

            extractor.setDataSource(context, sourceUri, null)
            var videoTrackIndex = -1
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    videoTrackIndex = i
                    break
                }
            }
            if (videoTrackIndex < 0) return false

            val outFormat = MediaFormat.createVideoFormat(mimeType, evenW, evenH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, resolution.bitRate)
                setInteger(MediaFormat.KEY_FRAME_RATE, 24)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            encoder = MediaCodec.createEncoderByType(mimeType).apply {
                configure(outFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var muxerTrackIndex = -1
            var muxerStarted = false

            val fps = 24
            val frameIntervalUs = 1_000_000L / fps
            val totalFrames = ((durationMs / 1000.0) * fps).toInt().coerceAtLeast(1)
            val bufferInfo = MediaCodec.BufferInfo()
            var lastReportedPct = -1

            for (frameIdx in 0 until totalFrames) {
                val ptsUs = frameIdx * frameIntervalUs
                val rawFrame = retriever.getFrameAtTime(ptsUs, MediaMetadataRetriever.OPTION_CLOSEST) ?: continue
                val scaled = Bitmap.createScaledBitmap(rawFrame, evenW, evenH, true)
                if (scaled !== rawFrame) rawFrame.recycle()
                val graded = PhotoLutProcessor.applyTrilinear(scaled, lut, intensity)
                if (graded !== scaled) scaled.recycle()
                val inputBufferId = encoder.dequeueInputBuffer(10_000L)
                if (inputBufferId >= 0) {
                    val inputImage = encoder.getInputImage(inputBufferId)
                    if (inputImage != null) {
                        fillImageFromBitmap(graded, inputImage)
                        val frameSize = evenW * evenH * 3 / 2
                        encoder.queueInputBuffer(inputBufferId, 0, frameSize, ptsUs, 0)
                    } else {
                        val yuvBytes = rgbaBitmapToNv12(graded, evenW, evenH)
                        val inputBuf: ByteBuffer? = encoder.getInputBuffer(inputBufferId)
                        inputBuf?.clear()
                        val copyLen = minOf(yuvBytes.size, inputBuf?.remaining() ?: 0)
                        inputBuf?.put(yuvBytes, 0, copyLen)
                        encoder.queueInputBuffer(inputBufferId, 0, copyLen, ptsUs, 0)
                    }
                }
                graded.recycle()

                drainEncoder(encoder, muxer, bufferInfo, endOfStream = false, currentTrack = muxerTrackIndex, started = muxerStarted) { track, started ->
                    muxerTrackIndex = track
                    muxerStarted = started
                }

                val pct = (frameIdx + 1).toFloat() / totalFrames.toFloat().coerceAtLeast(1f)
                val whole = (pct * 100f).toInt()
                if (whole != lastReportedPct) {
                    lastReportedPct = whole
                    onProgress(pct)
                }
            }

            val eosBufferId = encoder.dequeueInputBuffer(10_000L)
            if (eosBufferId >= 0) {
                val endPtsUs = totalFrames * frameIntervalUs
                encoder.queueInputBuffer(eosBufferId, 0, 0, endPtsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }

            drainEncoder(encoder, muxer, bufferInfo, endOfStream = true, currentTrack = muxerTrackIndex, started = muxerStarted) { track, started ->
                muxerTrackIndex = track
                muxerStarted = started
            }

            if (muxerStarted) {
                muxer.stop()
            }
            muxer.release()
            muxer = null

            encoder.stop()
            encoder.release()
            encoder = null

            saveMp4ToGallery(context, tempFile, resolution)
        } catch (_: Exception) {
            false
        } finally {
            try {
                encoder?.stop()
                encoder?.release()
            } catch (_: Exception) {}
            try {
                muxer?.release()
            } catch (_: Exception) {}
            retriever.release()
            extractor.release()
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    private fun drainEncoder(
        encoder: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        currentTrack: Int,
        started: Boolean,
        onStateChanged: (Int, Boolean) -> Unit
    ) {
        var track = currentTrack
        var isStarted = started
        while (true) {
            val outIndex = encoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (isStarted) throw IllegalStateException("Format berubah setelah muxer dimulai")
                    track = muxer.addTrack(encoder.outputFormat)
                    muxer.start()
                    isStarted = true
                    onStateChanged(track, isStarted)
                }
                outIndex >= 0 -> {
                    val encodedData = encoder.getOutputBuffer(outIndex) ?: continue
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                        bufferInfo.size = 0
                    }
                    if (bufferInfo.size > 0 && isStarted && track >= 0) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(track, encodedData, bufferInfo)
                    }
                    encoder.releaseOutputBuffer(outIndex, false)
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        break
                    }
                }
            }
        }
    }

    private fun fillImageFromBitmap(bitmap: Bitmap, image: android.media.Image) {
        val width = bitmap.width
        val height = bitmap.height
        val argb = IntArray(width * height)
        bitmap.getPixels(argb, 0, width, 0, 0, width, height)

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        for (j in 0 until height) {
            for (i in 0 until width) {
                val c = argb[j * width + i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

                val yVal = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                val yPos = j * yRowStride + i * yPixelStride
                if (yPos < yBuf.capacity()) {
                    yBuf.put(yPos, yVal.coerceIn(0, 255).toByte())
                }

                if ((j and 1) == 0 && (i and 1) == 0) {
                    val uVal = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val vVal = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    val uvRow = j shr 1
                    val uvCol = i shr 1
                    val uPos = uvRow * uRowStride + uvCol * uPixelStride
                    val vPos = uvRow * vRowStride + uvCol * vPixelStride
                    if (uPos < uBuf.capacity()) {
                        uBuf.put(uPos, uVal.coerceIn(0, 255).toByte())
                    }
                    if (vPos < vBuf.capacity()) {
                        vBuf.put(vPos, vVal.coerceIn(0, 255).toByte())
                    }
                }
            }
        }
    }

    private fun rgbaBitmapToNv12(bitmap: Bitmap, width: Int, height: Int): ByteArray {
        val argb = IntArray(width * height)
        bitmap.getPixels(argb, 0, width, 0, 0, width, height)
        val ySize = width * height
        val uvSize = ySize / 2
        val out = ByteArray(ySize + uvSize)
        var yIndex = 0
        var uvIndex = ySize

        for (j in 0 until height) {
            for (i in 0 until width) {
                val pixel = argb[j * width + i]
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF

                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                out[yIndex++] = y.coerceIn(0, 255).toByte()

                if (j % 2 == 0 && i % 2 == 0 && uvIndex + 1 < out.size) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    out[uvIndex++] = u.coerceIn(0, 255).toByte()
                    out[uvIndex++] = v.coerceIn(0, 255).toByte()
                }
            }
        }
        return out
    }

    fun writeImageFromBitmap(bitmap: Bitmap, image: android.media.Image) {
        fillImageFromBitmap(bitmap, image)
    }

    fun convertRgbaBitmapToNv12(bitmap: Bitmap, width: Int, height: Int): ByteArray {
        return rgbaBitmapToNv12(bitmap, width, height)
    }

    fun saveMp4FileToGallery(
        context: Context,
        sourceFile: File,
        resolution: VideoExportResolution
    ): Boolean {
        return saveMp4ToGallery(context, sourceFile, resolution)
    }

    private fun saveMp4ToGallery(
        context: Context,
        sourceFile: File,
        resolution: VideoExportResolution
    ): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "LUT_${resolution.label.replace(" ", "_")}_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/LutCamera")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } catch (_: Exception) {
            false
        }
    }
}
