package com.vectronix89.lutcamera.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.vectronix89.lutcamera.R
import com.vectronix89.lutcamera.lut.CubeLutParser
import com.vectronix89.lutcamera.rendering.CameraXLiveLutView
import com.vectronix89.lutcamera.rendering.LiveCameraController
import com.vectronix89.lutcamera.rendering.VideoExportResolution
import com.vectronix89.lutcamera.rendering.VideoLutExporter
import com.vectronix89.lutcamera.ui.components.AnimatedCameraRotateIcon
import com.vectronix89.lutcamera.ui.components.AnimatedGearIcon
import com.vectronix89.lutcamera.ui.components.DarkroomPrimaryButton
import com.vectronix89.lutcamera.ui.components.DarkroomSecondaryButton
import com.vectronix89.lutcamera.ui.components.DarkroomStatusStrip
import com.vectronix89.lutcamera.ui.components.LutControlDeck
import com.vectronix89.lutcamera.ui.components.StudioIcon
import com.vectronix89.lutcamera.ui.components.StudioSelectableChip
import com.vectronix89.lutcamera.ui.components.deleteQuietly
import com.vectronix89.lutcamera.ui.components.formatTimecode
import com.vectronix89.lutcamera.ui.components.openAppSettings
import com.vectronix89.lutcamera.ui.components.openGalleryApp
import com.vectronix89.lutcamera.ui.components.rememberReducedMotion
import com.vectronix89.lutcamera.ui.components.resolveFileName
import com.vectronix89.lutcamera.ui.components.saveBitmapToGallery
import com.vectronix89.lutcamera.ui.theme.DarkroomColors
import com.vectronix89.lutcamera.ui.theme.DarkroomMetrics
import com.vectronix89.lutcamera.ui.theme.StatusTone
import com.vectronix89.lutcamera.ui.theme.StudioLutController
import com.vectronix89.lutcamera.ui.theme.StudioStatus
import com.vectronix89.lutcamera.ui.theme.TabularNumberStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class LiveCaptureMode {
    PHOTO,
    VIDEO
}

