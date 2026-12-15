package com.xtsream.app

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.BackEventCompat
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import com.xtsream.app.data.AppThemeStore
import com.xtsream.app.data.BlurSettingsStore
import com.xtsream.app.data.SubtitlePrefsStore
import com.xtsream.app.data.WatchlistStore
import com.xtsream.app.download.DownloadItem
import com.xtsream.app.download.DownloadStore
import com.xtsream.app.ui.components.AppBottomBar
import com.xtsream.app.ui.components.AppToastHost
import com.xtsream.app.ui.components.CloudflareVerifyDialog
import com.xtsream.app.ui.components.GlassBackdropBox
import com.xtsream.app.ui.components.LocalRootGlassContext
import com.xtsream.app.ui.components.MainTab
import com.xtsream.app.ui.components.RootGlassContext
import com.xtsream.app.ui.components.glassBlurSource
import com.xtsream.app.ui.components.rememberGlassBlurState
import com.xtsream.app.ui.screens.BlurSettingsScreen
import com.xtsream.app.ui.screens.DownloadsScreen
import com.xtsream.app.ui.screens.HomeScreen
import com.xtsream.app.ui.screens.OfflineMetaGroup
import com.xtsream.app.ui.screens.OfflineMetaScreen
import com.xtsream.app.ui.screens.ProvidersScreen
import com.xtsream.app.ui.screens.SearchScreen
import com.xtsream.app.ui.screens.SeeAllScreen
import com.xtsream.app.ui.screens.SettingsScreen
import com.xtsream.app.ui.screens.WatchlistScreen
import com.xtsream.app.ui.screens.meta.MetaScreen
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.app.ui.theme.MovieAppTheme
import com.xtsream.app.viewmodel.HomeViewModel
import com.xtsream.app.viewmodel.SearchViewModel
import com.xtsream.app.viewmodel.SeeAllSource
import com.xtsream.player.engine.XtreamPlayerEngine
import com.xtsream.player.model.PlaybackSource
import com.xtsream.player.ui.PlayerPortraitMenuSheet
import com.xtsream.player.ui.XtreamVideoPlayer
import com.xtsream.provider.controller.ProviderController
import com.xtsream.provider.data.MediaCardItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

private sealed class AppOverlay(val id: Long = System.nanoTime()) {
    class SeeAll(val source: SeeAllSource) : AppOverlay()
    class Meta(val item: MediaCardItem, val originBounds: Rect? = null) : AppOverlay()
    class OfflineMeta(val group: OfflineMetaGroup) : AppOverlay()
    class BlurSettings : AppOverlay()
    class Downloads : AppOverlay()
}

class MainActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "MainActivity"

        private val blockedPromoDialogTokens = listOf(
            "donation", "donate", "promo", "sponsor", "patreon", "kofi", "ko_fi",
            "buymeacoffee", "telegram", "discord", "announcement", "changelog",
            "supportdialog", "supporter", "bannerdialog", "addialog", "nagdialog"
        )

        private val allowedPluginDialogTokens = listOf(
            "settings", "setting", "config", "pref", "option",
            "cloudflare", "cfwebview", "webview", "captcha", "verify", "challenge", "login", "auth"
        )
    }

    private val externalVideoSource = MutableStateFlow<PlaybackSource?>(null)

    private fun shouldBlockPluginFragment(fragment: Fragment): Boolean {
        val fqcn = fragment.javaClass.name
        val lower = fqcn.lowercase()

        if (blockedPromoDialogTokens.any { lower.contains(it) }) {
            return true
        }

        val isFromPluginClassLoader = fragment.javaClass.classLoader != MainActivity::class.java.classLoader
        if (!isFromPluginClassLoader) return false

        if (allowedPluginDialogTokens.any { lower.contains(it) }) {
            return false
        }

        if (ProviderController.shouldAllowPluginDialogNow()) {
            return false
        }

        return fragment is DialogFragment
    }

    private fun suppressPluginFragment(fm: FragmentManager, fragment: Fragment) {
        Log.i(TAG, "Blocked unsolicited plugin popup: ${fragment.javaClass.name}")
        if (fragment is DialogFragment) {
            runCatching { fragment.showsDialog = false }
            runCatching { fragment.dismissAllowingStateLoss() }
        }
        runCatching {
            if (!fm.isDestroyed && !fm.isStateSaved) {
                fm.beginTransaction().remove(fragment).commitAllowingStateLoss()
            } else {
                window.decorView.post {
                    runCatching {
                        if (!fm.isDestroyed) {
                            fm.beginTransaction().remove(fragment).commitAllowingStateLoss()
                        }
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentPreAttached(fm: FragmentManager, f: Fragment, context: Context) {
                    if (shouldBlockPluginFragment(f)) {
                        suppressPluginFragment(fm, f)
                    }
                }

                override fun onFragmentStarted(fm: FragmentManager, f: Fragment) {
                    if (shouldBlockPluginFragment(f)) {
                        suppressPluginFragment(fm, f)
                    }
                }
            },
            true
        )

        ProviderController.attachActivity(this)
        runCatching { WatchlistStore.init(applicationContext) }
        runCatching { BlurSettingsStore.init(applicationContext) }
        runCatching { AppThemeStore.init(applicationContext) }
        runCatching { SubtitlePrefsStore.init(applicationContext) }
        runCatching { DownloadStore.init(applicationContext) }

        handleViewVideoIntent(intent)

        setContent {
            val localSource by externalVideoSource.collectAsState()
            MovieAppTheme {
                val isLight = AppColors.IsLight
                LaunchedEffect(isLight) {
                    enableEdgeToEdge(
                        statusBarStyle = if (isLight) {
                            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.dark(Color.TRANSPARENT)
                        },
                        navigationBarStyle = if (isLight) {
                            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.dark(Color.TRANSPARENT)
                        }
                    )
                }
                LaunchedEffect(Unit) {
                    runCatching { ProviderController.initialize(applicationContext) }
                }
                MovieAppRoot(
                    localVideoSource = localSource,
                    onPlayOfflineDownload = { dl -> externalVideoSource.value = dl.toPlaybackSource() },
                    onCloseLocalVideo = { externalVideoSource.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleViewVideoIntent(intent)
    }

    private fun handleViewVideoIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        val title = resolveDisplayName(uri) ?: "Local Video"
        val mime = intent.type?.takeIf { it.isNotBlank() } ?: contentResolver.getType(uri)
        externalVideoSource.value = PlaybackSource(
            id = "local::${System.nanoTime()}::$uri",
            title = title,
            episodeLabel = "Local File",
            streamUrl = uri.toString(),
            mimeType = mime,
            qualityLabel = "Local",
            typeBadge = "FILE",
            isLocalFile = true
        )
    }

    private fun resolveDisplayName(uri: Uri): String? {
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    }

    override fun onDestroy() {
        ProviderController.detachActivity(this)
        super.onDestroy()
    }
}

@Composable
private fun MovieAppRoot(
    localVideoSource: PlaybackSource?,
    onPlayOfflineDownload: (DownloadItem) -> Unit,
    onCloseLocalVideo: () -> Unit
) {
    val context = LocalContext.current
    val homeViewModel: HomeViewModel = viewModel()
    val searchViewModel: SearchViewModel = viewModel()
    val blurRadius by BlurSettingsStore.blurRadius.collectAsState()
    val tabGlassState = rememberGlassBlurState()

    var selectedTab by remember { mutableStateOf(MainTab.Home) }
    var homeBarsVisible by remember { mutableStateOf(true) }
    val overlayStack = remember { mutableStateListOf<AppOverlay>() }

    LaunchedEffect(selectedTab) {
        if (selectedTab != MainTab.Home) {
            homeBarsVisible = true
        }
    }

    fun openMeta(item: MediaCardItem, originBounds: Rect? = null) {
        overlayStack.add(AppOverlay.Meta(item, originBounds))
    }

    fun openProvidersTab() {
        overlayStack.clear()
        selectedTab = MainTab.Providers
    }

    fun openSeeAll(source: SeeAllSource) {
        overlayStack.add(AppOverlay.SeeAll(source))
    }

    fun openBlurSettings() {
        overlayStack.add(AppOverlay.BlurSettings())
    }

    fun openDownloads() {
        overlayStack.add(AppOverlay.Downloads())
    }

    fun openOfflineMeta(group: OfflineMetaGroup) {
        overlayStack.add(AppOverlay.OfflineMeta(group))
    }

    val backProgress = remember { Animatable(0f) }
    var backSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    val closingOverlayIds = remember { mutableStateMapOf<Long, Boolean>() }

    fun popOverlayById(id: Long) {
        closingOverlayIds.remove(id)
        val removedList = overlayStack.filter { it.id == id }
        overlayStack.removeAll { it.id == id }

        // Smart automatic cache cleanup: evict Meta HTTP/memory caches only if item is no longer in stack
        val remainingMetaUrls = overlayStack.filterIsInstance<AppOverlay.Meta>().map { it.item.url }.toSet()
        val remainingPosterUrls = overlayStack.filterIsInstance<AppOverlay.Meta>().mapNotNull { it.item.posterUrl }.toSet()
        val urlsToEvict = mutableListOf<String>()
        val postersToEvict = mutableListOf<String>()
        removedList.filterIsInstance<AppOverlay.Meta>().forEach { popped ->
            if (!remainingMetaUrls.contains(popped.item.url)) {
                urlsToEvict.add(popped.item.url)
            }
            popped.item.posterUrl?.let { pUrl ->
                if (!remainingPosterUrls.contains(pUrl)) postersToEvict.add(pUrl)
            }
        }
        if (urlsToEvict.isNotEmpty()) {
            ProviderController.clearMetaItemCache(urlsToEvict)
        }
        if (postersToEvict.isNotEmpty()) {
            runCatching {
                val memCache = SingletonImageLoader.get(context).memoryCache
                postersToEvict.forEach { url ->
                    memCache?.remove(MemoryCache.Key(url))
                }
            }
        }
    }

    fun requestAnimatedCloseTopOverlay() {
        val top = overlayStack.lastOrNull() ?: return
        closingOverlayIds[top.id] = true
    }

    BackHandler(enabled = localVideoSource == null && overlayStack.isEmpty() && selectedTab != MainTab.Home) {
        selectedTab = MainTab.Home
    }

    PredictiveBackHandler(enabled = localVideoSource == null && overlayStack.isNotEmpty()) { progressFlow: Flow<BackEventCompat> ->
        var hadPredictiveEvents = false
        try {
            progressFlow.collect { backEvent ->
                if (backEvent.progress > 0.01f) {
                    hadPredictiveEvents = true
                }
                backSwipeEdge = backEvent.swipeEdge
                backProgress.snapTo(backEvent.progress.coerceIn(0f, 1f))
            }
            if (hadPredictiveEvents) {
                overlayStack.lastOrNull()?.let { popOverlayById(it.id) }
                backProgress.snapTo(0f)
            } else {
                backProgress.snapTo(0f)
                requestAnimatedCloseTopOverlay()
            }
        } catch (_: CancellationException) {
            backProgress.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    CompositionLocalProvider(
        LocalRootGlassContext provides RootGlassContext(tabGlassState, blurRadius)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(AppColors.Background)
        ) {
            val rootWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val rootHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

            // Main Tabs Layer — all tabs render behind a permanently mounted frosted-glass AppBottomBar
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .glassBlurSource(tabGlassState)
                        .background(AppColors.Background)
                ) {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            val forward = targetState.ordinal >= initialState.ordinal
                            val inShift = if (forward) { it: Int -> it / 5 } else { it: Int -> -it / 5 }
                            val outShift = if (forward) { it: Int -> -it / 6 } else { it: Int -> it / 6 }
                            (slideInHorizontally(tween(220), inShift) + fadeIn(tween(180)))
                                .togetherWith(slideOutHorizontally(tween(180), outShift) + fadeOut(tween(140)))
                        },
                        label = "bottom_tab_slide"
                    ) { currentTab ->
                        when (currentTab) {
                            MainTab.Home -> HomeScreen(
                                homeViewModel = homeViewModel,
                                glassState = tabGlassState,
                                blurRadiusDp = blurRadius,
                                barsVisible = homeBarsVisible,
                                onBarsVisibilityChange = { homeBarsVisible = it },
                                onMediaClick = ::openMeta,
                                onSeeAllSection = { section ->
                                    val provider = ProviderController.activeProvider.value ?: return@HomeScreen
                                    val mpRef = section.mainPageRef ?: return@HomeScreen
                                    openSeeAll(
                                        SeeAllSource.HomeCategory(
                                            apiKey = provider.key,
                                            apiName = provider.apiName,
                                            displayName = provider.shortDisplayName,
                                            title = section.title,
                                            mainPageRef = mpRef,
                                            initialItems = section.items,
                                            hasNext = section.hasNext
                                        )
                                    )
                                },
                                onOpenProviders = ::openProvidersTab,
                                onSearchActiveProvider = { info, query ->
                                    searchViewModel.focusProviderScope(info.key)
                                    if (!query.isNullOrBlank()) {
                                        searchViewModel.executeSearch(query)
                                    }
                                    selectedTab = MainTab.Search
                                }
                            )

                            MainTab.Search -> SearchScreen(
                                searchViewModel = searchViewModel,
                                onMediaClick = ::openMeta,
                                onSeeAllGroup = { group, query ->
                                    openSeeAll(
                                        SeeAllSource.SearchProvider(
                                            apiKey = group.providerKey,
                                            apiName = group.apiName,
                                            displayName = group.displayName,
                                            query = query,
                                            initialItems = group.items,
                                            hasNext = group.hasMore
                                        )
                                    )
                                },
                                onOpenProviders = ::openProvidersTab
                            )

                            MainTab.Library -> WatchlistScreen(
                                onMediaClick = ::openMeta,
                                onPlayOfflineDownload = onPlayOfflineDownload,
                                onOpenOfflineMeta = ::openOfflineMeta
                            )

                            MainTab.Providers -> ProvidersScreen(onBack = null)

                            MainTab.Settings -> SettingsScreen(
                                isTabActiveTop = localVideoSource == null && overlayStack.isEmpty(),
                                onOpenBlurSettings = ::openBlurSettings
                            )
                        }
                    }
                }

            // Permanently composed Bottom Navigation Bar so GPU RenderEffect blur NEVER resets to 0 on scroll!
            val showBottomBar = selectedTab != MainTab.Home || homeBarsVisible
            val bottomBarProgress by animateFloatAsState(
                targetValue = if (showBottomBar) 1f else 0f,
                animationSpec = tween(220),
                label = "bottom_bar_visibility"
            )
            val density = LocalDensity.current
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer {
                        alpha = bottomBarProgress
                        translationY = with(density) { (110.dp * (1f - bottomBarProgress)).toPx() }
                    }
            ) {
                AppBottomBar(
                    selectedTab = selectedTab,
                    onSelectTab = { if (bottomBarProgress > 0.2f) selectedTab = it },
                    glassState = tabGlassState,
                    blurRadiusDp = blurRadius
                )
            }
        }

        overlayStack.forEachIndexed { index, overlay ->
            val isTop = index == overlayStack.lastIndex
            val isClosing = closingOverlayIds[overlay.id] == true
            key(overlay.id) {
                OverlayAnimatedLayer(
                    overlay = overlay,
                    isTop = isTop,
                    isClosing = isClosing,
                    rootWidthPx = rootWidthPx,
                    rootHeightPx = rootHeightPx,
                    predictiveBackProgress = if (isTop && !isClosing) backProgress.value else 0f,
                    backSwipeEdge = backSwipeEdge,
                    onResetBackProgress = { backProgress.snapTo(0f) },
                    onStartClose = { closingOverlayIds[overlay.id] = true },
                    onFinishClose = { popOverlayById(overlay.id) },
                    onMediaClick = ::openMeta,
                    onOpenDownloads = ::openDownloads,
                    onPlayOfflineDownload = onPlayOfflineDownload,
                    onOpenOfflineMeta = ::openOfflineMeta
                )
            }
        }

        // Direct File Manager "Open With" Local Video Player
        if (localVideoSource != null) {
            LocalVideoPlayerOverlay(
                source = localVideoSource,
                onClose = onCloseLocalVideo
            )
        }

        CloudflareVerifyDialog()

        AppToastHost(
            modifier = Modifier.align(Alignment.TopCenter)
        )
        }
    }
}

