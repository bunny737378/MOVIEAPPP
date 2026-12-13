package com.xtsream.app

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.BackEventCompat
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtsream.app.data.BlurSettingsStore
import com.xtsream.app.data.WatchlistStore
import com.xtsream.app.ui.components.AppBottomBar
import com.xtsream.app.ui.components.AppToastHost
import com.xtsream.app.ui.components.CloudflareVerifyDialog
import com.xtsream.app.ui.components.MainTab
import com.xtsream.app.ui.components.glassBlurSource
import com.xtsream.app.ui.components.rememberGlassBlurState
import com.xtsream.app.ui.screens.BlurSettingsScreen
import com.xtsream.app.ui.screens.HomeScreen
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
import com.xtsream.provider.controller.ProviderController
import com.xtsream.provider.data.MediaCardItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow

private sealed class AppOverlay(val id: Long = System.nanoTime()) {
    class SeeAll(val source: SeeAllSource) : AppOverlay()
    class Meta(val item: MediaCardItem, val originBounds: Rect? = null) : AppOverlay()
    class BlurSettings : AppOverlay()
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

    private fun shouldBlockPluginFragment(fragment: Fragment): Boolean {
        val fqcn = fragment.javaClass.name
        val lower = fqcn.lowercase()

        // Always block explicit donation / promotional / support dialogs regardless of timing
        if (blockedPromoDialogTokens.any { lower.contains(it) }) {
            return true
        }

        // Only inspect fragments loaded from external plugin classloaders
        val isFromPluginClassLoader = fragment.javaClass.classLoader != MainActivity::class.java.classLoader
        if (!isFromPluginClassLoader) return false

        // Always allow legitimate plugin settings & Cloudflare/WebView verification dialogs
        if (allowedPluginDialogTokens.any { lower.contains(it) }) {
            return false
        }

        // Allow dialogs explicitly triggered right after clicking extension Settings icon
        if (ProviderController.shouldAllowPluginDialogNow()) {
            return false
        }

        // Block unsolicited popup DialogFragments injected by plugins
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

        // Intercept and block promotional / donation popups injected by CloudStream extensions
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

        setContent {
            MovieAppTheme {
                LaunchedEffect(Unit) {
                    runCatching { ProviderController.initialize(applicationContext) }
                }
                MovieAppRoot()
            }
        }
    }

    override fun onDestroy() {
        ProviderController.detachActivity(this)
        super.onDestroy()
    }
}

@Composable
private fun MovieAppRoot() {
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

    // Real Android Predictive Back Gesture state for the top active overlay
    val backProgress = remember { Animatable(0f) }
    var backSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    val closingOverlayIds = remember { mutableStateMapOf<Long, Boolean>() }

    fun popOverlayById(id: Long) {
        closingOverlayIds.remove(id)
        overlayStack.removeAll { it.id == id }
    }

    fun requestAnimatedCloseTopOverlay() {
        val top = overlayStack.lastOrNull() ?: return
        closingOverlayIds[top.id] = true
    }

    BackHandler(enabled = overlayStack.isEmpty() && selectedTab != MainTab.Home) {
        selectedTab = MainTab.Home
    }

    PredictiveBackHandler(enabled = overlayStack.isNotEmpty()) { progressFlow: Flow<BackEventCompat> ->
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

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        val rootWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val rootHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        // Main Tabs Layer — all tabs render behind an overlaid frosted-glass AppBottomBar
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .glassBlurSource(tabGlassState)
            ) {
                when (selectedTab) {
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
                        onSearchActiveProvider = { info ->
                            searchViewModel.focusProviderScope(info.key)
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
                        onMediaClick = ::openMeta
                    )

                    MainTab.Providers -> ProvidersScreen(onBack = null)

                    MainTab.Settings -> SettingsScreen(
                        onOpenBlurSettings = ::openBlurSettings
                    )
                }
            }

            AnimatedVisibility(
                visible = selectedTab != MainTab.Home || homeBarsVisible,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(200)) + fadeIn(tween(180)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(200)) + fadeOut(tween(160)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                AppBottomBar(
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it },
                    glassState = tabGlassState,
                    blurRadiusDp = blurRadius
                )
            }
        }

        // Single stable keyed loop for ALL active overlays:
        // Previously opened sub-pages stay at progress=1f in their EXACT composable slot,
        // and closing uses ONLY live Android Predictive Back (no extra exit/hide animation!).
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
                    onMediaClick = ::openMeta
                )
            }
        }

        // Two-stage Cloudflare verification (Confirmation Popup -> Floating Resizable/Draggable Mini-Window)
        CloudflareVerifyDialog()

        // Global Top Overlay Toast Notification Popup
        AppToastHost(
            modifier = Modifier.align(Alignment.TopCenter)
        )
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
    onMediaClick: (MediaCardItem, Rect?) -> Unit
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

    // Open animation: runs ONCE per overlay instance when pushed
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

    // Reverse close animation: shrinks cleanly back into source poster card when closed via back button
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

    // Full-screen touch blocker & dim scrim so taps NEVER bleed through to screens underneath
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

    // Use card bounds expansion/collapse during both open (0->1) and close (1->0)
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
            onBack = { if (!isClosing) onStartClose() },
            onMediaClick = onMediaClick
        )
    }
}

@Composable
private fun RenderOverlayScreen(
    overlay: AppOverlay,
    onBack: () -> Unit,
    onMediaClick: (MediaCardItem, Rect?) -> Unit
) {
    when (overlay) {
        is AppOverlay.SeeAll -> SeeAllScreen(
            source = overlay.source,
            onBack = onBack,
            onMediaClick = onMediaClick
        )
        is AppOverlay.Meta -> MetaScreen(
            item = overlay.item,
            onBack = onBack,
            onMediaClick = onMediaClick
        )
        is AppOverlay.BlurSettings -> BlurSettingsScreen(
            onBack = onBack
        )
    }
}
