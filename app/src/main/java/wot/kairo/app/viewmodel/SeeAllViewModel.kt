package wot.kairo.app.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import wot.kairo.app.data.AppPrefsStore
import wot.kairo.app.ui.components.GridDisplayMode
import wot.kairo.provider.controller.ProviderController
import wot.kairo.provider.data.MainPageRef
import wot.kairo.provider.data.MediaCardItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

sealed class SeeAllSource {
    data class HomeCategory(
        val apiKey: String,
        val apiName: String,
        val displayName: String,
        val title: String,
        val mainPageRef: MainPageRef,
        val initialItems: List<MediaCardItem>,
        val hasNext: Boolean
    ) : SeeAllSource()

    data class SearchProvider(
        val apiKey: String,
        val apiName: String,
        val displayName: String,
        val query: String,
        val initialItems: List<MediaCardItem>,
        val hasNext: Boolean
    ) : SeeAllSource()
}

data class SeeAllUiState(
    val title: String = "",
    val subtitle: String = "",
    val items: List<MediaCardItem> = emptyList(),
    val filters: SearchFilters = SearchFilters(),
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val displayMode: GridDisplayMode = AppPrefsStore.defaultGridStyle.value,
    val nextPage: Int = 2,
    val errorMessage: String? = null
)

class SeeAllViewModel : ViewModel() {
    companion object {
        private const val TAG = "SeeAllViewModel"
    }

    private val _uiState = MutableStateFlow(SeeAllUiState())
    val uiState: StateFlow<SeeAllUiState> = _uiState.asStateFlow()

    private var source: SeeAllSource? = null
    private var initializedKey: String? = null
    private var pageJob: Job? = null
    private var hasManualLayoutOverride = false
    private val pageRequestCounter = AtomicLong(0L)

    init {
        viewModelScope.launch {
            AppPrefsStore.defaultGridStyle.collect { style ->
                if (!hasManualLayoutOverride) {
                    _uiState.update { it.copy(displayMode = style) }
                }
            }
        }
    }

    fun init(newSource: SeeAllSource) {
        val key = when (newSource) {
            is SeeAllSource.HomeCategory -> "home_${newSource.apiKey}_${newSource.title}"
            is SeeAllSource.SearchProvider -> "search_${newSource.apiKey}_${newSource.query}"
        }
        if (initializedKey == key) return
        initializedKey = key
        source = newSource
        hasManualLayoutOverride = false

        val defaultMode = AppPrefsStore.defaultGridStyle.value
        when (newSource) {
            is SeeAllSource.HomeCategory -> {
                _uiState.value = SeeAllUiState(
                    title = newSource.title,
                    subtitle = newSource.displayName,
                    items = newSource.initialItems.distinctBy { it.url.ifBlank { "${it.apiKey}::${it.title}" } },
                    hasMore = newSource.hasNext,
                    displayMode = defaultMode,
                    nextPage = 2
                )
            }
            is SeeAllSource.SearchProvider -> {
                _uiState.value = SeeAllUiState(
                    title = newSource.displayName,
                    subtitle = "Results for \"${newSource.query}\"",
                    items = newSource.initialItems.distinctBy { it.url.ifBlank { "${it.apiKey}::${it.title}" } },
                    hasMore = newSource.hasNext,
                    displayMode = defaultMode,
                    nextPage = 2
                )
            }
        }
    }

    fun toggleLayoutMode(allowListAndTitle: Boolean = true) {
        hasManualLayoutOverride = true
        _uiState.update { it.copy(displayMode = it.displayMode.next(allowListAndTitle)) }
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

    fun loadMore() {
        val current = _uiState.value
        val src = source ?: return
        if (current.isLoadingMore || !current.hasMore) return

        val myRequestId = pageRequestCounter.incrementAndGet()
        _uiState.update { it.copy(isLoadingMore = true, errorMessage = null) }
        val page = current.nextPage

        pageJob?.cancel()
        pageJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val resp = when (src) {
                    is SeeAllSource.HomeCategory -> ProviderController.loadHomeCategoryPage(
                        apiKey = src.apiKey,
                        apiName = src.apiName,
                        mainPageRef = src.mainPageRef,
                        page = page
                    )
                    is SeeAllSource.SearchProvider -> ProviderController.searchProvider(
                        apiKey = src.apiKey,
                        apiName = src.apiName,
                        query = src.query,
                        page = page
                    )
                }
                if (pageRequestCounter.get() != myRequestId) return@launch

                _uiState.update { st ->
                    val seen = st.items.mapTo(HashSet()) { it.url.ifBlank { "${it.apiKey}::${it.title}" } }
                    val incoming = ArrayList<MediaCardItem>(resp.items.size)
                    val batchSeen = HashSet<String>()
                    resp.items.forEach { candidate ->
                        val k = candidate.url.ifBlank { "${candidate.apiKey}::${candidate.title}" }
                        if (k !in seen && batchSeen.add(k)) {
                            incoming.add(candidate)
                        }
                    }
                    val merged = st.items + incoming
                    st.copy(
                        isLoadingMore = false,
                        items = merged,
                        nextPage = page + 1,
                        hasMore = resp.hasNext && resp.items.isNotEmpty()
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "Pagination failed", t)
                if (pageRequestCounter.get() == myRequestId) {
                    _uiState.update {
                        it.copy(
                            isLoadingMore = false,
                            hasMore = false,
                            errorMessage = ProviderController.formatFriendlyError(
                                t,
                                _uiState.value.subtitle.ifBlank { "provider" }
                            )
                        )
                    }
                }
            }
        }
    }
}
