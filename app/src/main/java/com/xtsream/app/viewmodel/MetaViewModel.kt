package com.xtsream.app.viewmodel

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xtsream.app.data.WatchlistStore
import com.xtsream.app.download.DownloadItem
import com.xtsream.app.download.DownloadStatus
import com.xtsream.player.model.PlaybackSource
import com.xtsream.provider.controller.ProviderController
import com.xtsream.provider.data.MediaCardItem
import com.xtsream.provider.data.MetaEpisodeItem
import com.xtsream.provider.data.MetaUiData
import com.xtsream.provider.data.StreamServerItem
import com.xtsream.provider.data.SubtitleTrackItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicLong

data class MetaUiState(
    val isLoading: Boolean = true,
    val data: MetaUiData? = null,
    val errorMessage: String? = null
)

data class StreamSheetState(
    val activeKey: String? = null,
    val activeEpisodeData: String? = null,
    val barLabel: String = "",
    val subtitle: String = "",
    val isExpanded: Boolean = false,
    val isMinimized: Boolean = false,
    val isLoading: Boolean = false,
    val servers: List<StreamServerItem> = emptyList(),
    val selectedServer: StreamServerItem? = null,
    val subtitles: List<SubtitleTrackItem> = emptyList(),
    val subtitleCount: Int = 0,
    val errorMessage: String? = null,
    val offlineSource: PlaybackSource? = null
)

class MetaViewModel : ViewModel() {
    companion object {
        private const val TAG = "MetaViewModel"
    }

    private val _uiState = MutableStateFlow(MetaUiState())
    val uiState: StateFlow<MetaUiState> = _uiState.asStateFlow()

    private val _streamState = MutableStateFlow(StreamSheetState())
    val streamState: StateFlow<StreamSheetState> = _streamState.asStateFlow()

    private var loadJob: Job? = null
    private var streamJob: Job? = null
    private var loadedUrl: String? = null
    private var loadedApiKey: String? = null
    private var lastRequestedItem: MediaCardItem? = null
    private var lastStreamTargetMeta: MetaUiData? = null
    private var lastStreamTargetEpisode: MetaEpisodeItem? = null
    private var lastStreamTargetDownload: DownloadItem? = null
    @Volatile
    private var userPickedServer: Boolean = false
    private val requestCounter = AtomicLong(0L)
    private val streamRequestCounter = AtomicLong(0L)

    init {
        viewModelScope.launch {
            ProviderController.cloudflareVerificationCounter.drop(1).collect {
                val item = lastRequestedItem
                if (item != null && _uiState.value.data == null && !_uiState.value.isLoading) {
                    load(item, force = true)
                }
            }
        }
    }

