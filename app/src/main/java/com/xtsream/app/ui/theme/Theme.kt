package com.xtsream.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.xtsream.app.data.AppThemePreset
import com.xtsream.app.data.AppThemeStore

@Immutable
data class AppThemePalette(
    val isLight: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val navBarBg: Color,
    val divider: Color,
    val border: Color,
    val borderStrong: Color,
    val borderSubtle: Color,
    val primary: Color,
    val onPrimary: Color,
    val accent: Color,
    val gold: Color,
    val onGold: Color,
    val subPill: Color,
    val dubPill: Color,
    val audioBadgeInk: Color,
    val typePill: Color,
    val episodePill: Color,
    val subGreen: Color,
    val dubBlue: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color
)

private val DarkPalette = AppThemePalette(
    isLight = false,
    background = Color(0xFF101114),
    surface = Color(0xFF17181C),
    surfaceCard = Color(0xFF1E1F22),
    surfaceElevated = Color(0xFF27282D),
    navBarBg = Color(0xFF141519),
    divider = Color(0xFF26272C),
    border = Color(0xFF31333B),
    borderStrong = Color(0xFF424550),
    borderSubtle = Color.White.copy(alpha = 0.08f),
    primary = Color(0xFFF4F5F7),
    onPrimary = Color(0xFF101114),
    accent = Color(0xFF4F8BFF),
    gold = Color(0xFFF5BE18),
    onGold = Color(0xFF161209),
    subPill = Color(0xFFF4F5F7),
    dubPill = Color(0xFFF4F5F7),
    audioBadgeInk = Color(0xFF101114),
    typePill = Color(0xFF2A2C33),
    episodePill = Color(0xFF2A2C33),
    subGreen = Color(0xFF4ADE80),
    dubBlue = Color(0xFF60A5FA),
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFF59E0B),
    textPrimary = Color(0xFFF4F5F7),
    textSecondary = Color(0xFFA9ADB8),
    textMuted = Color(0xFF777C8A)
)

private val LightPalette = AppThemePalette(
    isLight = true,
    background = Color(0xFFF6F7FA),
    surface = Color(0xFFFFFFFF),
    surfaceCard = Color(0xFFECEEF4),
    surfaceElevated = Color(0xFFE2E5EE),
    navBarBg = Color(0xFFF1F3F8),
    divider = Color(0xFFDCDFE8),
    border = Color(0xFFCFD4E0),
    borderStrong = Color(0xFFB3BACB),
    borderSubtle = Color.Black.copy(alpha = 0.08f),
    primary = Color(0xFF12141A),
    onPrimary = Color(0xFFFFFFFF),
    accent = Color(0xFF3B82F6),
    gold = Color(0xFFD99B00),
    onGold = Color(0xFFFFFFFF),
    subPill = Color(0xFF12141A),
    dubPill = Color(0xFF12141A),
    audioBadgeInk = Color(0xFFFFFFFF),
    typePill = Color(0xFFDEE2EE),
    episodePill = Color(0xFFDEE2EE),
    subGreen = Color(0xFF15803D),
    dubBlue = Color(0xFF1D4ED8),
    success = Color(0xFF059669),
    warning = Color(0xFFD97706),
    danger = Color(0xFFD97706),
    textPrimary = Color(0xFF121318),
    textSecondary = Color(0xFF4B505E),
    textMuted = Color(0xFF757B8A)
)

private val MidnightPalette = DarkPalette.copy(
    background = Color(0xFF0C1018),
    surface = Color(0xFF131926),
    surfaceCard = Color(0xFF1B2333),
    surfaceElevated = Color(0xFF232E42),
    navBarBg = Color(0xFF0F1420),
    divider = Color(0xFF242F42),
    border = Color(0xFF303F57),
    borderStrong = Color(0xFF455978),
    accent = Color(0xFF5B9BFF),
    typePill = Color(0xFF253247),
    episodePill = Color(0xFF253247)
)

val LocalAppThemeColors = staticCompositionLocalOf { DarkPalette }

fun resolvePaletteForPreset(preset: AppThemePreset, systemDark: Boolean): AppThemePalette {
    return when (preset) {
        AppThemePreset.SYSTEM -> if (systemDark) DarkPalette else LightPalette
        AppThemePreset.DARK -> DarkPalette
        AppThemePreset.MIDNIGHT -> MidnightPalette
    }
}

object AppColors {
    val Background: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.background
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.surface
    val SurfaceCard: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.surfaceCard
    val SurfaceElevated: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.surfaceElevated
    val NavBarBg: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.navBarBg
    val Divider: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.divider
    val Border: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.border
    val BorderStrong: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.borderStrong
    val BorderSubtle: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.borderSubtle

    val Primary: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.primary
    val OnPrimary: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.onPrimary
    val Accent: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.accent

    val Gold: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.gold
    val OnGold: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.onGold
    val SubPill: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.subPill
    val DubPill: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.dubPill
    val AudioBadgeInk: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.audioBadgeInk
    val TypePill: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.typePill
    val EpisodePill: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.episodePill

    val SubGreen: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.subGreen
    val DubBlue: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.dubBlue
    val Success: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.success
    val Warning: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.warning
    val Danger: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.danger

    val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.textPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.textSecondary
    val TextMuted: Color @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.textMuted
    val IsLight: Boolean @Composable @ReadOnlyComposable get() = LocalAppThemeColors.current.isLight
}

@Composable
fun MovieAppTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val preset by AppThemeStore.themePreset.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val palette = remember(preset, systemDark) { resolvePaletteForPreset(preset, systemDark) }

    val colorScheme = remember(palette) {
        if (palette.isLight) {
            lightColorScheme(
                primary = palette.primary,
                onPrimary = palette.onPrimary,
                secondary = palette.accent,
                onSecondary = Color.White,
                background = palette.background,
                surface = palette.surface,
                surfaceVariant = palette.surfaceCard,
                onBackground = palette.textPrimary,
                onSurface = palette.textPrimary,
                onSurfaceVariant = palette.textSecondary,
                outline = palette.border
            )
        } else {
            darkColorScheme(
                primary = palette.primary,
                onPrimary = palette.onPrimary,
                secondary = palette.accent,
                onSecondary = Color.White,
                background = palette.background,
                surface = palette.surface,
                surfaceVariant = palette.surfaceCard,
                onBackground = palette.textPrimary,
                onSurface = palette.textPrimary,
                onSurfaceVariant = palette.textSecondary,
                outline = palette.border
            )
        }
    }

    val fontFamily = remember(context) { createAppFontFamily(context.assets) }
    val typography = remember(fontFamily) { buildAppTypography(fontFamily) }

    CompositionLocalProvider(
        LocalAppFontFamily provides fontFamily,
        LocalAppThemeColors provides palette
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography
        ) {
            ProvideTextStyle(
                value = LocalTextStyle.current.copy(fontFamily = fontFamily)
            ) {
                content()
            }
        }
    }
}