@Composable
fun LiveCameraScreen(
    lutController: StudioLutController,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberReducedMotion()
    val configuration = LocalConfiguration.current

    val cameraController = remember { LiveCameraController() }
    var captureMode by remember { mutableStateOf(LiveCaptureMode.PHOTO) }
    var selectedResolution by remember { mutableStateOf(VideoExportResolution.RES_1080P) }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flipTriggerCount by remember { mutableIntStateOf(0) }
    var showConfigDrawer by remember { mutableStateOf(false) }

    var isCapturingPhoto by remember { mutableStateOf(false) }
    var isRecordingVideo by remember { mutableStateOf(false) }
    var isFinalizingVideo by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableDoubleStateOf(0.0) }
    var status by remember { mutableStateOf<StudioStatus?>(null) }
    var dialogTitle by remember { mutableStateOf<String?>(null) }
    var dialogMessage by remember { mutableStateOf<String?>(null) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            status = StudioStatus("Izin kamera ditolak. Aktifkan di Pengaturan perangkat.", StatusTone.ERROR)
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
                onSuccess = { parsed ->
                    status = lutController.applyLoadedCustomLut(parsed, fileName)
                },
                onFailure = { err ->
                    status = StudioStatus("Gagal memuat .cube: ${err.message ?: "format tidak didukung"}", StatusTone.ERROR)
                }
            )
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun triggerCaptureToggle() {
        if (!hasCameraPermission || isCapturingPhoto || isFinalizingVideo) return
        if (captureMode == LiveCaptureMode.PHOTO) {
            isCapturingPhoto = true
            cameraController.capturePhoto { bitmap ->
                if (bitmap == null) {
                    isCapturingPhoto = false
                    status = StudioStatus("Gagal mengambil frame dari kamera.", StatusTone.ERROR)
                    return@capturePhoto
                }
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        val ok = saveBitmapToGallery(context, bitmap)
                        bitmap.recycle()
                        ok
                    }
                    isCapturingPhoto = false
                    if (saved) {
                        status = StudioStatus("Foto LUT tersimpan ke Galeri.", StatusTone.SUCCESS)
                        dialogTitle = "Foto Tersimpan"
                        dialogMessage = "Foto dengan profil ${lutController.shortLabel()} berhasil disimpan ke Galeri (Pictures/LUTCamera)."
                    } else {
                        status = StudioStatus("Gagal menyimpan foto ke Galeri.", StatusTone.ERROR)
                    }
                }
            }
        } else {
            if (!isRecordingVideo) {
                showConfigDrawer = false
                recordingSeconds = 0.0
                val err = cameraController.startRecording(
                    context = context,
                    resolution = selectedResolution,
                    onDurationSeconds = { sec -> recordingSeconds = sec }
                )
                if (err != null) {
                    status = StudioStatus(err, StatusTone.ERROR)
                } else {
                    isRecordingVideo = true
                    status = StudioStatus("Merekam video LUT (${selectedResolution.label})...", StatusTone.NEUTRAL)
                }
            } else {
                isRecordingVideo = false
                isFinalizingVideo = true
                status = StudioStatus("Menyimpan rekaman video ke Galeri...", StatusTone.NEUTRAL)
                cameraController.stopRecording { file ->
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            if (file == null) {
                                false
                            } else {
                                val ok = VideoLutExporter.saveMp4FileToGallery(context, file, selectedResolution)
                                deleteQuietly(file)
                                ok
                            }
                        }
                        isFinalizingVideo = false
                        if (saved) {
                            status = StudioStatus("Video LUT tersimpan ke Galeri.", StatusTone.SUCCESS)
                            dialogTitle = "Video Tersimpan"
                            dialogMessage = "Rekaman video ${selectedResolution.label} dengan profil ${lutController.shortLabel()} berhasil disimpan ke Galeri (Movies/LUTCamera)."
                        } else {
                            status = StudioStatus("Gagal menyimpan rekaman video.", StatusTone.ERROR)
                        }
                    }
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE || maxWidth > maxHeight

        // Edge-to-edge Live OpenGL ES 3.0 Camera Viewfinder
        if (hasCameraPermission) {
            CameraXLiveLutView(
                controller = cameraController,
                lut = lutController.activeLut,
                intensity = lutController.lutIntensity,
                lensFacing = lensFacing,
                resolution = selectedResolution,
                modifier = Modifier.fillMaxSize(),
                onStatusChanged = { msg ->
                    if (!isRecordingVideo && !isFinalizingVideo) {
                        status = StudioStatus(msg, StatusTone.NEUTRAL)
                    }
                }
            )
        } else {
            // Honest permission overlay
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DarkroomColors.BgCanvas)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 360.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StudioIcon(
                        resId = R.drawable.solar_camera_off_linear,
                        contentDescription = null,
                        tint = DarkroomColors.AccentAmber,
                        size = 44.dp
                    )
                    Text(
                        text = "Akses Kamera Diperlukan",
                        color = DarkroomColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Izinkan akses kamera untuk melihat pratinjau 3D LUT real-time, mengambil foto, dan merekam video.",
                        color = DarkroomColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    DarkroomPrimaryButton(
                        label = "Izinkan Kamera",
                        iconRes = R.drawable.solar_camera_linear,
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    DarkroomSecondaryButton(
                        label = "Buka Pengaturan",
                        iconRes = R.drawable.solar_settings_linear,
                        onClick = { openAppSettings(context) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Top HUD: Back, Readout / REC indicator, Flip Camera
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(
                    start = 14.dp,
                    end = if (isLandscape) 104.dp else 14.dp,
                    top = 10.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            HudCircleButton(
                accessibilityLabel = "Kembali ke Beranda",
                onClick = {
                    if (!isRecordingVideo && !isFinalizingVideo) onBack()
                }
            ) {
                StudioIcon(
                    resId = R.drawable.solar_alt_arrow_left_linear,
                    contentDescription = null,
                    tint = DarkroomColors.TextPrimary,
                    size = 20.dp
                )
            }

            // Center Readout Pill
            if (isRecordingVideo) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(DarkroomMetrics.ControlRadius))
                        .background(DarkroomColors.RecordRed)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioIcon(
                        resId = R.drawable.solar_videocamera_record_bold,
                        contentDescription = null,
                        tint = Color.White,
                        size = 15.dp
                    )
                    Text(
                        text = "REC ${formatTimecode(recordingSeconds)}",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TabularNumberStyle
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(DarkroomMetrics.ControlRadius))
                        .background(DarkroomColors.ScrimDark)
                        .border(1.dp, DarkroomColors.BorderSubtle, RoundedCornerShape(DarkroomMetrics.ControlRadius))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = lutController.shortLabel(),
                        color = DarkroomColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        style = TabularNumberStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = selectedResolution.label,
                        color = DarkroomColors.AccentAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TabularNumberStyle
                    )
                }
            }

            HudCircleButton(
                accessibilityLabel = "Ganti Kamera Depan atau Belakang",
                onClick = {
                    if (!isRecordingVideo && !isFinalizingVideo) {
                        flipTriggerCount += 1
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                    }
                }
            ) {
                AnimatedCameraRotateIcon(
                    triggerCount = flipTriggerCount,
                    tint = DarkroomColors.TextPrimary,
                    size = 20.dp
                )
            }
        }

        // Floating Configuration Drawer (toggled by Gear button)
        val drawerEnter = if (reducedMotion) EnterTransition.None else fadeIn() + slideInVertically { it / 4 }
        val drawerExit = if (reducedMotion) ExitTransition.None else fadeOut() + slideOutVertically { it / 4 }

        AnimatedVisibility(
            visible = showConfigDrawer && !isRecordingVideo,
            enter = drawerEnter,
            exit = drawerExit,
            modifier = Modifier
                .align(if (isLandscape) Alignment.CenterStart else Alignment.BottomCenter)
                .then(
                    if (isLandscape) {
                        Modifier
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .displayCutoutPadding()
                            .padding(start = 14.dp, end = 104.dp, top = 62.dp, bottom = 14.dp)
                            .widthIn(max = 420.dp)
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(start = 14.dp, end = 14.dp, bottom = 114.dp)
                    }
                )
        ) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(DarkroomMetrics.ViewportRadius))
                    .background(DarkroomColors.BgCanvas.copy(alpha = 0.94f))
                    .border(1.dp, DarkroomColors.BorderStrong, RoundedCornerShape(DarkroomMetrics.ViewportRadius))
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Konfigurasi Kamera",
                        color = DarkroomColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = selectedResolution.label,
                        color = DarkroomColors.AccentAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TabularNumberStyle
                    )
                }

                // 720p - 8K resolution chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Resolusi (720p - 8K)",
                        color = DarkroomColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VideoExportResolution.entries.forEach { res ->
                            StudioSelectableChip(
                                label = res.label,
                                selected = selectedResolution == res,
                                onClick = {
                                    selectedResolution = res
                                    status = StudioStatus("Resolusi diatur ke ${res.label}.", StatusTone.NEUTRAL)
                                }
                            )
                        }
                    }
                }

                LutControlDeck(
                    controller = lutController,
                    onPickCustomCube = { cubePickerLauncher.launch(arrayOf("*/*")) },
                    onStatus = { status = it }
                )

                val currentStatus = status
                if (currentStatus != null) {
                    DarkroomStatusStrip(status = currentStatus)
                }
            }
        }

        // Primary 4-button Studio Control Dock: Photo, Video, Capture Toggle, Gear
        if (isLandscape) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .background(DarkroomColors.ScrimDark)
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 12.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                CameraModeTileButton(
                    label = "Foto",
                    iconRes = if (captureMode == LiveCaptureMode.PHOTO) R.drawable.solar_camera_bold else R.drawable.solar_camera_linear,
                    selected = captureMode == LiveCaptureMode.PHOTO,
                    enabled = !isRecordingVideo && !isFinalizingVideo,
                    onClick = { captureMode = LiveCaptureMode.PHOTO }
                )
                CameraModeTileButton(
                    label = "Video",
                    iconRes = if (captureMode == LiveCaptureMode.VIDEO) R.drawable.solar_videocamera_bold else R.drawable.solar_videocamera_linear,
                    selected = captureMode == LiveCaptureMode.VIDEO,
                    enabled = !isRecordingVideo && !isFinalizingVideo,
                    onClick = { captureMode = LiveCaptureMode.VIDEO }
                )
                ShutterToggleButton(
                    mode = captureMode,
                    isRecording = isRecordingVideo,
                    isBusy = isCapturingPhoto || isFinalizingVideo,
                    enabled = hasCameraPermission,
                    onClick = ::triggerCaptureToggle
                )
                GearToggleButton(
                    isOpen = showConfigDrawer,
                    enabled = !isRecordingVideo,
                    onClick = { showConfigDrawer = !showConfigDrawer }
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(DarkroomColors.ScrimDark)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.align(Alignment.CenterStart),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CameraModeTileButton(
                        label = "Foto",
                        iconRes = if (captureMode == LiveCaptureMode.PHOTO) R.drawable.solar_camera_bold else R.drawable.solar_camera_linear,
                        selected = captureMode == LiveCaptureMode.PHOTO,
                        enabled = !isRecordingVideo && !isFinalizingVideo,
                        onClick = { captureMode = LiveCaptureMode.PHOTO }
                    )
                    CameraModeTileButton(
                        label = "Video",
                        iconRes = if (captureMode == LiveCaptureMode.VIDEO) R.drawable.solar_videocamera_bold else R.drawable.solar_videocamera_linear,
                        selected = captureMode == LiveCaptureMode.VIDEO,
                        enabled = !isRecordingVideo && !isFinalizingVideo,
                        onClick = { captureMode = LiveCaptureMode.VIDEO }
                    )
                }

                Box(modifier = Modifier.align(Alignment.Center)) {
                    ShutterToggleButton(
                        mode = captureMode,
                        isRecording = isRecordingVideo,
                        isBusy = isCapturingPhoto || isFinalizingVideo,
                        enabled = hasCameraPermission,
                        onClick = ::triggerCaptureToggle
                    )
                }

                Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                    GearToggleButton(
                        isOpen = showConfigDrawer,
                        enabled = !isRecordingVideo,
                        onClick = { showConfigDrawer = !showConfigDrawer }
                    )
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
private fun HudCircleButton(
    accessibilityLabel: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(44.dp)
            .semantics { contentDescription = accessibilityLabel }
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        shape = CircleShape,
        color = DarkroomColors.ScrimDark,
        border = BorderStroke(1.dp, DarkroomColors.BorderSubtle)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun CameraModeTileButton(
    label: String,
    iconRes: Int,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val bg = if (selected) DarkroomColors.AccentAmber else DarkroomColors.BgRaised
    val fg = if (selected) DarkroomColors.AccentInk else DarkroomColors.TextPrimary
    val border = if (selected) DarkroomColors.AccentAmber else DarkroomColors.BorderStrong

    Column(
        modifier = Modifier
            .widthIn(min = 58.dp)
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(DarkroomMetrics.ControlRadius))
            .background(if (enabled) bg else DarkroomColors.BgSurface)
            .border(1.dp, if (enabled) border else DarkroomColors.BorderSubtle, RoundedCornerShape(DarkroomMetrics.ControlRadius))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        StudioIcon(
            resId = iconRes,
            contentDescription = null,
            tint = if (enabled) fg else DarkroomColors.TextSecondary,
            size = 19.dp
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = if (enabled) fg else DarkroomColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

@Composable
private fun ShutterToggleButton(
    mode: LiveCaptureMode,
    isRecording: Boolean,
    isBusy: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val ringColor = when {
        mode == LiveCaptureMode.VIDEO -> DarkroomColors.RecordRed
        else -> DarkroomColors.AccentAmber
    }
    val label = when {
        mode == LiveCaptureMode.PHOTO -> "Ambil foto dan simpan"
        isRecording -> "Hentikan rekaman video dan simpan"
        else -> "Mulai rekam video"
    }

    Box(
        modifier = Modifier
            .size(68.dp)
            .semantics { contentDescription = label }
            .clip(CircleShape)
            .border(3.dp, if (enabled) ringColor else DarkroomColors.BorderSubtle, CircleShape)
            .clickable(enabled = enabled && !isBusy, role = Role.Button, onClick = onClick)
            .padding(6.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            isBusy -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.5.dp,
                    color = ringColor
                )
            }
            mode == LiveCaptureMode.VIDEO && isRecording -> {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(DarkroomColors.RecordRed)
                )
            }
            mode == LiveCaptureMode.VIDEO -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(DarkroomColors.RecordRed)
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(DarkroomColors.TextPrimary)
                )
            }
        }
    }
}

@Composable
private fun GearToggleButton(
    isOpen: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val bg = if (isOpen) DarkroomColors.AccentAmber else DarkroomColors.BgRaised
    val fg = if (isOpen) DarkroomColors.AccentInk else DarkroomColors.TextPrimary
    val border = if (isOpen) DarkroomColors.AccentAmber else DarkroomColors.BorderStrong

    Column(
        modifier = Modifier
            .widthIn(min = 58.dp)
            .heightIn(min = 52.dp)
            .semantics { contentDescription = if (isOpen) "Tutup menu konfigurasi" else "Buka menu konfigurasi" }
            .clip(RoundedCornerShape(DarkroomMetrics.ControlRadius))
            .background(if (enabled) bg else DarkroomColors.BgSurface)
            .border(1.dp, if (enabled) border else DarkroomColors.BorderSubtle, RoundedCornerShape(DarkroomMetrics.ControlRadius))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AnimatedGearIcon(
            isOpen = isOpen,
            tint = if (enabled) fg else DarkroomColors.TextSecondary,
            size = 20.dp
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "Atur",
            color = if (enabled) fg else DarkroomColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = if (isOpen) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}
