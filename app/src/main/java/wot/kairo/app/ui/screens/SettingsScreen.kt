package wot.kairo.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import wot.kairo.app.data.AppPrefsStore
import wot.kairo.app.data.AppThemePreset
import wot.kairo.app.data.AppThemeStore
import wot.kairo.app.data.BlurSettingsStore
import wot.kairo.app.data.DeviceCapabilityHelper
import wot.kairo.app.data.SubtitlePrefsStore
import wot.kairo.app.data.WatchlistStore
import wot.kairo.app.ui.components.AppIcons
import wot.kairo.app.ui.components.AppToastManager
import wot.kairo.app.ui.components.GridDisplayMode
import wot.kairo.app.ui.theme.AppColors
import wot.kairo.app.ui.theme.resolvePaletteForPreset
import wot.kairo.provider.controller.ProviderController
import wot.kairo.provider.data.CacheBreakdown
import wot.kairo.provider.data.CacheCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

private enum class SettingsSubPage {
    Root,
    Appearance,
    Playback,
    Network,
    Storage
}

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

private val BadgeBronze = Color(0xFF9C5E2D)
private val BadgeCobalt = Color(0xFF0A5CA8)
private val BadgeEmerald = Color(0xFF1E7A5F)
private val BadgePlum = Color(0xFF7B4E8A)
private val BadgeSapphire = Color(0xFF2B6CB0)
private val BadgeTeal = Color(0xFF1F7A6B)
private val BadgeOchre = Color(0xFF8E6723)

