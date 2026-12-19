package wot.kairo.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import wot.kairo.app.data.ProfileAvatarCanvas
import wot.kairo.app.data.ProfileStore
import wot.kairo.app.data.RecentPlaybackItem
import wot.kairo.app.data.WatchProgressStore
import wot.kairo.app.data.WatchlistStore
import wot.kairo.app.ui.components.AppIcons
import wot.kairo.app.ui.components.NotchedEpisodeThumbnail
import wot.kairo.app.ui.components.horizontalScrollEdgeFade
import wot.kairo.app.ui.theme.AppColors

@Composable
fun MeScreen(
    onOpenSettings: () -> Unit,
    onOpenRecent: (RecentPlaybackItem) -> Unit
) {
    val displayName by ProfileStore.displayName.collectAsState()
    val avatarId by ProfileStore.avatarId.collectAsState()
    val recentPlaybacks by WatchlistStore.recentPlaybacks.collectAsState()
    val progressMap by WatchProgressStore.progressByMediaKey.collectAsState()

    var showEditDialog by remember { mutableStateOf(false) }
    var showAllRecents by remember { mutableStateOf(false) }

    BackHandler(enabled = showAllRecents) {
        showAllRecents = false
    }

    if (showAllRecents) {
        AllRecentPlaybacksView(
            items = recentPlaybacks,
            progressMap = progressMap,
            onBack = { showAllRecents = false },
            onOpenRecent = onOpenRecent
        )
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(AppColors.Background)
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 116.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "me_header") {
                Text(
                    text = "Me",
                    color = AppColors.TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            item(key = "me_profile_card") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(AppColors.SurfaceCard)
                        .clickable { showEditDialog = true }
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                        .testTag("me_profile_card"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProfileAvatarCanvas(
                        avatarId = avatarId,
                        size = 64.dp
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayName,
                            color = AppColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = ProfileStore.presetFor(avatarId).name,
                            color = AppColors.TextSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .background(AppColors.SurfaceElevated)
                            .clickable { showEditDialog = true }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .testTag("me_edit_profile_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Edit",
                            color = AppColors.Primary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            item(key = "me_settings_entry") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsSectionHeader(title = "PREFERENCES")
                    ExpressiveSettingsRow(
                        icon = AppIcons.Settings,
                        badgeShape = ExpressiveBadgeShape.Scallop,
                        badgeColor = Color(0xFF0A5CA8),
                        title = "Settings",
                        subtitle = "Theme, glass blur, player, network, and storage",
                        shape = RoundedCornerShape(20.dp),
                        trailingIcon = AppIcons.ChevronRight,
                        modifier = Modifier.testTag("me_open_settings_row"),
                        onClick = onOpenSettings
                    )
                }
            }

            item(key = "me_recents_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsSectionHeader(
                        title = "RECENT PLAYBACKS",
                        trailingAction = if (recentPlaybacks.isNotEmpty()) {
                            {
                                Row(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .background(AppColors.SurfaceCard)
                                        .clickable { showAllRecents = true }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .testTag("me_recents_see_all"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "See All",
                                        color = AppColors.Primary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Icon(
                                        imageVector = AppIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = AppColors.Primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        } else null
                    )

                    if (recentPlaybacks.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(AppColors.SurfaceCard)
                                .padding(horizontal = 16.dp, vertical = 22.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppIcons.History,
                                contentDescription = null,
                                tint = AppColors.TextMuted,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Videos you play will appear here for quick resume.",
                                color = AppColors.TextSecondary,
                                fontSize = 13.sp,
                                maxLines = 2
                            )
                        }
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScrollEdgeFade(fadeWidthFraction = 0.05f)
                        ) {
                            itemsIndexed(
                                items = recentPlaybacks.take(16),
                                key = { idx, item -> "recent_${idx}_${item.mediaKey}" }
                            ) { _, entry ->
                                val progress = progressMap[entry.mediaKey]?.fraction ?: 0f
                                RecentPlaybackCard(
                                    item = entry,
                                    progressFraction = progress,
                                    onClick = { onOpenRecent(entry) },
                                    modifier = Modifier.width(188.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        ProfileEditDialog(
            initialName = displayName,
            initialAvatarId = avatarId,
            onDismiss = { showEditDialog = false },
            onSave = { nextName, nextAvatarId ->
                ProfileStore.setDisplayName(nextName)
                ProfileStore.setAvatarId(nextAvatarId)
                showEditDialog = false
            }
        )
    }
}

@Composable
private fun RecentPlaybackCard(
    item: RecentPlaybackItem,
    progressFraction: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
    ) {
        NotchedEpisodeThumbnail(
            imageUrl = item.thumbnailUrl ?: item.cardItem.posterUrl,
            headers = item.cardItem.posterHeaders,
            episodeNumber = item.episodeNumber,
            score = item.score ?: item.cardItem.score,
            hasSub = item.hasSub || item.cardItem.hasSub,
            hasDub = item.hasDub || item.cardItem.hasDub,
            progressFraction = progressFraction,
            mediaType = item.cardItem.type,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = item.cardItem.title,
            color = AppColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val subLine = buildList {
            if (item.seasonNumber != null && item.episodeNumber != null) {
                add("S${item.seasonNumber} E${item.episodeNumber}")
            } else if (item.episodeNumber != null) {
                add("Episode ${item.episodeNumber}")
            }
            item.episodeTitle?.takeIf {
                it.isNotBlank() && !it.equals(item.cardItem.title, ignoreCase = true)
            }?.let { add(it) }
        }.joinToString(" · ")
        if (subLine.isNotBlank()) {
            Text(
                text = subLine,
                color = AppColors.TextMuted,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AllRecentPlaybacksView(
    items: List<RecentPlaybackItem>,
    progressMap: Map<String, wot.kairo.app.data.WatchProgressEntry>,
    onBack: () -> Unit,
    onOpenRecent: (RecentPlaybackItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .statusBarsPadding()
    ) {
        SettingsSubPageTopBar(
            title = "Recent Playbacks",
            onBack = onBack
        )

        if (items.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No recent playbacks yet.",
                    color = AppColors.TextSecondary,
                    fontSize = 14.sp
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 116.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    items = items,
                    key = { it.mediaKey }
                ) { entry ->
                    val progress = progressMap[entry.mediaKey]?.fraction ?: 0f
                    RecentPlaybackCard(
                        item = entry,
                        progressFraction = progress,
                        onClick = { onOpenRecent(entry) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileEditDialog(
    initialName: String,
    initialAvatarId: Int,
    onDismiss: () -> Unit,
    onSave: (String, Int) -> Unit
) {
    var draftName by remember(initialName) { mutableStateOf(initialName) }
    var draftAvatarId by remember(initialAvatarId) { mutableIntStateOf(initialAvatarId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.SurfaceElevated,
        titleContentColor = AppColors.TextPrimary,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = "Edit Profile",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ProfileAvatarCanvas(
                        avatarId = draftAvatarId,
                        size = 56.dp
                    )
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { if (it.length <= 32) draftName = it },
                        singleLine = true,
                        label = { Text("Display Name") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AppColors.Accent,
                            unfocusedBorderColor = AppColors.BorderStrong,
                            focusedTextColor = AppColors.TextPrimary,
                            unfocusedTextColor = AppColors.TextPrimary,
                            focusedLabelColor = AppColors.Accent,
                            unfocusedLabelColor = AppColors.TextMuted
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("profile_name_input")
                    )
                }

                Text(
                    text = "CHOOSE AVATAR",
                    color = AppColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.9.sp
                )

                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                ) {
                    items(
                        items = ProfileStore.AVATAR_PRESETS,
                        key = { it.id }
                    ) { preset ->
                        val selected = preset.id == draftAvatarId
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .background(
                                    if (selected) AppColors.Accent else Color.Transparent
                                )
                                .clickable { draftAvatarId = preset.id }
                                .padding(if (selected) 3.dp else 0.dp)
                                .testTag("profile_avatar_opt_${preset.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            ProfileAvatarCanvas(
                                avatarId = preset.id,
                                size = 44.dp
                            )
                        }
                    }
                    item(span = { GridItemSpan(5) }) {
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(draftName, draftAvatarId) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.Primary,
                    contentColor = AppColors.OnPrimary
                ),
                modifier = Modifier.testTag("profile_save_button")
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = AppColors.TextSecondary)
            }
        }
    )
}
