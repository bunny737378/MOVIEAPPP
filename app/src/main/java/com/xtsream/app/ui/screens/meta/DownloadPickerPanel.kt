package com.xtsream.app.ui.screens.meta

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.core.content.ContextCompat
import com.xtsream.app.download.DownloadItem
import com.xtsream.app.download.DownloadManagerController
import com.xtsream.app.download.HlsAudioOption
import com.xtsream.app.download.HlsPlaylistParser
import com.xtsream.app.download.HlsSubtitleOption
import com.xtsream.app.download.HlsVideoVariant
import com.xtsream.app.download.PendingSubtitleSpec
import com.xtsream.app.download.StreamInspectionResult
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.AppToastManager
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

    val servers = remember { mutableStateListOf<StreamServerItem>() }
    val discoveredSubs = remember { mutableStateListOf<SubtitleTrackItem>() }
    var isSearchingServers by remember(meta.url, episode?.data) { mutableStateOf(false) }
    var serverFetchError by remember(meta.url, episode?.data) { mutableStateOf<String?>(null) }

    var selectedServer by remember(meta.url, episode?.data) { mutableStateOf<StreamServerItem?>(null) }
    var isInspecting by remember(meta.url, episode?.data) { mutableStateOf(false) }
    var inspection by remember(meta.url, episode?.data) { mutableStateOf<StreamInspectionResult?>(null) }

    var selectedVariant by remember(meta.url, episode?.data) { mutableStateOf<HlsVideoVariant?>(null) }
    var selectedAudio by remember(meta.url, episode?.data) { mutableStateOf<HlsAudioOption?>(null) }
    val selectedSubUrls = remember(meta.url, episode?.data) { mutableStateListOf<String>() }

    // Fetch stream servers if not already loaded for this target
    LaunchedEffect(meta.url, episode?.data) {
        servers.clear()
        discoveredSubs.clear()
        selectedServer = null
        inspection = null
        serverFetchError = null

        val directPreloaded = preloadedServers.filter { isServerDownloadable(it) }
        if (directPreloaded.isNotEmpty()) {
            servers.addAll(directPreloaded)
            discoveredSubs.addAll(preloadedSubtitles)
            selectedServer = directPreloaded.first()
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
                            if (selectedServer == null) {
                                selectedServer = srv
                            }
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

    // Inspect selected server for HLS quality variants, audio tracks, and subtitles
    LaunchedEffect(selectedServer?.id, discoveredSubs.size) {
        val srv = selectedServer ?: return@LaunchedEffect
        isInspecting = true
        try {
            val result = HlsPlaylistParser.inspectStream(
                client = ProviderController.playbackOkHttpClient(),
                server = srv,
                extraSubtitles = discoveredSubs.toList()
            )
            inspection = result
            selectedVariant = result.videoVariants.firstOrNull()
            selectedAudio = result.audioOptions.firstOrNull { it.isDefault } ?: result.audioOptions.firstOrNull()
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
        val srv = selectedServer ?: return
        val insp = inspection
        val variant = selectedVariant
        val audio = selectedAudio

        val mediaUrl = variant?.url ?: srv.url
        val audioUrl = if (insp?.isHls == true && audio?.url != null) {
            audio.url
        } else null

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
            mediaKey = if (episode != null) "ep::${meta.url}::${episode.data}" else "movie::${meta.url}",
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
            qualityLabel = variant?.label ?: srv.qualityLabel.ifBlank { "Original" },
            audioLabel = audio?.label ?: srv.audioTag,
            pendingSubtitles = chosenSubs,
            totalBytes = insp?.contentLengthBytes ?: -1L,
            seriesKey = if (episode != null) meta.url else null,
            seriesTitle = if (episode != null) meta.title else null,
            seriesPosterUrl = meta.posterUrl ?: meta.backgroundUrl,
            episodeNumber = episode?.number,
            episodeScore = episode?.score ?: meta.score,
            hasSub = episode?.hasSub ?: meta.hasAnySub,
            hasDub = episode?.hasDub ?: meta.hasAnyDub,
            runtimeMinutes = episode?.runTime ?: meta.durationMinutes,
            releaseDate = episodeReleaseDate,
            mediaType = meta.typeLabel
        )
        DownloadManagerController.enqueue(context, item)
        AppToastManager.showSuccess("Download started")
        onStarted()
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        startEnqueueDownload()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Target Title Summary
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = meta.title,
                    color = AppColors.TextPrimary,
                    fontSize = 15.sp,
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

            // Section 1: Server Selection
            PickerSectionTitle("1. Select Server")
            when {
                isSearchingServers && servers.isEmpty() -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        M3InlineSpinner(size = 18.dp, color = AppColors.Accent)
                        Text("Finding servers...", color = AppColors.TextSecondary, fontSize = 13.sp)
                    }
                }
                servers.isEmpty() -> {
                    Text(
                        text = serverFetchError ?: "No downloadable servers available.",
                        color = AppColors.TextMuted,
                        fontSize = 13.sp
                    )
                }
                else -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        servers.forEachIndexed { idx, srv ->
                            val active = selectedServer?.id == srv.id
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) AppColors.Primary else AppColors.SurfaceCard)
                                    .clickable { selectedServer = srv }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("download_server_chip_$idx")
                            ) {
                                Text(
                                    text = srv.name,
                                    color = if (active) AppColors.OnPrimary else AppColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                val tagLine = listOfNotNull(
                                    srv.qualityLabel.takeIf { it.isNotBlank() },
                                    srv.typeBadge.takeIf { it.isNotBlank() },
                                    srv.audioTag?.takeIf { it.isNotBlank() }
                                ).joinToString(" · ")
                                if (tagLine.isNotBlank()) {
                                    Text(
                                        text = tagLine,
                                        color = if (active) AppColors.OnPrimary.copy(alpha = 0.78f) else AppColors.TextMuted,
                                        fontSize = 10.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (isInspecting) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 10.dp)
                ) {
                    M3InlineSpinner(size = 18.dp, color = AppColors.Accent)
                    Text("Inspecting quality, audio & subtitles...", color = AppColors.TextSecondary, fontSize = 13.sp)
                }
            } else if (inspection != null) {
                val insp = inspection!!

                // Section 2: Video Quality
                PickerSectionTitle("2. Video Quality")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    insp.videoVariants.forEach { variant ->
                        val active = selectedVariant?.id == variant.id
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) AppColors.Accent else AppColors.SurfaceCard)
                                .clickable { selectedVariant = variant }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = variant.label,
                                color = if (active) AppColors.OnPrimary else AppColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (!variant.detail.isNullOrBlank()) {
                                Text(
                                    text = variant.detail,
                                    color = if (active) AppColors.OnPrimary.copy(alpha = 0.82f) else AppColors.TextMuted,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }

                // Section 3: Audio Track
                PickerSectionTitle("3. Audio Track")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    insp.audioOptions.forEach { audioOpt ->
                        val active = selectedAudio?.id == audioOpt.id
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) AppColors.Accent else AppColors.SurfaceCard)
                                .clickable { selectedAudio = audioOpt }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = audioOpt.label,
                                color = if (active) AppColors.OnPrimary else AppColors.TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Section 4: Subtitles (Multi-Select)
                PickerSectionTitle(
                    if (insp.subtitleOptions.isEmpty()) "4. Subtitles (None found)"
                    else "4. Subtitles (${selectedSubUrls.size} selected)"
                )
                if (insp.subtitleOptions.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(AppColors.SurfaceCard)
                            .padding(vertical = 4.dp)
                    ) {
                        insp.subtitleOptions.forEachIndexed { idx, sub ->
                            val checked = selectedSubUrls.contains(sub.url)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (checked) selectedSubUrls.remove(sub.url)
                                        else selectedSubUrls.add(sub.url)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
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
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sub.label,
                                        color = AppColors.TextPrimary,
                                        fontSize = 13.sp,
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
            enabled = selectedServer != null && !isInspecting,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AppColors.Primary,
                contentColor = AppColors.OnPrimary,
                disabledContainerColor = AppColors.SurfaceCard,
                disabledContentColor = AppColors.TextMuted
            ),
            contentPadding = PaddingValues(vertical = 13.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp)
                .testTag("download_start_button")
        ) {
            Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Start Download",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun PickerSectionTitle(text: String) {
    Text(
        text = text,
        color = AppColors.TextSecondary,
        fontSize = 12.sp,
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
