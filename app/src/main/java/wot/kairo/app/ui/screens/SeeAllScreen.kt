package wot.kairo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import wot.kairo.app.data.BlurSettingsStore
import wot.kairo.app.ui.components.AppIcons
import wot.kairo.app.ui.components.FilterActionIcon
import wot.kairo.app.ui.components.GlassBackdropBox
import wot.kairo.app.ui.components.GridDisplayMode
import wot.kairo.app.ui.components.M3InlineSpinner
import wot.kairo.app.ui.components.MediaListRowCard
import wot.kairo.app.ui.components.PosterCard
import wot.kairo.app.ui.components.glassBlurSource
import wot.kairo.app.ui.components.rememberGlassBlurState
import wot.kairo.app.ui.theme.AppColors
import wot.kairo.app.viewmodel.SearchDubFilter
import wot.kairo.app.viewmodel.SeeAllSource
import wot.kairo.app.viewmodel.SeeAllViewModel
import wot.kairo.provider.data.MediaCardItem

@Composable
fun SeeAllScreen(
    source: SeeAllSource,
    onBack: () -> Unit,
    onMediaClick: (MediaCardItem, Rect?) -> Unit
) {
    val key = remember(source) {
        when (source) {
            is SeeAllSource.HomeCategory -> "seeall_home_${source.apiKey}_${source.title}"
            is SeeAllSource.SearchProvider -> "seeall_search_${source.apiKey}_${source.query}"
        }
    }
    val vm: SeeAllViewModel = viewModel(key = key)
    LaunchedEffect(source) { vm.init(source) }

    val state by vm.uiState.collectAsState()
    val blurRadius by BlurSettingsStore.blurRadius.collectAsState()
    val glassState = rememberGlassBlurState()
    val density = LocalDensity.current
    var headerHeightDp by remember { mutableStateOf(96.dp) }
    var showFilterSheet by remember { mutableStateOf(false) }

    val filteredItems = remember(state.items, state.filters) {
        if (!state.filters.isActive) state.items
        else state.items.filter { state.filters.matches(it) }
    }

    val hasAnyTitles = remember(state.items) {
        state.items.isEmpty() || state.items.any { it.title.isNotBlank() }
    }
    val effectiveMode = if (!hasAnyTitles) GridDisplayMode.GRID_NO_TITLE else state.displayMode

    val availableTypes = remember(state.items) {
        state.items.mapNotNull { it.type.trim().takeIf { t -> t.isNotBlank() } }.distinct()
    }
    val hasAnyRating = remember(state.items) {
        state.items.any { it.score?.toDoubleOrNull() != null }
    }
    val hasAnySubDub = remember(state.items) {
        state.items.any { it.hasSub || it.hasDub }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .glassBlurSource(glassState)
                .background(AppColors.Background)
                .navigationBarsPadding()
        ) {
            when {
                filteredItems.isEmpty() && state.filters.isActive -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = headerHeightDp)
                    ) {
                        NoFilterMatchesView(onReset = { vm.resetFilters() })
                    }
                }

                effectiveMode == GridDisplayMode.GRID_NO_TITLE || effectiveMode == GridDisplayMode.GRID_WITH_TITLE -> {
                    val gridState = rememberLazyGridState()
                    val shouldLoadMore by remember {
                        derivedStateOf {
                            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            gridState.layoutInfo.totalItemsCount > 0 && last >= gridState.layoutInfo.totalItemsCount - 4
                        }
                    }
                    LaunchedEffect(shouldLoadMore) {
                        if (shouldLoadMore) vm.loadMore()
                    }

                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            top = headerHeightDp + 12.dp,
                            end = 16.dp,
                            bottom = 28.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        gridItemsIndexed(filteredItems, key = { idx, it -> "${idx}_${it.apiKey}_${it.url}" }) { _, item ->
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
                                    M3InlineSpinner(size = 24.dp)
                                }
                            }
                        }
                    }
                }

                else -> {
                    val listState = rememberLazyListState()
                    val shouldLoadMore by remember {
                        derivedStateOf {
                            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            listState.layoutInfo.totalItemsCount > 0 && last >= listState.layoutInfo.totalItemsCount - 3
                        }
                    }
                    LaunchedEffect(shouldLoadMore) {
                        if (shouldLoadMore) vm.loadMore()
                    }

                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            top = headerHeightDp + 8.dp,
                            bottom = 28.dp
                        ),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(filteredItems, key = { idx, it -> "${idx}_${it.apiKey}_${it.url}" }) { _, item ->
                            MediaListRowCard(item = item, onClick = { onMediaClick(item, null) })
                        }
                        if (state.isLoadingMore) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                    M3InlineSpinner(size = 24.dp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Frosted Glass Sticky Top Header (NO divider lines)
        GlassBackdropBox(
            glassState = glassState,
            blurRadiusDp = blurRadius,
            tintColor = AppColors.NavBarBg.copy(alpha = 0.68f),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .onGloballyPositioned { coords ->
                    headerHeightDp = with(density) { coords.size.height.toDp() }
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("see_all_back_button")
                    ) {
                        Icon(AppIcons.ChevronBack, "Back", tint = AppColors.Primary, modifier = Modifier.size(22.dp))
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(
                            text = state.title,
                            color = AppColors.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.subtitle.isNotBlank()) {
                            Text(
                                text = state.subtitle,
                                color = AppColors.TextMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = { showFilterSheet = true },
                        modifier = Modifier.testTag("see_all_filter_button")
                    ) {
                        FilterActionIcon(
                            activeCount = state.filters.activeCount,
                            tint = if (state.filters.isActive) AppColors.Gold else AppColors.Primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    if (hasAnyTitles) {
                        IconButton(
                            onClick = { vm.toggleLayoutMode(allowListAndTitle = true) },
                            modifier = Modifier.testTag("see_all_layout_toggle_button")
                        ) {
                            Icon(
                                imageVector = when (effectiveMode) {
                                    GridDisplayMode.GRID_NO_TITLE -> AppIcons.GridView
                                    GridDisplayMode.GRID_WITH_TITLE -> AppIcons.ViewAgenda
                                    GridDisplayMode.LIST_ROW -> AppIcons.ViewList
                                },
                                contentDescription = "Toggle view",
                                tint = AppColors.Primary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }

                ActiveFilterSummaryBar(
                    filters = state.filters,
                    onClearType = { vm.updateTypeFilter(null) },
                    onClearRating = { vm.updateRatingFilter(null) },
                    onClearDub = { vm.updateDubFilter(SearchDubFilter.All) },
                    onReset = { vm.resetFilters() }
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
            onTypeChange = { vm.updateTypeFilter(it) },
            onRatingChange = { vm.updateRatingFilter(it) },
            onDubChange = { vm.updateDubFilter(it) },
            onReset = { vm.resetFilters() },
            onDismiss = { showFilterSheet = false }
        )
    }
}
