package com.koy.videodownloader.ui.manager

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.ui.components.DownloadTaskCard
import com.koy.videodownloader.ui.components.EmptyStateView
import com.koy.videodownloader.ui.components.MediaActionBottomSheet
import com.koy.videodownloader.utils.FileOpener
import com.koy.videodownloader.utils.Formatters
import com.koy.videodownloader.utils.LocalDownloadsScanner
import com.koy.videodownloader.utils.LocalThumbnailHelper
import com.koy.videodownloader.utils.YouTubeUrlHelper

@Composable
fun DownloadManagerScreen(
    viewModel: DownloadManagerViewModel,
    onPlayLocal: (DownloadEntity) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scanner = remember(context) { LocalDownloadsScanner(context) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    val selectedTaskIds = remember { mutableStateMapOf<String, Boolean>() }
    var actionSheetTask by remember { mutableStateOf<DownloadEntity?>(null) }
    var homeCardStyle by remember { mutableStateOf(false) }

    val completedTasks = remember(state.tasks) {
        state.tasks.filter { it.status == com.koy.videodownloader.domain.model.DownloadStatus.COMPLETED }
    }
    val selectedCompletedTasks = completedTasks.filter { selectedTaskIds[it.taskId] == true }

    val shareSelected: (Boolean) -> Unit = { preferKoyShare ->
        val payload = selectedCompletedTasks.map { Triple(it.contentUri, it.filePath, it.filePath) }
        FileOpener.shareMultipleFiles(context, payload, preferKoyShare = preferKoyShare).fold(
            onSuccess = { sentDirect ->
                if (preferKoyShare && sentDirect) {
                    onShowMessage("Sent ${payload.size} file(s) to KOY SHARE.")
                } else if (preferKoyShare && !sentDirect) {
                    onShowMessage("KOY SHARE not installed — opened Android Share.")
                }
                selectionMode = false
                selectedTaskIds.clear()
            },
            onFailure = { err ->
                onShowMessage(err.message ?: "Unable to share selected files.")
            },
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.restoreSavedDownloads { restored ->
            if (restored > 0) {
                onShowMessage("Restored $restored saved file${if (restored == 1) "" else "s"} from storage.")
            } else {
                onShowMessage("No new saved files found in Movies/KoyDownloader or Music/KoyDownloader.")
            }
        }
    }

    val triggerRestore: () -> Unit = {
        if (scanner.hasMediaReadPermission()) {
            viewModel.restoreSavedDownloads { restored ->
                if (restored > 0) {
                    onShowMessage("Restored $restored saved file${if (restored == 1) "" else "s"} from storage.")
                } else {
                    onShowMessage("Downloads list is already up to date.")
                }
            }
        } else {
            permissionLauncher.launch(LocalDownloadsScanner.requiredMediaReadPermissions())
        }
    }

    LaunchedEffect(Unit) {
        if (scanner.hasMediaReadPermission()) {
            viewModel.restoreSavedDownloads {}
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear Finished Downloads?") },
            text = { Text("Removes completed, failed, and cancelled items from this list. Saved videos and MP3 files remain in Gallery/Music.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearHistory()
                        showClearDialog = false
                        onShowMessage("Finished downloads cleared.")
                    },
                ) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Downloads",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "${state.activeCount} active · ${state.downloadThreads} threads · ${Formatters.formatSpeedLimitKbps(state.speedLimitKbps)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.wifiOnly) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        modifier = Modifier.padding(end = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Wifi,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Wi-Fi",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                IconButton(onClick = { homeCardStyle = !homeCardStyle }) {
                    Icon(
                        imageVector = if (homeCardStyle) Icons.Rounded.ViewList else Icons.Rounded.ViewAgenda,
                        contentDescription = if (homeCardStyle) "Compact List View" else "Home Card View",
                    )
                }
                Box {
                    IconButton(onClick = { sortMenuExpanded = true }) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort")
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                    ) {
                        DownloadSort.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    viewModel.onSortSelected(option)
                                    sortMenuExpanded = false
                                },
                            )
                        }
                    }
                }
                IconButton(
                    onClick = {
                        selectionMode = !selectionMode
                        if (!selectionMode) selectedTaskIds.clear()
                    },
                ) {
                    Icon(
                        imageVector = if (selectionMode) Icons.Rounded.Close else Icons.Rounded.Checklist,
                        contentDescription = if (selectionMode) "Exit select mode" else "Select & share files",
                        tint = if (selectionMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                    )
                }
                IconButton(onClick = triggerRestore) {
                    Icon(Icons.Rounded.Restore, contentDescription = "Restore saved downloads")
                }
                IconButton(onClick = { showClearDialog = true }) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear finished")
                }
            }
        }

        // PlayTube 3-tab red-underlined bar with smooth sliding indicator: Download | Songs | Videos
        val tabs = remember {
            listOf(
                DownloadFilter.ALL to "Download",
                DownloadFilter.AUDIO to "Songs",
                DownloadFilter.VIDEOS to "Videos",
            )
        }
        val selectedTabIndex = tabs.indexOfFirst { it.first == state.filter }.coerceAtLeast(0)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            val tabWidth = maxWidth / tabs.size
            val indicatorWidth = 56.dp
            val indicatorX by animateDpAsState(
                targetValue = tabWidth * selectedTabIndex + (tabWidth - indicatorWidth) / 2f,
                animationSpec = spring(
                    dampingRatio = 0.8f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "dl_tab_indicator_x",
            )

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEach { (filter, label) ->
                        val selected = state.filter == filter
                        val textColor by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.onBackground
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            label = "dl_tab_text_color",
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { viewModel.onFilterSelected(filter) }
                                .padding(top = 8.dp, bottom = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = textColor,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .offset(x = indicatorX)
                        .width(indicatorWidth)
                        .height(2.5.dp)
                        .background(
                            com.koy.videodownloader.ui.theme.KoyPrimary,
                            RoundedCornerShape(2.dp),
                        ),
                )
            }
        }

        AnimatedVisibility(visible = selectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${selectedCompletedTasks.size} selected",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            completedTasks.forEach { selectedTaskIds[it.taskId] = true }
                        },
                    ) { Text("Select All") }
                    TextButton(
                        onClick = { selectedTaskIds.clear() },
                    ) { Text("None") }
                }
            }
        }

        Text(
            text = "${state.tasks.size} items · Tap any completed download to play",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )

        if (state.tasks.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                EmptyStateView(
                    icon = Icons.Rounded.DownloadDone,
                    title = "No matching downloads",
                    subtitle = "Search or paste a link on Home, or restore old videos already saved on your phone.",
                )
                Button(
                    onClick = triggerRestore,
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Restore Old Downloads")
                }
            }
        } else {
            val expandedPlaylists = remember { mutableStateMapOf<String, Boolean>() }
            val playlistGroups = remember(state.tasks) {
                state.tasks
                    .filter { it.album.isNotBlank() }
                    .groupBy { it.album.trim() }
                    .filter { (_, list) -> list.size >= 2 }
            }
            val groupedTaskIds = remember(playlistGroups) {
                playlistGroups.values.flatten().map { it.taskId }.toSet()
            }
            val standaloneTasks = remember(state.tasks, groupedTaskIds) {
                state.tasks.filterNot { it.taskId in groupedTaskIds }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // YouTube-style collapsible Playlist group cards
                items(playlistGroups.entries.toList(), key = { "pl_grp_${it.key}" }) { (playlistTitle, groupTasks) ->
                    val isExpanded = expandedPlaylists[playlistTitle] ?: false
                    val thumb = groupTasks.firstOrNull { it.thumbnailUrl.isNotBlank() }?.thumbnailUrl.orEmpty()
                    val totalSize = groupTasks.sumOf { it.totalBytes }
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { expandedPlaylists[playlistTitle] = !isExpanded }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 86.dp, height = 60.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (thumb.isNotBlank()) {
                                        AsyncImage(
                                            model = thumb,
                                            contentDescription = playlistTitle,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.matchParentSize(),
                                        )
                                    } else {
                                        val isAudioGroup = groupTasks.all { it.isAudioOnly }
                                        Icon(
                                            imageVector = if (isAudioGroup) Icons.Rounded.MusicNote else Icons.Rounded.Folder,
                                            contentDescription = playlistTitle,
                                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                            modifier = Modifier.size(28.dp),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color.Black.copy(alpha = 0.85f))
                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Text(
                                                text = "${groupTasks.size}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlistTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = buildList {
                                        add("${groupTasks.size} videos")
                                        if (totalSize > 0L) add(Formatters.formatBytes(totalSize))
                                    }.joinToString(" · ")
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (isExpanded) "Collapse playlist" else "Expand playlist",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            AnimatedVisibility(visible = isExpanded) {
                                Column(
                                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    groupTasks.forEach { task ->
                                        DownloadTaskCard(
                                            task = task,
                                            onPause = { viewModel.pause(task.taskId) },
                                            onResume = { viewModel.resume(task.taskId) },
                                            onCancel = { viewModel.cancel(task.taskId) },
                                            onRetry = { viewModel.retry(task.taskId) },
                                            onDelete = { viewModel.delete(task.taskId) },
                                            onPlay = { actionSheetTask = task },
                                            threadCount = state.downloadThreads,
                                            selectionMode = selectionMode && task.status == com.koy.videodownloader.domain.model.DownloadStatus.COMPLETED,
                                            isSelected = selectedTaskIds[task.taskId] == true,
                                            onToggleSelect = {
                                                selectedTaskIds[task.taskId] = !(selectedTaskIds[task.taskId] ?: false)
                                            },
                                            onOpen = {
                                                FileOpener.openFile(context, task.contentUri, task.filePath, task.mimeType)
                                                    .onFailure { onShowMessage(it.message ?: "Unable to open file.") }
                                            },
                                            onShare = {
                                                FileOpener.shareFile(context, task.contentUri, task.filePath, task.mimeType, task.title)
                                                    .onFailure { onShowMessage(it.message ?: "Unable to share file.") }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                items(standaloneTasks, key = { it.taskId }) { task ->
                    if (homeCardStyle && task.status == com.koy.videodownloader.domain.model.DownloadStatus.COMPLETED) {
                        HomeStyleDownloadCard(
                            task = task,
                            onClick = { actionSheetTask = task },
                        )
                    } else {
                        DownloadTaskCard(
                            task = task,
                            onPause = { viewModel.pause(task.taskId) },
                            onResume = { viewModel.resume(task.taskId) },
                            onCancel = { viewModel.cancel(task.taskId) },
                            onRetry = { viewModel.retry(task.taskId) },
                            onDelete = { viewModel.delete(task.taskId) },
                            onPlay = { actionSheetTask = task },
                                            threadCount = state.downloadThreads,
                            selectionMode = selectionMode && task.status == com.koy.videodownloader.domain.model.DownloadStatus.COMPLETED,
                            isSelected = selectedTaskIds[task.taskId] == true,
                            onToggleSelect = {
                                selectedTaskIds[task.taskId] = !(selectedTaskIds[task.taskId] ?: false)
                            },
                            onOpen = {
                                FileOpener.openFile(context, task.contentUri, task.filePath, task.mimeType)
                                    .onFailure { onShowMessage(it.message ?: "Unable to open file.") }
                            },
                            onShare = {
                                FileOpener.shareFile(context, task.contentUri, task.filePath, task.mimeType, task.title)
                                    .onFailure { onShowMessage(it.message ?: "Unable to share file.") }
                            },
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = selectionMode && selectedCompletedTasks.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = { shareSelected(false) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share (${selectedCompletedTasks.size})")
                    }
                    Button(
                        onClick = { shareSelected(true) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f),
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sync KOY SHARE")
                    }
                }
            }
        }
        actionSheetTask?.let { task ->
            MediaActionBottomSheet(
                task = task,
                onDismiss = { actionSheetTask = null },
                onPlay = { onPlayLocal(task) },
                onOpenExternal = {
                    FileOpener.openFile(context, task.contentUri, task.filePath, task.mimeType)
                        .onFailure { onShowMessage(it.message ?: "Unable to open file.") }
                },
                onShare = {
                    FileOpener.shareFile(context, task.contentUri, task.filePath, task.mimeType, task.title)
                        .onFailure { onShowMessage(it.message ?: "Unable to share file.") }
                },
                onDelete = { viewModel.delete(task.taskId) },
            )
        }
    }
}

@Composable
private fun HomeStyleDownloadCard(
    task: DownloadEntity,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val context = LocalContext.current
            val thumbKey = task.contentUri.ifBlank { task.filePath }
            var localBitmap by remember(thumbKey) {
                mutableStateOf(LocalThumbnailHelper.getCached(thumbKey))
            }
            LaunchedEffect(task.thumbnailUrl, thumbKey) {
                if (task.thumbnailUrl.isBlank() && localBitmap == null && thumbKey.isNotBlank()) {
                    localBitmap = LocalThumbnailHelper.loadThumbnail(
                        context = context,
                        contentUri = task.contentUri,
                        filePath = task.filePath,
                        isAudioOnly = task.isAudioOnly,
                    )
                }
            }

            if (task.thumbnailUrl.isNotBlank()) {
                val optThumb = remember(task.thumbnailUrl) {
                    YouTubeUrlHelper.optimizeThumbnailUrl(task.thumbnailUrl, compact = false)
                }
                AsyncImage(
                    model = optThumb,
                    contentDescription = task.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (localBitmap != null) {
                Image(
                    bitmap = localBitmap!!.asImageBitmap(),
                    contentDescription = task.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = if (task.isAudioOnly) Icons.Rounded.MusicNote else Icons.Rounded.Videocam,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (task.durationSeconds > 0) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                ) {
                    Text(
                        text = Formatters.formatDuration(task.durationSeconds),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                val sizeText = if (task.totalBytes > 0L) Formatters.formatBytes(task.totalBytes) else null
                val meta = listOfNotNull(
                    task.websiteName.takeIf { it.isNotBlank() },
                    task.selectedQuality.takeIf { it.isNotBlank() },
                    sizeText,
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onClick) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
