package com.xtsream.app.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtsream.app.R
import com.xtsream.app.data.BlurSettingsStore
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.fastStackBlurBitmap
import com.xtsream.app.ui.theme.AppColors
import kotlin.math.roundToInt

@Composable
fun BlurSettingsScreen(
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val blurRadius by BlurSettingsStore.blurRadius.collectAsState()
    val supportsGpuBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    // For Android < 12 (API < 31), compute a real-time downsampled StackBlur bitmap of the preview artwork
    val basePreviewBitmap = remember(supportsGpuBlur) {
        if (supportsGpuBlur) null
        else runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            BitmapFactory.decodeResource(context.resources, R.drawable.img_blur_preview_1797149092848, opts)
        }.getOrNull()
    }
    val softwareBlurredBitmap: Bitmap? = remember(blurRadius, basePreviewBitmap, supportsGpuBlur) {
        if (supportsGpuBlur || basePreviewBitmap == null) null
        else {
            val r = (blurRadius * 0.45f).roundToInt()
            if (r <= 0) basePreviewBitmap
            else fastStackBlurBitmap(basePreviewBitmap, r)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("blur_settings_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = AppColors.Primary
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "Blur",
                color = AppColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { BlurSettingsStore.setBlurRadius(BlurSettingsStore.DEFAULT_BLUR_RADIUS) },
                modifier = Modifier.testTag("blur_settings_reset_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Reset blur intensity",
                    tint = AppColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = AppColors.Divider)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            // Top Preview Rectangular Box with curved corners and real-time blurred artwork
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppColors.SurfaceCard)
                    .border(
                        width = 0.8.dp,
                        color = Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(18.dp)
                    )
                    .testTag("blur_preview_box")
            ) {
                val blurMod = if (supportsGpuBlur && blurRadius > 0.25f) {
                    Modifier
                        .fillMaxSize()
                        .blur(
                            radius = blurRadius.dp,
                            edgeTreatment = BlurredEdgeTreatment.Rectangle
                        )
                } else {
                    Modifier.fillMaxSize()
                }

                if (supportsGpuBlur || softwareBlurredBitmap == null) {
                    Image(
                        painter = painterResource(id = R.drawable.img_blur_preview_1797149092848),
                        contentDescription = "Live blur preview artwork",
                        contentScale = ContentScale.Crop,
                        modifier = blurMod
                    )
                } else {
                    Image(
                        bitmap = softwareBlurredBitmap.asImageBitmap(),
                        contentDescription = "Live blur preview artwork",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Subtle frosted edge overlay bar at bottom of preview box to demonstrate real glass feel
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    AppColors.NavBarBg.copy(alpha = 0.62f)
                                )
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.BlurOn,
                                contentDescription = null,
                                tint = AppColors.Primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Frosted Glass Preview",
                                color = AppColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.14f))
                                .border(0.75.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${blurRadius.roundToInt()} dp",
                                color = AppColors.Primary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Real-time Blur Intensity Slider Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppColors.SurfaceCard)
                    .border(0.6.dp, AppColors.Border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Blur Intensity",
                        color = AppColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${blurRadius.roundToInt()} dp",
                        color = AppColors.Primary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Slider(
                    value = blurRadius,
                    onValueChange = { BlurSettingsStore.setBlurRadius(it) },
                    valueRange = BlurSettingsStore.MIN_BLUR_RADIUS..BlurSettingsStore.MAX_BLUR_RADIUS,
                    colors = SliderDefaults.colors(
                        thumbColor = AppColors.Primary,
                        activeTrackColor = AppColors.Primary,
                        inactiveTrackColor = AppColors.BorderStrong
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("blur_intensity_slider")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Clear (0)", color = AppColors.TextMuted, fontSize = 11.sp)
                    Text("Default (${BlurSettingsStore.DEFAULT_BLUR_RADIUS.toInt()})", color = AppColors.TextMuted, fontSize = 11.sp)
                    Text("Max (${BlurSettingsStore.MAX_BLUR_RADIUS.toInt()})", color = AppColors.TextMuted, fontSize = 11.sp)
                }
            }

            Text(
                text = "Changes apply immediately across the navigation bar, Home header, and title bars.",
                color = AppColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
}
