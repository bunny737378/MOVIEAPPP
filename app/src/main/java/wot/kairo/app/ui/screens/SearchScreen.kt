package wot.kairo.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import wot.kairo.app.data.BlurSettingsStore
import wot.kairo.app.data.WatchlistStore
import wot.kairo.app.ui.components.AppIcons
import wot.kairo.app.ui.components.AppToastManager
import wot.kairo.app.ui.components.EmptyNoProvidersView
import wot.kairo.app.ui.components.ErrorStateView
import wot.kairo.app.ui.components.FilterActionIcon
import wot.kairo.app.ui.components.GlassBackdropBox
import wot.kairo.app.ui.components.GridDisplayMode
import wot.kairo.app.ui.components.M3InlineSpinner
import wot.kairo.app.ui.components.M3LoadingView
import wot.kairo.app.ui.components.MediaListRowCard
import wot.kairo.app.ui.components.PosterCard
import wot.kairo.app.ui.components.buildCoilRequest
import wot.kairo.app.ui.components.glassBlurSource
import wot.kairo.app.ui.components.horizontalScrollEdgeFade
import wot.kairo.app.ui.components.rememberGlassBlurState
import wot.kairo.app.ui.theme.AppColors
import wot.kairo.app.ui.theme.LocalAppFontFamily
import wot.kairo.app.viewmodel.SearchDubFilter
import wot.kairo.app.viewmodel.SearchFilters
import wot.kairo.app.viewmodel.SearchViewModel
import wot.kairo.provider.controller.ProviderController
import wot.kairo.provider.data.MediaCardItem
import wot.kairo.provider.data.ProviderInfo
import wot.kairo.provider.data.ProviderSearchGroup

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    searchViewModel: SearchViewModel,
    onMediaClick: (MediaCardItem, Rect?) -> Unit,
    onSeeAllGroup: (ProviderSearchGroup, String) -> Unit,
    onOpenProviders: () -> Unit
) {
    val state by searchViewModel.uiState.collectAsState()
    val loadedProviders by ProviderController.loadedProviders.collectAsState()
    val recentSearches by WatchlistStore.recentSearches.collectAsState()
    val blurRadius by BlurSettingsStore.blurRadius.collectAsState()
    val focusManager = LocalFocusManager.current
    val appFont = LocalAppFontFamily.current
    val density = LocalDensity.current

    var showFilterSheet by remember { mutableStateOf(false) }
    var headerHeightPx by remember { mutableIntStateOf(0) }
    val headerHeightDp = with(density) { headerHeightPx.toDp() }.coerceAtLeast(116.dp)
    val searchGlassState = rememberGlassBlurState()

    val isSingleMode = state.selectedProviderKeys.size == 1

    // Alphabetical provider circular badges with selected badges moved cleanly to the front
    val orderedProviders = remember(loadedProviders, state.selectedProviderKeys) {
        loadedProviders.sortedWith(
            compareByDescending<ProviderInfo> { it.key in state.selectedProviderKeys }
                .thenBy { it.shortDisplayName.lowercase() }
        )
    }

    val allLoadedItems = remember(state.globalGroups, state.singleProviderItems, isSingleMode) {
        if (!isSingleMode) state.globalGroups.flatMap { it.items }
        else state.singleProviderItems
    }

    val filteredGlobalGroups = remember(state.globalGroups, state.filters) {
        if (!state.filters.isActive) state.globalGroups
        else state.globalGroups.mapNotNull { grp ->
            val matched = grp.items.filter { state.filters.matches(it) }
            if (matched.isEmpty()) null else grp.copy(items = matched)
        }
    }

    val filteredSingleItems = remember(state.singleProviderItems, state.filters) {
        if (!state.filters.isActive) state.singleProviderItems
        else state.singleProviderItems.filter { state.filters.matches(it) }
    }

    val availableTypes = remember(allLoadedItems) {
        allLoadedItems
            .mapNotNull { it.type.trim().takeIf { t -> t.isNotBlank() } }
            .distinct()
    }
    val hasAnyRating = remember(allLoadedItems) {
        allLoadedItems.any { it.score?.toDoubleOrNull() != null }
    }
    val hasAnySubDub = remember(allLoadedItems) {
        allLoadedItems.any { it.hasSub || it.hasDub }
    }
    val canShowFilterButton = allLoadedItems.isNotEmpty() || state.filters.isActive
    val singleHasAnyTitles = remember(state.singleProviderItems) {
        state.singleProviderItems.isEmpty() || state.singleProviderItems.any { it.title.isNotBlank() }
    }
    val effectiveMode = if (!singleHasAnyTitles) GridDisplayMode.GRID_NO_TITLE else state.displayMode

    val scopePlaceholder = remember(state.selectedProviderKeys, loadedProviders) {
        when (state.selectedProviderKeys.size) {
            0 -> "Search movies, series, anime..."
            1 -> {
                val name = loadedProviders.firstOrNull { it.key == state.selectedProviderKeys.first() }?.shortDisplayName
                if (name != null) "Search in $name..." else "Search movies, series, anime..."
            }
            else -> "Search ${state.selectedProviderKeys.size} selected providers..."
        }
    }

    if (loadedProviders.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AppColors.Background)
                .statusBarsPadding()
        ) {
            EmptyNoProvidersView(onOpenProviders = onOpenProviders)
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        // Scrollable Results Layer (recorded into searchGlassState with soft top & bottom DstIn fade)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .glassBlurSource(searchGlassState)
                .background(AppColors.Background)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val h = size.height.coerceAtLeast(1f)
                    val topEnd = ((headerHeightPx.toFloat() * 0.85f) / h).coerceIn(0.05f, 0.22f)
                    val bottomStart = 0.88f
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                topEnd to Color.Black,
                                bottomStart to Color.Black,
                                1.0f to Color.Transparent
                            )
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
        ) {
            when {
                !state.hasSearched -> {
                    if (state.quickSuggestions.isNotEmpty() && isSingleMode) {
                        LazyColumn(
                            contentPadding = PaddingValues(top = headerHeightDp + 6.dp, bottom = 104.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(state.quickSuggestions, key = { idx, it -> "${idx}_${it.apiKey}_${it.url}" }) { _, suggestion ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable {
                                            focusManager.clearFocus()
                                            onMediaClick(suggestion, null)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Search,
                                        contentDescription = null,
                                        tint = AppColors.TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Text(
                                        text = suggestion.title,
                                        color = AppColors.TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    } else if (state.tmdbSuggestions.isNotEmpty()) {
                        LazyColumn(
                            contentPadding = PaddingValues(top = headerHeightDp + 6.dp, bottom = 104.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(state.tmdbSuggestions, key = { idx, it -> "${idx}_${it.mediaType}_${it.title}_${it.year}" }) { _, suggestion ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable {
                                            focusManager.clearFocus()
                                            searchViewModel.executeSearch(suggestion.title)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Search,
                                        contentDescription = null,
                                        tint = AppColors.TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Text(
                                        text = suggestion.title,
                                        color = AppColors.TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    } else if (recentSearches.isNotEmpty()) {
                        LazyColumn(
                            contentPadding = PaddingValues(top = headerHeightDp + 8.dp, bottom = 104.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Recent",
                                        color = AppColors.TextMuted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Clear",
                                        color = AppColors.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clickable {
                                                WatchlistStore.clearRecentSearches()
                                                AppToastManager.showSuccess("Search history cleared")
                                            }
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            items(recentSearches, key = { it }) { recent ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            focusManager.clearFocus()
                                            searchViewModel.executeSearch(recent)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(AppIcons.History, null, tint = AppColors.TextMuted, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Text(
                                        text = recent,
                                        color = AppColors.TextPrimary,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { WatchlistStore.removeRecentSearch(recent) }
                                    ) {
                                        Icon(AppIcons.Close, "Remove", tint = AppColors.TextMuted, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = headerHeightDp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(AppIcons.Search, null, tint = AppColors.TextMuted, modifier = Modifier.size(42.dp))
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = if (isSingleMode) {
                                        val singleName = loadedProviders.firstOrNull {
                                            it.key == state.selectedProviderKeys.first()
                                        }?.shortDisplayName
                                        "Search in ${singleName ?: "provider"}"
                                    } else if (state.selectedProviderKeys.size > 1) {
                                        "Search ${state.selectedProviderKeys.size} selected providers"
                                    } else {
                                        "Search across installed providers"
                                    },
                                    color = AppColors.TextSecondary,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }

                state.isSearching && state.globalGroups.isEmpty() && state.singleProviderItems.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize().padding(top = headerHeightDp)) {
                        M3LoadingView()
                    }
                }

                state.errorMessage != null && state.globalGroups.isEmpty() && state.singleProviderItems.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize().padding(top = headerHeightDp)) {
                        ErrorStateView(
                            message = state.errorMessage!!,
                            onRetry = { searchViewModel.executeSearch() }
                        )
                    }
                }

                !isSingleMode -> {
                    if (filteredGlobalGroups.isEmpty() && !state.isSearching && state.filters.isActive) {
                        Box(modifier = Modifier.fillMaxSize().padding(top = headerHeightDp)) {
                            NoFilterMatchesView(onReset = { searchViewModel.resetFilters() })
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = headerHeightDp + 12.dp, bottom = 104.dp),
                            verticalArrangement = Arrangement.spacedBy(22.dp)
                        ) {
                            if (state.isSearching) {
                                item(key = "searching_banner") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        M3InlineSpinner(size = 18.dp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Searching providers...", color = AppColors.TextSecondary, fontSize = 12.sp)
                                    }
                                }
                            }

                            items(filteredGlobalGroups, key = { it.providerKey }) { group ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onSeeAllGroup(group, state.query) }
                                            .padding(horizontal = 16.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = group.displayName,
                                            color = AppColors.TextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            AppIcons.ChevronRight,
                                            null,
                                            tint = AppColors.TextSecondary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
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
                                        itemsIndexed(group.items, key = { idx, it -> "${idx}_${group.providerKey}_${it.url}" }) { _, item ->
                                            PosterCard(
                                                item = item,
                                                modifier = Modifier.width(116.dp),
                                                onClick = { bounds -> onMediaClick(item, bounds) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    if (filteredSingleItems.isEmpty() && !state.isSearching && state.filters.isActive) {
                        Box(modifier = Modifier.fillMaxSize().padding(top = headerHeightDp)) {
                            NoFilterMatchesView(onReset = { searchViewModel.resetFilters() })
                        }
                    } else if (effectiveMode == GridDisplayMode.GRID_NO_TITLE || effectiveMode == GridDisplayMode.GRID_WITH_TITLE) {
                        val gridState = rememberLazyGridState()
                        val shouldLoadMore by remember {
                            derivedStateOf {
                                val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                gridState.layoutInfo.totalItemsCount > 0 && last >= gridState.layoutInfo.totalItemsCount - 4
                            }
                        }
                        LaunchedEffect(shouldLoadMore) {
                            if (shouldLoadMore) searchViewModel.loadMoreSingleProvider()
                        }

                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(start = 16.dp, top = headerHeightDp + 12.dp, end = 16.dp, bottom = 104.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            gridItemsIndexed(filteredSingleItems, key = { idx, it -> "${idx}_${it.apiKey}_${it.url}" }) { _, item ->
                                PosterCard(
                                    item = item,
                                    showTitle = effectiveMode == GridDisplayMode.GRID_WITH_TITLE,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { bounds -> onMediaClick(item, bounds) }
                                )
                            }
                            if (state.isLoadingMore) {
                                item(span = { GridItemSpan(3) }) {
                                    Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                        M3InlineSpinner(size = 26.dp)
                                    }
                                }
                            }
                        }
                    } else {
                        val listState = rememberLazyListState()
                        val shouldLoadMore by remember {
                            derivedStateOf {
                                val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                listState.layoutInfo.totalItemsCount > 0 && last >= listState.layoutInfo.totalItemsCount - 3
                            }
                        }
                        LaunchedEffect(shouldLoadMore) {
                            if (shouldLoadMore) searchViewModel.loadMoreSingleProvider()
                        }

                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(top = headerHeightDp + 8.dp, bottom = 104.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(filteredSingleItems, key = { idx, it -> "${idx}_${it.apiKey}_${it.url}" }) { _, item ->
                                MediaListRowCard(item = item, onClick = { onMediaClick(item, null) })
                            }
                            if (state.isLoadingMore) {
                                item {
                                    Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                        M3InlineSpinner(size = 26.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Frosted Top Search Header + Alphabetical Circular Provider Badges
        GlassBackdropBox(
            glassState = searchGlassState,
            blurRadiusDp = blurRadius,
            tintColor = AppColors.NavBarBg.copy(alpha = 0.72f),
            borderColor = null,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { headerHeightPx = it.height }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(50))
                            .background(AppColors.SurfaceCard.copy(alpha = 0.85f))
                            .padding(start = 14.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = AppIcons.Search,
                            contentDescription = null,
                            tint = AppColors.TextMuted,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        BasicTextField(
                            value = state.query,
                            onValueChange = { searchViewModel.onQueryChange(it) },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = AppColors.TextPrimary,
                                fontSize = 15.sp,
                                fontFamily = appFont
                            ),
                            cursorBrush = SolidColor(AppColors.Primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    focusManager.clearFocus()
                                    searchViewModel.executeSearch()
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("search_query_input"),
                            decorationBox = { inner ->
                                if (state.query.isEmpty()) {
                                    Text(
                                        text = scopePlaceholder,
                                        color = AppColors.TextMuted,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                inner()
                            }
                        )
                        if (state.query.isNotEmpty()) {
                            IconButton(
                                onClick = { searchViewModel.clearQuery() },
                                modifier = Modifier.testTag("search_clear_query_button")
                            ) {
                                Icon(AppIcons.Close, "Clear", tint = AppColors.TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    if (canShowFilterButton) {
                        IconButton(
                            onClick = { showFilterSheet = true },
                            modifier = Modifier.testTag("search_filter_button")
                        ) {
                            FilterActionIcon(
                                activeCount = state.filters.activeCount,
                                tint = if (state.filters.isActive) AppColors.Gold else AppColors.TextPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    if (isSingleMode && state.hasSearched && singleHasAnyTitles) {
                        IconButton(
                            onClick = { searchViewModel.toggleLayoutMode(allowListAndTitle = true) },
                            modifier = Modifier.testTag("search_layout_toggle_button")
                        ) {
                            Icon(
                                imageVector = when (effectiveMode) {
                                    GridDisplayMode.GRID_NO_TITLE -> AppIcons.GridView
                                    GridDisplayMode.GRID_WITH_TITLE -> AppIcons.ViewAgenda
                                    GridDisplayMode.LIST_ROW -> AppIcons.ViewList
                                },
                                contentDescription = "Toggle layout",
                                tint = AppColors.Primary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }

                // Alphabetical Circular Provider Badges (multi-select toggle; none selected by default)
                val badgeRowState = rememberLazyListState()
                val badgeFadeStart by remember { derivedStateOf { badgeRowState.canScrollBackward } }
                val badgeFadeEnd by remember { derivedStateOf { badgeRowState.canScrollForward } }
                LazyRow(
                    state = badgeRowState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScrollEdgeFade(
                            fadeWidthFraction = 0.05f,
                            fadeStart = badgeFadeStart,
                            fadeEnd = badgeFadeEnd
                        )
                ) {
                    items(orderedProviders, key = { it.key }) { entry ->
                        ProviderCircularScopeBadge(
                            provider = entry,
                            selected = entry.key in state.selectedProviderKeys,
                            onClick = { searchViewModel.toggleProviderFilter(entry.key) }
                        )
                    }
                }

                ActiveFilterSummaryBar(
                    filters = state.filters,
                    onClearType = { searchViewModel.updateTypeFilter(null) },
                    onClearRating = { searchViewModel.updateRatingFilter(null) },
                    onClearDub = { searchViewModel.updateDubFilter(SearchDubFilter.All) },
                    onReset = { searchViewModel.resetFilters() }
                )
            }
        }
    }

    if (showFilterSheet) {
        SearchFilterBottomSheet(
            filters = state.filters,
            availableTypes = availableTypes,
            hasAnyRating = hasAnyRating,
            hasAnySubDub = hasAnySubDub,
            onTypeChange = { searchViewModel.updateTypeFilter(it) },
            onRatingChange = { searchViewModel.updateRatingFilter(it) },
            onDubChange = { searchViewModel.updateDubFilter(it) },
            onReset = { searchViewModel.resetFilters() },
            onDismiss = { showFilterSheet = false }
        )
    }
}

@Composable
private fun ProviderCircularScopeBadge(
    provider: ProviderInfo,
    selected: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var imageLoaded by remember(provider.iconUrl) { mutableStateOf(false) }
    val monogram = remember(provider.shortDisplayName) {
        val parts = provider.shortDisplayName.trim().split(' ', '-', '_').filter { it.isNotBlank() }
        when {
            parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "PR"
        }
    }
    val ringColor = if (AppColors.IsLight) AppColors.Primary else Color.White

    Column(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .width(60.dp)
            .clickable { onClick() }
            .testTag("search_provider_badge_${provider.key}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(52.dp),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 1.6.dp.toPx()
                    val innerDiameterPx = 44.dp.toPx()
                    val gapPx = 2.5.dp.toPx()
                    val ringRadius = (innerDiameterPx / 2f) + gapPx + (strokePx / 2f)
                    drawCircle(
                        color = ringColor,
                        radius = ringRadius,
                        style = Stroke(width = strokePx)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(AppColors.SurfaceCard),
                contentAlignment = Alignment.Center
            ) {
                if (!provider.iconUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = buildCoilRequest(context, provider.iconUrl),
                        contentDescription = provider.shortDisplayName,
                        contentScale = ContentScale.Fit,
                        onState = { st -> imageLoaded = st is AsyncImagePainter.State.Success },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(7.5.dp)
                    )
                }
                if (provider.iconUrl.isNullOrBlank() || !imageLoaded) {
                    Text(
                        text = monogram,
                        color = AppColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = provider.shortDisplayName,
            color = if (selected) AppColors.Primary else AppColors.TextSecondary,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun ActiveFilterSummaryBar(
    filters: SearchFilters,
    onClearType: () -> Unit,
    onClearRating: () -> Unit,
    onClearDub: () -> Unit,
    onReset: () -> Unit
) {
    AnimatedVisibility(visible = filters.isActive) {
        val barState = rememberLazyListState()
        val fadeStart by remember { derivedStateOf { barState.canScrollBackward } }
        val fadeEnd by remember { derivedStateOf { barState.canScrollForward } }
        LazyRow(
            state = barState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScrollEdgeFade(
                    fadeWidthFraction = 0.05f,
                    fadeStart = fadeStart,
                    fadeEnd = fadeEnd
                )
        ) {
            filters.selectedType?.let { type ->
                item(key = "af_type") {
                    ActiveFilterTag(
                        label = type,
                        onClear = onClearType
                    )
                }
            }
            filters.minRating?.let { rating ->
                item(key = "af_rating") {
                    ActiveFilterTag(
                        label = "★ ${rating.toInt()}+",
                        onClear = onClearRating
                    )
                }
            }
            if (filters.dubFilter != SearchDubFilter.All) {
                item(key = "af_dub") {
                    ActiveFilterTag(
                        label = filters.dubFilter.label,
                        onClear = onClearDub
                    )
                }
            }
            item(key = "af_reset") {
                Text(
                    text = "Reset",
                    color = AppColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { onReset() }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ActiveFilterTag(
    label: String,
    onClear: () -> Unit
) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(AppColors.SurfaceElevated)
            .clickable { onClear() }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = AppColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.width(5.dp))
        Icon(AppIcons.Close, "Remove filter", tint = AppColors.TextSecondary, modifier = Modifier.size(13.dp))
    }
}

@Composable
fun NoFilterMatchesView(onReset: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(AppIcons.Tune, null, tint = AppColors.TextMuted, modifier = Modifier.size(38.dp))
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "No results match your active filters",
                color = AppColors.TextSecondary,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onReset,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.SurfaceCard,
                    contentColor = AppColors.TextPrimary
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Reset Filters", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchFilterBottomSheet(
    filters: SearchFilters,
    availableTypes: List<String>,
    hasAnyRating: Boolean,
    hasAnySubDub: Boolean,
    onTypeChange: (String?) -> Unit,
    onRatingChange: (Double?) -> Unit,
    onDubChange: (SearchDubFilter) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = AppColors.Surface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = AppColors.BorderStrong) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Filter Results",
                    color = AppColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                if (filters.isActive) {
                    TextButton(onClick = onReset) {
                        Text("Reset All", color = AppColors.TextSecondary, fontSize = 13.sp)
                    }
                }
            }

            if (availableTypes.isNotEmpty() || filters.selectedType != null) {
                val displayTypes = remember(availableTypes, filters.selectedType) {
                    (availableTypes + listOfNotNull(filters.selectedType)).distinct()
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "TYPE",
                        color = AppColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item(key = "type_all") {
                            FilterOptionChip(
                                label = "All",
                                selected = filters.selectedType == null,
                                onClick = { onTypeChange(null) }
                            )
                        }
                        items(displayTypes, key = { "type_$it" }) { type ->
                            FilterOptionChip(
                                label = type,
                                selected = filters.selectedType.equals(type, ignoreCase = true),
                                onClick = { onTypeChange(if (filters.selectedType == type) null else type) }
                            )
                        }
                    }
                }
            }

            if (hasAnyRating || filters.minRating != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "MINIMUM RATING",
                        color = AppColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val ratingOptions = listOf<Double?>(null, 6.0, 7.0, 8.0, 9.0)
                        ratingOptions.forEach { min ->
                            val selected = filters.minRating == min
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) AppColors.Primary else AppColors.SurfaceCard)
                                    .clickable { onRatingChange(min) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (min != null) {
                                    Icon(
                                        imageVector = AppIcons.Star,
                                        contentDescription = null,
                                        tint = if (selected) AppColors.OnPrimary else AppColors.Gold,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                }
                                Text(
                                    text = if (min == null) "Any" else "${min.toInt()}+",
                                    color = if (selected) AppColors.OnPrimary else AppColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                    Text(
                        text = "Applies only to rated titles; unrated titles stay visible.",
                        color = AppColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }

            if (hasAnySubDub || filters.dubFilter != SearchDubFilter.All) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "SUB / DUB",
                        color = AppColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SearchDubFilter.entries, key = { it.name }) { opt ->
                            FilterOptionChip(
                                label = opt.label,
                                selected = filters.dubFilter == opt,
                                onClick = { onDubChange(opt) }
                            )
                        }
                    }
                    Text(
                        text = "Applies only to titles with sub/dub tags; others stay visible.",
                        color = AppColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }

            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.Primary,
                    contentColor = AppColors.OnPrimary
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Done", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun FilterOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) AppColors.Primary else AppColors.SurfaceCard)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = if (selected) AppColors.OnPrimary else AppColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
