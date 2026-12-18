package wot.kairo.app.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import wot.kairo.app.data.AppPrefsStore
import wot.kairo.app.data.WatchlistStore
import wot.kairo.app.ui.components.GridDisplayMode
import wot.kairo.provider.controller.ProviderController
import wot.kairo.provider.data.MediaCardItem
import wot.kairo.provider.data.ProviderInfo
import wot.kairo.provider.data.ProviderSearchGroup
import wot.kairo.provider.data.TmdbSuggestion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class SearchDubFilter(val label: String) {
    All("Any Audio"),
    Sub("Subbed"),
    Dub("Dubbed"),
    Both("Sub & Dub")
}

data class SearchFilters(
    val selectedType: String? = null,
    val minRating: Double? = null,
    val dubFilter: SearchDubFilter = SearchDubFilter.All
) {
    val activeCount: Int
        get() = (if (selectedType != null) 1 else 0) +
            (if (minRating != null) 1 else 0) +
            (if (dubFilter != SearchDubFilter.All) 1 else 0)

    val isActive: Boolean get() = activeCount > 0

    fun matches(item: MediaCardItem): Boolean {
        if (selectedType != null) {
            val matchType = item.type.equals(selectedType, ignoreCase = true) ||
                item.shortType.equals(selectedType, ignoreCase = true)
            if (!matchType) return false
        }
        if (minRating != null) {
            val parsed = item.score?.toDoubleOrNull()
            if (parsed != null && parsed < minRating) return false
        }
        if (dubFilter != SearchDubFilter.All) {
            if (item.hasSub || item.hasDub) {
                when (dubFilter) {
                    SearchDubFilter.All -> Unit
                    SearchDubFilter.Sub -> if (!item.hasSub) return false
                    SearchDubFilter.Dub -> if (!item.hasDub) return false
                    SearchDubFilter.Both -> if (!(item.hasSub && item.hasDub)) return false
                }
            }
        }
        return true
    }
}

data class SearchUiState(
    val query: String = "",
    val selectedProviderKeys: Set<String> = emptySet(),
    val filters: SearchFilters = SearchFilters(),
    val isSearching: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasSearched: Boolean = false,
    val displayMode: GridDisplayMode = AppPrefsStore.defaultGridStyle.value,
    val tmdbSuggestions: List<TmdbSuggestion> = emptyList(),
    val quickSuggestions: List<MediaCardItem> = emptyList(),
    val globalGroups: List<ProviderSearchGroup> = emptyList(),
    val singleProviderItems: List<MediaCardItem> = emptyList(),
    val nextPage: Int = 2,
    val hasMoreSingle: Boolean = false,
    val errorMessage: String? = null
) {
    val selectedProviderKey: String?
        get() = selectedProviderKeys.singleOrNull()
}

class SearchViewModel : ViewModel() {
    companion object {
        private const val TAG = "SearchViewModel"
        private val NORMALIZE_REGEX = Regex("[^a-z0-9\\s]+")
        private val WHITESPACE_REGEX = Regex("\\s+")

        fun sortByRelevance(items: List<MediaCardItem>, rawQuery: String): List<MediaCardItem> {
            val qNorm = normalizeForMatch(rawQuery)
            if (qNorm.isBlank() || items.size <= 1) return items
            val qTokens = qNorm.split(' ').filter { it.isNotBlank() }
            return items
                .withIndex()
                .sortedWith(
                    compareByDescending<IndexedValue<MediaCardItem>> { scoreTitleRelevance(it.value.title, qNorm, qTokens) }
                        .thenBy { it.index }
                )
                .map { it.value }
        }

        private fun bestGroupScore(group: ProviderSearchGroup, rawQuery: String): Int {
            val qNorm = normalizeForMatch(rawQuery)
            if (qNorm.isBlank() || group.items.isEmpty()) return 0
            val qTokens = qNorm.split(' ').filter { it.isNotBlank() }
            return group.items.take(5).maxOf { scoreTitleRelevance(it.title, qNorm, qTokens) }
        }

        private fun normalizeForMatch(input: String): String =
            input.lowercase(Locale.US)
                .replace(NORMALIZE_REGEX, " ")
                .replace(WHITESPACE_REGEX, " ")
                .trim()

        private fun scoreTitleRelevance(title: String, qNorm: String, qTokens: List<String>): Int {
            val tNorm = normalizeForMatch(title)
            if (tNorm.isBlank()) return 0
            var score = when {
                tNorm == qNorm -> 10_000
                tNorm.startsWith("$qNorm ") || tNorm.startsWith(qNorm) -> 8_000
                (" $tNorm ").contains(" $qNorm ") -> 6_500
                tNorm.contains(qNorm) -> 5_000
                else -> 0
            }

            if (qTokens.isNotEmpty()) {
                val titleWords = tNorm.split(' ').filter { it.isNotBlank() }
                var exactWordHits = 0
                var prefixWordHits = 0
                var substringHits = 0
                qTokens.forEach { qt ->
                    when {
                        titleWords.any { it == qt } -> exactWordHits++
                        titleWords.any { it.startsWith(qt) } -> prefixWordHits++
                        tNorm.contains(qt) -> substringHits++
                    }
                }
                val totalHits = exactWordHits + prefixWordHits + substringHits
                val ratioScore = (totalHits * 1000) / qTokens.size
                score += exactWordHits * 350 + prefixWordHits * 200 + substringHits * 100 + ratioScore
            }

            // Prefer closer title lengths when match tier is equal
            val lengthDiff = kotlin.math.abs(tNorm.length - qNorm.length).coerceAtMost(80)
            return (score - lengthDiff).coerceAtLeast(0)
        }
    }

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var quickJob: Job? = null
    private var loadMoreJob: Job? = null
    private var hasManualLayoutOverride = false
    private val searchRequestCounter = AtomicLong(0L)
    private val loadMoreCounter = AtomicLong(0L)

