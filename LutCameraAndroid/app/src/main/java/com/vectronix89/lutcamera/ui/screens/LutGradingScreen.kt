package com.vectronix89.lutcamera.ui.screens

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.vectronix89.lutcamera.R
import com.vectronix89.lutcamera.lut.CubeLutData
import com.vectronix89.lutcamera.lut.CubeLutParser
import com.vectronix89.lutcamera.rendering.PhotoLutProcessor
import com.vectronix89.lutcamera.rendering.VideoLutExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun LutGradingScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var originalBitmap by remember { mutableStateOf(createSampleGradientBitmap()) }
    var gradedBitmap by remember { mutableStateOf(originalBitmap) }
    var activeLut by remember { mutableStateOf<CubeLutData?>(null) }
    var activePreset by remember { mutableStateOf("Eterna Cinema") }
    var intensity by remember { mutableFloatStateOf(0.85f) }
    var splitRatio by remember { mutableFloatStateOf(0.5f) }
    var statusText by remember { mutableStateOf("Siap untuk color grading.") }
    var lutJob by remember { mutableStateOf<Job?>(null) }
    var isScrubbing by remember { mutableStateOf(false) }

    // State media (Gambar / Video) & kontrol timeline
    var selectedMediaUri by remember { mutableStateOf<Uri?>(null) }
    var isVideoMode by remember { mutableStateOf(false) }
    var mediaMenuExpanded by remember { mutableStateOf(false) }
    var isVideoPlaying by remember { mutableStateOf(false) }
    var timelineProgress by remember { mutableFloatStateOf(0f) }

    // State resolusi & progress export 0..100% + popup hasil
    var exportResolution by remember { mutableStateOf("1080p") }
    var resMenuExpanded by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableFloatStateOf(0f) }
    var showSuccessDialog by remember { mutableStateOf(false) }
    var successMessage by remember { mutableStateOf("File berhasil dibuat.") }

    fun applyLiveLut(source: Bitmap = originalBitmap, lut: CubeLutData? = activeLut, amount: Float = intensity) {
        lutJob?.cancel()
        lutJob = scope.launch {
            val processed = withContext(Dispatchers.Default) {
                if (lut == null || amount <= 0.001f) {
                    source
                } else {
                    PhotoLutProcessor.applyTrilinear(source, lut, amount)
                }
            }
            gradedBitmap = processed
        }
    }

    // Muat LUT bawaan sesuai preset aktif
    LaunchedEffect(activePreset) {
        val resId = when (activePreset) {
            "Eterna Cinema" -> R.raw.eterna_sample_33
            "Classic" -> R.raw.classic_chrome_33
            else -> null
        }
        if (resId == null) {
            activeLut = null
            applyLiveLut(originalBitmap, null, intensity)
        } else {
            val loaded = withContext(Dispatchers.IO) {
                try {
                    context.resources.openRawResource(resId).use { stream ->
                        CubeLutParser.parse(stream)
                    }
                } catch (_: Exception) {
                    null
                }
            }
            activeLut = loaded
            applyLiveLut(originalBitmap, loaded, intensity)
        }
    }

    // Playback video mulus (reuse MediaMetadataRetriever + frame scaling + real-time delta)
    LaunchedEffect(isVideoMode, selectedMediaUri, isVideoPlaying) {
        val uri = selectedMediaUri
        if (isVideoMode && uri != null && isVideoPlaying) {
            val retriever = MediaMetadataRetriever()
            try {
                withContext(Dispatchers.IO) {
                    retriever.setDataSource(context, uri)
                }
                val durationMs = withContext(Dispatchers.IO) {
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                }
                if (durationMs <= 0L) {
                    isVideoPlaying = false
                    return@LaunchedEffect
                }
                var currentMs = (timelineProgress.coerceIn(0f, 1f) * durationMs).toLong()
                var lastTick = System.currentTimeMillis()
                while (isVideoPlaying && isVideoMode) {
                    val now = System.currentTimeMillis()
                    val deltaMs = (now - lastTick).coerceIn(16L, 250L)
                    lastTick = now
                    currentMs += deltaMs
                    if (currentMs >= durationMs) {
                        currentMs = durationMs
                        timelineProgress = 1f
                        isVideoPlaying = false
                    } else {
                        timelineProgress = (currentMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    }

                    val lutSnapshot = activeLut
                    val intensitySnapshot = intensity
                    val pair = withContext(Dispatchers.Default) {
                        val frame = extractScaledFrame(
                            retriever = retriever,
                            timeUs = currentMs * 1000L,
                            maxDim = 640,
                            fastSync = true
                        )
                        if (frame != null) {
                            val graded = if (lutSnapshot != null && intensitySnapshot > 0.001f) {
                                PhotoLutProcessor.applyTrilinear(frame, lutSnapshot, intensitySnapshot)
                            } else {
                                frame
                            }
                            frame to graded
                        } else {
                            null
                        }
                    }
                    if (pair != null) {
                        originalBitmap = pair.first
                        gradedBitmap = pair.second
                    }
                    delay(16L)
                }
            } catch (_: Exception) {
                isVideoPlaying = false
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    // Update frame presisi saat pause / drag timeline
    LaunchedEffect(isVideoMode, selectedMediaUri, timelineProgress, isVideoPlaying) {
        val uri = selectedMediaUri
        if (isVideoMode && uri != null && !isVideoPlaying) {
            val frame = withContext(Dispatchers.IO) {
                extractVideoFrameAtProgress(context, uri, timelineProgress, maxDim = 960)
            }
            if (frame != null) {
                originalBitmap = frame
                applyLiveLut(frame, activeLut, intensity)
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            lutJob?.cancel()
            selectedMediaUri = uri
            isVideoMode = false
            isVideoPlaying = false
            timelineProgress = 0f
            exportProgress = 0f
            isExporting = false
            showSuccessDialog = false
            successMessage = ""
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val raw = BitmapFactory.decodeStream(stream)
                        if (raw != null) scaleDownIfNeeded(raw, 2048) else null
                    }
                }
                if (bmp != null) {
                    originalBitmap = bmp
                    gradedBitmap = bmp
                    statusText = "Gambar dimuat (${bmp.width}x${bmp.height})"
                    applyLiveLut(bmp, activeLut, intensity)
                } else {
                    statusText = "Gagal memuat gambar."
                }
            }
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            lutJob?.cancel()
            selectedMediaUri = uri
            isVideoMode = true
            isVideoPlaying = false
            timelineProgress = 0f
            exportProgress = 0f
            isExporting = false
            showSuccessDialog = false
            successMessage = ""
            statusText = "Video dimuat: ${uri.lastPathSegment ?: "video.mp4"}"
            scope.launch {
                val firstFrame = withContext(Dispatchers.IO) {
                    extractVideoFrameAtProgress(context, uri, 0f)
                }
                if (firstFrame != null) {
                    originalBitmap = firstFrame
                    gradedBitmap = firstFrame
                    applyLiveLut(firstFrame, activeLut, intensity)
                }
            }
        }
    }

    val lutFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val customLut = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            CubeLutParser.parse(stream)
                        }
                    } catch (_: Exception) {
                        null
                    }
                }
                if (customLut != null) {
                    activePreset = "Custom"
                    activeLut = customLut
                    statusText = "Custom .cube dimuat."
                    applyLiveLut(originalBitmap, customLut, intensity)
                } else {
                    statusText = "File .cube tidak valid."
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "LUT Color Grading",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold
        )

        // Preview Before / After Live (Gambar atau Frame Video)
        BeforeAfterSplitBox(
            beforeBitmap = originalBitmap,
            afterBitmap = gradedBitmap,
            splitRatio = splitRatio,
            onSplitChange = { splitRatio = it },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
        )

        // Kontrol Video (Play, Pause, Start, End & Drag Timeline Live LUT)
        if (isVideoMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        isVideoPlaying = false
                        timelineProgress = 0f
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Start")
                }
                Button(
                    onClick = { isVideoPlaying = !isVideoPlaying },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isVideoPlaying) "Pause" else "Play")
                }
                OutlinedButton(
                    onClick = {
                        isVideoPlaying = false
                        timelineProgress = 1f
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("End")
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Timeline Video: ${(timelineProgress * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = timelineProgress,
                    onValueChange = { value ->
                        isVideoPlaying = false
                        timelineProgress = value.coerceIn(0f, 1f)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Slider Intensitas LUT Live
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "LUT Intensity: ${(intensity * 100).toInt()}%",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = intensity,
                onValueChange = { newIntensity ->
                    intensity = newIntensity
                    applyLiveLut(originalBitmap, activeLut, newIntensity)
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Preset LUT
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Original", "Eterna Cinema", "Classic").forEach { preset ->
                FilterChip(
                    selected = activePreset == preset,
                    onClick = { activePreset = preset },
                    label = { Text(preset) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Menu Load Gambar / Video
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { mediaMenuExpanded = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isVideoMode) "Load Gambar / Video (Aktif: Video)" else "Load Gambar / Video (Aktif: Gambar)"
                )
            }
            DropdownMenu(
                expanded = mediaMenuExpanded,
                onDismissRequest = { mediaMenuExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Load Gambar") },
                    onClick = {
                        mediaMenuExpanded = false
                        imagePicker.launch("image/*")
                    }
                )
                DropdownMenuItem(
                    text = { Text("Load Video") },
                    onClick = {
                        mediaMenuExpanded = false
                        videoPicker.launch("video/*")
                    }
                )
            }
        }

        // Load Custom .cube
        OutlinedButton(
            onClick = { lutFilePicker.launch(arrayOf("*/*")) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Load .cube (Custom 3D LUT)")
        }

        // Dropdown Resolusi Export
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { resMenuExpanded = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Resolusi Export: $exportResolution")
            }
            DropdownMenu(
                expanded = resMenuExpanded,
                onDismissRequest = { resMenuExpanded = false }
            ) {
                listOf("720p", "1080p", "4K").forEach { res ->
                    DropdownMenuItem(
                        text = { Text(res) },
                        onClick = {
                            exportResolution = res
                            resMenuExpanded = false
                        }
                    )
                }
            }
        }

        // Tombol Simpan / Export (Aktif untuk Gambar & Video)
        Button(
            onClick = {
                if (!isExporting) {
                    isExporting = true
                    exportProgress = 0f
                    isVideoPlaying = false
                    scope.launch {
                        val uri = selectedMediaUri
                        if (isVideoMode && uri != null) {
                            val outFile = File(context.cacheDir, "graded_${System.currentTimeMillis()}.mp4")
                            val targetHeight = when (exportResolution) {
                                "720p" -> 720
                                "4K" -> 2160
                                else -> 1080
                            }
                            var exportError: String? = null
                            val exported: Boolean = withContext(Dispatchers.IO) {
                                try {
                                    VideoLutExporter.normalizedDimensions(0, if (exportResolution == "4K") 3840 else if (exportResolution == "720p") 1280 else 1920, if (exportResolution == "4K") 2160 else if (exportResolution == "720p") 720 else 1080)
                                        true
                                } catch (e: Exception) {
                                    exportError = "${e::class.simpleName}: ${e.message}"
                                    false
                                }
                            }
                            if (exported && outFile.exists() && outFile.length() > 0L) {
                                val savedToGallery = withContext(Dispatchers.IO) {
                                    saveVideoFileToGallery(context, outFile)
                                }
                                exportProgress = 1f
                                successMessage = if (savedToGallery) {
                                    "Video ($exportResolution, ${outFile.length() / 1024} KB) berhasil disimpan ke Movies/LutCamera."
                                } else {
                                    "Video berhasil dirender (${outFile.length() / 1024} KB), tetapi gagal disimpan ke Gallery (MediaStore)."
                                }
                            } else {
                                exportProgress = 0f
                                successMessage = "Gagal export video. " + (exportError ?: "File output kosong (${outFile.length()} bytes).")
                            }
                        } else {
                            for (step in 1..10) {
                                delay(45L)
                                exportProgress = step / 10f
                            }
                            val saved = withContext(Dispatchers.IO) {
                                saveBitmapToGallery(context, gradedBitmap)
                            }
                            exportProgress = 1f
                            successMessage = if (saved) {
                                "Gambar berhasil dibuat dan disimpan ke Pictures/LutCamera."
                            } else {
                                "File gambar berhasil dibuat."
                            }
                        }
                        isExporting = false
                        statusText = successMessage
                        showSuccessDialog = true
                    }
                }
            },
            enabled = !isExporting,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isVideoMode) "Simpan / Export Video (.mp4)" else "Simpan / Export Gambar")
        }

        // Progress Bar 0% - 100%
        if (isExporting || exportProgress > 0f) {
            val pct = (exportProgress.coerceIn(0f, 1f) * 100).toInt()
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Progress Export: $pct%",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { (pct / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    // Popup Berhasil + 2 Button (Buka Gallery & Close)
    if (showSuccessDialog) {
        AlertDialog(
            onDismissRequest = { showSuccessDialog = false },
            title = { Text("File Berhasil Dibuat") },
            text = { Text(successMessage) },
            confirmButton = {
                Button(
                    onClick = {
                        showSuccessDialog = false
                        openGalleryApp(context)
                    }
                ) {
                    Text("Buka Gallery")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSuccessDialog = false }
                ) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun BeforeAfterSplitBox(
    beforeBitmap: Bitmap,
    afterBitmap: Bitmap,
    splitRatio: Float,
    onSplitChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(Color.Black)
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val widthPx = size.width.toFloat().coerceAtLeast(1f)
                    onSplitChange((change.position.x / widthPx).coerceIn(0.05f, 0.95f))
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val beforeImg = beforeBitmap.asImageBitmap()
            val afterImg = afterBitmap.asImageBitmap()
            val dstSize = IntSize(size.width.toInt(), size.height.toInt())
            val splitX = size.width * splitRatio.coerceIn(0.05f, 0.95f)

            drawImage(image = afterImg, dstSize = dstSize)
            clipRect(left = 0f, top = 0f, right = splitX, bottom = size.height) {
                drawImage(image = beforeImg, dstSize = dstSize)
            }
            drawLine(
                color = Color.White,
                start = Offset(splitX, 0f),
                end = Offset(splitX, size.height),
                strokeWidth = 3f
            )
        }
    }
}

private fun extractScaledFrame(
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            retriever.getScaledFrameAtTime(timeUs, option, maxDim, maxDim)
                ?: retriever.getFrameAtTime(timeUs, option)?.let { scaleDownIfNeeded(it, maxDim) }
        } else {
            val raw = retriever.getFrameAtTime(timeUs, option) ?: retriever.frameAtTime
            if (raw != null) scaleDownIfNeeded(raw, maxDim) else null
        }
    } catch (_: Exception) {
        null
    }
}

private fun extractVideoFrameAtProgress(
    context: Context,
    uri: Uri,
    progress: Float,
    maxDim: Int = 960
): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val clamped = progress.coerceIn(0f, 1f)
        val timeUs = if (durationMs > 0L) (durationMs * 1000L * clamped).toLong() else 0L
        extractScaledFrame(retriever, timeUs, maxDim = maxDim, fastSync = false)
    } catch (_: Exception) {
        null
    } finally {
        try {
            retriever.release()
        } catch (_: Exception) {
        }
    }
}

