package com.koy.videodownloader.ui.channel

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.koy.videodownloader.ui.components.ErrorStateCard
import com.koy.videodownloader.ui.components.YouTubeFeedSkeletonCard
import com.koy.videodownloader.ui.components.YouTubeVideoFeedCard
import com.koy.videodownloader.ui.theme.KoyPrimary
import com.koy.videodownloader.ui.theme.KoySecondary
import com.koy.videodownloader.utils.Formatters
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * YouTube-style Channel page with cover banner, avatar, Subscribe + Notification bell buttons,
 * subscriber count, pill actions, Home / Videos / Playlists tabs, and infinite-scroll list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelScreen(
    viewModel: ChannelViewModel,
    onBack: () -> Unit,
    onOpenVideo: (String) -> Unit,
    onQuickDownload: (String) -> Unit,
    onOpenInBrowser: (String) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        TopAppBar(
            title = {
                Text(
                    text = state.data?.channelName?.ifBlank { "Channel" } ?: "Channel",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )

        if (state.isLoading) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(3) { YouTubeFeedSkeletonCard() }
            }
        } else if (!state.errorMessage.isNullOrBlank()) {
            Box(modifier = Modifier.padding(16.dp)) {
                ErrorStateCard(
                    message = state.errorMessage!!,
                    onRetry = { viewModel.loadChannel(state.channelUrl) },
                )
            }
        } else {
            val channel = state.data
            val listState = rememberLazyListState()
            val shouldLoadMore by remember {
                derivedStateOf {
                    val total = listState.layoutInfo.totalItemsCount
                    val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    total > 0 && lastVisible >= total - 3
                }
            }
            LaunchedEffect(shouldLoadMore, state.hasMore) {
                if (shouldLoadMore && state.hasMore) {
                    viewModel.loadMore()
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
            ) {
                if (channel != null) {
                    // YouTube-style Channel Header with Cover Banner + Avatar + Subscribe & Bell
                    item(key = "channel_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            // Cover / Banner Image with gradient fallback
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp)
                                    .aspectRatio(16f / 5.2f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                KoyPrimary.copy(alpha = 0.85f),
                                                KoySecondary.copy(alpha = 0.65f),
                                                MaterialTheme.colorScheme.surfaceVariant,
                                            ),
                                        ),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (channel.bannerUrl.startsWith("http")) {
                                    AsyncImage(
                                        model = channel.bannerUrl,
                                        contentDescription = "${channel.channelName} cover",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Text(
                                        text = channel.channelName,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White.copy(alpha = 0.9f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 20.dp),
                                    )
                                }
                            }

                            // Overlapping Circular Channel Avatar
                            Box(
                                modifier = Modifier
                                    .offset(y = (-34).dp)
                                    .size(80.dp)
                                    .clip(CircleShape)
                                    .border(3.dp, MaterialTheme.colorScheme.background, CircleShape)
                                    .background(Brush.linearGradient(listOf(KoyPrimary, KoySecondary))),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (channel.avatarUrl.startsWith("http")) {
                                    AsyncImage(
                                        model = channel.avatarUrl,
                                        contentDescription = channel.channelName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Text(
                                        text = channel.channelName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "C",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .offset(y = (-24).dp)
                                    .padding(horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = channel.channelName,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val subText = buildList {
                                    val subs = Formatters.formatCount(channel.subscriberCount)
                                    if (subs.isNotBlank()) add("$subs subscribers")
                                    add("${channel.items.size} videos loaded")
                                }.joinToString(" · ")
                                Text(
                                    text = subText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                // Primary Subscribe / Subscribed + Notification Bell row
                                val subBg by animateColorAsState(
                                    targetValue = if (state.isSubscribed) MaterialTheme.colorScheme.surfaceVariant else KoyPrimary,
                                    label = "ch_sub_bg",
                                )
                                val subFg by animateColorAsState(
                                    targetValue = if (state.isSubscribed) MaterialTheme.colorScheme.onSurface else Color.White,
                                    label = "ch_sub_fg",
                                )
                                Row(
                                    modifier = Modifier.padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(24.dp),
                                        color = subBg,
                                        border = if (state.isSubscribed) {
                                            BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                                        } else null,
                                        modifier = Modifier.clickable {
                                            val nowSubscribed = viewModel.toggleSubscribe()
                                            onShowMessage(
                                                if (nowSubscribed) "Subscribed to ${channel.channelName}"
                                                else "Unsubscribed from ${channel.channelName}",
                                            )
                                        },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            if (state.isSubscribed) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = subFg,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            Text(
                                                text = if (state.isSubscribed) "Subscribed" else "Subscribe",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = subFg,
                                            )
                                        }
                                    }

                                    if (state.isSubscribed) {
                                        val bellBg by animateColorAsState(
                                            targetValue = if (state.notificationsEnabled) {
                                                KoyPrimary.copy(alpha = 0.14f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant
                                            },
                                            label = "ch_bell_bg",
                                        )
                                        Surface(
                                            shape = CircleShape,
                                            color = bellBg,
                                            border = BorderStroke(
                                                1.dp,
                                                if (state.notificationsEnabled) KoyPrimary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                            ),
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clickable {
                                                    val enabled = viewModel.toggleNotifications()
                                                    onShowMessage(
                                                        if (enabled) "Notifications ON for ${channel.channelName}"
                                                        else "Notifications muted for ${channel.channelName}",
                                                    )
                                                },
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (state.notificationsEnabled) {
                                                        Icons.Rounded.NotificationsActive
                                                    } else {
                                                        Icons.Outlined.Notifications
                                                    },
                                                    contentDescription = if (state.notificationsEnabled) "Notifications On" else "Notifications Off",
                                                    tint = if (state.notificationsEnabled) KoyPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    FilledTonalButton(
                                        onClick = { onOpenInBrowser(channel.channelUrl.ifBlank { state.channelUrl }) },
                                        shape = RoundedCornerShape(24.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        ),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Open Channel")
                                    }
                                    FilledTonalButton(
                                        onClick = { onQuickDownload(channel.channelUrl.ifBlank { state.channelUrl }) },
                                        shape = RoundedCornerShape(24.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        ),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Playlist DL")
                                    }
                                }
                            }
                        }
                    }

                    // Home / Videos / Playlists Tab Strip
                    item(key = "channel_tabs") {
                        TabRow(
                            selectedTabIndex = selectedTab,
                            containerColor = MaterialTheme.colorScheme.background,
                        ) {
                            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Home") })
                            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Videos") })
                            Tab(
                                selected = selectedTab == 2,
                                onClick = {
                                    selectedTab = 2
                                    viewModel.loadPlaylistsIfNeeded()
                                },
                                text = { Text("Playlists") },
                            )
                        }
                    }

                    // Horizontal "For You" Featured Row on Home tab
                    if (selectedTab == 0 && channel.items.isNotEmpty()) {
                        item(key = "channel_for_you") {
                            Column(modifier = Modifier.padding(top = 14.dp, bottom = 8.dp)) {
                                Text(
                                    text = "For you",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    itemsIndexed(
                                        items = channel.items.take(6),
                                        key = { idx, item -> "feat_${idx}_${item.url}" },
                                    ) { _, feat ->
                                        Column(
                                            modifier = Modifier
                                                .width(240.dp)
                                                .clickable { onOpenVideo(feat.url) },
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(16f / 9f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(Color.Black),
                                            ) {
                                                AsyncImage(
                                                    model = feat.thumbnailUrl,
                                                    contentDescription = feat.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                                Surface(
                                                    shape = RoundedCornerShape(4.dp),
                                                    color = Color.Black.copy(alpha = 0.85f),
                                                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                                                ) {
                                                    Text(
                                                        text = Formatters.formatDuration(feat.durationSeconds),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color.White,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = feat.title,
                                                style = MaterialTheme.typography.labelLarge,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val views = Formatters.formatViews(feat.viewCount)
                                            if (views.isNotBlank()) {
                                                Text(
                                                    text = views,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (selectedTab == 2) {
                        if (state.isLoadingPlaylists) {
                            item(key = "pl_loading") {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text("Loading playlists…", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        } else if (!state.playlistsError.isNullOrBlank()) {
                            item(key = "pl_error") {
                                Box(modifier = Modifier.padding(16.dp)) {
                                    ErrorStateCard(
                                        message = state.playlistsError!!,
                                        onRetry = { viewModel.loadPlaylistsIfNeeded(force = true) },
                                    )
                                }
                            }
                        } else if (state.playlists.isEmpty()) {
                            item(key = "pl_empty") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "No public playlists found on this channel.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(
                                items = state.playlists,
                                key = { idx, pl -> "ch_pl_${idx}_${pl.url}" },
                                contentType = { _, _ -> "playlist_card" },
                            ) { _, pl ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenVideo(pl.url) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 148.dp, height = 84.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color.Black),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (pl.thumbnailUrl.startsWith("http")) {
                                            AsyncImage(
                                                model = pl.thumbnailUrl,
                                                contentDescription = pl.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(34.dp),
                                            )
                                        }
                                        // YouTube-style translucent playlist count overlay
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(6.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.Black.copy(alpha = 0.82f))
                                                .padding(horizontal = 6.dp, vertical = 3.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                                Text(
                                                    text = if (pl.itemCount > 0) "${pl.itemCount}" else "List",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = pl.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (pl.itemCount > 0) "${pl.itemCount} videos · Tap to play" else "Playlist · Tap to play",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = { onQuickDownload(pl.url) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = "Download playlist",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                    item(key = "channel_videos_heading") {
                        Text(
                            text = "Videos",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }

                    itemsIndexed(
                        items = channel.items,
                        key = { idx, item -> "ch_${idx}_${item.url}" },
                        contentType = { _, _ -> "video_card" },
                    ) { _, item ->
                        YouTubeVideoFeedCard(
                            item = item,
                            onPlayClick = { onOpenVideo(item.url) },
                            onDownloadClick = { onQuickDownload(item.url) },
                            onLikeClick = { onOpenInBrowser(item.url) },
                            onCommentClick = { onOpenInBrowser(item.url) },
                        )
                    }
                    if (state.isLoadingMore) {
                        item(key = "channel_loading_more") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Loading more videos…", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}
