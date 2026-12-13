package com.xtsream.app.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xtsream.provider.controller.ProviderController
import com.xtsream.provider.data.HomeSection
import com.xtsream.provider.data.MediaCardItem
import com.xtsream.provider.data.ProviderInfo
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
    val errorMessage: String? = null
)

class HomeViewModel : ViewModel() {
    companion object {
        private const val TAG = "HomeViewModel"
    }

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var loadedProviderKey: String? = null
    private val requestCounter = AtomicLong(0L)

    init {
        viewModelScope.launch {
            ProviderController.activeProvider.collect { info ->
                if (info == null) {
                    requestCounter.incrementAndGet()
                    loadJob?.cancel()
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

    private fun loadHomePage(info: ProviderInfo, isRefresh: Boolean) {
        val myRequestId = requestCounter.incrementAndGet()
        loadJob?.cancel()
        loadedProviderKey = info.key

        _uiState.update {
            it.copy(
                providerKey = info.key,
                providerDisplayName = info.shortDisplayName,
                isLoading = !isRefresh,
                isRefreshing = isRefresh,
                errorMessage = null,
                featuredItems = if (isRefresh) it.featuredItems else emptyList(),
                sections = if (isRefresh) it.sections else emptyList()
            )
        }

        loadJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val finalResult = ProviderController.loadHomePageBatched(info.key) { batch ->
                    if (requestCounter.get() == myRequestId) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                featuredItems = batch.featuredItems,
                                sections = batch.sections,
                                errorMessage = null
                            )
                        }
                    }
                }
                if (requestCounter.get() != myRequestId) return@launch
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        featuredItems = finalResult.featuredItems,
                        sections = finalResult.sections,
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
                            errorMessage = ProviderController.formatFriendlyError(t, info.shortDisplayName)
                        )
                    }
                }
            }
        }
    }
}
