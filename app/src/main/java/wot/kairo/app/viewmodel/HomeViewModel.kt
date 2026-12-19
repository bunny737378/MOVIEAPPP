package wot.kairo.app.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import wot.kairo.provider.controller.ProviderController
import wot.kairo.provider.data.HomeSection
import wot.kairo.provider.data.MediaCardItem
import wot.kairo.provider.data.ProviderInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

data class HomeUiState(
    val providerKey: String? = null,
    val providerDisplayName: String? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val featuredItems: List<MediaCardItem> = emptyList(),
    val sections: List<HomeSection> = emptyList(),
    val isLoadingMoreLastSection: Boolean = false,
    val lastSectionHasNext: Boolean = false,
    val lastSectionNextPage: Int = 2,
    val errorMessage: String? = null
)

class HomeViewModel : ViewModel() {
    companion object {
        private const val TAG = "HomeViewModel"
    }

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null
    private var loadedProviderKey: String? = null
    private val requestCounter = AtomicLong(0L)

    init {
        viewModelScope.launch {
            ProviderController.activeProvider.collect { info ->
                if (info == null) {
                    requestCounter.incrementAndGet()
                    loadJob?.cancel()
                    loadMoreJob?.cancel()
                    loadedProviderKey = null
                    _uiState.value = HomeUiState()
                } else if (info.key != loadedProviderKey) {
                    loadHomePage(info, isRefresh = false)
                } else if (_uiState.value.providerDisplayName != info.shortDisplayName) {
                    _uiState.update { it.copy(providerDisplayName = info.shortDisplayName) }
                }
            }
        }
        viewModelScope.launch {
            ProviderController.cloudflareVerificationCounter.drop(1).collect {
                if (_uiState.value.sections.isEmpty() && !_uiState.value.isLoading) {
                    retry()
                }
            }
        }
    }

    fun refresh() {
        val info = ProviderController.activeProvider.value ?: return
        loadHomePage(info, isRefresh = true)
    }

    fun retry() {
        val info = ProviderController.activeProvider.value ?: return
        loadHomePage(info, isRefresh = false)
    }

    fun loadMoreLastSection() {
        val st = _uiState.value
        val provider = ProviderController.activeProvider.value ?: return
        if (st.providerKey != provider.key) return
        if (st.isLoading || st.isLoadingMoreLastSection || !st.lastSectionHasNext) return
        val lastSection = st.sections.lastOrNull() ?: return
        val mainPageRef = lastSection.mainPageRef ?: return
        val targetPage = st.lastSectionNextPage
        val myRequestId = requestCounter.get()

        _uiState.update { it.copy(isLoadingMoreLastSection = true) }
        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val res = ProviderController.loadHomeCategoryPage(
                    apiKey = provider.key,
                    apiName = provider.apiName,
                    mainPageRef = mainPageRef,
                    page = targetPage
                )
                if (requestCounter.get() != myRequestId) return@launch
                _uiState.update { cur ->
                    val currentSections = cur.sections
                    val tail = currentSections.lastOrNull()
                    if (tail == null || tail.id != lastSection.id) {
                        cur.copy(isLoadingMoreLastSection = false)
                    } else {
                        val existingUrls = tail.items.asSequence().map { it.url }.toHashSet()
                        val uniqueAdded = res.items.filter { it.url.isNotBlank() && existingUrls.add(it.url) }
                        val updatedTail = tail.copy(
                            items = tail.items + uniqueAdded,
                            hasNext = res.hasNext && uniqueAdded.isNotEmpty()
                        )
                        cur.copy(
                            sections = currentSections.dropLast(1) + updatedTail,
                            isLoadingMoreLastSection = false,
                            lastSectionHasNext = res.hasNext && uniqueAdded.isNotEmpty(),
                            lastSectionNextPage = if (uniqueAdded.isNotEmpty()) targetPage + 1 else targetPage
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "Load more last home section failed", t)
                if (requestCounter.get() == myRequestId) {
                    _uiState.update { it.copy(isLoadingMoreLastSection = false, lastSectionHasNext = false) }
                }
            }
        }
    }

    private fun loadHomePage(info: ProviderInfo, isRefresh: Boolean) {
        val myRequestId = requestCounter.incrementAndGet()
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadedProviderKey = info.key

        _uiState.update {
            it.copy(
                providerKey = info.key,
                providerDisplayName = info.shortDisplayName,
                isLoading = !isRefresh,
                isRefreshing = isRefresh,
                isLoadingMoreLastSection = false,
                lastSectionHasNext = false,
                lastSectionNextPage = 2,
                errorMessage = null,
                featuredItems = if (isRefresh) it.featuredItems else emptyList(),
                sections = if (isRefresh) it.sections else emptyList()
            )
        }

        loadJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val finalResult = ProviderController.loadHomePageBatched(info.key) { batch ->
                    if (requestCounter.get() == myRequestId) {
                        val lastSec = batch.sections.lastOrNull()
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                featuredItems = batch.featuredItems,
                                sections = batch.sections,
                                lastSectionHasNext = lastSec?.hasNext == true && lastSec.mainPageRef != null,
                                errorMessage = null
                            )
                        }
                    }
                }
                if (requestCounter.get() != myRequestId) return@launch
                val finalLastSec = finalResult.sections.lastOrNull()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMoreLastSection = false,
                        featuredItems = finalResult.featuredItems,
                        sections = finalResult.sections,
                        lastSectionHasNext = finalLastSec?.hasNext == true && finalLastSec.mainPageRef != null,
                        lastSectionNextPage = 2,
                        errorMessage = finalResult.errorMessage
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Home load error for ${info.displayName}", t)
                if (requestCounter.get() == myRequestId) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            isLoadingMoreLastSection = false,
                            errorMessage = ProviderController.formatFriendlyError(t, info.shortDisplayName)
                        )
                    }
                }
            }
        }
    }
}
