package com.xtsream.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.xtsream.app.data.AppThemePreset
import com.xtsream.app.data.AppThemeStore
import com.xtsream.app.data.BlurSettingsStore
import com.xtsream.app.data.SubtitlePrefsStore
import com.xtsream.app.data.WatchlistStore
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.AppToastManager
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.app.ui.theme.resolvePaletteForPreset
import com.xtsream.player.model.PlayerSubtitleStyle
import com.xtsream.provider.controller.ProviderController
import com.xtsream.provider.data.CacheBreakdown
import com.xtsream.provider.data.CacheCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

private data class DnsOption(val id: Int, val label: String, val subtitle: String)

private val DNS_OPTIONS = listOf(
    DnsOption(0, "System Default (Off)", "Use device network DNS"),
    DnsOption(1, "Google DNS", "dns.google (DoH)"),
    DnsOption(2, "Cloudflare DNS", "1.1.1.1 (DoH)"),
    DnsOption(4, "AdGuard DNS", "dns.adguard.com (DoH)"),
    DnsOption(5, "DNS.WATCH", "resolver2.dns.watch (DoH)"),
    DnsOption(6, "Quad9", "dns.quad9.net (DoH)"),
    DnsOption(7, "DNS.SB", "doh.dns.sb (DoH)"),
    DnsOption(8, "Canadian Shield", "private.canadianshield.cira.ca (DoH)")
)

private val SUBTITLE_TEXT_COLOR_OPTIONS = listOf(
    0xFFFFFFFFL to "White",
    0xFFFFD54FL to "Amber",
    0xFF4DD0E1L to "Cyan",
    0xFF69F0AEL to "Mint"
)

