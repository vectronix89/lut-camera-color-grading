package com.vectronix89.lutcamera.ui.components

import android.graphics.Bitmap
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vectronix89.lutcamera.R
import com.vectronix89.lutcamera.ui.theme.ActiveLutSelection
import com.vectronix89.lutcamera.ui.theme.DarkroomColors
import com.vectronix89.lutcamera.ui.theme.DarkroomMetrics
import com.vectronix89.lutcamera.ui.theme.StatusTone
import com.vectronix89.lutcamera.ui.theme.StudioLutController
import com.vectronix89.lutcamera.ui.theme.StudioStatus
import com.vectronix89.lutcamera.ui.theme.TabularNumberStyle
import kotlin.math.roundToInt

/**
 * Checks whether system animations are reduced/disabled in Android accessibility settings.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Renders a Solar icon from godwin159/icons-d2 (CC BY 4.0).
 */
@Composable
fun StudioIcon(
    @DrawableRes resId: Int,
    contentDescription: String?,
    tint: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Image(
        painter = painterResource(id = resId),
        contentDescription = contentDescription,
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier.size(size)
    )
}

@Composable
fun AnimatedGearIcon(
    isOpen: Boolean,
    tint: Color,
    size: Dp = 22.dp
) {
    val reducedMotion = rememberReducedMotion()
    val targetAngle = if (isOpen) 90f else 0f
    val angle by animateFloatAsState(
        targetValue = targetAngle,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 220),
        label = "gear_rotation"
    )
    StudioIcon(
        resId = R.drawable.solar_settings_linear,
        contentDescription = null,
        tint = tint,
        size = size,
        modifier = Modifier.rotate(angle)
    )
}

@Composable
fun AnimatedCameraRotateIcon(
    triggerCount: Int,
    tint: Color,
    size: Dp = 20.dp
) {
    val reducedMotion = rememberReducedMotion()
    val angle by animateFloatAsState(
        targetValue = triggerCount * 180f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 260),
        label = "camera_flip_rotation"
    )
    StudioIcon(
        resId = R.drawable.solar_camera_rotate_linear,
        contentDescription = null,
        tint = tint,
        size = size,
        modifier = Modifier.rotate(angle)
    )
}

@Composable
fun AnimatedDownloadIcon(
    isActive: Boolean,
    tint: Color,
    size: Dp = 18.dp
) {
    val reducedMotion = rememberReducedMotion()
    val yOffset by animateDpAsState(
        targetValue = if (isActive && !reducedMotion) 2.dp else 0.dp,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 180),
        label = "download_nudge"
    )
    StudioIcon(
        resId = R.drawable.solar_download_minimalistic_linear,
        contentDescription = null,
        tint = tint,
        size = size,
        modifier = Modifier.offset(y = yOffset)
    )
}

@Composable
fun StudioTopBar(
    title: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkroomColors.BgSurface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = DarkroomMetrics.MinTapHeight)
                    .clip(RoundedCornerShape(DarkroomMetrics.ControlRadius))
                    .clickable(role = Role.Button, onClick = onBack)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                StudioIcon(
                    resId = R.drawable.solar_alt_arrow_left_linear,
                    contentDescription = "Kembali ke Beranda",
                    tint = DarkroomColors.TextPrimary,
                    size = 20.dp
                )
                Text(
                    text = "Beranda",
                    color = DarkroomColors.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = title,
                color = DarkroomColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (trailing != null) {
                trailing()
            }
        }
        HorizontalDivider(color = DarkroomColors.BorderSubtle, thickness = 1.dp)
    }
}

@Composable
fun DarkroomStatusStrip(
    status: StudioStatus,
    modifier: Modifier = Modifier
) {
    val (iconRes, tint) = when (status.tone) {
        StatusTone.SUCCESS -> R.drawable.solar_check_circle_linear to DarkroomColors.SuccessGreen
        StatusTone.ERROR -> R.drawable.solar_danger_triangle_linear to DarkroomColors.ErrorRed
        StatusTone.NEUTRAL -> R.drawable.solar_info_circle_linear to DarkroomColors.TextSecondary
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DarkroomMetrics.ControlRadius))
            .background(DarkroomColors.BgSurface)
            .border(1.dp, DarkroomColors.BorderSubtle, RoundedCornerShape(DarkroomMetrics.ControlRadius))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StudioIcon(
            resId = iconRes,
            contentDescription = null,
            tint = tint,
            size = 18.dp
        )
        Text(
            text = status.message,
            color = if (status.tone == StatusTone.ERROR) DarkroomColors.ErrorRed else DarkroomColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
    }
}