@Composable
fun SettingsScreen(
    isTabActiveTop: Boolean = true,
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
    val pipEnabled by AppPrefsStore.pipEnabled.collectAsState()
    val defaultQualityHeight by AppPrefsStore.defaultQualityHeight.collectAsState()
    val preferredAudioLanguage by AppPrefsStore.preferredAudioLanguage.collectAsState()
    val defaultGridStyle by AppPrefsStore.defaultGridStyle.collectAsState()
    val deviceCapabilities by DeviceCapabilityHelper.capabilities.collectAsState()

    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    val dnsKey = ProviderController.DNS_PREF_KEY
    var selectedDns by remember(dnsKey) { mutableIntStateOf(prefs.getInt(dnsKey, 0)) }
    var subPage by remember { mutableStateOf(SettingsSubPage.Root) }
    var showDnsDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showAudioLangDialog by remember { mutableStateOf(false) }
    var showGridStyleDialog by remember { mutableStateOf(false) }
    var cacheBreakdown by remember { mutableStateOf(CacheBreakdown()) }
    var isClearingCache by remember { mutableStateOf(false) }

    val gridStyleLabel: (GridDisplayMode) -> String = { mode ->
        when (mode) {
            GridDisplayMode.GRID_NO_TITLE -> "Poster Only"
            GridDisplayMode.GRID_WITH_TITLE -> "Poster & Title"
            GridDisplayMode.LIST_ROW -> "Compact List"
        }
    }
    val activeQualityLabel = remember(defaultQualityHeight, deviceCapabilities) {
        if (defaultQualityHeight == 0) {
            "Auto (Device Max: ${DeviceCapabilityHelper.qualityLabelForHeight(deviceCapabilities.recommendedMaxHeightPx)})"
        } else {
            DeviceCapabilityHelper.qualityLabelForHeight(defaultQualityHeight)
        }
    }

    BackHandler(enabled = isTabActiveTop && subPage != SettingsSubPage.Root) {
        subPage = SettingsSubPage.Root
    }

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .statusBarsPadding()
    ) {
        AnimatedContent(
            targetState = subPage,
            transitionSpec = {
                if (targetState != SettingsSubPage.Root) {
                    (slideInHorizontally(tween(220)) { it / 4 } + fadeIn(tween(180)))
                        .togetherWith(slideOutHorizontally(tween(180)) { -it / 5 } + fadeOut(tween(140)))
                } else {
                    (slideInHorizontally(tween(220)) { -it / 4 } + fadeIn(tween(180)))
                        .togetherWith(slideOutHorizontally(tween(180)) { it / 5 } + fadeOut(tween(140)))
                }
            },
            label = "settings_subpage_transition"
        ) { page ->
            when (page) {
                SettingsSubPage.Root -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Settings",
                                color = AppColors.TextPrimary,
                                fontSize = 25.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.4).sp
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(AppColors.SurfaceCard)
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

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 116.dp),
                            verticalArrangement = Arrangement.spacedBy(22.dp)
                        ) {
                            item(key = "group_interface") {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SettingsSectionHeader(title = "INTERFACE")
                                    ExpressiveSettingsRow(
                                        icon = AppIcons.Appearance,
                                        badgeShape = ExpressiveBadgeShape.Pebble,
                                        badgeColor = BadgeBronze,
                                        title = "Appearance",
                                        subtitle = "Theme, glass blur, and ${gridStyleLabel(defaultGridStyle).lowercase()} grid",
                                        shape = connectedGroupShape(0, 1),
                                        trailingIcon = AppIcons.ChevronRight,
                                        modifier = Modifier.testTag("settings_root_appearance_row"),
                                        onClick = { subPage = SettingsSubPage.Appearance }
                                    )
                                }
                            }

                            item(key = "group_playback") {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SettingsSectionHeader(title = "PLAYBACK")
                                    ExpressiveSettingsRow(
                                        icon = AppIcons.Play,
                                        badgeShape = ExpressiveBadgeShape.Scallop,
                                        badgeColor = BadgeCobalt,
                                        title = "Player and audio",
                                        subtitle = "${if (pipEnabled) "PiP On" else "PiP Off"} • $preferredAudioLanguage • Subtitles",
                                        shape = connectedGroupShape(0, 1),
                                        trailingIcon = AppIcons.ChevronRight,
                                        modifier = Modifier.testTag("settings_root_playback_row"),
                                        onClick = { subPage = SettingsSubPage.Playback }
                                    )
                                }
                            }

                            item(key = "group_internet") {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SettingsSectionHeader(title = "INTERNET")
                                    ExpressiveSettingsRow(
                                        icon = AppIcons.Dns,
                                        badgeShape = ExpressiveBadgeShape.Pebble,
                                        badgeColor = BadgeTeal,
                                        title = "Network",
                                        subtitle = "DNS over HTTPS • $currentDnsLabel",
                                        shape = connectedGroupShape(0, 1),
                                        trailingIcon = AppIcons.ChevronRight,
                                        modifier = Modifier.testTag("settings_root_network_row"),
                                        onClick = { subPage = SettingsSubPage.Network }
                                    )
                                }
                            }

                            item(key = "group_storage") {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SettingsSectionHeader(title = "STORAGE")
                                    ExpressiveSettingsRow(
                                        icon = AppIcons.Storage,
                                        badgeShape = ExpressiveBadgeShape.Clover,
                                        badgeColor = BadgeEmerald,
                                        title = "Storage",
                                        subtitle = "${formatBytes(cacheBreakdown.totalBytes)} cached · cache and watch history",
                                        shape = connectedGroupShape(0, 1),
                                        trailingIcon = AppIcons.ChevronRight,
                                        modifier = Modifier.testTag("settings_root_storage_row"),
                                        onClick = { subPage = SettingsSubPage.Storage }
                                    )
                                }
                            }
                        }
                    }
                }

                SettingsSubPage.Appearance -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        SettingsSubPageTopBar(
                            title = "Appearance",
                            onBack = { subPage = SettingsSubPage.Root }
                        )
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 116.dp),
                            verticalArrangement = Arrangement.spacedBy(2.5.dp)
                        ) {
                            item(key = "appearance_header") {
                                SettingsSectionHeader(title = "STYLE & BLUR")
                            }
                            item(key = "appearance_theme") {
                                ExpressiveSettingsRow(
                                    icon = AppIcons.Theme,
                                    badgeShape = ExpressiveBadgeShape.Clover,
                                    badgeColor = BadgePlum,
                                    title = "Theme",
                                    subtitle = "${activeThemePreset.label} • ${activeThemePreset.subtitle}",
                                    shape = connectedGroupShape(0, 3),
                                    trailingIcon = AppIcons.ChevronDown,
                                    modifier = Modifier.testTag("settings_theme_row"),
                                    onClick = { showThemeDialog = true }
                                )
                            }
                            item(key = "appearance_blur") {
                                ExpressiveSettingsRow(
                                    icon = AppIcons.BlurOn,
                                    badgeShape = ExpressiveBadgeShape.SoftDiamond,
                                    badgeColor = BadgeSapphire,
                                    title = "Glassmorphism & Blur",
                                    subtitle = "Frosted backdrop intensity (${blurRadius.roundToInt()} dp)",
                                    shape = connectedGroupShape(1, 3),
                                    trailingIcon = AppIcons.ChevronRight,
                                    modifier = Modifier.testTag("settings_blur_row"),
                                    onClick = onOpenBlurSettings
                                )
                            }
                            item(key = "appearance_grid_style") {
                                ExpressiveSettingsRow(
                                    icon = AppIcons.GridView,
                                    badgeShape = ExpressiveBadgeShape.Pebble,
                                    badgeColor = BadgeOchre,
                                    title = "Default Grid Style",
                                    subtitle = "${gridStyleLabel(defaultGridStyle)} • Search, See All & Library",
                                    shape = connectedGroupShape(2, 3),
                                    trailingIcon = AppIcons.ChevronDown,
                                    modifier = Modifier.testTag("settings_grid_style_row"),
                                    onClick = { showGridStyleDialog = true }
                                )
                            }
                        }
                    }
                }

                SettingsSubPage.Playback -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        SettingsSubPageTopBar(
                            title = "Player and audio",
                            onBack = { subPage = SettingsSubPage.Root }
                        )
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 116.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            item(key = "playback_defaults_group") {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SettingsSectionHeader(title = "PLAYBACK DEFAULTS")
                                    Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                                        ExpressiveSettingsRow(
                                            icon = AppIcons.Play,
                                            badgeShape = ExpressiveBadgeShape.Clover,
                                            badgeColor = BadgeSapphire,
                                            title = "Picture-in-Picture",
                                            subtitle = if (pipEnabled) {
                                                "Auto-enter floating 16:9 window when leaving active video"
                                            } else {
                                                "Off — pause playback when switching apps"
                                            },
                                            shape = connectedGroupShape(0, 3),
                                            trailingIcon = null,
                                            trailingPill = if (pipEnabled) "On" else "Off",
                                            modifier = Modifier.testTag("settings_pip_row"),
                                            onClick = { AppPrefsStore.setPipEnabled(!pipEnabled) }
                                        )
                                        ExpressiveSettingsRow(
                                            icon = AppIcons.Tune,
                                            badgeShape = ExpressiveBadgeShape.Scallop,
                                            badgeColor = BadgeCobalt,
                                            title = "Default Video Quality",
                                            subtitle = "$activeQualityLabel · ${deviceCapabilities.codecSummary}",
                                            shape = connectedGroupShape(1, 3),
                                            trailingIcon = AppIcons.ChevronDown,
                                            modifier = Modifier.testTag("settings_quality_row"),
                                            onClick = { showQualityDialog = true }
                                        )
                                        ExpressiveSettingsRow(
                                            icon = AppIcons.Mic,
                                            badgeShape = ExpressiveBadgeShape.Pebble,
                                            badgeColor = BadgePlum,
                                            title = "Preferred Audio Language",
                                            subtitle = preferredAudioLanguage,
                                            shape = connectedGroupShape(2, 3),
                                            trailingIcon = AppIcons.ChevronDown,
                                            modifier = Modifier.testTag("settings_audio_lang_row"),
                                            onClick = { showAudioLangDialog = true }
                                        )
                                    }
                                }
                            }

                            item(key = "playback_subtitles") {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SettingsSectionHeader(
                                        title = "SUBTITLE APPEARANCE",
                                        trailingAction = {
                                            Text(
                                                text = "Reset",
                                                color = AppColors.Primary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .background(AppColors.SurfaceCard)
                                                    .clickable {
                                                        SubtitlePrefsStore.reset()
                                                        AppToastManager.showSuccess("Subtitles reset to default")
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    )
                                    UnifiedSubtitlePreviewCard(style = subtitleStyle)
                                }
                            }
                        }
                    }
                }

                SettingsSubPage.Network -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        SettingsSubPageTopBar(
                            title = "Network",
                            onBack = { subPage = SettingsSubPage.Root }
                        )
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 116.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            item(key = "network_dns") {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SettingsSectionHeader(title = "DNS & PRIVACY")
                                    ExpressiveSettingsRow(
                                        icon = AppIcons.Dns,
                                        badgeShape = ExpressiveBadgeShape.Pebble,
                                        badgeColor = BadgeTeal,
                                        title = "DNS over HTTPS",
                                        subtitle = currentDnsLabel,
                                        shape = connectedGroupShape(0, 1),
                                        trailingIcon = AppIcons.ChevronRight,
                                        modifier = Modifier.testTag("settings_dns_row"),
                                        onClick = { showDnsDialog = true }
                                    )
                                }
                            }
                        }
                    }
                }

                SettingsSubPage.Storage -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        SettingsSubPageTopBar(
                            title = "Storage",
                            onBack = { subPage = SettingsSubPage.Root }
                        )
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 116.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            item(key = "storage_cache_group") {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SettingsSectionHeader(
                                        title = "CACHE BREAKDOWN",
                                        trailingAction = {
                                            Text(
                                                text = "Clear All (${formatBytes(cacheBreakdown.totalBytes)})",
                                                color = if (cacheBreakdown.totalBytes > 0L) AppColors.Primary else AppColors.TextMuted,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .background(AppColors.SurfaceCard)
                                                    .clickable(enabled = cacheBreakdown.totalBytes > 0L && !isClearingCache) {
                                                        clearCategory(CacheCategory.All, "all cache")
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                                    .testTag("settings_clear_all_cache_button")
                                            )
                                        }
                                    )
                                    val cacheRows = listOf(
                                        Triple("HTTP & API Responses", cacheBreakdown.httpCacheBytes, CacheCategory.HttpNetwork to AppIcons.Dns),
                                        Triple("Posters & Banner Images", cacheBreakdown.imageCacheBytes, CacheCategory.Images to AppIcons.Movie),
                                        Triple("Provider Icons", cacheBreakdown.providerIconsBytes, CacheCategory.ProviderIcons to AppIcons.Extension),
                                        Triple("Repository Catalogs", cacheBreakdown.repoCatalogBytes, CacheCategory.RepositoryLists to AppIcons.FolderOpen),
                                        Triple("WebView Cookies & Cache", cacheBreakdown.webCookiesBytes, CacheCategory.WebCookies to AppIcons.Storage)
                                    )
                                    val shapes = listOf(
                                        ExpressiveBadgeShape.Pebble,
                                        ExpressiveBadgeShape.Clover,
                                        ExpressiveBadgeShape.Scallop,
                                        ExpressiveBadgeShape.SoftDiamond,
                                        ExpressiveBadgeShape.Clover
                                    )
                                    val colors = listOf(
                                        BadgeTeal,
                                        BadgeCobalt,
                                        BadgePlum,
                                        BadgeOchre,
                                        BadgeEmerald
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                                        cacheRows.forEachIndexed { idx, (label, bytes, pair) ->
                                            val (cat, icon) = pair
                                            ExpressiveSettingsRow(
                                                icon = icon,
                                                badgeShape = shapes[idx],
                                                badgeColor = colors[idx],
                                                title = label,
                                                subtitle = formatBytes(bytes),
                                                shape = connectedGroupShape(idx, cacheRows.size),
                                                trailingIcon = null,
                                                trailingPill = if (bytes > 0L) "Clear" else "Empty",
                                                enabled = bytes > 0L && !isClearingCache,
                                                onClick = { clearCategory(cat, label) }
                                            )
                                        }
                                    }
                                }
                            }

                            item(key = "storage_history_group") {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SettingsSectionHeader(title = "ACTIVITY & HISTORY")
                                    Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                                        ExpressiveSettingsRow(
                                            icon = AppIcons.Search,
                                            badgeShape = ExpressiveBadgeShape.Scallop,
                                            badgeColor = BadgeBronze,
                                            title = "Clear Search History",
                                            subtitle = "${recentSearches.size} saved query(s)",
                                            shape = connectedGroupShape(0, 2),
                                            trailingIcon = null,
                                            trailingPill = if (recentSearches.isNotEmpty()) "Clear" else "Empty",
                                            enabled = recentSearches.isNotEmpty(),
                                            modifier = Modifier.testTag("settings_clear_search_row"),
                                            onClick = {
                                                WatchlistStore.clearRecentSearches()
                                                AppToastManager.showSuccess("Search history cleared")
                                            }
                                        )
                                        ExpressiveSettingsRow(
                                            icon = AppIcons.History,
                                            badgeShape = ExpressiveBadgeShape.SoftDiamond,
                                            badgeColor = BadgeSapphire,
                                            title = "Clear Recently Viewed",
                                            subtitle = "${recentViewed.size} title(s) in history",
                                            shape = connectedGroupShape(1, 2),
                                            trailingIcon = null,
                                            trailingPill = if (recentViewed.isNotEmpty()) "Clear" else "Empty",
                                            enabled = recentViewed.isNotEmpty(),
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
                    }
                }
            }
        }
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            containerColor = AppColors.SurfaceElevated,
            titleContentColor = AppColors.TextPrimary,
            shape = RoundedCornerShape(8.dp),
            title = { Text("Theme", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AppThemePreset.entries.forEach { preset ->
                        val previewPalette = remember(preset, systemDark) {
                            resolvePaletteForPreset(preset, systemDark)
                        }
                        val isSelected = preset == activeThemePreset
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isSelected) AppColors.Accent.copy(alpha = 0.14f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    AppThemeStore.setThemePreset(preset)
                                    showThemeDialog = false
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .testTag("settings_theme_${preset.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(previewPalette.background)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(previewPalette.surfaceCard)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = preset.label,
                                    color = AppColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                                Text(
                                    text = preset.subtitle,
                                    color = AppColors.TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = AppIcons.Check,
                                    contentDescription = "Selected",
                                    tint = AppColors.Accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) {
                    Text("Close", color = AppColors.Primary)
                }
            }
        )
    }

    if (showDnsDialog) {
        AlertDialog(
            onDismissRequest = { showDnsDialog = false },
            containerColor = AppColors.SurfaceElevated,
            titleContentColor = AppColors.TextPrimary,
            shape = RoundedCornerShape(8.dp),
            title = { Text("DNS over HTTPS", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    DNS_OPTIONS.forEach { option ->
                        val isSelected = option.id == selectedDns
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isSelected) AppColors.Accent.copy(alpha = 0.14f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    selectedDns = option.id
                                    prefs.edit().putInt(dnsKey, option.id).apply()
                                    ProviderController.reinitNetworkClients(context)
                                    showDnsDialog = false
                                    AppToastManager.showSuccess("DNS set to ${option.label}")
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.label,
                                    color = AppColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                                Text(option.subtitle, color = AppColors.TextMuted, fontSize = 11.sp)
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = AppIcons.Check,
                                    contentDescription = "Selected",
                                    tint = AppColors.Accent,
                                    modifier = Modifier.size(18.dp)
                                )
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

    if (showQualityDialog) {
        val qualityOptions = remember(deviceCapabilities) {
            listOf(0) + (deviceCapabilities.supportedQualities + listOf(1080, 720, 480)).distinct().sortedDescending()
        }
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            containerColor = AppColors.SurfaceElevated,
            titleContentColor = AppColors.TextPrimary,
            shape = RoundedCornerShape(8.dp),
            title = { Text("Default Video Quality", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    qualityOptions.forEach { height ->
                        val isSelected = defaultQualityHeight == height
                        val label = if (height == 0) {
                            "Auto (Device Max: ${DeviceCapabilityHelper.qualityLabelForHeight(deviceCapabilities.recommendedMaxHeightPx)})"
                        } else {
                            DeviceCapabilityHelper.qualityLabelForHeight(height)
                        }
                        val sub = when {
                            height == 0 -> deviceCapabilities.codecSummary
                            height <= deviceCapabilities.recommendedMaxHeightPx -> "Supported natively by display & codec"
                            else -> "Above device display ceiling (${deviceCapabilities.recommendedMaxHeightPx}p)"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isSelected) AppColors.Accent.copy(alpha = 0.14f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    AppPrefsStore.setDefaultQualityHeight(height)
                                    showQualityDialog = false
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .testTag("settings_quality_opt_$height"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = label,
                                    color = AppColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                                Text(sub, color = AppColors.TextMuted, fontSize = 11.sp)
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = AppIcons.Check,
                                    contentDescription = "Selected",
                                    tint = AppColors.Accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQualityDialog = false }) {
                    Text("Close", color = AppColors.Primary)
                }
            }
        )
    }

    if (showAudioLangDialog) {
        AlertDialog(
            onDismissRequest = { showAudioLangDialog = false },
            containerColor = AppColors.SurfaceElevated,
            titleContentColor = AppColors.TextPrimary,
            shape = RoundedCornerShape(8.dp),
            title = { Text("Preferred Audio Language", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AppPrefsStore.AUDIO_LANGUAGE_OPTIONS.forEach { lang ->
                        val isSelected = preferredAudioLanguage.equals(lang, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isSelected) AppColors.Accent.copy(alpha = 0.14f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    AppPrefsStore.setPreferredAudioLanguage(lang)
                                    showAudioLangDialog = false
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .testTag("settings_audio_opt_${lang.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = lang,
                                color = AppColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = AppIcons.Check,
                                    contentDescription = "Selected",
                                    tint = AppColors.Accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAudioLangDialog = false }) {
                    Text("Close", color = AppColors.Primary)
                }
            }
        )
    }

    if (showGridStyleDialog) {
        AlertDialog(
            onDismissRequest = { showGridStyleDialog = false },
            containerColor = AppColors.SurfaceElevated,
            titleContentColor = AppColors.TextPrimary,
            shape = RoundedCornerShape(8.dp),
            title = { Text("Default Grid Style", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    GridDisplayMode.entries.forEach { mode ->
                        val isSelected = defaultGridStyle == mode
                        val sub = when (mode) {
                            GridDisplayMode.GRID_NO_TITLE -> "3-column poster artwork grid"
                            GridDisplayMode.GRID_WITH_TITLE -> "3-column poster grid with titles below"
                            GridDisplayMode.LIST_ROW -> "Single-column detailed list rows"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isSelected) AppColors.Accent.copy(alpha = 0.14f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    AppPrefsStore.setDefaultGridStyle(mode)
                                    showGridStyleDialog = false
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .testTag("settings_grid_opt_${mode.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = gridStyleLabel(mode),
                                    color = AppColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                                Text(sub, color = AppColors.TextMuted, fontSize = 11.sp)
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = AppIcons.Check,
                                    contentDescription = "Selected",
                                    tint = AppColors.Accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showGridStyleDialog = false }) {
                    Text("Close", color = AppColors.Primary)
                }
            }
        )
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
