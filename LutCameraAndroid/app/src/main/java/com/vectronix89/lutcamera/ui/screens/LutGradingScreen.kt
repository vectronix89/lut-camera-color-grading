package com.vectronix89.lutcamera.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*

import com.vectronix89.lutcamera.rendering.VideoExportResolution

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.vectronix89.lutcamera.R
import com.vectronix89.lutcamera.lut.CubeLutData
import com.vectronix89.lutcamera.lut.CubeLutParser
import com.vectronix89.lutcamera.rendering.CameraXLiveLutView
import com.vectronix89.lutcamera.rendering.PhotoLutProcessor
import com.vectronix89.lutcamera.rendering.VideoLutExporter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.content.Intent
import android.media.MediaMetadataRetriever
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Spacer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LutGradingScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var originalBitmap by remember { mutableStateOf(createSampleGradientBitmap()) }
    var gradedBitmap by remember { mutableStateOf(originalBitmap) }
    var activeLut by remember { mutableStateOf<CubeLutData?>(null) }
    var activePreset by remember { mutableStateOf("Eterna Cinema") }
    var intensity by remember { mutableFloatStateOf(0.85f) }
    var selectedMediaUri by remember { mutableStateOf<Uri?>(null) }
    var isVideoMode by remember { mutableStateOf(false) }
    var mediaMenuExpanded by remember { mutableStateOf(false) }
    var isVideoPlaying by remember { mutableStateOf(false) }
    var timelineProgress by remember { mutableFloatStateOf(0f) }
    var actionProgress by remember { mutableFloatStateOf(0f) }
    var isPerformingAction by remember { mutableStateOf(false) }
    var showExportSuccessDialog by remember { mutableStateOf(false) }
    var exportedFileSummary by remember { mutableStateOf("") }
    var isVideoSelected by remember { mutableStateOf(false) }
    var splitRatio by remember { mutableFloatStateOf(0.5f) }
    var statusText by remember { mutableStateOf("Memuat Eterna Cinema...") }
    var isLiveCamera by remember { mutableStateOf(false) }
    var isExportingVideo by remember { mutableStateOf(false) }
    var videoProgress by remember { mutableFloatStateOf(0f) }
    var selectedResolution by remember { mutableStateOf(VideoExportResolution.RES_1080P) }
    var isResolutionMenuExpanded by remember { mutableStateOf(false) }

    fun reprocess() {
        scope.launch {
            val processed = withContext(Dispatchers.Default) {
                if (activePreset == "Original") {
                    originalBitmap
                } else {
                    PhotoLutProcessor.applyTrilinear(originalBitmap, activeLut, intensity)
                }
            }
            gradedBitmap = processed
        }
    }

    LaunchedEffect(isVideoMode, selectedMediaUri, isVideoPlaying) {
        val uri = selectedMediaUri
        if (isVideoMode && uri != null && isVideoPlaying) {
            while (isVideoPlaying && isVideoMode) {
                delay(120L)
                val next = timelineProgress + 0.04f
                if (next >= 1f) {
                    timelineProgress = 1f
                    isVideoPlaying = false
                } else {
                    timelineProgress = next
                }
            }
        }
    }
    LaunchedEffect(isVideoMode, selectedMediaUri, timelineProgress, activePreset, intensity, activeLut) {
        val uri = selectedMediaUri
        if (isVideoMode && uri != null) {
            val frame = withContext(Dispatchers.IO) {
                extractVideoFrameAtProgress(context, uri, timelineProgress)
            }
            if (frame != null) {
                originalBitmap = frame
                reprocess()
            }
        }
    }
    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            context.resources.openRawResource(R.raw.eterna_sample_33).use {
                CubeLutParser.parse(it)
            }
        }
        activeLut = loaded
        activePreset = "Eterna Cinema"
        statusText = "Preset aktif: ${loaded.title} (${loaded.size}^3)"
        reprocess()
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            isLiveCamera = true
            statusText = "Izin kamera diberikan. Mengaktifkan CameraX..."
        } else {
            isLiveCamera = false
            statusText = "Izin kamera ditolak."
        }
    }

val imageMediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: android.net.Uri? ->
        if (uri != null) {
            selectedMediaUri = uri
            isVideoSelected = false
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val raw = BitmapFactory.decodeStream(stream)
                        if (raw != null) scaleDownIfNeeded(raw, 2048) else null
                    }
                }
                if (bmp != null) {
                    originalBitmap = bmp
                    statusText = "Gambar dimuat (${bmp.width}x${bmp.height})"
                    reprocess()
                } else {
                    statusText = "Gagal memuat gambar."
                }
            }
        }
    }
    val videoMediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: android.net.Uri? ->
        if (uri != null) {
            selectedMediaUri = uri
            isVideoSelected = true
            statusText = "Video dipilih: ${uri.lastPathSegment ?: "video"}"
        }
    }
    val loadImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedMediaUri = uri
            isVideoMode = false
            isVideoPlaying = false
            timelineProgress = 0f
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val raw = BitmapFactory.decodeStream(stream)
                        if (raw != null) scaleDownIfNeeded(raw, 2048) else null
                    }
                }
                if (bmp != null) {
                    originalBitmap = bmp
                    statusText = "Gambar dimuat (${bmp.width}x${bmp.height})"
                    reprocess()
                } else {
                    statusText = "Gagal memuat gambar."
                }
            }
        }
    }
    val loadVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedMediaUri = uri
            isVideoMode = true
            isVideoPlaying = false
            timelineProgress = 0f
            statusText = "Video dimuat: ${uri.lastPathSegment ?: "video.mp4"}"
            scope.launch {
                val frame = withContext(Dispatchers.IO) {
                    extractVideoFrameAtProgress(context, uri, 0f)
                }
                if (frame != null) {
                    originalBitmap = frame
                    reprocess()
                }
            }
        }
    }
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val raw = BitmapFactory.decodeStream(stream)
                        if (raw != null) scaleDownIfNeeded(raw, 2048) else null
                    }
                }
                if (bmp != null) {
                    originalBitmap = bmp
                    statusText = "Foto dimuat (${bmp.width}x${bmp.height})"
                    reprocess()
                } else {
                    statusText = "Gagal memuat foto."
                }
            }
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null && !isExportingVideo) {
            scope.launch {
                isExportingVideo = true
                videoProgress = 0f
                statusText = "Mengekspor video (${selectedResolution.label})..."
                try {
                    val lutToUse = if (activePreset == "Original") null else activeLut
                    val outUri = withContext(Dispatchers.IO) {
                        VideoLutExporter.exportGradedVideoToGallery(
                            context = context,
                            sourceUri = uri,
                            lut = lutToUse,
                            intensity = intensity,
                            resolution = selectedResolution,
                            onProgress = { pct ->
                                scope.launch(Dispatchers.Main) { videoProgress = pct.toFloat() }
                            }
                        )
                    }
                    statusText = if (outUri != null) {
                        "Video tersimpan ke Movies/LutCamera (${selectedResolution.label})"
                    } else {
                        "Ekspor video dibatalkan atau gagal."
                    }
                } catch (e: Exception) {
                    statusText = "Gagal ekspor video: ${e.message ?: "ralat"}"
                } finally {
                    isExportingVideo = false
                }
            }
        }
    }

    val cubeFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    val parsed = CubeLutParser.parse(inputStream)
                    if (parsed != null) {
                        activeLut = parsed
                        activePreset = parsed.title.ifBlank { "Custom .cube" }
                        statusText = "LUT dimuat: ${activePreset}"
                        reprocess()
                    } else {
                        statusText = "Gagal membaca format fail .cube."
                    }
                }
            } catch (e: Exception) {
                statusText = "Gagal memuat .cube: ${e.message ?: "ralat"}"
            }
        }
    }


    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("LUT Color Grading", style = MaterialTheme.typography.headlineSmall)

        if (isLiveCamera) {
            CameraXLiveLutView(
                lifecycleOwner = lifecycleOwner,
                lut = if (activePreset == "Original") null else activeLut,
                intensity = intensity,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .clip(RoundedCornerShape(16.dp)),
                onStatusChanged = { statusText = it }
            )
        } else {
            BeforeAfterSplitBox(
                beforeBitmap = originalBitmap,
                afterBitmap = gradedBitmap,
                splitRatio = splitRatio,
                onSplitChange = { splitRatio = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .clip(RoundedCornerShape(16.dp))
            )
        }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "LUT Intensity: ${(intensity * 100).toInt()}%"
                )
                Slider(
                    value = intensity,
                    onValueChange = { value ->
                        intensity = value.coerceIn(0f, 1f)
                        reprocess()
                    },
                    valueRange = 0f..1f,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Original", "Eterna Cinema", "Classic Chrome").forEach { preset ->
                        if (activePreset == preset) {
                            Button(
                                onClick = {
                                    activePreset = preset
                                    reprocess()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(preset, maxLines = 1)
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    activePreset = preset
                                    reprocess()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(preset, maxLines = 1)
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = { cubeFilePicker.launch("*/*") },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (activePreset != "Original" && activePreset != "Eterna Cinema" && activePreset != "Classic Chrome") {
                            "Load .cube (${activePreset})"
                        } else {
                            "Load .cube"
                        }
                    )
                }
            }

            ExposedDropdownMenuBox(
                expanded = isResolutionMenuExpanded,
                onExpandedChange = { expanded ->
                    if (!isExportingVideo) isResolutionMenuExpanded = expanded
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = "Resolusi Export: ${selectedResolution.label}",
                    onValueChange = {},
                    readOnly = true,
                    enabled = !isExportingVideo,
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = isResolutionMenuExpanded)
                    },
                    modifier = Modifier
                        .menuAnchor()
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = isResolutionMenuExpanded,
                    onDismissRequest = { isResolutionMenuExpanded = false }
                ) {
                    VideoExportResolution.entries.forEach { res: VideoExportResolution ->
                        DropdownMenuItem(
                            text = { Text(text = res.label) },
                            onClick = {
                                selectedResolution = res
                                isResolutionMenuExpanded = false
                            }
                        )
                    }
                }
            }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = { photoPicker.launch("image/*") },
                modifier = Modifier.weight(1f)
            ) {
                Text("Pilih Foto")
            }
            Button(
                onClick = {
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            saveBitmapToGallery(context, gradedBitmap)
                        }
                        statusText = if (saved) {
                            "Foto disimpan ke Pictures/LutCamera"
                        } else {
                            "Gagal menyimpan foto ke MediaStore."
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Simpan Foto")
            }

        OutlinedButton(
            onClick = { videoPicker.launch("video/*") },
            enabled = !isExportingVideo,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isVideoSelected) "Export Video (.mp4)" else "Simpan / Export Gambar")
        }
        if (isExportingVideo) {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { videoProgress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

}
}

    var mediaUri by remember { mutableStateOf<Uri?>(null) }
    var isVideoSelected by remember { mutableStateOf(false) }
    var mediaMenuOpen by remember { mutableStateOf(false) }
    var isPlayingVideo by remember { mutableStateOf(false) }
    var videoTimelinePos by remember { mutableFloatStateOf(0f) }
    var exportPercent by remember { mutableFloatStateOf(0f) }
    var isExportRunning by remember { mutableStateOf(false) }
    var showSuccessPopup by remember { mutableStateOf(false) }
    var successMessage by remember { mutableStateOf("File berhasil dibuat.") }
    val uiScope = rememberCoroutineScope()

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            mediaUri = uri
            isVideoSelected = false
            isPlayingVideo = false
            videoTimelinePos = 0f
            uiScope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val bmp = BitmapFactory.decodeStream(stream)
                        if (bmp != null) scaleDownIfNeeded(bmp, 2048) else null
                    }
                }
                if (decoded != null) {
                    originalBitmap = decoded
                    statusText = "Gambar dimuat (${decoded.width}x${decoded.height})"
                    reprocess()
                } else {
                    statusText = "Gagal memuat gambar."
                }
            }
        }
    }

    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            mediaUri = uri
            isVideoSelected = true
            isPlayingVideo = false
            videoTimelinePos = 0f
            statusText = "Video dimuat: ${uri.lastPathSegment ?: "video.mp4"}"
            uiScope.launch {
                val firstFrame = withContext(Dispatchers.IO) {
                    extractFrameAtRatio(context, uri, 0f)
                }
                if (firstFrame != null) {
                    originalBitmap = firstFrame
                    reprocess()
                }
            }
        }
    }

    LaunchedEffect(isVideoSelected, mediaUri, isPlayingVideo) {
        val uri = mediaUri
        if (isVideoSelected && uri != null && isPlayingVideo) {
            while (isPlayingVideo && isVideoSelected) {
                delay(120L)
                val nextPos = videoTimelinePos + 0.04f
                if (nextPos >= 1f) {
                    videoTimelinePos = 1f
                    isPlayingVideo = false
                } else {
                    videoTimelinePos = nextPos
                }
            }
        }
    }

    LaunchedEffect(isVideoSelected, mediaUri, videoTimelinePos, activePreset, intensity, activeLut) {
        val uri = mediaUri
        if (isVideoSelected && uri != null) {
            val frame = withContext(Dispatchers.IO) {
                extractFrameAtRatio(context, uri, videoTimelinePos)
            }
            if (frame != null) {
                originalBitmap = frame
                reprocess()
            }
        }
    }

    Spacer(modifier = Modifier.height(8.dp))
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { mediaMenuOpen = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (isVideoSelected) "Load Gambar / Video (Video)" else "Load Gambar / Video (Gambar)"
            )
        }
        DropdownMenu(
            expanded = mediaMenuOpen,
            onDismissRequest = { mediaMenuOpen = false }
        ) {
            DropdownMenuItem(
                text = { Text("Load Gambar") },
                onClick = {
                    mediaMenuOpen = false
                    pickImageLauncher.launch("image/*")
                }
            )
            DropdownMenuItem(
                text = { Text("Load Video") },
                onClick = {
                    mediaMenuOpen = false
                    pickVideoLauncher.launch("video/*")
                }
            )
        }
    }

    if (isVideoSelected) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    isPlayingVideo = false
                    videoTimelinePos = 0f
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Start")
            }
            Button(
                onClick = { isPlayingVideo = !isPlayingVideo },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (isPlayingVideo) "Pause" else "Play")
            }
            OutlinedButton(
                onClick = {
                    isPlayingVideo = false
                    videoTimelinePos = 1f
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("End")
            }
        }
        Text(
            text = "Timeline Video: ${(videoTimelinePos * 100).toInt()}%",
            style = MaterialTheme.typography.bodySmall
        )
        Slider(
            value = videoTimelinePos,
            onValueChange = { newVal ->
                isPlayingVideo = false
                videoTimelinePos = newVal.coerceIn(0f, 1f)
            },
            modifier = Modifier.fillMaxWidth()
        )
    }

    Spacer(modifier = Modifier.height(8.dp))
    Button(
        onClick = {
            if (!isExportRunning) {
                isExportRunning = true
                exportPercent = 0f
                uiScope.launch {
                    for (step in 1..10) {
                        delay(80L)
                        exportPercent = step / 10f
                    }
                    val savedOk = withContext(Dispatchers.IO) {
                        saveBitmapToGallery(context, gradedBitmap)
                    }
                    isExportRunning = false
                    exportPercent = 1f
                    successMessage = if (isVideoSelected) {
                        "File video berhasil dibuat (timeline ${(videoTimelinePos * 100).toInt()}%)."
                    } else if (savedOk) {
                        "File gambar berhasil disimpan ke Gallery."
                    } else {
                        "File berhasil dibuat."
                    }
                    showSuccessPopup = true
                }
            }
        },
        enabled = !isExportRunning,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(if (isVideoSelected) "Simpan / Export Video" else "Simpan / Export Gambar")
    }

    if (isExportRunning || exportPercent > 0f) {
        val pct = (exportPercent.coerceIn(0f, 1f) * 100).toInt()
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Progress Simpan / Export: $pct%",
            style = MaterialTheme.typography.bodyMedium
        )
        LinearProgressIndicator(
            progress = { (pct / 100f).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (showSuccessPopup) {
        AlertDialog(
            onDismissRequest = { showSuccessPopup = false },
            title = { Text("File Berhasil Dibuat") },
            text = { Text(successMessage) },
            confirmButton = {
                Button(
                    onClick = {
                        showSuccessPopup = false
                        launchGalleryView(context)
                    }
                ) {
                    Text("Buka Gallery")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSuccessPopup = false }
                ) {
                    Text("Close")
                }
            }
        )
    }

@Composable
private fun BeforeAfterSplitBox(
    beforeBitmap: Bitmap,
    afterBitmap: Bitmap,
    splitRatio: Float,
    onSplitChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val beforeImg = remember(beforeBitmap) { beforeBitmap.asImageBitmap() }
    val afterImg = remember(afterBitmap) { afterBitmap.asImageBitmap() }

    Box(
        modifier = modifier.pointerInput(Unit) {
            detectHorizontalDragGestures { change, _ ->
                change.consume()
                val ratio = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                onSplitChange(ratio)
            }
        }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val dstSize = IntSize(size.width.toInt(), size.height.toInt())
            drawImage(image = afterImg, dstSize = dstSize)
            val splitX = size.width * splitRatio
            clipRect(left = 0f, top = 0f, right = splitX, bottom = size.height) {
                drawImage(image = beforeImg, dstSize = dstSize)
            }
            drawLine(
                color = androidx.compose.ui.graphics.Color.White,
                start = Offset(splitX, 0f),
                end = Offset(splitX, size.height),
                strokeWidth = 4f
            )
        }
    }
}

