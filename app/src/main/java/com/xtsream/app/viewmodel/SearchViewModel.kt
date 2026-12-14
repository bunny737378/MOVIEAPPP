package com.xtsream.app.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xtsream.app.data.WatchlistStore
import com.xtsream.app.ui.components.GridDisplayMode
import com.xtsream.provider.controller.ProviderController
import com.xtsream.provider.data.MediaCardItem
import com.xtsream.provider.data.ProviderInfo
import com.xtsream.provider.data.ProviderSearchGroup
import com.xtsream.provider.data.TmdbSuggestion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong

enum class SearchDubFilter(val label: String) {
    All("Any Audio"),
    Sub("Subbed"),
    Dub("Dubbed"),
    Both("Sub & Dub")
}

data class SearchFilters(
    val titleContains: String = "",
    val selectedType: String? = null,
    val minRating: Double? = null,
    val dubFilter: SearchDubFilter = SearchDubFilter.All
) {
    val activeCount: Int
        get() = (if (titleContains.isNotBlank()) 1 else 0) +
            (if (selectedType != null) 1 else 0) +
            (if (minRating != null) 1 else 0) +
            (if (dubFilter != SearchDubFilter.All) 1 else 0)

    val isActive: Boolean get() = activeCount > 0

    fun matches(item: MediaCardItem): Boolean {
        if (titleContains.isNotBlank()) {
            if (!item.title.contains(titleContains.trim(), ignoreCase = true)) return false
        }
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
    val selectedProviderKey: String? = null,
    val filters: SearchFilters = SearchFilters(),
    val isSearching: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasSearched: Boolean = false,
    val displayMode: GridDisplayMode = GridDisplayMode.GRID_NO_TITLE,
    val tmdbSuggestions: List<TmdbSuggestion> = emptyList(),
    val quickSuggestions: List<MediaCardItem> = emptyList(),
    val globalGroups: List<ProviderSearchGroup> = emptyList(),
    val singleProviderItems: List<MediaCardItem> = emptyList(),
    val nextPage: Int = 2,
    val hasMoreSingle: Boolean = false,
    val errorMessage: String? = null
)

class SearchViewModel : ViewModel() {
    companion object {
        private const val TAG = "SearchViewModel"
    }

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var quickJob: Job? = null
    private var loadMoreJob: Job? = null
    private val searchRequestCounter = AtomicLong(0L)
    private val loadMoreCounter = AtomicLong(0L)

    fun focusProviderScope(providerKey: String?) {
        _uiState.update {
            it.copy(
                selectedProviderKey = providerKey,
                tmdbSuggestions = emptyList(),
                quickSuggestions = emptyList()
            )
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
                        delay(300)
                        val mapped = ProviderController.quickSearch(selectedKey, trimmed)
                        if (_uiState.value.selectedProviderKey == selectedKey && _uiState.value.query.trim() == trimmed) {
                            _uiState.update { it.copy(quickSuggestions = mapped) }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }
                }
            } else {
                _uiState.update { it.copy(quickSuggestions = emptyList()) }
            }
        }
    }

    fun selectProviderFilter(providerKey: String?) {
        if (_uiState.value.selectedProviderKey == providerKey) return
        _uiState.update {
            it.copy(
                selectedProviderKey = providerKey,
                tmdbSuggestions = emptyList(),
                quickSuggestions = emptyList()
            )
        }
        if (_uiState.value.query.isNotBlank()) {
            if (_uiState.value.hasSearched) {
                executeSearch()
            } else {
                triggerSuggestions(_uiState.value.query)
            }
        }
    }

    fun updateTitleFilter(text: String) {
        _uiState.update { it.copy(filters = it.filters.copy(titleContains = text)) }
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

        val singleInfo = resolveSingleTargetInfo()
        _uiState.update {
            it.copy(
                query = q,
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
            searchAllProviders(q, myRequestId)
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

                _uiState.update {
                    it.copy(
                        isSearching = false,
                        singleProviderItems = resp.items,
                        nextPage = 2,
                        hasMoreSingle = resp.hasNext && resp.items.isNotEmpty(),
                        errorMessage = if (resp.items.isEmpty()) "No matches in ${info.shortDisplayName} for \"$query\"." else null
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
                    val merged = (current.singleProviderItems + resp.items).distinctBy { it.url }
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

    private fun searchAllProviders(query: String, myRequestId: Long) {
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                ProviderController.searchAllProvidersRealtime(query) { group ->
                    if (searchRequestCounter.get() != myRequestId) return@searchAllProvidersRealtime
                    _uiState.update { current ->
                        val updated = (current.globalGroups + group).distinctBy { it.providerKey }
                        current.copy(globalGroups = updated)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                if (searchRequestCounter.get() == myRequestId) {
                    _uiState.update { current ->
                        current.copy(
                            isSearching = false,
                            errorMessage = if (current.globalGroups.isEmpty()) {
                                "No results found across installed providers for \"$query\"."
                            } else null
                        )
                    }
                }
            }
        }
    }
}
