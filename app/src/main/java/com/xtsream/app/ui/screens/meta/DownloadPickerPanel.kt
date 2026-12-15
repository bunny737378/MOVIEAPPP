package com.xtsream.app.ui.screens.meta

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.xtsream.app.download.DownloadItem
import com.xtsream.app.download.DownloadManagerController
import com.xtsream.app.download.DownloadStatus
import com.xtsream.app.download.DownloadStore
import com.xtsream.app.download.HlsAudioOption
import com.xtsream.app.download.HlsPlaylistParser
import com.xtsream.app.download.HlsVideoVariant
import com.xtsream.app.download.PendingSubtitleSpec
import com.xtsream.app.download.StreamInspectionResult
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.AppToastManager
import com.xtsream.app.ui.components.FilterActionIcon
import com.xtsream.app.ui.components.GlassBackdropBox
import com.xtsream.app.ui.components.LocalRootGlassContext
import com.xtsream.app.ui.components.M3InlineSpinner
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.provider.controller.ProviderController
import com.xtsream.provider.data.MetaEpisodeItem
import com.xtsream.provider.data.MetaUiData
import com.xtsream.provider.data.StreamServerItem
import com.xtsream.provider.data.SubtitleTrackItem
import kotlinx.coroutines.CancellationException
import java.util.UUID