    init {
        viewModelScope.launch {
            AppPrefsStore.defaultGridStyle.collect { style ->
                if (!hasManualLayoutOverride) {
                    _uiState.update { it.copy(displayMode = style) }
                }
            }
        }
    }

    fun focusProviderScope(providerKey: String?) {
        val keys = if (providerKey.isNullOrBlank()) emptySet() else setOf(providerKey)
        _uiState.update {
            it.copy(
                selectedProviderKeys = keys,
                tmdbSuggestions = emptyList(),
                quickSuggestions = emptyList()
            )
        }
    }

    fun toggleProviderFilter(providerKey: String) {
        _uiState.update { current ->
            val nextKeys = if (providerKey in current.selectedProviderKeys) {
                current.selectedProviderKeys - providerKey
            } else {
                current.selectedProviderKeys + providerKey
            }
            current.copy(
                selectedProviderKeys = nextKeys,
                tmdbSuggestions = emptyList(),
                quickSuggestions = emptyList()
            )
        }
        refreshAfterScopeChange()
    }

    fun selectProviderFilter(providerKey: String?) {
        val nextKeys = if (providerKey.isNullOrBlank()) emptySet() else setOf(providerKey)
        if (_uiState.value.selectedProviderKeys == nextKeys) return
        _uiState.update {
            it.copy(
                selectedProviderKeys = nextKeys,
                tmdbSuggestions = emptyList(),
                quickSuggestions = emptyList()
            )
        }
        refreshAfterScopeChange()
    }

    private fun refreshAfterScopeChange() {
        val state = _uiState.value
        if (state.query.isNotBlank()) {
            if (state.hasSearched) {
                executeSearch()
            } else {
                triggerSuggestions(state.query)
            }
        }
    }

    fun onQueryChange(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
        if (newQuery.isBlank()) {
            quickJob?.cancel()
            searchRequestCounter.incrementAndGet()
            searchJob?.cancel()
            _uiState.update {
                it.copy(
                    isSearching = false,
                    tmdbSuggestions = emptyList(),
                    quickSuggestions = emptyList(),
                    hasSearched = false,
                    globalGroups = emptyList(),
                    singleProviderItems = emptyList(),
                    errorMessage = null
                )
            }
            return
        }
        triggerSuggestions(newQuery)
    }

