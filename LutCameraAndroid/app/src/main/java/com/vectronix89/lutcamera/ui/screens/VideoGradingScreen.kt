package com.vectronix89.lutcamera.ui.screens

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vectronix89.lutcamera.R
import com.vectronix89.lutcamera.lut.CubeLutParser
import com.vectronix89.lutcamera.rendering.PhotoLutProcessor
import com.vectronix89.lutcamera.rendering.VideoExportResolution
import com.vectronix89.lutcamera.rendering.VideoLutExporter
import com.vectronix89.lutcamera.ui.components.BeforeAfterMonitor
import com.vectronix89.lutcamera.ui.components.DarkroomEmptyState
import com.vectronix89.lutcamera.ui.components.DarkroomPrimaryButton
import com.vectronix89.lutcamera.ui.components.DarkroomSecondaryButton
import com.vectronix89.lutcamera.ui.components.DarkroomStatusStrip
import com.vectronix89.lutcamera.ui.components.LutControlDeck
import com.vectronix89.lutcamera.ui.components.StudioIcon
import com.vectronix89.lutcamera.ui.components.StudioTopBar
import com.vectronix89.lutcamera.ui.components.extractScaledFrame
import com.vectronix89.lutcamera.ui.components.extractVideoFrameAtTimeUs
import com.vectronix89.lutcamera.ui.components.formatTimecode
import com.vectronix89.lutcamera.ui.components.openGalleryApp
import com.vectronix89.lutcamera.ui.components.readVideoDurationSeconds
import com.vectronix89.lutcamera.ui.components.resolveFileName
import com.vectronix89.lutcamera.ui.theme.DarkroomColors
import com.vectronix89.lutcamera.ui.theme.DarkroomMetrics
import com.vectronix89.lutcamera.ui.theme.StatusTone
import com.vectronix89.lutcamera.ui.theme.StudioLutController
import com.vectronix89.lutcamera.ui.theme.StudioStatus
import com.vectronix89.lutcamera.ui.theme.TabularNumberStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun VideoGradingScreen(
    lutController: StudioLutController,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var durationSec by remember { mutableDoubleStateOf(0.1) }
    var currentTimeSec by remember { mutableDoubleStateOf(0.0) }
    var isPlaying by remember { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }

    var rawFrame by remember { mutableStateOf<Bitmap?>(null) }
    var gradedFrame by remember { mutableStateOf<Bitmap?>(null) }
    var splitRatio by remember { mutableFloatStateOf(0.5f) }
    var isRenderingFrame by remember { mutableStateOf(false) }

    var selectedResolution by remember { mutableStateOf(VideoExportResolution.RES_1080P) }
    var showResolutionMenu by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableFloatStateOf(0f) }

    var status by remember {
        mutableStateOf(StudioStatus("Pilih video dari Galeri untuk grading 3D LUT dan ekspor .mp4.", StatusTone.NEUTRAL))
    }
    var dialogTitle by remember { mutableStateOf<String?>(null) }
    var dialogMessage by remember { mutableStateOf<String?>(null) }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isPlaying = false
        selectedVideoUri = uri
        currentTimeSec = 0.0
        scope.launch {
            status = StudioStatus("Memuat video dari Galeri...", StatusTone.NEUTRAL)
            val (dur, firstFrame) = withContext(Dispatchers.IO) {
                val d = readVideoDurationSeconds(context, uri)
                val frame = extractVideoFrameAtTimeUs(context, uri, 0L, maxDim = 960, fastSync = false)
                d to frame
            }
            durationSec = dur
            rawFrame = firstFrame
            if (firstFrame != null) {
                status = StudioStatus("Video dimuat (${formatTimecode(dur)}). Gunakan timeline atau tombol putar.", StatusTone.SUCCESS)
            } else {
                status = StudioStatus("Gagal membaca frame awal video.", StatusTone.ERROR)
            }
        }
    }

    val cubePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val fileName = resolveFileName(context, uri)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        CubeLutParser.parse(input, fallbackTitle = fileName)
                    } ?: error("Tidak dapat membaca file .cube.")
                }
            }
            result.fold(
                onSuccess = { parsed -> status = lutController.applyLoadedCustomLut(parsed, fileName) },
                onFailure = { err ->
                    status = StudioStatus("Gagal memuat .cube: ${err.message ?: "format tidak didukung"}", StatusTone.ERROR)
                }
            )
        }
    }

    // Re-apply LUT whenever frame or LUT controls change
    LaunchedEffect(rawFrame, lutController.activeLut, lutController.lutIntensity) {
        val frame = rawFrame
        if (frame == null) {
            gradedFrame = null
            return@LaunchedEffect
        }
        isRenderingFrame = true
        val graded = withContext(Dispatchers.Default) {
            PhotoLutProcessor.applyTrilinear(frame, lutController.activeLut, lutController.lutIntensity)
        }
        gradedFrame = graded
        isRenderingFrame = false
    }

    // Preview playback loop stepping frames smoothly while playing
    LaunchedEffect(isPlaying, selectedVideoUri, durationSec) {
        val uri = selectedVideoUri
        if (!isPlaying || uri == null) return@LaunchedEffect

        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val stepSec = 0.25
                while (isActive && isPlaying) {
                    if (!isScrubbing) {
                        val nextSec = currentTimeSec + stepSec
                        if (nextSec >= durationSec) {
                            withContext(Dispatchers.Main) {
                                currentTimeSec = durationSec
                                isPlaying = false
                            }
                            break
                        }
                        val frame = extractScaledFrame(
                            retriever = retriever,
                            timeUs = (nextSec * 1_000_000.0).toLong(),
                            maxDim = 720,
                            fastSync = true
                        )
                        withContext(Dispatchers.Main) {
                            currentTimeSec = nextSec
                            if (frame != null) rawFrame = frame
                        }
                    }
                    delay(180L)
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) { isPlaying = false }
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    fun seekTo(targetSec: Double, precise: Boolean) {
        val uri = selectedVideoUri ?: return
        val clamped = targetSec.coerceIn(0.0, durationSec)
        currentTimeSec = clamped
        scope.launch {
            val frame = withContext(Dispatchers.IO) {
                extractVideoFrameAtTimeUs(
                    context = context,
                    uri = uri,
                    timeUs = (clamped * 1_000_000.0).toLong(),
                    maxDim = if (precise) 960 else 640,
                    fastSync = !precise
                )
            }
            if (frame != null) {
                rawFrame = frame
            }
        }
    }

    fun pickVideoFromGallery() {
        videoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
        )
    }

    fun exportVideo() {
        val uri = selectedVideoUri ?: return
        if (isExporting) return
        isPlaying = false
        isExporting = true
        exportProgress = 0f
        status = StudioStatus("Mengekspor video ${selectedResolution.label} (.mp4)...", StatusTone.NEUTRAL)

        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                VideoLutExporter.exportGradedVideoToGallery(
                    context = context,
                    sourceUri = uri,
                    lut = lutController.activeLut,
                    intensity = lutController.lutIntensity,
                    resolution = selectedResolution,
                    onProgress = { pct ->
                        scope.launch { exportProgress = pct }
                    }
                )
            }
            isExporting = false
            if (saved) {
                exportProgress = 1f
                status = StudioStatus("Video ${selectedResolution.label} berhasil disimpan ke Galeri.", StatusTone.SUCCESS)
                dialogTitle = "Video Tersimpan"
                dialogMessage = "Video ${selectedResolution.label} dengan profil ${lutController.shortLabel()} berhasil disimpan ke Galeri (Movies/LutCamera)."
            } else {
                status = StudioStatus("Gagal mengekspor video ${selectedResolution.label}. Coba resolusi yang didukung perangkat.", StatusTone.ERROR)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkroomColors.BgCanvas)
            .systemBarsPadding()
    ) {
        StudioTopBar(
            title = "Grading Video",
            onBack = {
                isPlaying = false
                onBack()
            },
            trailing = if (selectedVideoUri != null) {
                {
                    DarkroomSecondaryButton(
                        label = "Ganti",
                        iconRes = R.drawable.solar_videocamera_add_linear,
                        enabled = !isExporting,
                        onClick = ::pickVideoFromGallery
                    )
                }
            } else {
                null
            }
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            val isWide = maxWidth >= 700.dp
            val before = rawFrame
            val after = gradedFrame ?: before

            if (selectedVideoUri == null || before == null || after == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DarkroomEmptyState(
                            iconRes = R.drawable.solar_video_library_linear,
                            title = "Belum Ada Video Dipilih",
                            subtitle = "Muat video dari Galeri untuk memutar pratinjau LUT, menggeser timeline durasi, dan mengekspor .mp4 hingga 8K.",
                            primaryLabel = "Pilih Video dari Galeri",
                            primaryIconRes = R.drawable.solar_videocamera_add_linear,
                            onPrimaryClick = ::pickVideoFromGallery
                        )
                        DarkroomStatusStrip(status = status)
                    }
                }
            } else if (isWide) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.2f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BeforeAfterMonitor(
                            beforeBitmap = before,
                            afterBitmap = after,
                            splitRatio = splitRatio,
                            onSplitChange = { splitRatio = it },
                            isRendering = isRenderingFrame && !isPlaying,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                        VideoTimelineTransportCard(
                            currentTimeSec = currentTimeSec,
                            durationSec = durationSec,
                            isPlaying = isPlaying,
                            enabled = !isExporting,
                            onSeekStart = {
                                isScrubbing = true
                                isPlaying = false
                                currentTimeSec = it
                            },
                            onSeekFinished = {
                                isScrubbing = false
                                seekTo(currentTimeSec, precise = true)
                            },
                            onJumpStart = {
                                isPlaying = false
                                seekTo(0.0, precise = true)
                            },
                            onTogglePlay = {
                                if (!isPlaying && currentTimeSec >= durationSec - 0.1) {
                                    currentTimeSec = 0.0
                                }
                                isPlaying = !isPlaying
                            },
                            onJumpEnd = {
                                isPlaying = false
                                seekTo((durationSec - 0.05).coerceAtLeast(0.0), precise = true)
                            }
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LutControlDeck(
                            controller = lutController,
                            onPickCustomCube = { cubePickerLauncher.launch(arrayOf("*/*")) },
                            onStatus = { status = it }
                        )
                        VideoExportDeck(
                            selectedResolution = selectedResolution,
                            showMenu = showResolutionMenu,
                            onToggleMenu = { showResolutionMenu = it },
                            onSelectResolution = {
                                selectedResolution = it
                                showResolutionMenu = false
                            },
                            isExporting = isExporting,
                            exportProgress = exportProgress,
                            onExport = ::exportVideo
                        )
                        DarkroomStatusStrip(status = status)
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BeforeAfterMonitor(
                        beforeBitmap = before,
                        afterBitmap = after,
                        splitRatio = splitRatio,
                        onSplitChange = { splitRatio = it },
                        isRendering = isRenderingFrame && !isPlaying,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 10f)
                            .heightIn(min = 210.dp, max = 340.dp)
                    )

                    VideoTimelineTransportCard(
                        currentTimeSec = currentTimeSec,
                        durationSec = durationSec,
                        isPlaying = isPlaying,
                        enabled = !isExporting,
                        onSeekStart = {
                            isScrubbing = true
                            isPlaying = false
                            currentTimeSec = it
                        },
                        onSeekFinished = {
                            isScrubbing = false
                            seekTo(currentTimeSec, precise = true)
                        },
                        onJumpStart = {
                            isPlaying = false
                            seekTo(0.0, precise = true)
                        },
                        onTogglePlay = {
                            if (!isPlaying && currentTimeSec >= durationSec - 0.1) {
                                currentTimeSec = 0.0
                            }
                            isPlaying = !isPlaying
                        },
                        onJumpEnd = {
                            isPlaying = false
                            seekTo((durationSec - 0.05).coerceAtLeast(0.0), precise = true)
                        }
                    )

                    LutControlDeck(
                        controller = lutController,
                        onPickCustomCube = { cubePickerLauncher.launch(arrayOf("*/*")) },
                        onStatus = { status = it }
                    )

                    VideoExportDeck(
                        selectedResolution = selectedResolution,
                        showMenu = showResolutionMenu,
                        onToggleMenu = { showResolutionMenu = it },
                        onSelectResolution = {
                            selectedResolution = it
                            showResolutionMenu = false
                        },
                        isExporting = isExporting,
                        exportProgress = exportProgress,
                        onExport = ::exportVideo
                    )

                    DarkroomStatusStrip(status = status)
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }

    if (dialogTitle != null && dialogMessage != null) {
        AlertDialog(
            onDismissRequest = {
                dialogTitle = null
                dialogMessage = null
            },
            containerColor = DarkroomColors.BgSurface,
            titleContentColor = DarkroomColors.TextPrimary,
            textContentColor = DarkroomColors.TextSecondary,
            title = { Text(text = dialogTitle.orEmpty(), fontWeight = FontWeight.SemiBold) },
            text = { Text(text = dialogMessage.orEmpty()) },
            confirmButton = {
                TextButton(
                    onClick = {
                        dialogTitle = null
                        dialogMessage = null
                        openGalleryApp(context)
                    }
                ) {
                    Text(text = "Buka Gallery", color = DarkroomColors.AccentAmber, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        dialogTitle = null
                        dialogMessage = null
                    }
                ) {
                    Text(text = "Tutup", color = DarkroomColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun VideoTimelineTransportCard(
    currentTimeSec: Double,
    durationSec: Double,
    isPlaying: Boolean,
    enabled: Boolean,
    onSeekStart: (Double) -> Unit,
    onSeekFinished: () -> Unit,
    onJumpStart: () -> Unit,
    onTogglePlay: () -> Unit,
    onJumpEnd: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DarkroomMetrics.CardRadius))
            .background(DarkroomColors.BgSurface)
            .border(1.dp, DarkroomColors.BorderSubtle, RoundedCornerShape(DarkroomMetrics.CardRadius))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Timeline Video",
                color = DarkroomColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${formatTimecode(currentTimeSec)} / ${formatTimecode(durationSec)}",
                color = DarkroomColors.AccentAmber,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                style = TabularNumberStyle
            )
        }

        Slider(
            value = currentTimeSec.toFloat().coerceIn(0f, durationSec.toFloat().coerceAtLeast(0.1f)),
            onValueChange = { onSeekStart(it.toDouble()) },
            onValueChangeFinished = onSeekFinished,
            valueRange = 0f..durationSec.toFloat().coerceAtLeast(0.1f),
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = DarkroomColors.TextPrimary,
                activeTrackColor = DarkroomColors.AccentAmber,
                inactiveTrackColor = DarkroomColors.BgRaised
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TransportButton(
                label = "Awal",
                iconRes = R.drawable.solar_skip_previous_linear,
                primary = false,
                enabled = enabled,
                onClick = onJumpStart,
                modifier = Modifier.weight(1f)
            )
            TransportButton(
                label = if (isPlaying) "Jeda" else "Putar",
                iconRes = if (isPlaying) R.drawable.solar_pause_bold else R.drawable.solar_play_bold,
                primary = true,
                enabled = enabled,
                onClick = onTogglePlay,
                modifier = Modifier.weight(1.3f)
            )
            TransportButton(
                label = "Akhir",
                iconRes = R.drawable.solar_skip_next_linear,
                primary = false,
                enabled = enabled,
                onClick = onJumpEnd,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TransportButton(
    label: String,
    iconRes: Int,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (primary) DarkroomColors.AccentAmber else DarkroomColors.BgRaised
    val fg = if (primary) DarkroomColors.AccentInk else DarkroomColors.TextPrimary
    val border = if (primary) DarkroomColors.AccentAmber else DarkroomColors.BorderStrong

    Row(
        modifier = modifier
            .heightIn(min = DarkroomMetrics.MinTapHeight)
            .clip(RoundedCornerShape(DarkroomMetrics.ControlRadius))
            .background(if (enabled) bg else DarkroomColors.BgSurface)
            .border(1.dp, if (enabled) border else DarkroomColors.BorderSubtle, RoundedCornerShape(DarkroomMetrics.ControlRadius))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        StudioIcon(
            resId = iconRes,
            contentDescription = null,
            tint = if (enabled) fg else DarkroomColors.TextSecondary,
            size = 17.dp
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            color = if (enabled) fg else DarkroomColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

@Composable
private fun VideoExportDeck(
    selectedResolution: VideoExportResolution,
    showMenu: Boolean,
    onToggleMenu: (Boolean) -> Unit,
    onSelectResolution: (VideoExportResolution) -> Unit,
    isExporting: Boolean,
    exportProgress: Float,
    onExport: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DarkroomMetrics.CardRadius))
            .background(DarkroomColors.BgSurface)
            .border(1.dp, DarkroomColors.BorderSubtle, RoundedCornerShape(DarkroomMetrics.CardRadius))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = DarkroomMetrics.MinTapHeight)
                    .clip(RoundedCornerShape(DarkroomMetrics.ControlRadius))
                    .background(DarkroomColors.BgRaised)
                    .border(1.dp, DarkroomColors.BorderStrong, RoundedCornerShape(DarkroomMetrics.ControlRadius))
                    .clickable(enabled = !isExporting, role = Role.DropdownList) {
                        onToggleMenu(true)
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Resolusi Ekspor",
                    color = DarkroomColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = selectedResolution.label,
                        color = DarkroomColors.AccentAmber,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TabularNumberStyle
                    )
                    StudioIcon(
                        resId = R.drawable.solar_alt_arrow_down_linear,
                        contentDescription = null,
                        tint = DarkroomColors.TextSecondary,
                        size = 16.dp
                    )
                }
            }

            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { onToggleMenu(false) },
                containerColor = DarkroomColors.BgRaised
            ) {
                VideoExportResolution.entries.forEach { res ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = res.label,
                                color = if (res == selectedResolution) DarkroomColors.AccentAmber else DarkroomColors.TextPrimary,
                                fontWeight = if (res == selectedResolution) FontWeight.SemiBold else FontWeight.Normal,
                                style = TabularNumberStyle
                            )
                        },
                        trailingIcon = if (res == selectedResolution) {
                            {
                                StudioIcon(
                                    resId = R.drawable.solar_check_linear,
                                    contentDescription = null,
                                    tint = DarkroomColors.AccentAmber,
                                    size = 16.dp
                                )
                            }
                        } else {
                            null
                        },
                        onClick = { onSelectResolution(res) }
                    )
                }
            }
        }

        if (isExporting) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Merender video ${selectedResolution.label}...",
                        color = DarkroomColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "${(exportProgress * 100f).roundToInt()}%",
                        color = DarkroomColors.AccentAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TabularNumberStyle
                    )
                }
                LinearProgressIndicator(
                    progress = { exportProgress.coerceIn(0f, 1f) },
                    color = DarkroomColors.AccentAmber,
                    trackColor = DarkroomColors.BgRaised,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }
        }

        DarkroomPrimaryButton(
            label = if (isExporting) "Mengekspor Video..." else "Simpan Video (.mp4) ke Galeri",
            iconRes = R.drawable.solar_download_minimalistic_linear,
            onClick = onExport,
            isLoading = isExporting,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
