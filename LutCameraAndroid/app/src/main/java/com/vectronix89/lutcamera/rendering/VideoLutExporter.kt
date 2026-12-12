package com.vectronix89.lutcamera.rendering

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.vectronix89.lutcamera.lut.CubeLutData
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

object VideoLutExporter {
    fun normalizedDimensions(rotationDegrees: Int, width: Int, height: Int): Pair<Int, Int> {
        val norm = ((rotationDegrees % 360) + 360) % 360
        return if (norm == 90 || norm == 270) {
            Pair(height.coerceAtLeast(2), width.coerceAtLeast(2))
        } else {
            Pair(width.coerceAtLeast(2), height.coerceAtLeast(2))
        }
    }

    fun readRotationDegrees(context: Context, uri: Uri): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        } catch (_: Exception) {
            0
        } finally {
            retriever.release()
        }
    }

    /**
     * Extracts frames via MediaExtractor/MediaMetadataRetriever, applies trilinear 3D LUT,
     * encodes H.264 via MediaCodec + MediaMuxer, and saves to Movies/LutCamera.
     */
    fun exportGradedVideoToGallery(
        context: Context,
        sourceUri: Uri,
        lut: CubeLutData?,
        intensity: Float,
        onProgress: (Float) -> Unit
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

            val (outW, outH) = normalizedDimensions(rotation, rawW, rawH)
            val evenW = if (outW % 2 == 0) outW else outW - 1
            val evenH = if (outH % 2 == 0) outH else outH - 1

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

            val outFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, evenW, evenH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, 24)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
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

            for (frameIdx in 0 until totalFrames) {
                val ptsUs = frameIdx * frameIntervalUs
                val rawFrame = retriever.getFrameAtTime(ptsUs, MediaMetadataRetriever.OPTION_CLOSEST) ?: continue
                val scaled = Bitmap.createScaledBitmap(rawFrame, evenW, evenH, true)
                if (scaled !== rawFrame) rawFrame.recycle()

                val graded = PhotoLutProcessor.applyTrilinear(scaled, lut, intensity)
                if (graded !== scaled) scaled.recycle()

                val yuvBytes = rgbaBitmapToNv12(graded, evenW, evenH)
                graded.recycle()

                val inputBufferId = encoder.dequeueInputBuffer(10_000L)
                if (inputBufferId >= 0) {
                    val inputBuf: ByteBuffer? = encoder.getInputBuffer(inputBufferId)
                    inputBuf?.clear()
                    val copyLen = minOf(yuvBytes.size, inputBuf?.remaining() ?: 0)
                    inputBuf?.put(yuvBytes, 0, copyLen)
                    encoder.queueInputBuffer(inputBufferId, 0, copyLen, ptsUs, 0)
                }

                drainEncoder(encoder, muxer, bufferInfo, endOfStream = false, currentTrack = muxerTrackIndex) { track, started ->
                    muxerTrackIndex = track
                    muxerStarted = started
                }

                onProgress(((frameIdx + 1).toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f))
            }

            val eosInputId = encoder.dequeueInputBuffer(10_000L)
            if (eosInputId >= 0) {
                encoder.queueInputBuffer(
                    eosInputId,
                    0,
                    0,
                    totalFrames * frameIntervalUs,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                )
            }

            drainEncoder(encoder, muxer, bufferInfo, endOfStream = true, currentTrack = muxerTrackIndex) { track, started ->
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

            saveVideoFileToMovies(context, tempFile)
        } catch (_: Exception) {
            false
        } finally {
            try { muxer?.release() } catch (_: Exception) {}
            try { encoder?.release() } catch (_: Exception) {}
            retriever.release()
            extractor.release()
            tempFile.delete()
        }
    }

    private fun drainEncoder(
        encoder: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        currentTrack: Int,
        onMuxerState: (Int, Boolean) -> Unit
    ) {
        var track = currentTrack
        var started = track >= 0
        while (true) {
            val outIndex = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
            if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream) break
            } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(encoder.outputFormat)
                muxer.start()
                started = true
                onMuxerState(track, started)
            } else if (outIndex >= 0) {
                val encodedData = encoder.getOutputBuffer(outIndex)
                if (encodedData != null && bufferInfo.size > 0 && started) {
                    encodedData.position(bufferInfo.offset)
                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                    muxer.writeSampleData(track, encodedData, bufferInfo)
                }
                encoder.releaseOutputBuffer(outIndex, false)
                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    break
                }
            }
        }
    }

    private fun rgbaBitmapToNv12(bitmap: Bitmap, width: Int, height: Int): ByteArray {
        val argb = IntArray(width * height)
        bitmap.getPixels(argb, 0, width, 0, 0, width, height)
        val ySize = width * height
        val out = ByteArray(ySize + ySize / 2)
        var yIndex = 0
        var uvIndex = ySize

        for (j in 0 until height) {
            for (i in 0 until width) {
                val c = argb[j * width + i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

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

    private fun saveVideoFileToMovies(context: Context, file: File): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "LUT_VIDEO_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/LutCamera")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                FileOutputStream(file).use { input ->
                    input.channel.transferTo(0, file.length(), out as? FileOutputStream ?: return@use)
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