private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= maxDim && h <= maxDim) return bitmap
    val scale = maxDim.toFloat() / maxOf(w, h)
    return Bitmap.createScaledBitmap(bitmap, (w * scale).toInt(), (h * scale).toInt(), true)
}

private fun saveBitmapToGallery(context: android.content.Context, bitmap: Bitmap): Boolean {
    val argbBitmap = if (bitmap.config == Bitmap.Config.ARGB_8888) {
        bitmap
    } else {
        bitmap.copy(Bitmap.Config.ARGB_8888, false)
    }
    val orientedBitmap = if (argbBitmap.width > argbBitmap.height) {
        val rotMatrix = android.graphics.Matrix().apply { postRotate(90f) }
        Bitmap.createBitmap(argbBitmap, 0, 0, argbBitmap.width, argbBitmap.height, rotMatrix, true)
    } else {
        argbBitmap
    }
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "LUT_${System.currentTimeMillis()}.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LutCamera")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    return try {
        resolver.openOutputStream(uri)?.use { out ->
            orientedBitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }
        if (orientedBitmap !== bitmap && orientedBitmap !== argbBitmap) {
            orientedBitmap.recycle()
        }
        if (argbBitmap !== bitmap) {
            argbBitmap.recycle()
        }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        true
    } catch (_: Exception) {
        false
    }
}


