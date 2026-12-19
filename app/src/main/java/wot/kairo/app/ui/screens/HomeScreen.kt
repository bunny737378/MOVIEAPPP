package wot.kairo.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import coil3.compose.AsyncImage
import wot.kairo.app.R
import wot.kairo.app.data.WatchlistStore
import wot.kairo.app.ui.components.AppIcons
import wot.kairo.app.ui.components.AppToastManager
import wot.kairo.app.ui.components.EmptyNoProvidersView
import wot.kairo.app.ui.components.ErrorStateView
import wot.kairo.app.ui.components.GlassBackdropBox
import wot.kairo.app.ui.components.GlassBlurState
import wot.kairo.app.ui.components.M3ContainedLoadingIndicator
import wot.kairo.app.ui.components.M3InlineSpinner
import wot.kairo.app.ui.components.M3LoadingView
import wot.kairo.app.ui.components.PosterCard
import wot.kairo.app.ui.components.ProviderPickerSheet
import wot.kairo.app.ui.components.buildCoilRequest
import wot.kairo.app.ui.components.glassBlurSource
import wot.kairo.app.ui.components.horizontalScrollEdgeFade
import wot.kairo.app.ui.components.rememberGlassBlurState
import wot.kairo.app.ui.theme.AppColors
import wot.kairo.app.ui.theme.LocalAppFontFamily
import wot.kairo.app.viewmodel.HomeViewModel
import wot.kairo.app.viewmodel.SearchViewModel
import wot.kairo.provider.controller.ProviderController
import wot.kairo.provider.data.HomeSection
import wot.kairo.provider.data.MediaCardItem
import wot.kairo.provider.data.ProviderInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    homeViewModel: HomeViewModel,
    @Suppress("UNUSED_PARAMETER") glassState: GlassBlurState,
    blurRadiusDp: Float = 18f,
    barsVisible: Boolean = true,
    onBarsVisibilityChange: (Boolean) -> Unit = {},
    onMediaClick: (MediaCardItem, Rect?) -> Unit,
    onSeeAllSection: (HomeSection) -> Unit,
    onOpenProviders: () -> Unit,
    onSearchActiveProvider: (ProviderInfo, String?) -> Unit
) {
    val state by homeViewModel.uiState.collectAsState()
    val loadedProviders by ProviderController.loadedProviders.collectAsState()
    val activeProvider by ProviderController.activeProvider.collectAsState()
    val isBooting by ProviderController.isBooting.collectAsState()
    val watchlist by WatchlistStore.watchlist.collectAsState()
    val focusManager = LocalFocusManager.current
    val appFont = LocalAppFontFamily.current

    var showProviderPicker by remember { mutableStateOf(false) }
    var isInlineSearchOpen by remember { mutableStateOf(false) }
    var inlineQuery by remember { mutableStateOf("") }
    var inlineLoading by remember { mutableStateOf(false) }
    var inlineSuggestions by remember { mutableStateOf<List<MediaCardItem>>(emptyList()) }
    val inlineFocusRequester = remember { FocusRequester() }

    val listState = rememberLazyListState()
    val homeGlassState = rememberGlassBlurState()

    val hasHero = !isBooting && loadedProviders.isNotEmpty() && !state.isLoading && state.featuredItems.isNotEmpty()

    val isAtTop by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 36
        }
    }

    val isScrolledPastHero by remember(hasHero) {
        derivedStateOf {
            if (!hasHero) true
            else listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 300
        }
    }

    LaunchedEffect(isAtTop) {
        if (isAtTop) onBarsVisibilityChange(true)
    }

    LaunchedEffect(activeProvider?.key) {
        onBarsVisibilityChange(true)
        isInlineSearchOpen = false
        inlineQuery = ""
        inlineSuggestions = emptyList()
    }

    LaunchedEffect(isInlineSearchOpen) {
        if (isInlineSearchOpen) {
            onBarsVisibilityChange(true)
            delay(80)
            runCatching { inlineFocusRequester.requestFocus() }
        } else {
            inlineQuery = ""
            inlineSuggestions = emptyList()
            inlineLoading = false
        }
    }

    // Live active-provider inline suggestions (instant local catalog matches + live quickSearch/search fallback)
    LaunchedEffect(isInlineSearchOpen, inlineQuery, activeProvider?.key) {
        if (!isInlineSearchOpen) return@LaunchedEffect
        val trimmed = inlineQuery.trim()
        val prov = activeProvider ?: return@LaunchedEffect
        if (trimmed.length < 2) {
            inlineSuggestions = emptyList()
            inlineLoading = false
            return@LaunchedEffect
        }

        val localPool = (state.featuredItems + state.sections.flatMap { it.items })
            .distinctBy { it.url }
            .filter { it.title.contains(trimmed, ignoreCase = true) }
        if (localPool.isNotEmpty()) {
            inlineSuggestions = SearchViewModel.sortByRelevance(localPool, trimmed).take(6)
        }

        inlineLoading = true
        delay(240)
        val fetched = withContext(Dispatchers.IO) {
            withTimeoutOrNull(7_000L) {
                val quick = if (ProviderController.supportsQuickSearch(prov.key)) {
                    ProviderController.quickSearch(prov.key, trimmed)
                } else {
                    emptyList()
                }
                if (quick.isNotEmpty()) quick
                else ProviderController.searchProvider(prov.key, prov.apiName, trimmed, 1).items
            }.orEmpty()
        }
        val merged = (fetched + localPool).distinctBy { it.url }
        inlineSuggestions = SearchViewModel.sortByRelevance(merged, trimmed).take(7)
        inlineLoading = false
    }

    BackHandler(enabled = isInlineSearchOpen) {
        focusManager.clearFocus()
        isInlineSearchOpen = false
    }

    val barsVisibleState by rememberUpdatedState(barsVisible)
    val onBarsChangeState by rememberUpdatedState(onBarsVisibilityChange)

    val scrollConnection = remember {
        object : NestedScrollConnection {
            private var accumulated = 0f

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (isInlineSearchOpen) return Offset.Zero
                val dy = available.y
                if (kotlin.math.abs(dy) < 0.5f) return Offset.Zero

                if (dy < 0f) {
                    if (accumulated > 0f) accumulated = 0f
                    accumulated += dy
                    if (accumulated < -30f && barsVisibleState &&
                        (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 64)
                    ) {
                        onBarsChangeState(false)
                        accumulated = 0f
                    }
                } else {
                    if (accumulated < 0f) accumulated = 0f
                    accumulated += dy
                    if (accumulated > 14f && !barsVisibleState) {
                        onBarsChangeState(true)
                        accumulated = 0f
                    }
                }
                return Offset.Zero
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .glassBlurSource(homeGlassState)
                .background(AppColors.Background)
        ) {
            when {
                isBooting -> M3LoadingView()

                loadedProviders.isEmpty() -> EmptyNoProvidersView(onOpenProviders = onOpenProviders)

                state.isLoading && state.sections.isEmpty() -> M3LoadingView()

                state.errorMessage != null && state.sections.isEmpty() -> {
                    ErrorStateView(
                        message = state.errorMessage!!,
                        onRetry = { homeViewModel.retry() }
                    )
                }

                else -> {
                    val pullState = rememberPullToRefreshState()
                    PullToRefreshBox(
                        state = pullState,
                        isRefreshing = state.isRefreshing,
                        onRefresh = { homeViewModel.refresh() },
                        indicator = {
                            val progress = pullState.distanceFraction.coerceIn(0f, 1.2f)
                            if (state.isRefreshing || progress > 0.08f) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .statusBarsPadding()
                                        .padding(top = 56.dp)
                                        .graphicsLayer {
                                            val s = if (state.isRefreshing) 1f else progress.coerceIn(0.3f, 1f)
                                            scaleX = s
                                            scaleY = s
                                            alpha = if (state.isRefreshing) 1f else progress.coerceIn(0f, 1f)
                                        }
                                ) {
                                    M3ContainedLoadingIndicator(
                                        containerSize = 44.dp,
                                        indicatorSize = 26.dp
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(scrollConnection)
                    ) {
                        val horizontalSections = if (state.sections.isNotEmpty()) state.sections.dropLast(1) else emptyList()
                        val gridSection = state.sections.lastOrNull()
                        val gridRows = remember(gridSection?.items) {
                            gridSection?.items?.chunked(3).orEmpty()
                        }

                        val shouldLoadMoreGrid by remember {
                            derivedStateOf {
                                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                val totalCount = listState.layoutInfo.totalItemsCount
                                totalCount > 0 && lastVisible >= totalCount - 4
                            }
                        }

                        LaunchedEffect(shouldLoadMoreGrid, state.lastSectionHasNext, state.isLoadingMoreLastSection) {
                            if (shouldLoadMoreGrid && state.lastSectionHasNext && !state.isLoadingMoreLastSection) {
                                homeViewModel.loadMoreLastSection()
                            }
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0.0f to Color.Black,
                                                0.89f to Color.Black,
                                                1.0f to Color.Transparent
                                            )
                                        ),
                                        blendMode = BlendMode.DstIn
                                    )
                                },
                            contentPadding = PaddingValues(bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(24.dp)
                        ) {
                            if (state.featuredItems.isNotEmpty()) {
                                item(key = "hero_banner") {
                                    key(state.providerKey, state.featuredItems.size) {
                                        FullBleedHeroSlider(
                                            items = state.featuredItems,
                                            watchlistUrls = watchlist.map { it.url }.toSet(),
                                            onDetailsClick = { item -> onMediaClick(item, null) },
                                            onToggleBookmark = { item ->
                                                val added = WatchlistStore.toggleWatchlist(item)
                                                AppToastManager.showSuccess(
                                                    if (added) "Added to My List" else "Removed from My List"
                                                )
                                            }
                                        )
                                    }
                                }
                            } else {
                                item(key = "top_spacer") {
                                    Spacer(modifier = Modifier.statusBarsPadding().height(56.dp))
                                }
                            }

                            itemsIndexed(horizontalSections, key = { idx, s -> "${idx}_${s.id}" }) { _, section ->
                                HomeSectionRow(
                                    section = section,
                                    onMediaClick = onMediaClick,
                                    onSeeAllClick = { onSeeAllSection(section) }
                                )
                            }

                            if (gridSection != null && gridRows.isNotEmpty()) {
                                item(key = "grid_header_${gridSection.id}") {
                                    HomeGridSectionHeader(
                                        section = gridSection,
                                        onSeeAllClick = { onSeeAllSection(gridSection) }
                                    )
                                }

                                itemsIndexed(
                                    items = gridRows,
                                    key = { rIdx, row -> "grid_row_${gridSection.id}_${rIdx}_${row.firstOrNull()?.url}" }
                                ) { _, rowItems ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        rowItems.forEach { card ->
                                            PosterCard(
                                                item = card,
                                                forceVertical = true,
                                                showTitle = true,
                                                modifier = Modifier.weight(1f),
                                                onClick = { bounds -> onMediaClick(card, bounds) }
                                            )
                                        }
                                        repeat(3 - rowItems.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }

                                if (state.isLoadingMoreLastSection) {
                                    item(key = "home_grid_loading_more") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            M3InlineSpinner(size = 26.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Auto-hiding Top Bar with Expanding Inline Frosted Search Pill & Live Suggestions
        if (loadedProviders.isNotEmpty()) {
            var topBarHeightPx by remember { mutableFloatStateOf(0f) }
            val topHiddenFraction by animateFloatAsState(
                targetValue = if (barsVisible || isInlineSearchOpen) 0f else 1f,
                animationSpec = tween(durationMillis = 200),
                label = "homeTopBarSlide"
            )
            val glassRevealAlpha by animateFloatAsState(
                targetValue = if (isScrolledPastHero && !isInlineSearchOpen) 1f else 0f,
                animationSpec = tween(durationMillis = 200),
                label = "homeTopBarGlassAlpha"
            )

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { topBarHeightPx = it.height.toFloat() }
                    .graphicsLayer {
                        translationY = -topBarHeightPx * topHiddenFraction
                        alpha = (1f - topHiddenFraction).coerceIn(0f, 1f)
                    }
            ) {
                if (!isInlineSearchOpen) {
                    if (glassRevealAlpha < 0.98f) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .graphicsLayer { alpha = 1f - glassRevealAlpha }
                                .background(
                                    Brush.verticalGradient(
                                        listOf(AppColors.Background.copy(alpha = 0.78f), Color.Transparent)
                                    )
                                )
                                .testTag("home_hero_top_bar")
                        )
                    }

                    GlassBackdropBox(
                        glassState = homeGlassState,
                        blurRadiusDp = blurRadiusDp,
                        tintColor = AppColors.NavBarBg.copy(alpha = 0.64f),
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer { alpha = glassRevealAlpha }
                            .testTag("home_glass_top_bar")
                    ) {}
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                ) {
                    AnimatedContent(
                        targetState = isInlineSearchOpen,
                        transitionSpec = {
                            if (targetState) {
                                (fadeIn(tween(200)) +
                                    scaleIn(
                                        animationSpec = tween(220),
                                        initialScale = 0.25f,
                                        transformOrigin = TransformOrigin(1f, 0.5f)
                                    ) +
                                    expandHorizontally(
                                        animationSpec = tween(220),
                                        expandFrom = Alignment.End
                                    ))
                                    .togetherWith(fadeOut(tween(120)))
                            } else {
                                fadeIn(tween(180))
                                    .togetherWith(
                                        fadeOut(tween(140)) +
                                            scaleOut(
                                                animationSpec = tween(180),
                                                targetScale = 0.25f,
                                                transformOrigin = TransformOrigin(1f, 0.5f)
                                            ) +
                                            shrinkHorizontally(
                                                animationSpec = tween(180),
                                                shrinkTowards = Alignment.End
                                            )
                                    )
                            }
                        },
                        label = "home_inline_search_bar"
                    ) { searching ->
                        if (!searching) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("home_provider_picker_button")
                                        .clickable(
                                            enabled = barsVisible,
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) { showProviderPicker = true }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.ic_kairo_icon_1797617149671),
                                        contentDescription = "Kairo",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(9.dp))
                                    Text(
                                        text = activeProvider?.shortDisplayName ?: "Select Provider",
                                        color = if (isScrolledPastHero || !AppColors.IsLight) AppColors.Primary else Color.White,
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 220.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = AppIcons.ChevronDown,
                                        contentDescription = "Switch provider",
                                        tint = if (isScrolledPastHero || !AppColors.IsLight) AppColors.TextSecondary else Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.weight(1f))

                                IconButton(
                                    onClick = {
                                        if (barsVisible && activeProvider != null) {
                                            isInlineSearchOpen = true
                                        }
                                    },
                                    enabled = barsVisible,
                                    modifier = Modifier.testTag("home_search_provider_button")
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Search,
                                        contentDescription = "Search this provider",
                                        tint = if (isScrolledPastHero || !AppColors.IsLight) AppColors.Primary else Color.White,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GlassBackdropBox(
                                    glassState = homeGlassState,
                                    blurRadiusDp = blurRadiusDp,
                                    shape = RoundedCornerShape(50),
                                    tintColor = AppColors.NavBarBg.copy(alpha = 0.78f),
                                    borderColor = null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(start = 14.dp, end = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.Search,
                                            contentDescription = null,
                                            tint = AppColors.TextMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        BasicTextField(
                                            value = inlineQuery,
                                            onValueChange = { inlineQuery = it },
                                            singleLine = true,
                                            textStyle = TextStyle(
                                                color = AppColors.TextPrimary,
                                                fontSize = 14.5.sp,
                                                fontFamily = appFont
                                            ),
                                            cursorBrush = SolidColor(AppColors.Primary),
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                            keyboardActions = KeyboardActions(
                                                onSearch = {
                                                    val q = inlineQuery.trim()
                                                    focusManager.clearFocus()
                                                    isInlineSearchOpen = false
                                                    activeProvider?.let { prov ->
                                                        onSearchActiveProvider(prov, q.takeIf { it.isNotEmpty() })
                                                    }
                                                }
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .focusRequester(inlineFocusRequester)
                                                .testTag("home_inline_search_input"),
                                            decorationBox = { inner ->
                                                if (inlineQuery.isEmpty()) {
                                                    Text(
                                                        text = "Search in ${activeProvider?.shortDisplayName ?: "provider"}...",
                                                        color = AppColors.TextMuted,
                                                        fontSize = 13.5.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                inner()
                                            }
                                        )
                                        if (inlineLoading) {
                                            M3InlineSpinner(size = 16.dp)
                                            Spacer(modifier = Modifier.width(4.dp))
                                        }
                                        IconButton(
                                            onClick = {
                                                if (inlineQuery.isNotEmpty()) {
                                                    inlineQuery = ""
                                                    inlineSuggestions = emptyList()
                                                } else {
                                                    focusManager.clearFocus()
                                                    isInlineSearchOpen = false
                                                }
                                            },
                                            modifier = Modifier.testTag("home_inline_search_close")
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.Close,
                                                contentDescription = "Close search",
                                                tint = AppColors.TextSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                // Exact-width frosted glass Title-Only Suggestions Dropdown
                                if (inlineQuery.trim().length >= 2 && (inlineSuggestions.isNotEmpty() || !inlineLoading)) {
                                    GlassBackdropBox(
                                        glassState = homeGlassState,
                                        blurRadiusDp = blurRadiusDp,
                                        shape = RoundedCornerShape(18.dp),
                                        tintColor = AppColors.NavBarBg.copy(alpha = 0.84f),
                                        borderColor = null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 320.dp)
                                            .testTag("home_inline_suggestions_dropdown")
                                    ) {
                                        LazyColumn(
                                            contentPadding = PaddingValues(vertical = 6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            if (inlineSuggestions.isEmpty()) {
                                                item(key = "inline_empty") {
                                                    Text(
                                                        text = "Tap Search on keyboard to search all pages",
                                                        color = AppColors.TextSecondary,
                                                        fontSize = 12.5.sp,
                                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                                                    )
                                                }
                                            } else {
                                                itemsIndexed(inlineSuggestions, key = { idx, it -> "${idx}_${it.url}" }) { _, item ->
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .heightIn(min = 48.dp)
                                                            .clickable {
                                                                focusManager.clearFocus()
                                                                isInlineSearchOpen = false
                                                                onMediaClick(item, null)
                                                            }
                                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Icon(
                                                            imageVector = AppIcons.Search,
                                                            contentDescription = null,
                                                            tint = AppColors.TextMuted,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(12.dp))
                                                        Text(
                                                            text = item.title,
                                                            color = AppColors.TextPrimary,
                                                            fontSize = 14.5.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                }
                                                item(key = "inline_see_all") {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .heightIn(min = 48.dp)
                                                            .clickable {
                                                                val q = inlineQuery.trim()
                                                                focusManager.clearFocus()
                                                                isInlineSearchOpen = false
                                                                activeProvider?.let { prov ->
                                                                    onSearchActiveProvider(prov, q)
                                                                }
                                                            }
                                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.Center
                                                    ) {
                                                        Text(
                                                            text = "Search all \"${inlineQuery.trim()}\" in ${activeProvider?.shortDisplayName}",
                                                            color = AppColors.Accent,
                                                            fontSize = 12.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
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
                }
            }
        }
    }

    if (showProviderPicker) {
        ProviderPickerSheet(
            providers = loadedProviders,
            activeProvider = activeProvider,
            onSelect = { ProviderController.selectProvider(it.key) },
            onManageProviders = onOpenProviders,
            onDismiss = { showProviderPicker = false }
        )
    }
}

@Composable
private fun FullBleedHeroSlider(
    items: List<MediaCardItem>,
    watchlistUrls: Set<String>,
    onDetailsClick: (MediaCardItem) -> Unit,
    onToggleBookmark: (MediaCardItem) -> Unit
) {
    val context = LocalContext.current
    val pagerState = rememberPagerState(pageCount = { items.size })

    LaunchedEffect(items.size) {
        if (items.size > 1) {
            while (true) {
                delay(6000)
                if (!pagerState.isScrollInProgress) {
                    val next = (pagerState.currentPage + 1) % items.size
                    pagerState.animateScrollToPage(next)
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(450.dp)
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val item = items.getOrNull(page) ?: return@HorizontalPager
                val isSaved = item.url in watchlistUrls

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AppColors.Surface)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onDetailsClick(item) }
                ) {
                    if (!item.posterUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = buildCoilRequest(context, item.posterUrl, item.posterHeaders),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to AppColors.Background.copy(alpha = 0.58f),
                                        0.28f to Color.Transparent,
                                        0.56f to AppColors.Background.copy(alpha = 0.45f),
                                        0.85f to AppColors.Background.copy(alpha = 0.92f),
                                        1.0f to AppColors.Background
                                    )
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = item.title,
                            color = AppColors.Primary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 29.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val scoreText = item.score?.takeIf { it.isNotBlank() }
                            if (scoreText != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(AppIcons.Star, null, tint = AppColors.Gold, modifier = Modifier.size(13.dp))
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(scoreText, color = AppColors.Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            val metaParts = buildList {
                                item.type.takeIf { it.isNotBlank() }?.let { add(it) }
                                item.year?.takeIf { it > 0 }?.let { add(it.toString()) }
                                item.quality?.takeIf { it.isNotBlank() }?.let { add(it) }
                                if (item.hasSub && item.hasDub) add("Sub & Dub")
                                else if (item.hasSub) add("Sub")
                                else if (item.hasDub) add("Dub")
                            }
                            if (metaParts.isNotEmpty()) {
                                Text(
                                    text = metaParts.joinToString("  •  "),
                                    color = AppColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        val exploreShape = RoundedCornerShape(
                            topStart = CornerSize(50),
                            bottomStart = CornerSize(50),
                            topEnd = CornerSize(4.dp),
                            bottomEnd = CornerSize(4.dp)
                        )
                        val listShape = RoundedCornerShape(
                            topStart = CornerSize(4.dp),
                            bottomStart = CornerSize(4.dp),
                            topEnd = CornerSize(50),
                            bottomEnd = CornerSize(50)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { onDetailsClick(item) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppColors.Primary,
                                    contentColor = AppColors.OnPrimary
                                ),
                                shape = exploreShape,
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("home_hero_explore_button")
                            ) {
                                Icon(AppIcons.Info, null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(7.dp))
                                Text("Explore", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }

                            Button(
                                onClick = { onToggleBookmark(item) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppColors.SurfaceElevated,
                                    contentColor = AppColors.Primary
                                ),
                                shape = listShape,
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("home_hero_bookmark_button")
                            ) {
                                Icon(
                                    imageVector = if (isSaved) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                                    contentDescription = null,
                                    tint = if (isSaved) AppColors.Primary else AppColors.TextSecondary,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isSaved) "Saved" else "My List",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        if (items.size > 1) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(items.size) { index ->
                    val selected = pagerState.currentPage == index
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .height(3.dp)
                            .width(if (selected) 20.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (selected) AppColors.Primary else AppColors.BorderStrong)
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeGridSectionHeader(
    section: HomeSection,
    onSeeAllClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = section.mainPageRef != null && section.items.size >= 4) {
                onSeeAllClick()
            }
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = section.title,
            color = AppColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (section.mainPageRef != null && section.items.size >= 4) {
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = "See all",
                tint = AppColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun HomeSectionRow(
    section: HomeSection,
    onMediaClick: (MediaCardItem, Rect?) -> Unit,
    onSeeAllClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(enabled = section.mainPageRef != null && section.items.size >= 4) {
                    onSeeAllClick()
                }
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = section.title,
                color = AppColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (section.mainPageRef != null && section.items.size >= 4) {
                Icon(
                    imageVector = AppIcons.ChevronRight,
                    contentDescription = "See all",
                    tint = AppColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        val cardWidth = if (section.isHorizontal) 196.dp else 118.dp
        val rowState = rememberLazyListState()
        val fadeStart by remember { derivedStateOf { rowState.canScrollBackward } }
        val fadeEnd by remember { derivedStateOf { rowState.canScrollForward } }
        LazyRow(
            state = rowState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScrollEdgeFade(
                    fadeWidthFraction = 0.05f,
                    fadeStart = fadeStart,
                    fadeEnd = fadeEnd
                )
        ) {
            itemsIndexed(section.items, key = { idx, it -> "${idx}_${section.id}_${it.url}" }) { _, item ->
                PosterCard(
                    item = item,
                    forceHorizontal = section.isHorizontal,
                    modifier = Modifier.width(cardWidth),
                    onClick = { bounds -> onMediaClick(item, bounds) }
                )
            }
        }
    }
}