@Composable
fun SettingsScreen(
    onOpenBlurSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val systemDark = isSystemInDarkTheme()
    val recentSearches by WatchlistStore.recentSearches.collectAsState()
    val recentViewed by WatchlistStore.recentlyViewed.collectAsState()
    val blurRadius by BlurSettingsStore.blurRadius.collectAsState()
    val activeThemePreset by AppThemeStore.themePreset.collectAsState()
    val subtitleStyle by SubtitlePrefsStore.subtitleStyle.collectAsState()

    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    val dnsKey = ProviderController.DNS_PREF_KEY
    var selectedDns by remember(dnsKey) { mutableIntStateOf(prefs.getInt(dnsKey, 0)) }
    var showDnsDialog by remember { mutableStateOf(false) }
    var cacheBreakdown by remember { mutableStateOf(CacheBreakdown()) }
    var isClearingCache by remember { mutableStateOf(false) }

    fun refreshCacheStats() {
        scope.launch {
            cacheBreakdown = withContext(Dispatchers.IO) {
                ProviderController.getCacheBreakdown(context)
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshCacheStats()
    }

    fun clearCategory(category: CacheCategory, label: String) {
        if (isClearingCache) return
        scope.launch {
            isClearingCache = true
            val freed = withContext(Dispatchers.IO) {
                ProviderController.clearCacheCategory(context, category)
            }
            cacheBreakdown = withContext(Dispatchers.IO) {
                ProviderController.getCacheBreakdown(context)
            }
            isClearingCache = false
            AppToastManager.showSuccess("Cleared $label (${formatBytes(freed)})")
        }
    }

    val currentDnsLabel = remember(selectedDns) {
        DNS_OPTIONS.firstOrNull { it.id == selectedDns }?.label ?: "System Default (Off)"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Settings",
                    color = AppColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp
                )
                Text(
                    text = "${activeThemePreset.label} theme • ${blurRadius.roundToInt()}dp blur",
                    color = AppColors.TextMuted,
                    fontSize = 12.sp
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(AppColors.SurfaceCard)
                    .border(0.7.dp, AppColors.BorderSubtle, RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "${formatBytes(cacheBreakdown.totalBytes)} cached",
                    color = AppColors.TextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = AppColors.Divider)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 1. Themes Picker Section
            item(key = "themes_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsSectionTitle(title = "THEMES")
                    LazyRow(
                        contentPadding = PaddingValues(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(AppThemePreset.entries, key = { it.id }) { preset ->
                            val previewPalette = remember(preset, systemDark) {
                                resolvePaletteForPreset(preset, systemDark)
                            }
                            val selected = preset == activeThemePreset
                            ThemePresetCard(
                                preset = preset,
                                bgSwatch = previewPalette.background,
                                surfaceSwatch = previewPalette.surfaceCard,
                                accentSwatch = previewPalette.accent,
                                textSwatch = previewPalette.textPrimary,
                                selected = selected,
                                onClick = { AppThemeStore.setThemePreset(preset) }
                            )
                        }
                    }
                }
            }

            // 2. Appearance / Blur Group
            item(key = "appearance_group") {
                SettingsGroupCard(title = "GLASSMORPHISM & DISPLAY") {
                    SettingsCardRow(
                        icon = AppIcons.BlurOn,
                        title = "Glassmorphism & Blur",
                        subtitle = "Frosted backdrop intensity (${blurRadius.roundToInt()} dp)",
                        showChevron = true,
                        modifier = Modifier.testTag("settings_blur_row"),
                        onClick = onOpenBlurSettings
                    )
                }
            }

            // 3. Subtitles Customization Section (with live preview)
            item(key = "subtitles_section") {
                SettingsGroupCard(
                    title = "SUBTITLE APPEARANCE",
                    headerAction = {
                        Text(
                            text = "Reset",
                            color = AppColors.Primary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(AppColors.SurfaceElevated)
                                .clickable {
                                    SubtitlePrefsStore.reset()
                                    AppToastManager.showSuccess("Subtitles reset to default")
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                ) {
                    SubtitleLivePreviewCard(style = subtitleStyle)
                    GroupDivider(fullWidth = true)
                    SubtitleControlsBody(style = subtitleStyle)
                }
            }

            // 4. Network & DNS Group
            item(key = "network_group") {
                SettingsGroupCard(title = "NETWORK & PRIVACY") {
                    SettingsCardRow(
                        icon = AppIcons.Dns,
                        title = "DNS over HTTPS",
                        subtitle = currentDnsLabel,
                        showChevron = true,
                        modifier = Modifier.testTag("settings_dns_row"),
                        onClick = { showDnsDialog = true }
                    )
                }
            }

            // 5. Storage & Cache Breakdown Group
            item(key = "storage_group") {
                SettingsGroupCard(
                    title = "STORAGE & CACHE",
                    headerAction = {
                        Text(
                            text = "Clear All (${formatBytes(cacheBreakdown.totalBytes)})",
                            color = if (cacheBreakdown.totalBytes > 0L) AppColors.Primary else AppColors.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(AppColors.SurfaceElevated)
                                .clickable(enabled = cacheBreakdown.totalBytes > 0L && !isClearingCache) {
                                    clearCategory(CacheCategory.All, "all cache")
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("settings_clear_all_cache_button")
                        )
                    }
                ) {
                    CacheBreakdownRow(
                        icon = AppIcons.Dns,
                        title = "HTTP & API Responses",
                        bytes = cacheBreakdown.httpCacheBytes,
                        tag = "settings_clear_http_cache_row",
                        onClear = { clearCategory(CacheCategory.HttpNetwork, "HTTP cache") }
                    )
                    GroupDivider()
                    CacheBreakdownRow(
                        icon = AppIcons.Movie,
                        title = "Posters & Banner Images",
                        bytes = cacheBreakdown.imageCacheBytes,
                        tag = "settings_clear_image_cache_row",
                        onClear = { clearCategory(CacheCategory.Images, "image cache") }
                    )
                    GroupDivider()
                    CacheBreakdownRow(
                        icon = AppIcons.Extension,
                        title = "Provider Icons",
                        bytes = cacheBreakdown.providerIconsBytes,
                        tag = "settings_clear_icons_cache_row",
                        onClear = { clearCategory(CacheCategory.ProviderIcons, "provider icons") }
                    )
                    GroupDivider()
                    CacheBreakdownRow(
                        icon = AppIcons.FolderOpen,
                        title = "Repository Catalogs",
                        bytes = cacheBreakdown.repoCatalogBytes,
                        tag = "settings_clear_repo_cache_row",
                        onClear = { clearCategory(CacheCategory.RepositoryLists, "repo catalogs") }
                    )
                    GroupDivider()
                    CacheBreakdownRow(
                        icon = AppIcons.Storage,
                        title = "WebView Cookies & Cache",
                        bytes = cacheBreakdown.webCookiesBytes,
                        tag = "settings_clear_web_cache_row",
                        onClear = { clearCategory(CacheCategory.WebCookies, "web cookies & cache") }
                    )
                }
            }

            // 6. Activity & History Group
            item(key = "history_group") {
                SettingsGroupCard(title = "ACTIVITY & HISTORY") {
                    SettingsCardRow(
                        icon = AppIcons.Search,
                        title = "Clear Search History",
                        subtitle = "${recentSearches.size} saved query(s)",
                        trailingLabel = if (recentSearches.isNotEmpty()) "Clear" else null,
                        modifier = Modifier.testTag("settings_clear_search_row"),
                        onClick = {
                            WatchlistStore.clearRecentSearches()
                            AppToastManager.showSuccess("Search history cleared")
                        }
                    )
                    GroupDivider()
                    SettingsCardRow(
                        icon = AppIcons.History,
                        title = "Clear Recently Viewed",
                        subtitle = "${recentViewed.size} title(s) in history",
                        trailingLabel = if (recentViewed.isNotEmpty()) "Clear" else null,
                        modifier = Modifier.testTag("settings_clear_recent_row"),
                        onClick = {
                            WatchlistStore.clearRecentlyViewed()
                            AppToastManager.showSuccess("Recently viewed cleared")
                        }
                    )
                }
            }
        }
    }

    if (showDnsDialog) {
        AlertDialog(
            onDismissRequest = { showDnsDialog = false },
            containerColor = AppColors.Surface,
            titleContentColor = AppColors.TextPrimary,
            title = { Text("DNS over HTTPS", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    DNS_OPTIONS.forEach { option ->
                        val isSelected = option.id == selectedDns
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    selectedDns = option.id
                                    prefs.edit().putInt(dnsKey, option.id).apply()
                                    ProviderController.reinitNetworkClients(context)
                                    showDnsDialog = false
                                    AppToastManager.showSuccess("DNS set to ${option.label}")
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .border(
                                        width = if (isSelected) 5.dp else 1.5.dp,
                                        color = if (isSelected) AppColors.Primary else AppColors.TextMuted,
                                        shape = CircleShape
                                    )
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = option.label,
                                    color = AppColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                                Text(option.subtitle, color = AppColors.TextMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDnsDialog = false }) {
                    Text("Close", color = AppColors.Primary)
                }
            }
        )
    }
}

@Composable
private fun ThemePresetCard(
    preset: AppThemePreset,
    bgSwatch: Color,
    surfaceSwatch: Color,
    accentSwatch: Color,
    textSwatch: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(114.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.SurfaceCard)
            .border(
                width = if (selected) 1.8.dp else 0.7.dp,
                color = if (selected) AppColors.Accent else AppColors.BorderSubtle,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable { onClick() }
            .padding(10.dp)
            .testTag("settings_theme_${preset.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Miniature UI palette swatch card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(bgSwatch)
                .border(0.6.dp, textSwatch.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                .padding(7.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.68f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(surfaceSwatch)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(22.dp)
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                            .background(accentSwatch)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                            .background(textSwatch.copy(alpha = 0.25f))
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = preset.label,
                color = AppColors.TextPrimary,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(AppColors.Accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Check,
                        contentDescription = "Active theme",
                        tint = Color.White,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SubtitleLivePreviewCard(style: PlayerSubtitleStyle) {
    val bgRgb = (style.backgroundColorArgb.toInt() and 0x00FFFFFF)
    val boxBg = Color(bgRgb).copy(alpha = style.backgroundAlpha.coerceIn(0f, 0.90f))

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(104.dp)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF1A2233),
                        Color(0xFF0E1118),
                        Color(0xFF231722)
                    )
                )
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = (style.bottomPaddingDp * 0.45f).coerceIn(6f, 22f).dp)
                .then(
                    if (style.backgroundAlpha > 0.02f) {
                        Modifier
                            .background(boxBg, RoundedCornerShape(6.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    } else Modifier
                )
        ) {
            Text(
                text = "This is how subtitles will look",
                style = TextStyle(
                    color = Color(style.textColorArgb.toInt()),
                    fontSize = style.fontSizeSp.sp,
                    fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    shadow = if (style.edgeShadow) {
                        Shadow(color = Color.Black, blurRadius = 5f)
                    } else null
                ),
                maxLines = 2
            )
        }
    }
}

@Composable
private fun SubtitleControlsBody(style: PlayerSubtitleStyle) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Font Size
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Font Size", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("${style.fontSizeSp.roundToInt()} sp", color = AppColors.Accent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = style.fontSizeSp,
                onValueChange = { next -> SubtitlePrefsStore.update { it.copy(fontSizeSp = next) } },
                valueRange = 12f..28f,
                colors = SliderDefaults.colors(
                    thumbColor = AppColors.Accent,
                    activeTrackColor = AppColors.Accent,
                    inactiveTrackColor = AppColors.BorderStrong
                )
            )
        }

        // Text Color Swatches
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Text Color", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SUBTITLE_TEXT_COLOR_OPTIONS.forEach { (argb, label) ->
                    val isSelected = style.textColorArgb == argb
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(argb.toInt()))
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) AppColors.Accent else AppColors.BorderStrong,
                                shape = CircleShape
                            )
                            .clickable {
                                SubtitlePrefsStore.update { it.copy(textColorArgb = argb) }
                            }
                            .testTag("subtitle_color_${label.lowercase()}")
                    )
                }
            }
        }

        // Background Opacity
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Background Opacity", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("${(style.backgroundAlpha * 100f).roundToInt()}%", color = AppColors.Accent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = style.backgroundAlpha,
                onValueChange = { next -> SubtitlePrefsStore.update { it.copy(backgroundAlpha = next) } },
                valueRange = 0f..0.90f,
                colors = SliderDefaults.colors(
                    thumbColor = AppColors.Accent,
                    activeTrackColor = AppColors.Accent,
                    inactiveTrackColor = AppColors.BorderStrong
                )
            )
        }

        // Bottom Margin
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Bottom Offset", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("${style.bottomPaddingDp.roundToInt()} dp", color = AppColors.Accent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = style.bottomPaddingDp,
                onValueChange = { next -> SubtitlePrefsStore.update { it.copy(bottomPaddingDp = next) } },
                valueRange = 6f..48f,
                colors = SliderDefaults.colors(
                    thumbColor = AppColors.Accent,
                    activeTrackColor = AppColors.Accent,
                    inactiveTrackColor = AppColors.BorderStrong
                )
            )
        }

        // Toggles Row (Bold + Drop Shadow)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SubtitleToggleChip(
                label = "Bold Text",
                checked = style.bold,
                modifier = Modifier.weight(1f),
                onToggle = { SubtitlePrefsStore.update { it.copy(bold = !it.bold) } }
            )
            SubtitleToggleChip(
                label = "Drop Shadow",
                checked = style.edgeShadow,
                modifier = Modifier.weight(1f),
                onToggle = { SubtitlePrefsStore.update { it.copy(edgeShadow = !it.edgeShadow) } }
            )
        }
    }
}

