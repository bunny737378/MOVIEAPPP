package wot.kairo.app.viewmodel

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import wot.kairo.app.data.AppPrefsStore
import wot.kairo.app.data.WatchlistStore
import wot.kairo.app.download.DownloadItem
import wot.kairo.app.download.DownloadStatus
import wot.kairo.player.model.PlaybackSource
import wot.kairo.provider.controller.ProviderController
import wot.kairo.provider.data.MediaCardItem
import wot.kairo.provider.data.MetaEpisodeItem
import wot.kairo.provider.data.MetaUiData
import wot.kairo.provider.data.StreamServerItem
import wot.kairo.provider.data.SubtitleTrackItem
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
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong

data class MetaUiState(
    val isLoading: Boolean = true,
    val data: MetaUiData? = null,
    val errorMessage: String? = null,
    val isOfflineFallback: Boolean = false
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
    val failoverMessage: String? = null,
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
    private val triedFailedServerIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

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

    fun load(item: MediaCardItem, force: Boolean = false, offlineFallback: MetaUiData? = null) {
        val current = _uiState.value
        val sameTarget = WatchlistStore.urlsMatch(loadedUrl, item.url) && loadedApiKey == item.apiKey
        if (!force &&
            sameTarget &&
            current.data != null &&
            !current.isOfflineFallback &&
            !current.isLoading &&
            current.errorMessage == null
        ) {
            return
        }

        lastRequestedItem = item
        loadedUrl = item.url
        loadedApiKey = item.apiKey
        WatchlistStore.recordViewed(item)

        val myRequestId = requestCounter.incrementAndGet()
        loadJob?.cancel()
        val preservedData = if (sameTarget && current.data != null) current.data else offlineFallback
        val preservedIsOffline = when {
            sameTarget && current.data != null -> current.isOfflineFallback
            offlineFallback != null -> true
            else -> false
        }
        _uiState.value = MetaUiState(
            isLoading = true,
            data = preservedData,
            errorMessage = null,
            isOfflineFallback = preservedIsOffline
        )

        loadJob = viewModelScope.launch(Dispatchers.IO) {
            if (item.url.isBlank() || (item.apiKey.isBlank() && item.apiName.isBlank())) {
                if (offlineFallback != null && requestCounter.get() == myRequestId) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            data = offlineFallback,
                            errorMessage = null,
                            isOfflineFallback = true
                        )
                    }
                    return@launch
                }
            }
            try {
                val uiData = ProviderController.loadMeta(item)
                if (requestCounter.get() == myRequestId) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            data = uiData,
                            errorMessage = null,
                            isOfflineFallback = false
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to load metadata for ${item.url}", t)
                if (requestCounter.get() == myRequestId) {
                    if (preservedData != null) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                data = preservedData,
                                errorMessage = null,
                                isOfflineFallback = preservedIsOffline
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = ProviderController.formatFriendlyError(
                                    t,
                                    ProviderController.abbreviateName(item.apiName)
                                ),
                                isOfflineFallback = false
                            )
                        }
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
        // Guard against re-fetching servers when tapping the already-active episode
        if (!forceReload &&
            current.activeKey == epKey &&
            (current.isLoading || current.servers.isNotEmpty() || current.offlineSource != null) &&
            current.errorMessage == null
        ) {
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
        offlineDownload: DownloadItem? = null,
        expandSheet: Boolean = false
    ) {
        val movieKey = "movie::${meta.apiKey}::${meta.movieDataUrl ?: meta.url}"
        val current = _streamState.value
        if (!forceReload &&
            current.activeKey == movieKey &&
            (current.isLoading || current.servers.isNotEmpty() || current.offlineSource != null) &&
            current.errorMessage == null
        ) {
            _streamState.update {
                it.copy(isExpanded = expandSheet, isMinimized = !expandSheet)
            }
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
            expandOnStart = expandSheet,
            initialOfflineServer = offlinePair?.first,
            offlineSource = offlinePair?.second
        )
    }

    fun selectServer(server: StreamServerItem) {
        userPickedServer = true
        _streamState.update { it.copy(selectedServer = server, failoverMessage = null, errorMessage = null) }
    }

    fun selectServerById(serverId: String) {
        val found = _streamState.value.servers.firstOrNull { it.id == serverId } ?: return
        selectServer(found)
    }

    fun clearFailoverMessage() {
        if (_streamState.value.failoverMessage != null) {
            _streamState.update { it.copy(failoverMessage = null) }
        }
    }

    /**
     * Automatically drops a server that failed to load/play and promotes the next best server
     * without closing the player, displaying progressive status prompts.
     * Returns true if failover is retrying or waiting for incoming streams, false if exhausted.
     */
    fun handlePlaybackErrorForServer(failedServerId: String): Boolean {
        val current = _streamState.value
        if (current.activeKey == null) return false
        if (failedServerId.startsWith("offline::")) return false
        if (!triedFailedServerIds.add(failedServerId)) return current.selectedServer != null || current.isLoading

        userPickedServer = false
        val remaining = current.servers.filterNot { it.id in triedFailedServerIds }
        val nextServer = remaining.firstOrNull { isDirectPlayable(it) } ?: remaining.firstOrNull()
        val prompt = if (triedFailedServerIds.size <= 1) {
            "Server failed, trying other..."
        } else {
            "Still trying..."
        }

        return if (nextServer != null) {
            _streamState.update {
                it.copy(
                    servers = remaining,
                    selectedServer = nextServer,
                    failoverMessage = prompt,
                    errorMessage = null
                )
            }
            true
        } else if (current.isLoading) {
            _streamState.update {
                it.copy(
                    servers = emptyList(),
                    selectedServer = null,
                    failoverMessage = prompt
                )
            }
            true
        } else {
            _streamState.update {
                it.copy(
                    servers = emptyList(),
                    selectedServer = null,
                    failoverMessage = null,
                    errorMessage = "All servers failed to play for ${current.barLabel}."
                )
            }
            false
        }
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
        triedFailedServerIds.clear()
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
            openStreamsForMovie(meta, forceReload = true, offlineDownload = dl, expandSheet = _streamState.value.isExpanded)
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
        triedFailedServerIds.clear()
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
            failoverMessage = null,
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
                        val exhaustedFailover = current.servers.isEmpty() && triedFailedServerIds.isNotEmpty()
                        current.copy(
                            isLoading = false,
                            failoverMessage = if (current.servers.isEmpty()) null else current.failoverMessage,
                            errorMessage = when {
                                current.servers.isNotEmpty() -> null
                                exhaustedFailover -> "All available servers failed to play for $barLabel."
                                else -> "No servers found for $barLabel."
                            }
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Stream loading failed for $barLabel", t)
                if (streamRequestCounter.get() == myStreamId) {
                    _streamState.update { current ->
                        val friendlyErr = if (isNetworkFailure(t)) {
                            "Network error while loading servers. Check your connection and retry."
                        } else {
                            ProviderController.formatFriendlyError(t, meta.sourceDisplayName)
                        }
                        current.copy(
                            isLoading = false,
                            failoverMessage = if (current.servers.isEmpty()) null else current.failoverMessage,
                            errorMessage = if (current.servers.isEmpty()) friendlyErr else null
                        )
                    }
                }
            }
        }
    }

    private fun isNetworkFailure(t: Throwable): Boolean {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is UnknownHostException ||
                cur is SocketTimeoutException ||
                cur is ConnectException ||
                cur is IOException
            ) {
                return true
            }
            cur = cur.cause
        }
        val msg = t.message?.lowercase().orEmpty()
        return msg.contains("timeout") ||
            msg.contains("unable to resolve host") ||
            msg.contains("failed to connect") ||
            msg.contains("network")
    }

    private fun appendServerLive(myStreamId: Long, incoming: StreamServerItem) {
        if (streamRequestCounter.get() != myStreamId) return
        if (incoming.id in triedFailedServerIds) return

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
                val sortedServers = offlineServers + onlineServers.sortedByDescending { computePreferenceScore(it) }

                val currentSelected = current.selectedServer
                val bestOnlineCandidate = sortedServers.firstOrNull { !it.id.startsWith("offline::") && isDirectPlayable(it) }
                    ?: sortedServers.firstOrNull()

                val nextSelected = when {
                    userPickedServer && currentSelected != null -> currentSelected
                    currentSelected == null -> bestOnlineCandidate
                    !currentSelected.id.startsWith("offline::") && !isDirectPlayable(currentSelected) && isDirectPlayable(updatedServer) -> updatedServer
                    !currentSelected.id.startsWith("offline::") &&
                        computePreferenceScore(updatedServer) > computePreferenceScore(currentSelected) &&
                        isDirectPlayable(updatedServer) &&
                        triedFailedServerIds.isEmpty() -> updatedServer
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

    private fun computePreferenceScore(server: StreamServerItem): Long {
        var score = 0L
        if (isDirectPlayable(server)) {
            score += 1_000_000_000L
        }

        val prefAudio = AppPrefsStore.preferredAudioLanguage.value.trim()
        if (!prefAudio.equals("Original", ignoreCase = true) && prefAudio.isNotBlank()) {
            val matchesAudio = server.audioTag?.contains(prefAudio, ignoreCase = true) == true ||
                server.languages.any { it.contains(prefAudio, ignoreCase = true) } ||
                server.name.contains(prefAudio, ignoreCase = true)
            if (matchesAudio) {
                score += 100_000_000L
            }
        }

        val isTorrent = isTorrentServer(server)
        if (!isTorrent) {
            // Prefer instant direct HTTP/HLS streams over P2P torrents when scores tie
            score += 5_000_000L
        }

        val preferredMaxH = AppPrefsStore.defaultQualityHeight.value
        val serverHeight = parseResolutionHeight(server.qualityLabel)

        score += when {
            serverHeight <= 0 -> 15_000_000L
            preferredMaxH > 0 && serverHeight <= preferredMaxH -> 50_000_000L + serverHeight * 1000L
            preferredMaxH == 0 -> 50_000_000L + serverHeight * 1000L
            else -> serverHeight.toLong()
        }

        score += qualityRank(server.qualityLabel)
        return score
    }

    private fun parseResolutionHeight(qualityLabel: String): Int {
        val q = qualityLabel.trim().lowercase()
        if (q.isBlank()) return 0
        return when {
            q.contains("4k") || q.contains("2160") || q.contains("uhd") -> 2160
            q.contains("1440") || q.contains("2k") || q.contains("qhd") -> 1440
            q.contains("1080") || q.contains("fhd") -> 1080
            q.contains("720") || q.contains("hd") -> 720
            q.contains("480") || q.contains("sd") -> 480
            q.contains("360") -> 360
            else -> Regex("(\\d{3,4})p?").find(q)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        }
    }

    private fun isTorrentServer(server: StreamServerItem): Boolean {
        val url = server.url.trim()
        return !server.infoHash.isNullOrBlank() ||
            url.startsWith("magnet:", ignoreCase = true) ||
            server.typeBadge.equals("TORRENT", ignoreCase = true)
    }

    private fun isDirectPlayable(server: StreamServerItem): Boolean {
        val url = server.url.trim()
        if (server.typeBadge.equals("WEB", ignoreCase = true)) return false
        if (isTorrentServer(server)) return true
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
