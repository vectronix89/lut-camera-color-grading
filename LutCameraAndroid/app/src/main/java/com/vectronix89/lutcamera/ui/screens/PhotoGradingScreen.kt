package com.vectronix89.lutcamera.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vectronix89.lutcamera.R
import com.vectronix89.lutcamera.lut.CubeLutParser
import com.vectronix89.lutcamera.rendering.PhotoLutProcessor
import com.vectronix89.lutcamera.ui.components.BeforeAfterMonitor
import com.vectronix89.lutcamera.ui.components.DarkroomEmptyState
import com.vectronix89.lutcamera.ui.components.DarkroomPrimaryButton
import com.vectronix89.lutcamera.ui.components.DarkroomSecondaryButton
import com.vectronix89.lutcamera.ui.components.DarkroomStatusStrip
import com.vectronix89.lutcamera.ui.components.LutControlDeck
import com.vectronix89.lutcamera.ui.components.StudioTopBar
import com.vectronix89.lutcamera.ui.components.createCalibrationBitmap
import com.vectronix89.lutcamera.ui.components.decodeSampledBitmap
import com.vectronix89.lutcamera.ui.components.openGalleryApp
import com.vectronix89.lutcamera.ui.components.resolveFileName
import com.vectronix89.lutcamera.ui.components.saveBitmapToGallery
import com.vectronix89.lutcamera.ui.components.scaleDownIfNeeded
import com.vectronix89.lutcamera.ui.theme.DarkroomColors
import com.vectronix89.lutcamera.ui.theme.StatusTone
import com.vectronix89.lutcamera.ui.theme.StudioLutController
import com.vectronix89.lutcamera.ui.theme.StudioStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PhotoGradingScreen(
    lutController: StudioLutController,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var fullSourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewSourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewGradedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var splitRatio by remember { mutableFloatStateOf(0.5f) }
    var isRenderingPreview by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var status by remember {
        mutableStateOf(StudioStatus("Pilih gambar dari Galeri untuk memulai grading 3D LUT.", StatusTone.NEUTRAL))
    }
    var dialogTitle by remember { mutableStateOf<String?>(null) }
    var dialogMessage by remember { mutableStateOf<String?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            status = StudioStatus("Memuat gambar dari Galeri...", StatusTone.NEUTRAL)
            val decoded = withContext(Dispatchers.IO) {
                decodeSampledBitmap(context, uri, maxDim = 2560)
            }
            if (decoded == null) {
                status = StudioStatus("Gagal membaca gambar terpilih.", StatusTone.ERROR)
                return@launch
            }
            fullSourceBitmap = decoded
            previewSourceBitmap = withContext(Dispatchers.Default) {
                scaleDownIfNeeded(decoded, 1280)
            }
            status = StudioStatus("Gambar dimuat (${decoded.width}x${decoded.height}). Geser monitor untuk membandingkan.", StatusTone.SUCCESS)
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

    LaunchedEffect(previewSourceBitmap, lutController.activeLut, lutController.lutIntensity) {
        val src = previewSourceBitmap
        if (src == null) {
            previewGradedBitmap = null
            return@LaunchedEffect
        }
        isRenderingPreview = true
        val graded = withContext(Dispatchers.Default) {
            PhotoLutProcessor.applyTrilinear(src, lutController.activeLut, lutController.lutIntensity)
        }
        previewGradedBitmap = graded
        isRenderingPreview = false
    }

    fun pickFromGallery() {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    fun loadCalibrationCard() {
        scope.launch {
            val card = withContext(Dispatchers.Default) { createCalibrationBitmap() }
            fullSourceBitmap = card
            previewSourceBitmap = card
            status = StudioStatus("Kartu warna uji dimuat. Coba ganti profil LUT atau geser intensitas.", StatusTone.NEUTRAL)
        }
    }

    fun saveFullResolutionPhoto() {
        val source = fullSourceBitmap ?: return
        if (isSaving) return
        isSaving = true
        status = StudioStatus("Merender gambar resolusi penuh dan menyimpan...", StatusTone.NEUTRAL)
        scope.launch {
            val saved = withContext(Dispatchers.Default) {
                val rendered = PhotoLutProcessor.applyTrilinear(
                    source = source,
                    lut = lutController.activeLut,
                    intensity = lutController.lutIntensity
                )
                val ok = withContext(Dispatchers.IO) {
                    saveBitmapToGallery(context, rendered)
                }
                if (rendered !== source) rendered.recycle()
                ok
            }
            isSaving = false
            if (saved) {
                status = StudioStatus("Gambar LUT berhasil disimpan ke Galeri.", StatusTone.SUCCESS)
                dialogTitle = "Gambar Tersimpan"
                dialogMessage = "Gambar dengan profil ${lutController.shortLabel()} berhasil disimpan ke Galeri (Pictures/LUTCamera)."
            } else {
                status = StudioStatus("Gagal menyimpan gambar ke Galeri.", StatusTone.ERROR)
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
            title = "Grading Gambar",
            onBack = onBack,
            trailing = if (previewSourceBitmap != null) {
                {
                    DarkroomSecondaryButton(
                        label = "Ganti",
                        iconRes = R.drawable.solar_gallery_add_linear,
                        onClick = ::pickFromGallery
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
            val before = previewSourceBitmap
            val after = previewGradedBitmap ?: before

            if (before == null || after == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DarkroomEmptyState(
                            iconRes = R.drawable.solar_gallery_linear,
                            title = "Belum Ada Gambar Dipilih",
                            subtitle = "Muat gambar dari Galeri untuk pratinjau Sebelum/Sesudah dengan 3D LUT bawaan atau file .cube lokal.",
                            primaryLabel = "Pilih Gambar dari Galeri",
                            primaryIconRes = R.drawable.solar_gallery_add_linear,
                            onPrimaryClick = ::pickFromGallery,
                            secondaryLabel = "Gunakan Kartu Warna Uji",
                            secondaryIconRes = R.drawable.solar_camera_linear,
                            onSecondaryClick = ::loadCalibrationCard
                        )
                        DarkroomStatusStrip(status = status)
                    }
                }
            } else if (isWide) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    BeforeAfterMonitor(
                        beforeBitmap = before,
                        afterBitmap = after,
                        splitRatio = splitRatio,
                        onSplitChange = { splitRatio = it },
                        isRendering = isRenderingPreview,
                        modifier = Modifier
                            .weight(1.25f)
                            .fillMaxHeight()
                    )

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
                        DarkroomPrimaryButton(
                            label = if (isSaving) "Menyimpan Gambar..." else "Simpan Gambar ke Galeri",
                            iconRes = R.drawable.solar_download_minimalistic_linear,
                            onClick = ::saveFullResolutionPhoto,
                            isLoading = isSaving,
                            modifier = Modifier.fillMaxWidth()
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
                        isRendering = isRenderingPreview,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(4f / 3f)
                            .heightIn(min = 240.dp, max = 380.dp)
                    )

                    LutControlDeck(
                        controller = lutController,
                        onPickCustomCube = { cubePickerLauncher.launch(arrayOf("*/*")) },
                        onStatus = { status = it }
                    )

                    DarkroomPrimaryButton(
                        label = if (isSaving) "Menyimpan Gambar..." else "Simpan Gambar ke Galeri",
                        iconRes = R.drawable.solar_download_minimalistic_linear,
                        onClick = ::saveFullResolutionPhoto,
                        isLoading = isSaving,
                        modifier = Modifier.fillMaxWidth()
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
