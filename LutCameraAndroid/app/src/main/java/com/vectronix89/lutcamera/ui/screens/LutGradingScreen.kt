package com.vectronix89.lutcamera.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vectronix89.lutcamera.R
import com.vectronix89.lutcamera.ui.components.StudioIcon
import com.vectronix89.lutcamera.ui.theme.DarkroomColors
import com.vectronix89.lutcamera.ui.theme.DarkroomMetrics
import com.vectronix89.lutcamera.ui.theme.StudioLutController
import com.vectronix89.lutcamera.ui.theme.StudioScreen
import com.vectronix89.lutcamera.ui.theme.TabularNumberStyle

@Composable
fun LutGradingScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lutController = remember { StudioLutController() }
    var currentScreen by remember { mutableStateOf(StudioScreen.HOME) }

    LaunchedEffect(Unit) {
        lutController.ensureDefaultLoaded(context)
    }

    BackHandler(enabled = currentScreen != StudioScreen.HOME) {
        currentScreen = StudioScreen.HOME
    }

    when (currentScreen) {
        StudioScreen.HOME -> HomeLandingScreen(
            lutController = lutController,
            onNavigate = { currentScreen = it },
            modifier = modifier
        )
        StudioScreen.LIVE_CAMERA -> LiveCameraScreen(
            lutController = lutController,
            onBack = { currentScreen = StudioScreen.HOME }
        )
        StudioScreen.PHOTO -> PhotoGradingScreen(
            lutController = lutController,
            onBack = { currentScreen = StudioScreen.HOME }
        )
        StudioScreen.VIDEO -> VideoGradingScreen(
            lutController = lutController,
            onBack = { currentScreen = StudioScreen.HOME }
        )
    }
}

@Composable
private fun HomeLandingScreen(
    lutController: StudioLutController,
    onNavigate: (StudioScreen) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(DarkroomColors.BgCanvas)
            .systemBarsPadding()
    ) {
        val isWide = maxWidth >= 680.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Studio Masthead
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "LUT Camera",
                    color = DarkroomColors.TextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Studio color grading 3D LUT (.cube) real-time untuk kamera, gambar, dan video.",
                    color = DarkroomColors.TextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            }

            // Three core studio actions (featured Live Camera + Gambar & Video)
            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    StudioEntryCard(
                        title = "Live Camera",
                        subtitle = "Viewfinder layar penuh 3D LUT dengan foto dan rekam video 720p hingga 8K.",
                        iconRes = R.drawable.solar_camera_bold,
                        featured = true,
                        onClick = { onNavigate(StudioScreen.LIVE_CAMERA) },
                        modifier = Modifier.weight(1f)
                    )
                    StudioEntryCard(
                        title = "Gambar",
                        subtitle = "Muat foto dari Galeri, bandingkan Sebelum/Sesudah, dan simpan hasil grading.",
                        iconRes = R.drawable.solar_gallery_linear,
                        featured = false,
                        onClick = { onNavigate(StudioScreen.PHOTO) },
                        modifier = Modifier.weight(1f)
                    )
                    StudioEntryCard(
                        title = "Video",
                        subtitle = "Pratinjau video dengan kontrol putar, timeline geser, dan ekspor .mp4.",
                        iconRes = R.drawable.solar_videocamera_linear,
                        featured = false,
                        onClick = { onNavigate(StudioScreen.VIDEO) },
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    StudioEntryCard(
                        title = "Live Camera",
                        subtitle = "Viewfinder layar penuh portrait & landscape dengan foto, rekam video, dan menu LUT real-time.",
                        iconRes = R.drawable.solar_camera_bold,
                        featured = true,
                        onClick = { onNavigate(StudioScreen.LIVE_CAMERA) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StudioEntryCard(
                            title = "Gambar",
                            subtitle = "Grading foto dari Galeri dengan pratinjau Sebelum/Sesudah.",
                            iconRes = R.drawable.solar_gallery_linear,
                            featured = false,
                            onClick = { onNavigate(StudioScreen.PHOTO) },
                            modifier = Modifier.weight(1f)
                        )
                        StudioEntryCard(
                            title = "Video",
                            subtitle = "Putar, geser timeline durasi, dan simpan video .mp4.",
                            iconRes = R.drawable.solar_videocamera_linear,
                            featured = false,
                            onClick = { onNavigate(StudioScreen.VIDEO) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f, fill = true))

            // Calibrated Darkroom Readout Footer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(DarkroomMetrics.CardRadius))
                    .background(DarkroomColors.BgSurface)
                    .border(1.dp, DarkroomColors.BorderSubtle, RoundedCornerShape(DarkroomMetrics.CardRadius))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "LUT Aktif",
                        color = DarkroomColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = lutController.readoutLabel(),
                        color = DarkroomColors.AccentAmber,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TabularNumberStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                HorizontalDivider(color = DarkroomColors.BorderSubtle, thickness = 1.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Pipeline GPU",
                        color = DarkroomColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "OpenGL ES 3.0 3D LUT",
                        color = DarkroomColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        style = TabularNumberStyle
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioEntryCard(
    title: String,
    subtitle: String,
    @DrawableRes iconRes: Int,
    featured: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = DarkroomColors.BgSurface
    val borderColor = if (featured) DarkroomColors.AccentAmber else DarkroomColors.BorderSubtle
    val iconTint = if (featured) DarkroomColors.AccentAmber else DarkroomColors.TextPrimary

    Column(
        modifier = modifier
            .heightIn(min = if (featured) 152.dp else 148.dp)
            .clip(RoundedCornerShape(DarkroomMetrics.CardRadius))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(DarkroomMetrics.CardRadius))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioIcon(
                resId = iconRes,
                contentDescription = null,
                tint = iconTint,
                size = if (featured) 30.dp else 26.dp
            )
            StudioIcon(
                resId = R.drawable.solar_alt_arrow_right_linear,
                contentDescription = null,
                tint = if (featured) DarkroomColors.AccentAmber else DarkroomColors.TextSecondary,
                size = 18.dp
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                color = DarkroomColors.TextPrimary,
                fontSize = if (featured) 20.sp else 17.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = DarkroomColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
        }
    }
}