@Composable
private fun LocalVideoPlayerOverlay(
    source: PlaybackSource,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val blurRadius by BlurSettingsStore.blurRadius.collectAsState()
    val subtitleStyle by SubtitlePrefsStore.subtitleStyle.collectAsState()
    val playerGlassState = rememberGlassBlurState()

    val playerEngine = remember {
        XtreamPlayerEngine(context, ProviderController.playbackOkHttpClient())
    }
    var isFullscreen by remember(source.id) { mutableStateOf(true) }
    var showPortraitMenu by remember(source.id) { mutableStateOf(false) }

    LaunchedEffect(source.id) {
        playerEngine.loadAndPrebuffer(source)
    }

    DisposableEffect(playerEngine) {
        onDispose {
            playerEngine.clearPlayerCaches()
            playerEngine.release()
            ProviderController.clearPlayerTempCaches(context)
        }
    }

    DisposableEffect(lifecycleOwner, playerEngine) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                playerEngine.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val state by playerEngine.uiState.collectAsState()

    BackHandler {
        when {
            showPortraitMenu -> showPortraitMenu = false
            isFullscreen -> isFullscreen = false
            else -> {
                playerEngine.clearPlayerCaches()
                ProviderController.clearPlayerTempCaches(context)
                onClose()
            }
        }
    }

    val currentFullscreen by rememberUpdatedState(isFullscreen)
    val currentBlur by rememberUpdatedState(blurRadius)
    val currentSubStyle by rememberUpdatedState(subtitleStyle)
    val currentNavBg by rememberUpdatedState(AppColors.NavBarBg)
    val currentShowPortraitMenu by rememberUpdatedState(showPortraitMenu)

    val sharedPlayer = remember(playerEngine, playerGlassState) {
        movableContentOf {
            XtreamVideoPlayer(
                engine = playerEngine,
                isFullscreen = currentFullscreen,
                episodes = emptyList(),
                servers = emptyList(),
                subtitleStyle = currentSubStyle,
                isPortraitMenuOpen = currentShowPortraitMenu,
                glassContainer = { mod, shape, content ->
                    GlassBackdropBox(
                        glassState = playerGlassState,
                        blurRadiusDp = currentBlur,
                        shape = shape,
                        tintColor = currentNavBg.copy(alpha = 0.68f),
                        borderColor = null,
                        modifier = mod,
                        content = content
                    )
                },
                surfaceModifier = Modifier.glassBlurSource(playerGlassState),
                onFullscreenChange = { isFullscreen = it },
                onPortraitBack = {
                    playerEngine.clearPlayerCaches()
                    ProviderController.clearPlayerTempCaches(context)
                    onClose()
                },
                onOpenPortraitMenu = { showPortraitMenu = true },
                onSelectEpisode = {},
                onSelectServer = {}
            )
        }
    }

    val portraitSheetGlassState = rememberGlassBlurState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isFullscreen) ComposeColor.Black else AppColors.Background)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
    ) {
        if (isFullscreen) {
            sharedPlayer()
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(ComposeColor.Black)
                ) {
                    sharedPlayer()
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .navigationBarsPadding()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .glassBlurSource(portraitSheetGlassState)
                            .background(AppColors.Background)
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showPortraitMenu,
                        enter = fadeIn(tween(180)) + slideInVertically(
                            initialOffsetY = { it / 2 },
                            animationSpec = tween(220)
                        ),
                        exit = fadeOut(tween(150)) + slideOutVertically(
                            targetOffsetY = { it / 2 },
                            animationSpec = tween(180)
                        )
                    ) {
                        val navBg = AppColors.NavBarBg
                        PlayerPortraitMenuSheet(
                            state = state,
                            onSelectVideoTrack = { playerEngine.selectVideoTrack(it) },
                            onSelectAudioTrack = { playerEngine.selectAudioTrack(it) },
                            onSelectSubtitleTrack = { playerEngine.selectSubtitleTrack(it) },
                            onShiftSubtitleDelay = { playerEngine.shiftSubtitleDelay(it) },
                            onSetSubtitleDelay = { playerEngine.setSubtitleDelayMs(it) },
                            onSelectSpeed = { playerEngine.setPlaybackSpeed(it) },
                            onCycleResizeMode = { playerEngine.cycleResizeMode() },
                            onDismiss = { showPortraitMenu = false },
                            glassContainer = { mod, shape, content ->
                                GlassBackdropBox(
                                    glassState = portraitSheetGlassState,
                                    blurRadiusDp = blurRadius,
                                    shape = shape,
                                    tintColor = navBg.copy(alpha = 0.78f),
                                    borderColor = null,
                                    modifier = mod,
                                    content = content
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayAnimatedLayer(
    overlay: AppOverlay,
    isTop: Boolean,
    isClosing: Boolean,
    rootWidthPx: Float,
    rootHeightPx: Float,
    predictiveBackProgress: Float,
    backSwipeEdge: Int,
    onResetBackProgress: suspend () -> Unit,
    onStartClose: () -> Unit,
    onFinishClose: () -> Unit,
    onMediaClick: (MediaCardItem, Rect?) -> Unit,
    onOpenDownloads: () -> Unit,
    onPlayOfflineDownload: (DownloadItem) -> Unit,
    onOpenOfflineMeta: (OfflineMetaGroup) -> Unit
) {
    val density = LocalDensity.current
    val animProgress = remember(overlay.id) { Animatable(0f) }
    val originBounds = (overlay as? AppOverlay.Meta)?.originBounds

    val hasValidCardOrigin = originBounds != null &&
        originBounds.width > 16f &&
        originBounds.height > 16f &&
        originBounds.right > 0f &&
        originBounds.bottom > 0f &&
        originBounds.left < rootWidthPx &&
        originBounds.top < rootHeightPx

    LaunchedEffect(overlay.id) {
        onResetBackProgress()
        animProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = if (hasValidCardOrigin) 300 else 230,
                easing = FastOutSlowInEasing
            )
        )
    }

    LaunchedEffect(overlay.id, isClosing) {
        if (isClosing) {
            animProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = if (hasValidCardOrigin) 260 else 200,
                    easing = FastOutSlowInEasing
                )
            )
            onFinishClose()
        }
    }

    val p = animProgress.value
    val bp = if (isTop) predictiveBackProgress else 0f

    val scrimAlpha = if (isTop) (0.48f * p * (1f - bp * 0.65f)).coerceIn(0f, 0.48f) else 0f
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ComposeColor.Black.copy(alpha = scrimAlpha))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
    )

    val useCardExpand = hasValidCardOrigin && bp == 0f

    val cornerRadius = if (useCardExpand) {
        (14f * (1f - p)).dp
    } else if (bp > 0f) {
        (28f * bp).dp
    } else {
        (18f * (1f - p)).dp
    }
    val shape = RoundedCornerShape(cornerRadius)

    val layerModifier = if (useCardExpand && originBounds != null) {
        val startScaleX = (originBounds.width / rootWidthPx).coerceIn(0.08f, 1f)
        val startScaleY = (originBounds.height / rootHeightPx).coerceIn(0.08f, 1f)
        val curScaleX = startScaleX + (1f - startScaleX) * p
        val curScaleY = startScaleY + (1f - startScaleY) * p
        val baseTx = originBounds.left * (1f - p)
        val baseTy = originBounds.top * (1f - p)
        val cardAlpha = if (isClosing) {
            (p * 1.45f).coerceIn(0f, 1f)
        } else {
            (0.35f + 0.65f * (p * 1.6f).coerceIn(0f, 1f)).coerceIn(0f, 1f)
        }

        Modifier
            .fillMaxSize()
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = curScaleX
                scaleY = curScaleY
                translationX = baseTx
                translationY = baseTy
                alpha = cardAlpha
            }
    } else {
        val enterScale = 0.94f + (0.06f * p)
        val enterTranslateY = with(density) { (30.dp * (1f - p)).toPx() }
        val backScale = 1f - (0.14f * bp)
        val backTranslateX = with(density) {
            val shift = (44.dp * bp).toPx()
            if (backSwipeEdge == BackEventCompat.EDGE_RIGHT) -shift else shift
        }
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = enterScale * backScale
                scaleY = enterScale * backScale
                translationX = backTranslateX
                translationY = enterTranslateY
                alpha = if (bp > 0f) 1f else if (isClosing) p.coerceIn(0f, 1f) else (0.35f + 0.65f * p).coerceIn(0f, 1f)
            }
    }

    Box(
        modifier = layerModifier
            .shadow(
                elevation = if (bp > 0f || p < 0.99f) 22.dp else 0.dp,
                shape = shape,
                clip = false
            )
            .clip(shape)
            .background(AppColors.Background)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
    ) {
        RenderOverlayScreen(
            overlay = overlay,
            isTop = isTop,
            onBack = { if (!isClosing) onStartClose() },
            onMediaClick = onMediaClick,
            onOpenDownloads = onOpenDownloads,
            onPlayOfflineDownload = onPlayOfflineDownload,
            onOpenOfflineMeta = onOpenOfflineMeta
        )
    }
}

