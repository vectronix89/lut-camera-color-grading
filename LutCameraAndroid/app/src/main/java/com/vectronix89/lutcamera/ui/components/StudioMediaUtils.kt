package com.vectronix89.lutcamera.ui.components

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

fun formatTimecode(seconds: Double): String {
    val clamped = seconds.coerceAtLeast(0.0).toInt()
    val mins = clamped / 60
    val secs = clamped % 60
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

fun resolveFileName(context: Context, uri: Uri): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) {
                val name = cursor.getString(idx)
                if (!name.isNullOrBlank()) return name
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "Custom LUT"
}

fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
    val longest = max(bitmap.width, bitmap.height)
    if (longest <= maxDim) return bitmap
    val ratio = maxDim.toFloat() / longest.toFloat()
    val targetW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
    val targetH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
}

fun decodeSampledBitmap(context: Context, uri: Uri, maxDim: Int = 2048): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > maxDim * 2) {
        sampleSize *= 2
    }

    val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, decodeOpts)
    } ?: return null

    val scaled = scaleDownIfNeeded(raw, maxDim)
    if (scaled !== raw) raw.recycle()
    return scaled
}

fun saveBitmapToGallery(context: Context, bitmap: Bitmap): Boolean {
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "LUT_Camera_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LUTCamera")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return false
        context.contentResolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
        } ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            context.contentResolver.update(uri, done, null, null)
        }
        true
    } catch (_: Exception) {
        false
    }
}

fun openGalleryApp(context: Context) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        type = "image/*"
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        val fallback = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_APP_GALLERY)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }
    }
}

fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

fun createCalibrationBitmap(): Bitmap {
    val width = 960
    val height = 640
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    // Cinema sky-to-amber studio gradient background
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f,
            0f,
            width.toFloat(),
            height.toFloat(),
            intArrayOf(
                AndroidColor.rgb(22, 42, 68),
                AndroidColor.rgb(54, 96, 118),
                AndroidColor.rgb(206, 152, 92),
                AndroidColor.rgb(154, 72, 54)
            ),
            null,
            Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

    // Color checker swatches (skin, foliage, sky, cinema primaries)
    val swatches = intArrayOf(
        AndroidColor.rgb(115, 82, 68),
        AndroidColor.rgb(194, 150, 130),
        AndroidColor.rgb(98, 122, 157),
        AndroidColor.rgb(87, 108, 67),
        AndroidColor.rgb(133, 128, 177),
        AndroidColor.rgb(103, 189, 170),
        AndroidColor.rgb(214, 126, 44),
        AndroidColor.rgb(80, 91, 166),
        AndroidColor.rgb(193, 90, 99),
        AndroidColor.rgb(94, 60, 108),
        AndroidColor.rgb(157, 188, 64),
        AndroidColor.rgb(224, 163, 46)
    )

    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val pad = 48f
    val gap = 14f
    val cols = 6
    val cardW = (width - pad * 2 - gap * (cols - 1)) / cols
    val cardH = 112f

    for (idx in swatches.indices) {
        val col = idx % cols
        val row = idx / cols
        val left = pad + col * (cardW + gap)
        val top = 96f + row * (cardH + gap)
        paint.color = swatches[idx]
        canvas.drawRoundRect(left, top, left + cardW, top + cardH, 12f, 12f, paint)
    }

    // Neutral exposure ramp across the bottom
    val steps = 8
    val rampW = (width - pad * 2) / steps
    val rampTop = 410f
    val rampBottom = 556f
    for (s in 0 until steps) {
        val v = ((s.toFloat() / (steps - 1)) * 240f + 8f).roundToInt().coerceIn(0, 255)
        paint.color = AndroidColor.rgb(v, v, v)
        canvas.drawRect(pad + s * rampW, rampTop, pad + (s + 1) * rampW, rampBottom, paint)
    }

    return bmp
}

fun extractScaledFrame(
    retriever: MediaMetadataRetriever,
    timeUs: Long,
    maxDim: Int,
    fastSync: Boolean
): Bitmap? {
    val option = if (fastSync) {
        MediaMetadataRetriever.OPTION_CLOSEST_SYNC
    } else {
        MediaMetadataRetriever.OPTION_CLOSEST
    }
    return try {
        val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            retriever.getScaledFrameAtTime(timeUs, option, maxDim, maxDim)
        } else {
            retriever.getFrameAtTime(timeUs, option)?.let { scaleDownIfNeeded(it, maxDim) }
        }
        frame ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?.let { scaleDownIfNeeded(it, maxDim) }
    } catch (_: Exception) {
        null
    }
}

fun extractVideoFrameAtTimeUs(
    context: Context,
    uri: Uri,
    timeUs: Long,
    maxDim: Int = 960,
    fastSync: Boolean = true
): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        extractScaledFrame(retriever, timeUs.coerceAtLeast(0L), maxDim, fastSync)
    } catch (_: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

fun readVideoDurationSeconds(context: Context, uri: Uri): Double {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        (ms / 1000.0).coerceAtLeast(0.1)
    } catch (_: Exception) {
        0.1
    } finally {
        runCatching { retriever.release() }
    }
}

fun deleteQuietly(file: File?) {
    if (file != null && file.exists()) {
        runCatching { file.delete() }
    }
}