@Composable
fun BeforeAfterMonitor(
    beforeBitmap: Bitmap,
    afterBitmap: Bitmap,
    splitRatio: Float,
    onSplitChange: (Float) -> Unit,
    isRendering: Boolean = false,
    modifier: Modifier = Modifier
) {
    val clamped = splitRatio.coerceIn(0.05f, 0.95f)
    val beforeImage = remember(beforeBitmap) { beforeBitmap.asImageBitmap() }
    val afterImage = remember(afterBitmap) { afterBitmap.asImageBitmap() }
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(DarkroomMetrics.ViewportRadius))
            .background(DarkroomColors.BgCanvas)
            .border(1.dp, DarkroomColors.BorderSubtle, RoundedCornerShape(DarkroomMetrics.ViewportRadius))
            .semantics {
                contentDescription = "Monitor pratinjau Sebelum dan Sesudah, garis pemisah ${(clamped * 100).roundToInt()} persen"
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (size.width > 0) {
                        onSplitChange((offset.x / size.width.toFloat()).coerceIn(0.05f, 0.95f))
                    }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    if (size.width > 0) {
                        onSplitChange((change.position.x / size.width.toFloat()).coerceIn(0.05f, 0.95f))
                    }
                }
            }
    ) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val splitX = widthPx * clamped

        // Left side: Before (original)
        Image(
            bitmap = beforeImage,
            contentDescription = "Sebelum LUT",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        // Right side: After (graded), clipped from splitX to right edge
        Image(
            bitmap = afterImage,
            contentDescription = "Sesudah LUT",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    clipRect(left = size.width * clamped) {
                        this@drawWithContent.drawContent()
                    }
                }
        )

        // Vertical divider line
        Box(
            modifier = Modifier
                .offset { IntOffset((splitX - 1.dp.toPx()).roundToInt(), 0) }
                .width(2.dp)
                .fillMaxHeight()
                .background(DarkroomColors.TextPrimary)
        )

        // 44dp thumb grab handle
        val handleSizePx = with(density) { 44.dp.toPx() }
        Surface(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((splitX - handleSizePx / 2f).roundToInt(), 0) }
                .size(44.dp)
                .shadow(6.dp, CircleShape),
            shape = CircleShape,
            color = DarkroomColors.BgSurface.copy(alpha = 0.94f),
            border = BorderStroke(1.5.dp, DarkroomColors.TextPrimary)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StudioIcon(
                    resId = R.drawable.solar_alt_arrow_left_linear,
                    contentDescription = null,
                    tint = DarkroomColors.TextPrimary,
                    size = 14.dp
                )
                StudioIcon(
                    resId = R.drawable.solar_alt_arrow_right_linear,
                    contentDescription = null,
                    tint = DarkroomColors.TextPrimary,
                    size = 14.dp
                )
            }
        }

        // Corner scrim labels
        MonitorTag(
            text = "Sebelum",
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
        )
        MonitorTag(
            text = "Sesudah",
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
        )

        if (isRendering) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(DarkroomMetrics.ControlRadius))
                    .background(DarkroomColors.ScrimDark)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = DarkroomColors.AccentAmber
                )
                Text(
                    text = "Memproses LUT...",
                    color = DarkroomColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun MonitorTag(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(DarkroomColors.ScrimDark)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = DarkroomColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun LutControlDeck(
    controller: StudioLutController,
    onPickCustomCube: () -> Unit,
    onStatus: (StudioStatus) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val intensityPercent = (controller.lutIntensity * 100f).roundToInt()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DarkroomMetrics.CardRadius))
            .background(DarkroomColors.BgSurface)
            .border(1.dp, DarkroomColors.BorderSubtle, RoundedCornerShape(DarkroomMetrics.CardRadius))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Profil 3D LUT",
                color = DarkroomColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = controller.readoutLabel(),
                color = DarkroomColors.TextSecondary,
                fontSize = 12.sp,
                style = TabularNumberStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioSelectableChip(
                label = "Asli",
                selected = controller.selection == ActiveLutSelection.ORIGINAL,
                onClick = { onStatus(controller.selectOriginal()) }
            )
            StudioSelectableChip(
                label = "Eterna Cinema",
                selected = controller.selection == ActiveLutSelection.ETERNA,
                onClick = { scope.launch { onStatus(controller.selectBundled(context, ActiveLutSelection.ETERNA)) } }
            )
            StudioSelectableChip(
                label = "Classic Chrome",
                selected = controller.selection == ActiveLutSelection.CLASSIC_CHROME,
                onClick = { scope.launch { onStatus(controller.selectBundled(context, ActiveLutSelection.CLASSIC_CHROME)) } }
            )
            val customName = controller.customLutName
            if (customName != null) {
                StudioSelectableChip(
                    label = customName,
                    selected = controller.selection == ActiveLutSelection.CUSTOM,
                    onClick = { controller.selectCustomSaved()?.let(onStatus) }
                )
            }
            OutlinedButton(
                onClick = onPickCustomCube,
                shape = RoundedCornerShape(DarkroomMetrics.ControlRadius),
                border = BorderStroke(1.dp, DarkroomColors.BorderStrong),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = DarkroomColors.BgRaised,
                    contentColor = DarkroomColors.TextPrimary
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.heightIn(min = DarkroomMetrics.MinTapHeight)
            ) {
                StudioIcon(
                    resId = R.drawable.solar_add_folder_linear,
                    contentDescription = null,
                    tint = DarkroomColors.AccentAmber,
                    size = 16.dp
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Muat .cube",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Intensitas LUT",
                    color = DarkroomColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "$intensityPercent%",
                    color = DarkroomColors.AccentAmber,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TabularNumberStyle
                )
            }
            Slider(
                value = controller.lutIntensity,
                onValueChange = { controller.lutIntensity = it },
                valueRange = 0f..1f,
                enabled = controller.activeLut != null,
                colors = SliderDefaults.colors(
                    thumbColor = DarkroomColors.TextPrimary,
                    activeTrackColor = DarkroomColors.AccentAmber,
                    inactiveTrackColor = DarkroomColors.BgRaised,
                    disabledThumbColor = DarkroomColors.BorderStrong,
                    disabledActiveTrackColor = DarkroomColors.BorderSubtle,
                    disabledInactiveTrackColor = DarkroomColors.BgRaised
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun StudioSelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) DarkroomColors.AccentAmber else DarkroomColors.BgRaised
    val fg = if (selected) DarkroomColors.AccentInk else DarkroomColors.TextPrimary
    val borderColor = if (selected) DarkroomColors.AccentAmber else DarkroomColors.BorderStrong

    Box(
        modifier = modifier
            .heightIn(min = DarkroomMetrics.MinTapHeight)
            .clip(RoundedCornerShape(DarkroomMetrics.ControlRadius))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(DarkroomMetrics.ControlRadius))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun DarkroomPrimaryButton(
    label: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    containerColor: Color = DarkroomColors.AccentAmber,
    contentColor: Color = DarkroomColors.AccentInk,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = enabled && !isLoading,
        shape = RoundedCornerShape(DarkroomMetrics.CardRadius),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = DarkroomColors.BgRaised,
            disabledContentColor = DarkroomColors.TextSecondary
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = contentColor
            )
        } else {
            StudioIcon(
                resId = iconRes,
                contentDescription = null,
                tint = if (enabled) contentColor else DarkroomColors.TextSecondary,
                size = 18.dp
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun DarkroomSecondaryButton(
    label: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(DarkroomMetrics.CardRadius),
        border = BorderStroke(1.dp, if (enabled) DarkroomColors.BorderStrong else DarkroomColors.BorderSubtle),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = DarkroomColors.BgRaised,
            contentColor = DarkroomColors.TextPrimary,
            disabledContainerColor = DarkroomColors.BgSurface,
            disabledContentColor = DarkroomColors.TextSecondary
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        StudioIcon(
            resId = iconRes,
            contentDescription = null,
            tint = if (enabled) DarkroomColors.TextPrimary else DarkroomColors.TextSecondary,
            size = 18.dp
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun DarkroomEmptyState(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    primaryLabel: String,
    @DrawableRes primaryIconRes: Int,
    onPrimaryClick: () -> Unit,
    secondaryLabel: String? = null,
    @DrawableRes secondaryIconRes: Int? = null,
    onSecondaryClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DarkroomMetrics.ViewportRadius))
            .background(DarkroomColors.BgSurface)
            .border(1.dp, DarkroomColors.BorderSubtle, RoundedCornerShape(DarkroomMetrics.ViewportRadius))
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StudioIcon(
            resId = iconRes,
            contentDescription = null,
            tint = DarkroomColors.AccentAmber,
            size = 40.dp
        )
        Text(
            text = title,
            color = DarkroomColors.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = subtitle,
            color = DarkroomColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        DarkroomPrimaryButton(
            label = primaryLabel,
            iconRes = primaryIconRes,
            onClick = onPrimaryClick,
            modifier = Modifier.widthIn(min = 220.dp)
        )
        if (secondaryLabel != null && secondaryIconRes != null && onSecondaryClick != null) {
            DarkroomSecondaryButton(
                label = secondaryLabel,
                iconRes = secondaryIconRes,
                onClick = onSecondaryClick,
                modifier = Modifier.widthIn(min = 220.dp)
            )
        }
    }
}