@Composable
internal fun DownloadPickerPanelBody(
    meta: MetaUiData,
    episode: MetaEpisodeItem?,
    preloadedServers: List<StreamServerItem>,
    preloadedSubtitles: List<SubtitleTrackItem>,
    onStarted: () -> Unit
) {
    val context = LocalContext.current
    val allDownloads by DownloadStore.downloads.collectAsState()
    val targetMediaKey = remember(meta.url, episode?.data) {
        if (episode != null) "ep::${meta.url}::${episode.data}" else "movie::${meta.url}"
    }
    val existingTargetDownloads = remember(allDownloads, targetMediaKey) {
        allDownloads.filter { it.mediaKey == targetMediaKey }
    }

    val servers = remember { mutableStateListOf<StreamServerItem>() }
    val discoveredSubs = remember { mutableStateListOf<SubtitleTrackItem>() }
    var isSearchingServers by remember(meta.url, episode?.data) { mutableStateOf(false) }
    var serverFetchError by remember(meta.url, episode?.data) { mutableStateOf<String?>(null) }

    var selectedQualityFilter by remember(meta.url, episode?.data) { mutableStateOf<String?>(null) }
    var selectedLanguageFilter by remember(meta.url, episode?.data) { mutableStateOf<String?>(null) }
    var selectedSizeFilter by remember(meta.url, episode?.data) { mutableStateOf<ServerSizeBucket?>(null) }

    var dialogServer by remember(meta.url, episode?.data) { mutableStateOf<StreamServerItem?>(null) }
    var isInspecting by remember(meta.url, episode?.data) { mutableStateOf(false) }
    var inspection by remember(meta.url, episode?.data) { mutableStateOf<StreamInspectionResult?>(null) }

    var selectedVariant by remember(meta.url, episode?.data) { mutableStateOf<HlsVideoVariant?>(null) }
    var selectedAudio by remember(meta.url, episode?.data) { mutableStateOf<HlsAudioOption?>(null) }
    val selectedSubUrls = remember(meta.url, episode?.data) { mutableStateListOf<String>() }

    // Fetch stream servers if not already loaded for this target
    LaunchedEffect(meta.url, episode?.data) {
        servers.clear()
        discoveredSubs.clear()
        dialogServer = null
        inspection = null
        serverFetchError = null

        val directPreloaded = preloadedServers.filter { isServerDownloadable(it) }
        if (directPreloaded.isNotEmpty()) {
            servers.addAll(directPreloaded)
            discoveredSubs.addAll(preloadedSubtitles)
            return@LaunchedEffect
        }

        isSearchingServers = true
        try {
            ProviderController.loadStreamsRealtime(
                meta = meta,
                episode = episode,
                onServerFound = { srv ->
                    if (isServerDownloadable(srv)) {
                        val exists = servers.any { it.url == srv.url && it.name == srv.name }
                        if (!exists) {
                            servers.add(srv)
                        }
                    }
                },
                onSubtitlesUpdated = { subs ->
                    subs.forEach { s ->
                        if (discoveredSubs.none { it.url.trim() == s.url.trim() }) {
                            discoveredSubs.add(s)
                        }
                    }
                }
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            serverFetchError = ProviderController.formatFriendlyError(t, meta.sourceDisplayName)
        } finally {
            isSearchingServers = false
            if (servers.isEmpty() && serverFetchError == null) {
                serverFetchError = "No downloadable stream servers found."
            }
        }
    }

    // Inspect clicked server inside centered frosted dialog
    LaunchedEffect(dialogServer?.id, discoveredSubs.size) {
        val srv = dialogServer ?: return@LaunchedEffect
        isInspecting = true
        inspection = null
        try {
            val result = HlsPlaylistParser.inspectStream(
                client = ProviderController.playbackOkHttpClient(),
                server = srv,
                extraSubtitles = discoveredSubs.toList()
            )
            inspection = result
            selectedVariant = result.videoVariants.firstOrNull { variant ->
                !isQualityAlreadyDownloaded(existingTargetDownloads, srv, variant.label)
            } ?: result.videoVariants.firstOrNull()
            selectedAudio = if (result.isHls && result.audioOptions.isNotEmpty()) {
                result.audioOptions.firstOrNull { it.isDefault } ?: result.audioOptions.firstOrNull()
            } else {
                null
            }
            selectedSubUrls.clear()
        } finally {
            isInspecting = false
        }
    }

    val episodeLabel = remember(episode) {
        if (episode == null) null
        else {
            val s = episode.season?.takeIf { it > 0 }?.let { "S${it.toString().padStart(2, '0')}" }
            val e = episode.number?.takeIf { it >= 0 }?.let { "E${it.toString().padStart(2, '0')}" }
            listOfNotNull(
                listOfNotNull(s, e).joinToString("").takeIf { it.isNotBlank() },
                episode.title.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
        }
    }

    val shortEpHeader = remember(episode) {
        if (episode == null) null
        else {
            val s = episode.season?.takeIf { it > 0 }?.let { "S${it.toString().padStart(2, '0')}" }
            val e = episode.number?.takeIf { it >= 0 }?.let { "E${it.toString().padStart(2, '0')}" }
            listOfNotNull(s, e).joinToString("").takeIf { it.isNotBlank() }
        }
    }

    val episodeReleaseDate = remember(episode?.airDateMs, meta.year) {
        val airMs = episode?.airDateMs?.takeIf { it > 0L }
        if (airMs != null) {
            runCatching {
                java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.getDefault())
                    .format(java.util.Date(airMs))
            }.getOrNull()
        } else {
            meta.year?.takeIf { it > 0 }?.toString()
        }
    }

    fun startEnqueueDownload() {
        val srv = dialogServer ?: return
        val insp = inspection
        val variant = selectedVariant
        val chosenQuality = variant?.label ?: srv.qualityLabel.ifBlank { "Original" }
        if (isQualityAlreadyDownloaded(existingTargetDownloads, srv, chosenQuality)) {
            AppToastManager.show("Already downloaded in $chosenQuality")
            return
        }

        val audio = if (insp?.isHls == true && insp.audioOptions.isNotEmpty()) selectedAudio else null
        val mediaUrl = variant?.url ?: srv.url
        val audioUrl = audio?.url

        val chosenSubs = insp?.subtitleOptions.orEmpty()
            .filter { selectedSubUrls.contains(it.url) }
            .map { opt ->
                PendingSubtitleSpec(
                    id = opt.id,
                    label = opt.label,
                    language = opt.language,
                    url = opt.url,
                    mimeType = opt.mimeType,
                    headers = opt.headers
                )
            }

        val item = DownloadItem(
            id = "dl_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}",
            mediaKey = targetMediaKey,
            title = if (episode != null) episode.title.ifBlank { meta.title } else meta.title,
            episodeLabel = episodeLabel,
            posterUrl = episode?.posterUrl ?: meta.posterUrl ?: meta.backgroundUrl,
            serverName = srv.name,
            sourceUrl = srv.url,
            mediaPlaylistUrl = mediaUrl,
            audioPlaylistUrl = audioUrl,
            headers = srv.headers,
            mimeType = srv.mimeType,
            isHls = insp?.isHls ?: (mediaUrl.contains(".m3u8", ignoreCase = true)),
            qualityLabel = chosenQuality,
            audioLabel = audio?.label ?: srv.audioTag,
            pendingSubtitles = chosenSubs,
            totalBytes = insp?.contentLengthBytes?.takeIf { it > 0L } ?: srv.sizeBytes ?: -1L,
            seriesKey = if (episode != null) meta.url else null,
            seriesTitle = if (episode != null) meta.title else null,
            seriesPosterUrl = meta.posterUrl ?: meta.backgroundUrl,
            episodeNumber = episode?.number,
            episodeScore = episode?.score ?: meta.score,
            hasSub = episode?.hasSub ?: meta.hasAnySub,
            hasDub = episode?.hasDub ?: meta.hasAnyDub,
            runtimeMinutes = episode?.runTime ?: meta.durationMinutes,
            releaseDate = episodeReleaseDate,
            mediaType = meta.typeLabel,
            apiKey = meta.apiKey,
            apiName = meta.apiName
        )
        DownloadManagerController.enqueue(context, item)
        AppToastManager.showSuccess("Download started")
        dialogServer = null
        onStarted()
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        startEnqueueDownload()
    }

    val availableQualities = remember(servers.toList()) {
        servers.map { it.qualityLabel.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
    }
    val availableLanguages = remember(servers.toList()) {
        servers.flatMap { it.languages }.map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
    }
    val availableSizeBuckets = remember(servers.toList()) {
        servers.mapNotNull { it.sizeBytes?.takeIf { b -> b > 0L } }
            .map { serverSizeBucketIndex(it) }
            .distinct()
            .sorted()
            .map { ServerSizeBucket(it, serverSizeBucketLabel(it)) }
    }
    val activeFilterCount = listOfNotNull(
        selectedQualityFilter,
        selectedLanguageFilter,
        selectedSizeFilter
    ).size
    val filteredServers = remember(
        servers.toList(),
        selectedQualityFilter,
        selectedLanguageFilter,
        selectedSizeFilter
    ) {
        servers.filter { srv ->
            val qOk = selectedQualityFilter == null || srv.qualityLabel.equals(selectedQualityFilter, ignoreCase = true)
            val lOk = selectedLanguageFilter == null || srv.languages.any { it.equals(selectedLanguageFilter, ignoreCase = true) }
            val sOk = selectedSizeFilter == null ||
                (srv.sizeBytes != null && serverSizeBucketIndex(srv.sizeBytes!!) == selectedSizeFilter!!.index)
            qOk && lOk && sOk
        }
    }
    val serverRows = remember(filteredServers) { filteredServers.chunked(2) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Target Title Summary
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = meta.title,
                color = AppColors.TextPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!episodeLabel.isNullOrBlank()) {
                Text(
                    text = episodeLabel,
                    color = AppColors.Accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (servers.isNotEmpty() && (availableQualities.isNotEmpty() || availableLanguages.isNotEmpty() || availableSizeBuckets.isNotEmpty())) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (activeFilterCount > 0) AppColors.Primary.copy(alpha = 0.22f) else AppColors.SurfaceCard)
                        .clickable(enabled = activeFilterCount > 0) {
                            selectedQualityFilter = null
                            selectedLanguageFilter = null
                            selectedSizeFilter = null
                        }
                        .padding(horizontal = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    FilterActionIcon(
                        activeCount = activeFilterCount,
                        tint = if (activeFilterCount > 0) AppColors.Primary else AppColors.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (activeFilterCount > 0) "Clear" else "Filter",
                        color = if (activeFilterCount > 0) AppColors.Primary else AppColors.TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (availableQualities.isNotEmpty()) {
                    ServerFilterDropdownPill(
                        prefix = "Quality",
                        selectedValue = selectedQualityFilter,
                        options = availableQualities,
                        tag = "download_filter_quality_pill",
                        onSelect = { selectedQualityFilter = it }
                    )
                }

                if (availableLanguages.isNotEmpty()) {
                    ServerFilterDropdownPill(
                        prefix = "Language",
                        selectedValue = selectedLanguageFilter,
                        options = availableLanguages,
                        tag = "download_filter_language_pill",
                        onSelect = { selectedLanguageFilter = it }
                    )
                }

                if (availableSizeBuckets.isNotEmpty()) {
                    ServerFilterDropdownPill(
                        prefix = "Size",
                        selectedValue = selectedSizeFilter?.label,
                        options = availableSizeBuckets.map { it.label },
                        tag = "download_filter_size_pill",
                        onSelect = { chosen ->
                            selectedSizeFilter = availableSizeBuckets.firstOrNull { it.label == chosen }
                        }
                    )
                }
            }
        }

        when {
            isSearchingServers && servers.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        M3InlineSpinner(size = 20.dp, color = AppColors.Accent)
                        Text("Finding downloadable servers...", color = AppColors.TextSecondary, fontSize = 13.sp)
                    }
                }
            }

            servers.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = serverFetchError ?: "No downloadable servers available.",
                        color = AppColors.TextMuted,
                        fontSize = 13.sp
                    )
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(
                        items = serverRows,
                        key = { rowIdx, pair -> "dl_srv_row_${rowIdx}_${pair.first().id}" }
                    ) { rowIdx, pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            pair.forEachIndexed { colIdx, srv ->
                                val itemIdx = rowIdx * 2 + colIdx
                                val srvStatusBadge = remember(existingTargetDownloads, srv.url) {
                                    when {
                                        existingTargetDownloads.any { it.sourceUrl == srv.url && it.status == DownloadStatus.COMPLETED } -> "Downloaded"
                                        existingTargetDownloads.any {
                                            it.sourceUrl == srv.url && (it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED)
                                        } -> "Active"
                                        else -> null
                                    }
                                }
                                TorrentioServerCard(
                                    server = srv,
                                    episodeHeaderLabel = shortEpHeader,
                                    isSelected = dialogServer?.id == srv.id,
                                    statusBadgeText = srvStatusBadge,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("download_server_chip_$itemIdx"),
                                    onClick = { dialogServer = srv }
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    // Centered Narrow Frosted Dialog for Stream Quality / HLS-Only Audio / Subtitles
    val activeDialogServer = dialogServer
    if (activeDialogServer != null) {
        val rootGlass = LocalRootGlassContext.current
        val selectedAlreadyDownloaded = selectedVariant?.let {
            isQualityAlreadyDownloaded(existingTargetDownloads, activeDialogServer, it.label)
        } ?: false

        Dialog(
            onDismissRequest = { dialogServer = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            val dialogShape = RoundedCornerShape(18.dp)
            val dialogModifier = Modifier
                .widthIn(min = 270.dp, max = 330.dp)
                .heightIn(max = 520.dp)
                .testTag("download_options_frosted_dialog")

            val dialogContent: @Composable () -> Unit = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeDialogServer.source.ifBlank { activeDialogServer.name },
                                color = AppColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = activeDialogServer.name,
                                color = AppColors.TextSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { dialogServer = null },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.Close,
                                contentDescription = "Close",
                                tint = AppColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    if (isInspecting) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 18.dp)
                        ) {
                            M3InlineSpinner(size = 18.dp, color = AppColors.Accent)
                            Text(
                                text = "Inspecting stream options...",
                                color = AppColors.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    } else if (inspection != null) {
                        val insp = inspection!!
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Video Quality Choices
                            PickerSectionTitle("Video Quality")
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                insp.videoVariants.forEach { variant ->
                                    val alreadyDownloaded = isQualityAlreadyDownloaded(
                                        existingTargetDownloads,
                                        activeDialogServer,
                                        variant.label
                                    )
                                    val active = !alreadyDownloaded && selectedVariant?.id == variant.id
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                when {
                                                    alreadyDownloaded -> AppColors.SurfaceCard.copy(alpha = 0.50f)
                                                    active -> AppColors.Accent
                                                    else -> AppColors.SurfaceCard.copy(alpha = 0.85f)
                                                }
                                            )
                                            .clickable(enabled = !alreadyDownloaded) { selectedVariant = variant }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = variant.label,
                                                color = when {
                                                    alreadyDownloaded -> AppColors.TextMuted
                                                    active -> AppColors.OnPrimary
                                                    else -> AppColors.TextPrimary
                                                },
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (!variant.detail.isNullOrBlank()) {
                                                Text(
                                                    text = variant.detail,
                                                    color = when {
                                                        alreadyDownloaded -> AppColors.TextMuted
                                                        active -> AppColors.OnPrimary.copy(alpha = 0.80f)
                                                        else -> AppColors.TextSecondary
                                                    },
                                                    fontSize = 10.5.sp
                                                )
                                            }
                                        }
                                        if (alreadyDownloaded) {
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .background(AppColors.SurfaceElevated)
                                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = AppIcons.Downloaded,
                                                    contentDescription = null,
                                                    tint = AppColors.TextSecondary,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                                Text(
                                                    text = "Downloaded",
                                                    color = AppColors.TextSecondary,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        } else if (active) {
                                            Icon(
                                                imageVector = AppIcons.Check,
                                                contentDescription = null,
                                                tint = AppColors.OnPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Separate Audio Track ONLY for multi-stream HLS manifests
                            if (insp.isHls && insp.audioOptions.isNotEmpty()) {
                                PickerSectionTitle("Audio Track (HLS)")
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    insp.audioOptions.forEach { audioOpt ->
                                        val active = selectedAudio?.id == audioOpt.id
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (active) AppColors.Accent else AppColors.SurfaceCard.copy(alpha = 0.85f))
                                                .clickable { selectedAudio = audioOpt }
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = audioOpt.label,
                                                color = if (active) AppColors.OnPrimary else AppColors.TextPrimary,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (active) {
                                                Icon(
                                                    imageVector = AppIcons.Check,
                                                    contentDescription = null,
                                                    tint = AppColors.OnPrimary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Multi-select Subtitles
                            PickerSectionTitle(
                                if (insp.subtitleOptions.isEmpty()) "Subtitles (None)"
                                else "Subtitles (${selectedSubUrls.size} selected)"
                            )
                            if (insp.subtitleOptions.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(AppColors.SurfaceCard.copy(alpha = 0.78f))
                                        .padding(vertical = 4.dp)
                                ) {
                                    insp.subtitleOptions.forEach { sub ->
                                        val checked = selectedSubUrls.contains(sub.url)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    if (checked) selectedSubUrls.remove(sub.url)
                                                    else selectedSubUrls.add(sub.url)
                                                }
                                                .padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = checked,
                                                onCheckedChange = { nowChecked ->
                                                    if (nowChecked) {
                                                        if (!selectedSubUrls.contains(sub.url)) selectedSubUrls.add(sub.url)
                                                    } else {
                                                        selectedSubUrls.remove(sub.url)
                                                    }
                                                },
                                                colors = CheckboxDefaults.colors(
                                                    checkedColor = AppColors.Accent,
                                                    uncheckedColor = AppColors.TextMuted
                                                ),
                                                modifier = Modifier.size(32.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = sub.label,
                                                    color = AppColors.TextPrimary,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (sub.language.isNotBlank() && sub.language != "und") {
                                                    Text(
                                                        text = sub.language.uppercase(),
                                                        color = AppColors.TextMuted,
                                                        fontSize = 10.sp
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    startEnqueueDownload()
                                }
                            },
                            enabled = !isInspecting && !selectedAlreadyDownloaded,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppColors.Primary,
                                contentColor = AppColors.OnPrimary,
                                disabledContainerColor = AppColors.SurfaceCard,
                                disabledContentColor = AppColors.TextMuted
                            ),
                            contentPadding = PaddingValues(vertical = 11.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("download_start_button")
                        ) {
                            Icon(
                                imageVector = if (selectedAlreadyDownloaded) AppIcons.Downloaded else AppIcons.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                            Text(
                                text = if (selectedAlreadyDownloaded) "Already Downloaded" else "Start Download",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (rootGlass != null) {
                GlassBackdropBox(
                    glassState = rootGlass.glassState,
                    blurRadiusDp = rootGlass.blurRadiusDp.coerceAtLeast(16f),
                    shape = dialogShape,
                    tintColor = AppColors.NavBarBg.copy(alpha = 0.84f),
                    borderColor = null,
                    modifier = dialogModifier
                ) {
                    dialogContent()
                }
            } else {
                Box(
                    modifier = dialogModifier
                        .clip(dialogShape)
                        .background(AppColors.NavBarBg.copy(alpha = 0.95f))
                ) {
                    dialogContent()
                }
            }
        }
    }
}

private fun isQualityAlreadyDownloaded(
    existing: List<DownloadItem>,
    server: StreamServerItem,
    qualityLabel: String
): Boolean {
    return existing.any { dl ->
        dl.status == DownloadStatus.COMPLETED &&
            dl.qualityLabel.equals(qualityLabel, ignoreCase = true) &&
            (dl.sourceUrl == server.url || dl.serverName.equals(server.name, ignoreCase = true))
    }
}

@Composable
private fun PickerSectionTitle(text: String) {
    Text(
        text = text,
        color = AppColors.TextSecondary,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.3.sp
    )
}

private fun isServerDownloadable(server: StreamServerItem): Boolean {
    val u = server.url.trim()
    if (u.startsWith("magnet:", ignoreCase = true)) return false
    if (server.typeBadge.equals("TORRENT", ignoreCase = true)) return false
    if (server.typeBadge.equals("WEB", ignoreCase = true)) return false
    return u.startsWith("http://", ignoreCase = true) || u.startsWith("https://", ignoreCase = true)
}

