package com.koy.videodownloader.ui.you

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.data.preferences.WatchHistoryEntry
import com.koy.videodownloader.domain.model.DownloadStatus
import com.koy.videodownloader.domain.model.YouTubeFeedItem
import com.koy.videodownloader.ui.theme.KoyPrimary
import com.koy.videodownloader.ui.theme.KoySecondary
import com.koy.videodownloader.utils.BrowserCookieSync
import com.koy.videodownloader.utils.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * YouTube-style "You" / Profile / Library tab with account header, History carousel
 * (with red resume progress bars), and Library shortcuts to Downloads, Videos, and MP3s.
 */
@Composable
fun YouScreen(
    watchHistory: List<WatchHistoryEntry>,
    downloads: List<DownloadEntity>,
    onOpenSettings: () -> Unit,
    onOpenYouTubeSignIn: () -> Unit,
    onOpenYouTubeUrl: (String) -> Unit = { onOpenYouTubeSignIn() },
    onOpenDownloads: () -> Unit,
    onPlayHistoryItem: (WatchHistoryEntry) -> Unit,
    onPlayLocalDownload: (DownloadEntity) -> Unit,
    onRestoreOldDownloads: () -> Unit,
    onClearHistory: () -> Unit,
    onLoadAccountHistory: (suspend () -> Result<List<YouTubeFeedItem>>)? = null,
    onPlayRemoteUrl: (String) -> Unit = onOpenYouTubeUrl,
) {
    var isSignedIn by remember { mutableStateOf(false) }
    var selectedChip by remember { mutableStateOf("All") }
    var accountHistory by remember { mutableStateOf<List<YouTubeFeedItem>>(emptyList()) }
    var isLoadingAccountHistory by remember { mutableStateOf(false) }
    var accountHistoryError by remember { mutableStateOf<String?>(null) }
    var accountHistoryLoaded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun refreshAccountHistory() {
        val loader = onLoadAccountHistory ?: return
        if (isLoadingAccountHistory) return
        scope.launch {
            isLoadingAccountHistory = true
            accountHistoryError = null
            loader().fold(
                onSuccess = { items ->
                    accountHistory = items
                    accountHistoryLoaded = true
                },
                onFailure = { exc ->
                    accountHistoryError = exc.message ?: "Unable to load YouTube account history."
                    accountHistoryLoaded = true
                },
            )
            isLoadingAccountHistory = false
        }
    }

    LaunchedEffect(Unit) {
        isSignedIn = withContext(Dispatchers.IO) {
            BrowserCookieSync.hasYouTubeBrowserSession()
        }
        if (onLoadAccountHistory != null && !accountHistoryLoaded) {
            refreshAccountHistory()
        }
    }

    val completedDownloads = remember(downloads) {
        downloads.filter { it.status == DownloadStatus.COMPLETED }
    }
    val videoDownloads = remember(completedDownloads) {
        completedDownloads.filter { !it.isAudioOnly }
    }
    val audioDownloads = remember(completedDownloads) {
        completedDownloads.filter { it.isAudioOnly }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Top Header with Settings gear (matching YouTube "You" tab)
        item(key = "you_top_bar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                ) {
                    Text(
                        text = if (isSignedIn) "Account · Signed in" else "Account",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                }
            }
        }

        // Profile Header (Avatar + Name + Action Pills)
        item(key = "you_profile") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(KoyPrimary, KoySecondary))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(46.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = if (isSignedIn) "YouTube Signed In" else "Koy Guest",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (isSignedIn) {
                                "Saved in Koy Browser · Watch position remembered"
                            } else {
                                "Sign in with Google in Koy Browser"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = onOpenYouTubeSignIn,
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.onBackground,
                            contentColor = MaterialTheme.colorScheme.background,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (isSignedIn) "Open Account" else "Sign in Google", maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = onOpenDownloads,
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Downloads (${completedDownloads.size})", maxLines = 1)
                    }
                }
            }
        }

        // History / Continue Watching Carousel (with red resume bars!)
        item(key = "you_history_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(
                        text = "History",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp))
                }
                if (watchHistory.isNotEmpty()) {
                    IconButton(onClick = onClearHistory, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Clear watch history",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        item(key = "you_history_row") {
            if (watchHistory.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                ) {
                    Text(
                        text = "Videos you watch will appear here with your exact resume time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(watchHistory.take(15), key = { "hist_${it.url}" }) { entry ->
                        Column(
                            modifier = Modifier
                                .width(164.dp)
                                .clickable { onPlayHistoryItem(entry) },
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black),
                            ) {
                                if (entry.thumbnailUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.thumbnailUrl,
                                        contentDescription = entry.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.align(Alignment.Center).size(30.dp),
                                    )
                                }
                                if (entry.positionMs > 0L) {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = Color.Black.copy(alpha = 0.8f),
                                        modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp),
                                    ) {
                                        Text(
                                            text = Formatters.formatDuration((entry.positionMs / 1000L).toInt()),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                                if (entry.progressFraction > 0.02f) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .background(Color.White.copy(alpha = 0.3f)),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(entry.progressFraction)
                                                .height(3.dp)
                                                .background(Color(0xFFFF0033)),
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(5.dp))
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (entry.channelName.isNotBlank()) {
                                Text(
                                    text = entry.channelName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // YouTube Account Watch History (synced via Google cookies)
        if (onLoadAccountHistory != null) {
            item(key = "you_account_history_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "YouTube Account History",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(
                        onClick = { refreshAccountHistory() },
                        enabled = !isLoadingAccountHistory,
                    ) {
                        Text(if (accountHistoryLoaded) "Refresh" else "Sync")
                    }
                }
            }

            item(key = "you_account_history_row") {
                if (isLoadingAccountHistory) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Loading from your Google/YouTube account…", style = MaterialTheme.typography.bodySmall)
                    }
                } else if (!accountHistoryError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = accountHistoryError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = { onOpenYouTubeUrl("https://m.youtube.com/feed/history") },
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Text("Open YouTube History in Koy Browser")
                            }
                        }
                    }
                } else if (accountHistory.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                    ) {
                        Text(
                            text = "No videos returned from your YouTube account history yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(accountHistory.take(15), key = { "acct_hist_${it.url}" }) { item ->
                            Column(
                                modifier = Modifier
                                    .width(164.dp)
                                    .clickable { onPlayRemoteUrl(item.url) },
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.Black),
                                ) {
                                    if (item.thumbnailUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = item.thumbnailUrl,
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.align(Alignment.Center).size(30.dp),
                                        )
                                    }
                                    if (item.durationSeconds > 0) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color.Black.copy(alpha = 0.8f),
                                            modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp),
                                        ) {
                                            Text(
                                                text = Formatters.formatDuration(item.durationSeconds),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(5.dp))
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (item.channelName.isNotBlank()) {
                                    Text(
                                        text = item.channelName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Library Section (matching YouTube "បណ្ណាល័យ")
        item(key = "you_library_header") {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Library",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("All", "Videos", "Music").forEach { chip ->
                        FilterChip(
                            selected = selectedChip == chip,
                            onClick = { selectedChip = chip },
                            label = { Text(chip) },
                        )
                    }
                }
            }
        }

        item(key = "you_google_account_links") {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Google / YouTube Account (via Koy Browser)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = false,
                        onClick = { onOpenYouTubeUrl("https://m.youtube.com/feed/subscriptions") },
                        label = { Text("Subscriptions") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = { onOpenYouTubeUrl("https://m.youtube.com/playlist?list=LL") },
                        label = { Text("Liked Videos") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = { onOpenYouTubeUrl("https://m.youtube.com/playlist?list=WL") },
                        label = { Text("Watch Later") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = { onOpenYouTubeUrl("https://m.youtube.com/feed/history") },
                        label = { Text("YouTube History") },
                    )
                }
                Text(
                    text = "Note: yt-dlp cannot post Likes/Comments directly. Tap any item above to view, like & comment with your saved Google login in Koy Browser.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item(key = "you_library_rows") {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                PlayTubeDotHeader(label = "LIBRARY")
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        PlayTubeMenuRow(
                            icon = Icons.Rounded.History,
                            title = "History",
                            onClick = { onOpenYouTubeUrl("https://m.youtube.com/feed/history") },
                        )
                        PlayTubeMenuDivider()
                        PlayTubeMenuRow(
                            icon = Icons.Rounded.VideoLibrary,
                            title = "Watch later",
                            onClick = { onOpenYouTubeUrl("https://m.youtube.com/playlist?list=WL") },
                        )
                        PlayTubeMenuDivider()
                        PlayTubeMenuRow(
                            icon = Icons.Rounded.DownloadDone,
                            title = "Downloads",
                            trailingText = "${completedDownloads.size}",
                            onClick = onOpenDownloads,
                        )
                        PlayTubeMenuDivider()
                        PlayTubeMenuRow(
                            icon = Icons.Rounded.MusicNote,
                            title = "Saved Music / MP3",
                            trailingText = "${audioDownloads.size}",
                            onClick = onOpenDownloads,
                        )
                    }
                }

                PlayTubeDotHeader(label = "SUPPORT")
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        PlayTubeMenuRow(
                            icon = Icons.Rounded.Settings,
                            title = "Settings",
                            trailingText = "v1.0.3",
                            onClick = onOpenSettings,
                        )
                        PlayTubeMenuDivider()
                        PlayTubeMenuRow(
                            icon = Icons.Rounded.Restore,
                            title = "Restore saved downloads",
                            onClick = onRestoreOldDownloads,
                        )
                        PlayTubeMenuDivider()
                        PlayTubeMenuRow(
                            icon = Icons.Rounded.AccountCircle,
                            title = if (isSignedIn) "YouTube Account (Signed in)" else "Sign in Google / YouTube",
                            onClick = onOpenYouTubeSignIn,
                        )
                    }
                }

                PlayTubeDotHeader(label = "LEGAL")
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        PlayTubeMenuRow(
                            icon = Icons.Rounded.History,
                            title = "Liked Videos",
                            onClick = { onOpenYouTubeUrl("https://m.youtube.com/playlist?list=LL") },
                        )
                        PlayTubeMenuDivider()
                        PlayTubeMenuRow(
                            icon = Icons.Rounded.VideoLibrary,
                            title = "Subscriptions",
                            onClick = { onOpenYouTubeUrl("https://m.youtube.com/feed/subscriptions") },
                        )
                    }
                }
            }
        }

        // Quick preview of saved items filtered by chip
        val filteredItems = when (selectedChip) {
            "Videos" -> videoDownloads
            "Music" -> audioDownloads
            else -> completedDownloads
        }
        items(filteredItems.take(6), key = { "lib_${it.taskId}" }) { dl ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPlayLocalDownload(dl) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 110.dp, height = 62.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (dl.thumbnailUrl.isNotBlank()) {
                        val optThumb = remember(dl.thumbnailUrl) {
                            com.koy.videodownloader.utils.YouTubeUrlHelper.optimizeThumbnailUrl(dl.thumbnailUrl, compact = true)
                        }
                        AsyncImage(
                            model = optThumb,
                            contentDescription = dl.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = if (dl.isAudioOnly) Icons.Rounded.MusicNote else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dl.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${dl.selectedFormat.uppercase()} · ${Formatters.formatBytes(dl.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item(key = "you_footer") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "KoyTube",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "VERSION 1.0.3 · BUILD 4",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PlayTubeDotHeader(label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(start = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(com.koy.videodownloader.ui.theme.KoyPrimary),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PlayTubeMenuDivider() {
    androidx.compose.material3.HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun PlayTubeMenuRow(
    icon: ImageVector,
    title: String,
    trailingText: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 6.dp),
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}
