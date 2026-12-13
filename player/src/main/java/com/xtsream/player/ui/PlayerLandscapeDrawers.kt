package com.xtsream.player.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.xtsream.player.model.PlayerEpisodeEntry
import com.xtsream.player.model.PlayerServerEntry

@Composable
internal fun PlayerLandscapeEpisodesDrawer(
    episodes: List<PlayerEpisodeEntry>,
    glassContainer: PlayerGlassContainer,
    onSelectEpisode: (PlayerEpisodeEntry) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.secondary
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() }
            .padding(horizontal = 20.dp, vertical = 16.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        glassContainer(
            Modifier
                .widthIn(min = 290.dp, max = 380.dp)
                .fillMaxHeight()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .testTag("player_landscape_episodes_drawer"),
            RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                DrawerHeader(
                    title = "Episodes (${episodes.size})",
                    onClose = onDismiss
                )
                HorizontalDivider(thickness = 0.6.dp, color = Color.White.copy(alpha = 0.14f))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(episodes, key = { it.key }) { ep ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (ep.isPlaying) Color.White.copy(alpha = 0.15f)
                                    else Color.White.copy(alpha = 0.05f)
                                )
                                .then(
                                    if (ep.isPlaying) {
                                        Modifier.border(
                                            BorderStroke(0.9.dp, accent.copy(alpha = 0.85f)),
                                            RoundedCornerShape(10.dp)
                                        )
                                    } else Modifier
                                )
                                .clickable {
                                    onSelectEpisode(ep)
                                    onDismiss()
                                }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(86.dp)
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFF1F1F26)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!ep.thumbnailUrl.isNullOrBlank()) {
                                    val req = remember(ep.thumbnailUrl, ep.thumbnailHeaders) {
                                        ImageRequest.Builder(context)
                                            .data(ep.thumbnailUrl)
                                            .crossfade(true)
                                            .apply {
                                                if (ep.thumbnailHeaders.isNotEmpty()) {
                                                    val nh = NetworkHeaders.Builder().apply {
                                                        ep.thumbnailHeaders.forEach { (k, v) ->
                                                            if (k.isNotBlank() && v.isNotBlank()) set(k, v)
                                                        }
                                                    }.build()
                                                    httpHeaders(nh)
                                                }
                                            }
                                            .build()
                                    }
                                    AsyncImage(
                                        model = req,
                                        contentDescription = ep.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                val numLabel = ep.number?.let { "E$it" } ?: "•"
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(topEnd = 6.dp))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = numLabel,
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                val display = if (ep.number != null && !ep.title.startsWith("Episode", ignoreCase = true)) {
                                    "${ep.number}. ${ep.title}"
                                } else {
                                    ep.title
                                }
                                Text(
                                    text = display,
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (ep.isPlaying) FontWeight.Bold else FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 16.sp
                                )
                                if (ep.isPlaying) {
                                    Text(
                                        text = "Playing",
                                        color = accent,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else if (!ep.subtitle.isNullOrBlank()) {
                                    Text(
                                        text = ep.subtitle,
                                        color = Color.White.copy(alpha = 0.62f),
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlayerLandscapeServersDrawer(
    servers: List<PlayerServerEntry>,
    glassContainer: PlayerGlassContainer,
    onSelectServer: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.secondary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() }
            .padding(horizontal = 20.dp, vertical = 16.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        glassContainer(
            Modifier
                .widthIn(min = 290.dp, max = 380.dp)
                .fillMaxHeight()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .testTag("player_landscape_servers_drawer"),
            RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                DrawerHeader(
                    title = "Servers (${servers.size})",
                    onClose = onDismiss
                )
                HorizontalDivider(thickness = 0.6.dp, color = Color.White.copy(alpha = 0.14f))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(servers, key = { it.id }) { srv ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (srv.isSelected) Color.White.copy(alpha = 0.15f)
                                    else Color.White.copy(alpha = 0.05f)
                                )
                                .then(
                                    if (srv.isSelected) {
                                        Modifier.border(
                                            BorderStroke(0.9.dp, accent.copy(alpha = 0.85f)),
                                            RoundedCornerShape(10.dp)
                                        )
                                    } else Modifier
                                )
                                .clickable {
                                    onSelectServer(srv.id)
                                    onDismiss()
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = srv.name,
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (srv.isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (srv.isSelected) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = PlayerIcons.Check,
                                        contentDescription = "Active server",
                                        tint = accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (srv.qualityLabel.isNotBlank()) {
                                    DrawerBadgePill(
                                        text = srv.qualityLabel,
                                        bg = Color.White,
                                        fg = Color(0xFF121215)
                                    )
                                }
                                if (srv.typeBadge.isNotBlank()) {
                                    DrawerBadgePill(
                                        text = srv.typeBadge,
                                        bg = Color.White.copy(alpha = 0.14f),
                                        fg = Color.White.copy(alpha = 0.86f)
                                    )
                                }
                                if (srv.subtitleCount > 0) {
                                    DrawerBadgePill(
                                        text = "CC ${srv.subtitleCount}",
                                        bg = Color.White.copy(alpha = 0.14f),
                                        fg = Color.White.copy(alpha = 0.86f)
                                    )
                                }
                                if (!srv.audioTag.isNullOrBlank()) {
                                    DrawerBadgePill(
                                        text = srv.audioTag,
                                        bg = Color.White.copy(alpha = 0.86f),
                                        fg = Color(0xFF121215)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerHeader(
    title: String,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = onClose,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = PlayerIcons.Close,
                contentDescription = "Close drawer",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun DrawerBadgePill(
    text: String,
    bg: Color,
    fg: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 1.5.dp)
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
