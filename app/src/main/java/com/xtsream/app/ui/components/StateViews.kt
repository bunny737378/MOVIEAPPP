package com.xtsream.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.app.ui.theme.LocalAppFontFamily

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun M3ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    color: Color = AppColors.Primary
) {
    LoadingIndicator(
        modifier = modifier.size(size),
        color = color
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun M3ContainedLoadingIndicator(
    modifier: Modifier = Modifier,
    containerSize: Dp = 48.dp,
    indicatorSize: Dp = 32.dp,
    containerColor: Color = AppColors.SurfaceElevated,
    indicatorColor: Color = AppColors.Primary
) {
    ContainedLoadingIndicator(
        modifier = modifier.size(containerSize),
        containerColor = containerColor,
        indicatorColor = indicatorColor
    )
}

@Composable
fun M3LoadingView(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        M3ContainedLoadingIndicator()
    }
}

@Composable
fun M3InlineSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    color: Color = AppColors.Primary
) {
    M3ExpressiveLoadingIndicator(
        modifier = modifier,
        size = size,
        color = color
    )
}

@Composable
fun EmptyNoProvidersView(
    onOpenProviders: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = AppIcons.Extension,
                contentDescription = null,
                tint = AppColors.TextMuted,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "No Providers Installed",
                color = AppColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Add a CloudStream repository or .cs3 extension in Providers to browse movies, shows, and anime.",
                color = AppColors.TextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onOpenProviders,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.Primary,
                    contentColor = AppColors.OnPrimary
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(46.dp)
            ) {
                Text("Open Providers", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
fun ErrorStateView(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = AppIcons.CloudOff,
                contentDescription = null,
                tint = AppColors.TextMuted,
                modifier = Modifier.size(42.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = message,
                color = AppColors.TextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))
            OutlinedButton(
                onClick = onRetry,
                border = BorderStroke(1.dp, AppColors.BorderStrong),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Filled.Refresh, null, tint = AppColors.TextPrimary, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Retry", color = AppColors.TextPrimary, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun AutoFitGridText(
    text: String,
    color: Color,
    maxFontSizeSp: Float = 13f,
    minFontSizeSp: Float = 8f,
    maxLines: Int = 3,
    fontWeight: FontWeight = FontWeight.SemiBold,
    textAlign: TextAlign = TextAlign.Center,
    modifier: Modifier = Modifier
) {
    val appFont = LocalAppFontFamily.current
    var fontSizeSp by remember(text, maxFontSizeSp, maxLines) { mutableFloatStateOf(maxFontSizeSp) }
    Text(
        text = text,
        color = color,
        style = TextStyle(
            fontFamily = appFont,
            fontSize = fontSizeSp.sp,
            fontWeight = fontWeight,
            lineHeight = (fontSizeSp * 1.2f).sp,
            textAlign = textAlign,
            platformStyle = PlatformTextStyle(includeFontPadding = false)
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { result ->
            if (result.hasVisualOverflow && fontSizeSp > minFontSizeSp) {
                fontSizeSp = (fontSizeSp - 0.8f).coerceAtLeast(minFontSizeSp)
            }
        },
        modifier = modifier
    )
}

/**
 * Single-line auto-fitting text (dynamically scales down font size so any server title
 * fits cleanly on 1 single line without wrapping).
 */
@Composable
fun AutoFitSingleLineText(
    text: String,
    color: Color,
    maxFontSizeSp: Float = 13.5f,
    minFontSizeSp: Float = 8.5f,
    fontWeight: FontWeight = FontWeight.SemiBold,
    modifier: Modifier = Modifier
) {
    val appFont = LocalAppFontFamily.current
    var fontSizeSp by remember(text, maxFontSizeSp) { mutableFloatStateOf(maxFontSizeSp) }
    Text(
        text = text,
        color = color,
        style = TextStyle(
            fontFamily = appFont,
            fontSize = fontSizeSp.sp,
            fontWeight = fontWeight,
            lineHeight = (fontSizeSp * 1.15f).sp,
            platformStyle = PlatformTextStyle(includeFontPadding = false)
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { result ->
            if ((result.didOverflowWidth || result.hasVisualOverflow) && fontSizeSp > minFontSizeSp) {
                fontSizeSp = (fontSizeSp - 0.6f).coerceAtLeast(minFontSizeSp)
            }
        },
        modifier = modifier
    )
}
