package com.koy.videodownloader.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.domain.model.DownloadMode
import com.koy.videodownloader.domain.model.DownloadStatus
import com.koy.videodownloader.domain.model.MediaFormatOption
import com.koy.videodownloader.domain.model.PlaylistEntry
import com.koy.videodownloader.domain.model.SubtitleOption
import com.koy.videodownloader.domain.model.VideoMetadata
import com.koy.videodownloader.ui.theme.KoyPrimary
import com.koy.videodownloader.ui.theme.KoySecondary
import com.koy.videodownloader.ui.theme.StatusProcessing
import com.koy.videodownloader.ui.theme.StatusSuccess
import com.koy.videodownloader.utils.Formatters

@Composable
fun MediaSelectionSection(
    metadata: VideoMetadata,
    selectedMode: DownloadMode,
    enqueuingFormatIds: Set<String>,
    existingDownloads: List<DownloadEntity>,
    selectedPlaylistUrls: Set<String> = metadata.playlistEntries.map { it.url }.toSet(),
    selectedPlaylistQuality: String = if (selectedMode == DownloadMode.AUDIO) "MP3 192 kbps" else "Best Available",
    selectedSubtitle: SubtitleOption? = null,
    onModeSelected: (DownloadMode) -> Unit,
    onSubtitleSelected: (SubtitleOption?) -> Unit = {},
    onFormatTap: (MediaFormatOption) -> Unit,
    onDeleteDownload: ((String) -> Unit)? = null,
    onPlaylistEntryTap: (PlaylistEntry) -> Unit,
    onTogglePlaylistEntry: (String) -> Unit = {},
    onSelectAllPlaylist: () -> Unit = {},
    onDeselectAllPlaylist: () -> Unit = {},
    onPlaylistQualitySelected: (String) -> Unit = {},
    onDownloadSelectedPlaylist: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val videoFormats = metadata.formats.filter { !it.isAudioOnly }
    val audioFormats = metadata.formats.filter { it.isAudioOnly }
    val visibleFormats = if (selectedMode == DownloadMode.AUDIO) audioFormats else videoFormats

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isWide = maxWidth >= 600.dp
        if (isWide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(0.45f),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MediaPreviewHeaderCard(metadata = metadata)
                    if (metadata.isPlaylist && metadata.playlistEntries.size > 1) {
                        PlaylistSelectionCard(
                            title = metadata.playlistTitle,
                            thumbnailUrl = metadata.playlistThumbnailUrl.ifBlank { metadata.thumbnailUrl },
                            totalCount = metadata.playlistCount.coerceAtLeast(metadata.playlistEntries.size),
                            currentUrl = metadata.url,
                            entries = metadata.playlistEntries,
                            selectedMode = selectedMode,
                            selectedUrls = selectedPlaylistUrls,
                            selectedQuality = selectedPlaylistQuality,
                            onToggleEntry = onTogglePlaylistEntry,
                            onSelectAll = onSelectAllPlaylist,
                            onDeselectAll = onDeselectAllPlaylist,
                            onQualitySelected = onPlaylistQualitySelected,
                            onInspectEntry = onPlaylistEntryTap,
                            onDownloadSelected = onDownloadSelectedPlaylist,
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(0.55f),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    LargeModeSelectorRow(
                        selectedMode = selectedMode,
                        videoCount = videoFormats.size,
                        audioCount = audioFormats.size,
                        onModeSelected = onModeSelected,
                    )
                    if (selectedMode == DownloadMode.VIDEO && metadata.subtitles.isNotEmpty()) {
                        SubtitleSelectorCard(
                            subtitles = metadata.subtitles,
                            selectedSubtitle = selectedSubtitle,
                            onSubtitleSelected = onSubtitleSelected,
                        )
                    }
                    OneTapFormatGrid(
                        formats = visibleFormats,
                        isAudioMode = selectedMode == DownloadMode.AUDIO,
                        enqueuingFormatIds = enqueuingFormatIds,
                        existingDownloads = existingDownloads,
                        onFormatTap = onFormatTap,
                        onDeleteDownload = onDeleteDownload,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                MediaPreviewHeaderCard(metadata = metadata)
                if (metadata.isPlaylist && metadata.playlistEntries.size > 1) {
                    PlaylistSelectionCard(
                        title = metadata.playlistTitle,
                        thumbnailUrl = metadata.playlistThumbnailUrl.ifBlank { metadata.thumbnailUrl },
                        totalCount = metadata.playlistCount.coerceAtLeast(metadata.playlistEntries.size),
                        currentUrl = metadata.url,
                        entries = metadata.playlistEntries,
                        selectedMode = selectedMode,
                        selectedUrls = selectedPlaylistUrls,
                        selectedQuality = selectedPlaylistQuality,
                        onToggleEntry = onTogglePlaylistEntry,
                        onSelectAll = onSelectAllPlaylist,
                        onDeselectAll = onDeselectAllPlaylist,
                        onQualitySelected = onPlaylistQualitySelected,
                        onInspectEntry = onPlaylistEntryTap,
                        onDownloadSelected = onDownloadSelectedPlaylist,
                    )
                }
                LargeModeSelectorRow(
                    selectedMode = selectedMode,
                    videoCount = videoFormats.size,
                    audioCount = audioFormats.size,
                    onModeSelected = onModeSelected,
                )
                if (selectedMode == DownloadMode.VIDEO && metadata.subtitles.isNotEmpty()) {
                    SubtitleSelectorCard(
                        subtitles = metadata.subtitles,
                        selectedSubtitle = selectedSubtitle,
                        onSubtitleSelected = onSubtitleSelected,
                    )
                }
                OneTapFormatGrid(
                    formats = visibleFormats,
                    isAudioMode = selectedMode == DownloadMode.AUDIO,
                    enqueuingFormatIds = enqueuingFormatIds,
                    existingDownloads = existingDownloads,
                    onFormatTap = onFormatTap,
                    onDeleteDownload = onDeleteDownload,
                )
            }
        }
    }
}

@Composable
private fun MediaPreviewHeaderCard(metadata: VideoMetadata) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (metadata.thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = metadata.thumbnailUrl,
                        contentDescription = metadata.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(48.dp)
                            .align(Alignment.Center),
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                                startY = 120f,
                            )
                        ),
                )

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                ) {
                    val badgeLabel = listOf(metadata.websiteName, metadata.streamType)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.8f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp),
                ) {
                    Text(
                        text = if (metadata.isLive) "LIVE" else Formatters.formatDuration(metadata.durationSeconds),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = metadata.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (metadata.uploader.isNotBlank()) {
                    Text(
                        text = metadata.uploader,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun LargeModeSelectorRow(
    selectedMode: DownloadMode,
    videoCount: Int,
    audioCount: Int,
    onModeSelected: (DownloadMode) -> Unit,
) {
    // PlayTube segmented capsule toggle with smooth sliding crimson pill indicator
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
        ) {
            val halfWidth = (maxWidth - 4.dp) / 2f
            val targetOffset = if (selectedMode == DownloadMode.AUDIO) halfWidth + 4.dp else 0.dp
            val indicatorOffset by animateDpAsState(
                targetValue = targetOffset,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "seg_indicator_offset",
            )

            // Sliding active pill behind labels
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(halfWidth)
                    .height(46.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(KoyPrimary),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SegmentedModePill(
                    title = "Video",
                    icon = Icons.Rounded.Videocam,
                    selected = selectedMode == DownloadMode.VIDEO,
                    enabled = videoCount > 0,
                    onClick = { onModeSelected(DownloadMode.VIDEO) },
                    modifier = Modifier.weight(1f),
                )
                SegmentedModePill(
                    title = "Audio",
                    icon = Icons.Rounded.MusicNote,
                    selected = selectedMode == DownloadMode.AUDIO,
                    enabled = audioCount > 0,
                    onClick = { onModeSelected(DownloadMode.AUDIO) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SegmentedModePill(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val iconCircleColor by animateColorAsState(
        targetValue = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f),
        animationSpec = tween(durationMillis = 220),
        label = "seg_icon_circle",
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) KoyPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 220),
        label = "seg_icon_tint",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 220),
        label = "seg_text_color",
    )
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(iconCircleColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = textColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun OneTapFormatGrid(
    formats: List<MediaFormatOption>,
    isAudioMode: Boolean,
    enqueuingFormatIds: Set<String>,
    existingDownloads: List<DownloadEntity>,
    onFormatTap: (MediaFormatOption) -> Unit,
    onDeleteDownload: ((String) -> Unit)? = null,
) {
    AnimatedContent(
        targetState = isAudioMode,
        transitionSpec = {
            val dir = if (targetState) 1 else -1
            (slideInHorizontally(tween(240)) { it / 6 * dir } + fadeIn(tween(200))) togetherWith
                (slideOutHorizontally(tween(180)) { -it / 6 * dir } + fadeOut(tween(150)))
        },
        label = "format_grid_mode_transition",
    ) { audioTab ->
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Tap any ${if (audioTab) "audio" else "video"} card to download · Tap green badge to remove",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            val rows = formats.chunked(2)
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowItems.forEach { fmt ->
                        val matchingTask = existingDownloads
                            .filter { task ->
                                task.selectedFormat.equals(fmt.ext, ignoreCase = true) &&
                                    task.selectedQuality == fmt.quality &&
                                    (task.status == DownloadStatus.COMPLETED || task.status.isActive)
                            }
                            .sortedBy { if (it.status == DownloadStatus.COMPLETED) 0 else 1 }
                            .firstOrNull()
                            ?: existingDownloads.firstOrNull { task ->
                                task.selectedFormatId == fmt.videoFormatId &&
                                    task.selectedFormat.equals(fmt.ext, ignoreCase = true) &&
                                    task.selectedQuality == fmt.quality
                            }
                        OneTapFormatCard(
                            format = fmt,
                            isEnqueuing = fmt.id in enqueuingFormatIds,
                            task = matchingTask,
                            onClick = { onFormatTap(fmt) },
                            onDeleteDownload = onDeleteDownload,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (rowItems.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun OneTapFormatCard(
    format: MediaFormatOption,
    isEnqueuing: Boolean,
    task: DownloadEntity?,
    onClick: () -> Unit,
    onDeleteDownload: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isActive = task?.status?.isActive == true
    val isCompleted = task?.status == DownloadStatus.COMPLETED
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmDelete && task != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete Download?") },
            text = { Text("Remove \"${format.label}\" from your downloads list?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDeleteDownload?.invoke(task.taskId)
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }

    val borderColor = when {
        isActive -> MaterialTheme.colorScheme.primary
        isCompleted -> StatusSuccess
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    }

    val sizeLabel = format.fileSizeBytes?.takeIf { it > 0L }?.let { bytes ->
        val formatted = Formatters.formatBytes(bytes)
        if (format.isEstimatedSize) "~$formatted est." else formatted
    } ?: "Size unknown"

    Card(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = !isEnqueuing && !isActive) {
                if (isCompleted && task != null && onDeleteDownload != null) {
                    confirmDelete = true
                } else {
                    onClick()
                }
            },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(if (isActive || isCompleted) 1.5.dp else 1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = format.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(6.dp))
                when {
                    isEnqueuing -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                    isCompleted -> Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Downloaded",
                        tint = StatusSuccess,
                        modifier = Modifier.size(20.dp),
                    )
                    isActive -> Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    else -> Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Download",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FormatPill(format.ext.uppercase())
                val codecText = if (format.isAudioOnly) format.acodec else format.vcodec
                if (!codecText.isNullOrBlank()) {
                    FormatPill(codecText)
                }
            }

            Text(
                text = sizeLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )

            if (isActive) {
                Spacer(modifier = Modifier.height(2.dp))
                LinearProgressIndicator(
                    progress = { (task.progress / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = if (task.status == DownloadStatus.PROCESSING) StatusProcessing else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Text(
                    text = if (task.status == DownloadStatus.PROCESSING) {
                        "Processing ${task.progress.toInt()}%"
                    } else {
                        "${task.status.label} · ${task.progress.toInt()}%"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (isCompleted) {
                Text(
                    text = "Downloaded · Tap to delete",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = StatusSuccess,
                )
            } else if (format.requiresMerge) {
                Text(
                    text = "Video + Audio merged",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun SubtitleSelectorCard(
    subtitles: List<SubtitleOption>,
    selectedSubtitle: SubtitleOption?,
    onSubtitleSelected: (SubtitleOption?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val quickOptions = remember(subtitles) { subtitles.take(4) }
    val extraOptions = remember(subtitles) { subtitles.drop(4) }
    var moreExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ClosedCaption,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column {
                    Text(
                        text = "Subtitles / CC",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (selectedSubtitle != null) {
                            "Selected: ${selectedSubtitle.label}${if (selectedSubtitle.isAuto) " (Auto)" else ""} · Embeds & saves .srt"
                        } else {
                            "Optional · Embeds CC in video & saves .srt"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = selectedSubtitle == null,
                    onClick = { onSubtitleSelected(null) },
                    label = { Text("Off", maxLines = 1) },
                )
                quickOptions.forEach { option ->
                    val label = if (option.isAuto) "${option.label} (Auto)" else option.label
                    FilterChip(
                        selected = selectedSubtitle?.code == option.code && selectedSubtitle.isAuto == option.isAuto,
                        onClick = { onSubtitleSelected(option) },
                        label = { Text(label, maxLines = 1) },
                    )
                }
                if (extraOptions.isNotEmpty()) {
                    val selectedInExtra = extraOptions.firstOrNull {
                        it.code == selectedSubtitle?.code && it.isAuto == selectedSubtitle.isAuto
                    }
                    Box {
                        FilterChip(
                            selected = selectedInExtra != null,
                            onClick = { moreExpanded = true },
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = selectedInExtra?.let {
                                            if (it.isAuto) "${it.label} (Auto)" else it.label
                                        } ?: "More (${extraOptions.size})",
                                        maxLines = 1,
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDropDown,
                                        contentDescription = "More languages",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                        )
                        DropdownMenu(
                            expanded = moreExpanded,
                            onDismissRequest = { moreExpanded = false },
                        ) {
                            extraOptions.forEach { option ->
                                val itemLabel = if (option.isAuto) "${option.label} (Auto)" else option.label
                                DropdownMenuItem(
                                    text = { Text(itemLabel) },
                                    onClick = {
                                        onSubtitleSelected(option)
                                        moreExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatPill(text: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