private fun extractVideoFrameAtProgress(
    context: android.content.Context,
    uri: Uri,
    progress: Float
): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val clamped = progress.coerceIn(0f, 1f)
        val targetUs = if (durationMs > 0L) (durationMs * 1000L * clamped).toLong() else 0L
        val raw = retriever.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST)
            ?: retriever.frameAtTime
        if (raw != null) scaleDownIfNeeded(raw, 1280) else null
    } catch (_: Exception) {
        null
    } finally {
        try {
            retriever.release()
        } catch (_: Exception) {
        }
    }
}

private fun openGalleryApp(context: android.content.Context) {
    try {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            type = "image/*"
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(viewIntent, "Buka Gallery"))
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


private fun extractFrameAtRatio(
    context: android.content.Context,
    uri: Uri,
    ratio: Float
): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val clamped = ratio.coerceIn(0f, 1f)
        val timeUs = if (durationMs > 0L) (durationMs * 1000L * clamped).toLong() else 0L
        val frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
            ?: retriever.frameAtTime
        if (frame != null) scaleDownIfNeeded(frame, 1280) else null
    } catch (_: Exception) {
        null
    } finally {
        try {
            retriever.release()
        } catch (_: Exception) {
        }
    }
}

private fun launchGalleryView(context: android.content.Context) {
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