@Composable
private fun RenderOverlayScreen(
    overlay: AppOverlay,
    isTop: Boolean,
    onBack: () -> Unit,
    onMediaClick: (MediaCardItem, Rect?) -> Unit,
    onOpenDownloads: () -> Unit,
    onPlayOfflineDownload: (DownloadItem) -> Unit,
    onOpenOfflineMeta: (OfflineMetaGroup) -> Unit
) {
    when (overlay) {
        is AppOverlay.SeeAll -> SeeAllScreen(
            source = overlay.source,
            onBack = onBack,
            onMediaClick = onMediaClick
        )
        is AppOverlay.Meta -> MetaScreen(
            item = overlay.item,
            isTopOverlay = isTop,
            onBack = onBack,
            onMediaClick = onMediaClick,
            onOpenDownloads = onOpenDownloads
        )
        is AppOverlay.OfflineMeta -> OfflineMetaScreen(
            group = overlay.group,
            onBack = onBack,
            onPlayDownload = onPlayOfflineDownload,
            onOpenOnlineMeta = { onlineItem -> onMediaClick(onlineItem, null) }
        )
        is AppOverlay.BlurSettings -> BlurSettingsScreen(
            onBack = onBack
        )
        is AppOverlay.Downloads -> DownloadsScreen(
            onBack = onBack,
            onPlayDownload = onPlayOfflineDownload,
            onOpenOfflineMeta = onOpenOfflineMeta
        )
    }
}