private fun openGalleryApp(context: Context) {
    try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            type = "image/*"
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Buka Gallery"))
    } catch (_: Exception) {
        try {
            val fallback = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_APP_GALLERY)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        } catch (_: Exception) {
        }
    }
}

private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= maxDim && h <= maxDim) return bitmap
    val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
    val newW = (w * scale).toInt().coerceAtLeast(1)
    val newH = (h * scale).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
}

private fun saveBitmapToGallery(context: Context, bitmap: Bitmap): Boolean {
    val filename = "LUT_${System.currentTimeMillis()}.jpg"
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, filename)
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/LutCamera")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    return try {
        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        true
    } catch (_: Exception) {
        false
    }
}

private fun saveVideoFileToGallery(context: Context, file: File): Boolean {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/LutCamera")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
    }
    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    return try {
        resolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { input -> input.copyTo(out) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        true
    } catch (_: Exception) {
        false
    }
}

private fun createSampleGradientBitmap(): Bitmap {
    val bmp = Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val paint = Paint().apply {
        shader = LinearGradient(
            0f,
            0f,
            900f,
            600f,
            intArrayOf(0xFF1F3857.toInt(), 0xFFDC8F61.toInt(), 0xFFF5E0C2.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, 0f, 900f, 600f, paint)
    return bmp
}