@Composable
private fun SubtitleToggleChip(
    label: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (checked) AppColors.Accent.copy(alpha = 0.14f) else AppColors.SurfaceElevated)
            .border(
                width = 0.8.dp,
                color = if (checked) AppColors.Accent else AppColors.BorderSubtle,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable { onToggle() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = if (checked) AppColors.TextPrimary else AppColors.TextSecondary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold
        )
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (checked) AppColors.Accent else AppColors.BorderStrong),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionTitle(
    title: String,
    headerAction: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = AppColors.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp
        )
        if (headerAction != null) {
            headerAction()
        }
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsSectionTitle(title = title, headerAction = headerAction)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(AppColors.SurfaceCard)
                .border(0.6.dp, AppColors.BorderSubtle, RoundedCornerShape(16.dp)),
            content = content
        )
    }
}

@Composable
private fun GroupDivider(fullWidth: Boolean = false) {
    HorizontalDivider(
        modifier = if (fullWidth) Modifier else Modifier.padding(start = 52.dp, end = 16.dp),
        thickness = 0.5.dp,
        color = AppColors.BorderSubtle
    )
}

@Composable
private fun SettingsCardRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    showChevron: Boolean = false,
    trailingLabel: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AppColors.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = AppColors.TextPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = AppColors.TextMuted,
                fontSize = 12.sp
            )
        }
        if (trailingLabel != null) {
            Text(
                text = trailingLabel,
                color = AppColors.Primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(AppColors.SurfaceElevated)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        } else if (showChevron) {
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = null,
                tint = AppColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun CacheBreakdownRow(
    icon: ImageVector,
    title: String,
    bytes: Long,
    tag: String,
    onClear: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = bytes > 0L) { onClear() }
            .padding(horizontal = 16.dp, vertical = 13.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AppColors.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = AppColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = formatBytes(bytes),
                color = AppColors.TextMuted,
                fontSize = 11.5.sp
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (bytes > 0L) AppColors.SurfaceElevated else Color.Transparent)
                .border(
                    width = 0.6.dp,
                    color = if (bytes > 0L) AppColors.Border else AppColors.BorderSubtle,
                    shape = RoundedCornerShape(50)
                )
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = if (bytes > 0L) "Clear" else "Empty",
                color = if (bytes > 0L) AppColors.Primary else AppColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
