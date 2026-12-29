package com.vectronix89.lutcamera.ui.theme

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.vectronix89.lutcamera.R
import com.vectronix89.lutcamera.lut.CubeLutData
import com.vectronix89.lutcamera.lut.CubeLutParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * WCAG AA verified Darkroom Studio color palette (see DESIGN.md).
 */
object DarkroomColors {
    val BgCanvas = Color(0xFF0E0F12)
    val BgSurface = Color(0xFF17191E)
    val BgRaised = Color(0xFF22252D)
    val BorderStrong = Color(0xFF788194)
    val BorderSubtle = Color(0xFF353A46)
    val TextPrimary = Color(0xFFF3F4F6)
    val TextSecondary = Color(0xFFB0B6C3)
    val AccentAmber = Color(0xFFE5A03B)
    val AccentInk = Color(0xFF0E0F12)
    val RecordRed = Color(0xFFC81E1E)
    val ErrorRed = Color(0xFFF87171)
    val SuccessGreen = Color(0xFF34D399)
    val ScrimDark = Color(0xCC0E0F12)
}

object DarkroomMetrics {
    val ViewportRadius = 16.dp
    val CardRadius = 12.dp
    val ControlRadius = 8.dp
    val MinTapHeight = 44.dp
}

private val DarkroomColorScheme = darkColorScheme(
    primary = DarkroomColors.AccentAmber,
    onPrimary = DarkroomColors.AccentInk,
    secondary = DarkroomColors.BgRaised,
    onSecondary = DarkroomColors.TextPrimary,
    background = DarkroomColors.BgCanvas,
    onBackground = DarkroomColors.TextPrimary,
    surface = DarkroomColors.BgSurface,
    onSurface = DarkroomColors.TextPrimary,
    surfaceVariant = DarkroomColors.BgRaised,
    onSurfaceVariant = DarkroomColors.TextSecondary,
    outline = DarkroomColors.BorderStrong,
    outlineVariant = DarkroomColors.BorderSubtle,
    error = DarkroomColors.ErrorRed,
    onError = DarkroomColors.AccentInk
)

val TabularNumberStyle: TextStyle = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun DarkroomTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkroomColorScheme,
        content = content
    )
}

enum class StudioScreen {
    HOME,
    LIVE_CAMERA,
    PHOTO,
    VIDEO
}

enum class StatusTone {
    NEUTRAL,
    SUCCESS,
    ERROR
}

data class StudioStatus(
    val message: String,
    val tone: StatusTone = StatusTone.NEUTRAL
)

enum class ActiveLutSelection {
    ORIGINAL,
    ETERNA,
    CLASSIC_CHROME,
    CUSTOM
}

class StudioLutController {
    var selection by mutableStateOf(ActiveLutSelection.ETERNA)
        private set
    var activeLut by mutableStateOf<CubeLutData?>(null)
        private set
    var activeLutName by mutableStateOf("Eterna Cinema")
        private set
    var customLut by mutableStateOf<CubeLutData?>(null)
        private set
    var customLutName by mutableStateOf<String?>(null)
        private set
    var lutIntensity by mutableFloatStateOf(0.85f)

    private var cachedEterna: CubeLutData? = null
    private var cachedClassicChrome: CubeLutData? = null

    suspend fun ensureDefaultLoaded(context: Context): StudioStatus? {
        if (activeLut != null || selection == ActiveLutSelection.ORIGINAL) return null
        return selectBundled(context, ActiveLutSelection.ETERNA)
    }

    fun selectOriginal(): StudioStatus {
        selection = ActiveLutSelection.ORIGINAL
        activeLut = null
        activeLutName = "Asli"
        return StudioStatus("Mode Asli aktif tanpa 3D LUT.", StatusTone.NEUTRAL)
    }

    suspend fun selectBundled(context: Context, target: ActiveLutSelection): StudioStatus {
        val (resId, label) = when (target) {
            ActiveLutSelection.ETERNA -> R.raw.eterna_sample_33 to "Eterna Cinema"
            ActiveLutSelection.CLASSIC_CHROME -> R.raw.classic_chrome_33 to "Classic Chrome"
            else -> return selectOriginal()
        }
        val cached = when (target) {
            ActiveLutSelection.ETERNA -> cachedEterna
            ActiveLutSelection.CLASSIC_CHROME -> cachedClassicChrome
            else -> null
        }
        return if (cached != null) {
            selection = target
            activeLut = cached
            activeLutName = label
            StudioStatus("LUT $label aktif (${cached.size}^3).", StatusTone.SUCCESS)
        } else {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.resources.openRawResource(resId).use { input ->
                        CubeLutParser.parse(input, fallbackTitle = label)
                    }
                }
            }
            result.fold(
                onSuccess = { parsed ->
                    if (target == ActiveLutSelection.ETERNA) cachedEterna = parsed
                    if (target == ActiveLutSelection.CLASSIC_CHROME) cachedClassicChrome = parsed
                    selection = target
                    activeLut = parsed
                    activeLutName = label
                    StudioStatus("LUT $label aktif (${parsed.size}^3).", StatusTone.SUCCESS)
                },
                onFailure = { err ->
                    StudioStatus("Gagal memuat LUT $label: ${err.message ?: "error"}", StatusTone.ERROR)
                }
            )
        }
    }

    fun selectCustomSaved(): StudioStatus? {
        val lut = customLut ?: return null
        val name = customLutName ?: lut.title
        selection = ActiveLutSelection.CUSTOM
        activeLut = lut
        activeLutName = name
        return StudioStatus("LUT $name aktif (${lut.size}^3).", StatusTone.SUCCESS)
    }

    fun applyLoadedCustomLut(lut: CubeLutData, displayName: String): StudioStatus {
        val cleanName = displayName.removeSuffix(".cube").removeSuffix(".CUBE").ifBlank { lut.title }
        customLut = lut
        customLutName = cleanName
        selection = ActiveLutSelection.CUSTOM
        activeLut = lut
        activeLutName = cleanName
        return StudioStatus("LUT lokal \"$cleanName\" dimuat (${lut.size}^3).", StatusTone.SUCCESS)
    }

    fun readoutLabel(): String {
        val lut = activeLut ?: return "Asli (tanpa LUT)"
        val pct = (lutIntensity * 100f).roundToInt()
        return "$activeLutName (${lut.size}^3, $pct%)"
    }

    fun shortLabel(): String {
        if (activeLut == null) return "Asli"
        val pct = (lutIntensity * 100f).roundToInt()
        return "$activeLutName $pct%"
    }
}