    fun load(item: MediaCardItem, force: Boolean = false) {
        val current = _uiState.value
        val sameTarget = loadedUrl == item.url && loadedApiKey == item.apiKey
        if (!force && sameTarget && current.data != null && !current.isLoading && current.errorMessage == null) {
            return
        }

        lastRequestedItem = item
        loadedUrl = item.url
        loadedApiKey = item.apiKey
        WatchlistStore.recordViewed(item)

        val myRequestId = requestCounter.incrementAndGet()
        loadJob?.cancel()
        _uiState.value = MetaUiState(isLoading = true, data = null, errorMessage = null)

        loadJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val uiData = ProviderController.loadMeta(item)
                if (requestCounter.get() == myRequestId) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            data = uiData,
                            errorMessage = null
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to load metadata for ${item.url}", t)
                if (requestCounter.get() == myRequestId) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = ProviderController.formatFriendlyError(
                                t,
                                ProviderController.abbreviateName(item.apiName)
                            )
                        )
                    }
                }
            }
        }
    }

    fun openStreamsForEpisode(
        meta: MetaUiData,
        episode: MetaEpisodeItem,
        forceReload: Boolean = false,
        offlineDownload: DownloadItem? = null
    ) {
        val epKey = "ep::${meta.apiKey}::${episode.season}::${episode.number}::${episode.data}"
        val current = _streamState.value
        if (!forceReload && current.activeKey == epKey && (current.isLoading || current.servers.isNotEmpty())) {
            _streamState.update { it.copy(isExpanded = false, isMinimized = true) }
            return
        }

        lastStreamTargetMeta = meta
        lastStreamTargetEpisode = episode
        lastStreamTargetDownload = offlineDownload
        val barLabel = formatEpisodeBarLabel(episode)
        val offlinePair = buildOfflineServerPair(offlineDownload, meta, "$barLabel • ${episode.title}")
        startStreamFetch(
            key = epKey,
            activeEpisodeData = episode.data,
            barLabel = barLabel,
            subtitle = episode.title,
            meta = meta,
            episode = episode,
            expandOnStart = false,
            initialOfflineServer = offlinePair?.first,
            offlineSource = offlinePair?.second
        )
    }

    fun openStreamsForMovie(
        meta: MetaUiData,
        forceReload: Boolean = false,
        offlineDownload: DownloadItem? = null
    ) {
        val movieKey = "movie::${meta.apiKey}::${meta.movieDataUrl ?: meta.url}"
        val current = _streamState.value
        if (!forceReload && current.activeKey == movieKey && (current.isLoading || current.servers.isNotEmpty())) {
            _streamState.update { it.copy(isExpanded = true, isMinimized = false) }
            return
        }

        lastStreamTargetMeta = meta
        lastStreamTargetEpisode = null
        lastStreamTargetDownload = offlineDownload
        val offlinePair = buildOfflineServerPair(offlineDownload, meta, "")
        startStreamFetch(
            key = movieKey,
            activeEpisodeData = null,
            barLabel = "Movie",
            subtitle = meta.title,
            meta = meta,
            episode = null,
            expandOnStart = true,
            initialOfflineServer = offlinePair?.first,
            offlineSource = offlinePair?.second
        )
    }

    fun selectServer(server: StreamServerItem) {
        userPickedServer = true
        _streamState.update { it.copy(selectedServer = server) }
    }

    fun selectServerById(serverId: String) {
        val found = _streamState.value.servers.firstOrNull { it.id == serverId } ?: return
        selectServer(found)
    }

    fun minimizeStreams() {
        _streamState.update {
            if (it.activeKey != null) {
                it.copy(isExpanded = false, isMinimized = true)
            } else {
                it
            }
        }
    }

    fun expandStreams() {
        _streamState.update {
            if (it.activeKey != null) {
                it.copy(isExpanded = true, isMinimized = false)
            } else {
                it
            }
        }
    }

    fun dismissPlayer() {
        streamRequestCounter.incrementAndGet()
        streamJob?.cancel()
        userPickedServer = false
        _streamState.value = StreamSheetState()
    }

    fun retryStreams() {
        val meta = lastStreamTargetMeta ?: return
        val ep = lastStreamTargetEpisode
        val dl = lastStreamTargetDownload
        if (ep != null) {
            openStreamsForEpisode(meta, ep, forceReload = true, offlineDownload = dl)
        } else {
            openStreamsForMovie(meta, forceReload = true, offlineDownload = dl)
        }
    }

    private fun buildOfflineServerPair(
        dl: DownloadItem?,
        meta: MetaUiData,
        fallbackEpLabel: String
    ): Pair<StreamServerItem, PlaybackSource>? {
        if (dl == null || dl.status != DownloadStatus.COMPLETED || dl.localMediaPath.isBlank()) return null
        val file = File(dl.localMediaPath)
        if (!file.exists()) return null
        val playback = dl.toPlaybackSource().let { src ->
            src.copy(
                episodeLabel = src.episodeLabel.ifBlank { fallbackEpLabel },
                mediaType = dl.mediaType ?: meta.typeLabel
            )
        }
        val size = file.length().takeIf { it > 0L } ?: dl.totalBytes.takeIf { it > 0L }
        val server = StreamServerItem(
            id = "offline::${dl.id}",
            name = "Offline (${dl.serverName})",
            source = "Offline",
            url = Uri.fromFile(file).toString(),
            qualityLabel = dl.qualityLabel,
            typeBadge = "OFFLINE",
            audioTag = dl.audioLabel,
            subtitleCount = dl.subtitles.size,
            extraInfo = "Downloaded",
            sizeBytes = size,
            fullTitle = dl.episodeLabel?.takeIf { it.isNotBlank() } ?: dl.title
        )
        return server to playback
    }

    private fun startStreamFetch(
        key: String,
        activeEpisodeData: String?,
        barLabel: String,
        subtitle: String,
        meta: MetaUiData,
        episode: MetaEpisodeItem?,
        expandOnStart: Boolean,
        initialOfflineServer: StreamServerItem? = null,
        offlineSource: PlaybackSource? = null
    ) {
        val myStreamId = streamRequestCounter.incrementAndGet()
        streamJob?.cancel()
        userPickedServer = initialOfflineServer != null

        _streamState.value = StreamSheetState(
            activeKey = key,
            activeEpisodeData = activeEpisodeData,
            barLabel = barLabel,
            subtitle = subtitle,
            isExpanded = expandOnStart,
            isMinimized = !expandOnStart,
            isLoading = true,
            servers = listOfNotNull(initialOfflineServer),
            selectedServer = initialOfflineServer,
            subtitles = emptyList(),
            subtitleCount = initialOfflineServer?.subtitleCount ?: 0,
            errorMessage = null,
            offlineSource = offlineSource
        )

        streamJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                ProviderController.loadStreamsRealtime(
                    meta = meta,
                    episode = episode,
                    onServerFound = { server ->
                        appendServerLive(myStreamId, server)
                    },
                    onSubtitlesUpdated = { subs ->
                        updateSubtitlesLive(myStreamId, subs)
                    }
                )

                if (streamRequestCounter.get() == myStreamId) {
                    _streamState.update { current ->
                        current.copy(
                            isLoading = false,
                            errorMessage = if (current.servers.isEmpty()) {
                                "No servers found for $barLabel."
                            } else null
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Stream loading failed for $barLabel", t)
                if (streamRequestCounter.get() == myStreamId) {
                    _streamState.update { current ->
                        current.copy(
                            isLoading = false,
                            errorMessage = if (current.servers.isEmpty()) {
                                ProviderController.formatFriendlyError(t, meta.sourceDisplayName)
                            } else null
                        )
                    }
                }
            }
        }
    }

    private fun appendServerLive(myStreamId: Long, incoming: StreamServerItem) {
        if (streamRequestCounter.get() != myStreamId) return
        _streamState.update { current ->
            val exists = current.servers.any {
                it.url == incoming.url && it.name == incoming.name && it.audioTag == incoming.audioTag
            }
            if (exists) {
                current
            } else {
                val mergedSubs = (current.subtitles + incoming.subtitles).distinctBy { it.url.trim() }
                val effectiveSubCount = maxOf(current.subtitleCount, incoming.subtitleCount, mergedSubs.size)
                val updatedServer = incoming.copy(
                    subtitleCount = effectiveSubCount,
                    subtitles = mergedSubs
                )
                val (offlineServers, onlineServers) = (current.servers + updatedServer)
                    .partition { it.id.startsWith("offline::") }
                val sortedServers = offlineServers + onlineServers.sortedByDescending { qualityRank(it.qualityLabel) }

                val currentSelected = current.selectedServer
                val nextSelected = when {
                    userPickedServer && currentSelected != null -> currentSelected
                    currentSelected == null -> updatedServer
                    !currentSelected.id.startsWith("offline::") && !isDirectPlayable(currentSelected) && isDirectPlayable(updatedServer) -> updatedServer
                    else -> currentSelected
                }

                current.copy(
                    servers = sortedServers,
                    selectedServer = nextSelected,
                    subtitles = mergedSubs,
                    subtitleCount = effectiveSubCount,
                    errorMessage = null
                )
            }
        }
    }

    private fun updateSubtitlesLive(myStreamId: Long, newSubs: List<SubtitleTrackItem>) {
        if (streamRequestCounter.get() != myStreamId || newSubs.isEmpty()) return
        _streamState.update { current ->
            val merged = (current.subtitles + newSubs).distinctBy { it.url.trim() }
            val targetCount = maxOf(current.subtitleCount, merged.size)
            current.copy(
                subtitles = merged,
                subtitleCount = targetCount,
                selectedServer = current.selectedServer?.copy(
                    subtitleCount = maxOf(current.selectedServer.subtitleCount, targetCount),
                    subtitles = merged
                ),
                servers = current.servers.map { srv ->
                    srv.copy(
                        subtitleCount = maxOf(srv.subtitleCount, targetCount),
                        subtitles = merged
                    )
                }
            )
        }
    }

    private fun isDirectPlayable(server: StreamServerItem): Boolean {
        val url = server.url.trim()
        if (url.startsWith("magnet:", ignoreCase = true)) return false
        if (server.typeBadge.equals("TORRENT", ignoreCase = true)) return false
        if (server.typeBadge.equals("WEB", ignoreCase = true)) return false
        return url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
    }

    private fun qualityRank(qualityLabel: String): Int {
        val q = qualityLabel.trim().lowercase()
        if (q.isBlank()) return 0
        return when {
            q.contains("4k") || q.contains("2160") || q.contains("uhd") -> 600
            q.contains("1440") || q.contains("2k") || q.contains("qhd") -> 500
            q.contains("1080") || q.contains("fhd") -> 400
            q.contains("720") || q.contains("hd") -> 300
            q.contains("480") || q.contains("sd") -> 200
            q.contains("360") -> 100
            else -> Regex("(\\d{3,4})p?").find(q)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 999) ?: 50
        }
    }

    private fun formatEpisodeBarLabel(episode: MetaEpisodeItem): String {
        val seasonPart = episode.season?.takeIf { it > 0 }?.let { "S${it.toString().padStart(2, '0')}" }
        val epPart = episode.number?.takeIf { it >= 0 }?.let { "E${it.toString().padStart(2, '0')}" }
        return when {
            seasonPart != null && epPart != null -> "$seasonPart$epPart"
            epPart != null -> epPart
            else -> "Episode"
        }
    }

    override fun onCleared() {
        requestCounter.incrementAndGet()
        streamRequestCounter.incrementAndGet()
        loadJob?.cancel()
        streamJob?.cancel()
        super.onCleared()
    }
}