    private fun triggerSuggestions(rawQuery: String) {
        val trimmed = rawQuery.trim()
        quickJob?.cancel()
        if (trimmed.length < 2) {
            _uiState.update { it.copy(tmdbSuggestions = emptyList(), quickSuggestions = emptyList()) }
            return
        }

        val selectedKey = _uiState.value.selectedProviderKey
        if (selectedKey == null) {
            _uiState.update { it.copy(quickSuggestions = emptyList()) }
            quickJob = viewModelScope.launch(Dispatchers.IO) {
                try {
                    delay(240)
                    val list = withTimeoutOrNull(8_000L) {
                        ProviderController.suggestTmdb(trimmed, limit = 8)
                    }.orEmpty()
                    if (_uiState.value.selectedProviderKey == null && _uiState.value.query.trim() == trimmed) {
                        _uiState.update { it.copy(tmdbSuggestions = list) }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                }
            }
        } else {
            _uiState.update { it.copy(tmdbSuggestions = emptyList()) }
            if (ProviderController.supportsQuickSearch(selectedKey)) {
                quickJob = viewModelScope.launch(Dispatchers.IO) {
                    try {
                        delay(280)
                        val mapped = sortByRelevance(ProviderController.quickSearch(selectedKey, trimmed), trimmed)
                        if (_uiState.value.selectedProviderKey == selectedKey && _uiState.value.query.trim() == trimmed) {
                            _uiState.update { it.copy(quickSuggestions = mapped) }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }
                }
            } else {
                quickJob = viewModelScope.launch(Dispatchers.IO) {
                    try {
                        delay(240)
                        val list = withTimeoutOrNull(8_000L) {
                            ProviderController.suggestTmdb(trimmed, limit = 6)
                        }.orEmpty()
                        if (_uiState.value.selectedProviderKey == selectedKey && _uiState.value.query.trim() == trimmed) {
                            _uiState.update { it.copy(tmdbSuggestions = list) }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    fun updateTypeFilter(type: String?) {
        _uiState.update { it.copy(filters = it.filters.copy(selectedType = type)) }
    }

    fun updateRatingFilter(minRating: Double?) {
        _uiState.update { it.copy(filters = it.filters.copy(minRating = minRating)) }
    }

    fun updateDubFilter(dubFilter: SearchDubFilter) {
        _uiState.update { it.copy(filters = it.filters.copy(dubFilter = dubFilter)) }
    }

    fun resetFilters() {
        _uiState.update { it.copy(filters = SearchFilters()) }
    }

    fun toggleLayoutMode(allowListAndTitle: Boolean = true) {
        hasManualLayoutOverride = true
        _uiState.update { it.copy(displayMode = it.displayMode.next(allowListAndTitle)) }
    }

    fun clearQuery() {
        searchRequestCounter.incrementAndGet()
        loadMoreCounter.incrementAndGet()
        searchJob?.cancel()
        quickJob?.cancel()
        loadMoreJob?.cancel()
        _uiState.update {
            it.copy(
                query = "",
                isSearching = false,
                isLoadingMore = false,
                hasSearched = false,
                tmdbSuggestions = emptyList(),
                quickSuggestions = emptyList(),
                globalGroups = emptyList(),
                singleProviderItems = emptyList(),
                errorMessage = null
            )
        }
    }

    fun executeSearch(explicitQuery: String? = null) {
        val q = (explicitQuery ?: _uiState.value.query).trim()
        if (q.isBlank()) return

        WatchlistStore.addRecentSearch(q)
        val myRequestId = searchRequestCounter.incrementAndGet()
        loadMoreCounter.incrementAndGet()
        quickJob?.cancel()
        searchJob?.cancel()
        loadMoreJob?.cancel()

        val providers = ProviderController.loadedProviders.value
        if (providers.isEmpty()) {
            _uiState.update {
                it.copy(
                    query = q,
                    hasSearched = true,
                    isSearching = false,
                    errorMessage = "No providers installed. Add a CloudStream or Stremio provider in the Providers tab."
                )
            }
            return
        }

        val selectedKeys = _uiState.value.selectedProviderKeys.filter { key ->
            providers.any { it.key == key }
        }.toSet()
        val singleInfo = if (selectedKeys.size == 1) {
            ProviderController.getProviderByKey(selectedKeys.first())
        } else null

        _uiState.update {
            it.copy(
                query = q,
                selectedProviderKeys = selectedKeys,
                hasSearched = true,
                isSearching = true,
                isLoadingMore = false,
                tmdbSuggestions = emptyList(),
                quickSuggestions = emptyList(),
                globalGroups = emptyList(),
                singleProviderItems = emptyList(),
                nextPage = 2,
                hasMoreSingle = false,
                errorMessage = null
            )
        }

        if (singleInfo != null) {
            searchSingleProvider(singleInfo, q, myRequestId)
        } else {
            val targetProviders = if (selectedKeys.isEmpty()) providers else providers.filter { it.key in selectedKeys }
            searchProvidersSubset(targetProviders, q, myRequestId)
        }
    }

    private fun resolveSingleTargetInfo(): ProviderInfo? {
        val key = _uiState.value.selectedProviderKey ?: return null
        return ProviderController.getProviderByKey(key)
    }

    private fun searchSingleProvider(info: ProviderInfo, query: String, myRequestId: Long) {
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val resp = ProviderController.searchProvider(info.key, info.apiName, query, 1)
                if (searchRequestCounter.get() != myRequestId) return@launch

                val sorted = sortByRelevance(resp.items, query)
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        singleProviderItems = sorted,
                        nextPage = 2,
                        hasMoreSingle = resp.hasNext && resp.items.isNotEmpty(),
                        errorMessage = if (sorted.isEmpty()) "No matches in ${info.shortDisplayName} for \"$query\"." else null
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "Search failed for ${info.displayName}", t)
                if (searchRequestCounter.get() == myRequestId) {
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            errorMessage = ProviderController.formatFriendlyError(t, info.shortDisplayName)
                        )
                    }
                }
            }
        }
    }

    fun loadMoreSingleProvider() {
        val state = _uiState.value
        val info = resolveSingleTargetInfo() ?: return
        if (state.isLoadingMore || !state.hasMoreSingle || state.query.isBlank()) return

        val myLoadMoreId = loadMoreCounter.incrementAndGet()
        _uiState.update { it.copy(isLoadingMore = true) }
        val pageToFetch = state.nextPage

        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val resp = ProviderController.searchProvider(info.key, info.apiName, state.query.trim(), pageToFetch)
                if (loadMoreCounter.get() != myLoadMoreId) return@launch

                _uiState.update { current ->
                    val existingKeys = current.singleProviderItems.mapTo(HashSet()) {
                        it.url.ifBlank { "${it.apiKey}::${it.title}" }
                    }
                    val incomingUnique = ArrayList<MediaCardItem>(resp.items.size)
                    val batchSeen = HashSet<String>()
                    resp.items.forEach { candidate ->
                        val k = candidate.url.ifBlank { "${candidate.apiKey}::${candidate.title}" }
                        if (k !in existingKeys && batchSeen.add(k)) {
                            incomingUnique.add(candidate)
                        }
                    }
                    val sortedIncoming = sortByRelevance(incomingUnique, current.query)
                    val merged = current.singleProviderItems + sortedIncoming
                    current.copy(
                        isLoadingMore = false,
                        singleProviderItems = merged,
                        nextPage = pageToFetch + 1,
                        hasMoreSingle = resp.hasNext && resp.items.isNotEmpty()
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "Load more failed for ${info.displayName}", t)
                if (loadMoreCounter.get() == myLoadMoreId) {
                    _uiState.update { it.copy(isLoadingMore = false, hasMoreSingle = false) }
                }
            }
        }
    }

    private fun searchProvidersSubset(
        targets: List<ProviderInfo>,
        query: String,
        myRequestId: Long
    ) {
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                coroutineScope {
                    targets.map { entry ->
                        async(Dispatchers.IO) {
                            try {
                                val resp = ProviderController.searchProvider(entry.key, entry.apiName, query, 1)
                                if (searchRequestCounter.get() != myRequestId) return@async
                                if (resp.items.isNotEmpty()) {
                                    val sortedItems = sortByRelevance(resp.items, query)
                                    val group = ProviderSearchGroup(
                                        providerKey = entry.key,
                                        displayName = entry.shortDisplayName,
                                        apiName = entry.apiName,
                                        items = sortedItems,
                                        hasMore = resp.hasNext
                                    )
                                    _uiState.update { current ->
                                        val merged = (current.globalGroups + group)
                                            .distinctBy { it.providerKey }
                                            .sortedByDescending { bestGroupScore(it, query) }
                                        current.copy(globalGroups = merged)
                                    }
                                }
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (t: Throwable) {
                                Log.w(TAG, "Multi-search error on ${entry.displayName}", t)
                            }
                        }
                    }.awaitAll()
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                if (searchRequestCounter.get() == myRequestId) {
                    _uiState.update { current ->
                        current.copy(
                            isSearching = false,
                            errorMessage = if (current.globalGroups.isEmpty()) {
                                "No results found across selected providers for \"$query\"."
                            } else null
                        )
                    }
                }
            }
        }
    }
}
