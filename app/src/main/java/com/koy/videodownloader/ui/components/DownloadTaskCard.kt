package com.koy.videodownloader.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.koy.videodownloader.utils.LocalThumbnailHelper
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.domain.model.DownloadStatus
import com.koy.videodownloader.ui.theme.StatusError
import com.koy.videodownloader.ui.theme.StatusInfo
import com.koy.videodownloader.ui.theme.StatusProcessing
import com.koy.videodownloader.ui.theme.StatusSuccess
import com.koy.videodownloader.ui.theme.StatusWarning
import com.koy.videodownloader.utils.Formatters

@Composable
fun ErrorStateCard(
    message: String,
    onRetry: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = StatusError.copy(alpha = 0.12f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = StatusError,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry) {
                    Text("Retry", color = StatusError)
                }
            }
            if (onDismiss != null) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun DownloadTaskCard(
    task: DownloadEntity,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onPlay: (() -> Unit)? = null,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    threadCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    val statusColor = statusAccentColor(task.status)

    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .border(
                if (selectionMode && isSelected) {
                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                } else {
                    BorderStroke(1.dp, glassBorderBrush())
                },
                RoundedCornerShape(20.dp),
            )
            .then(
                if (selectionMode && onToggleSelect != null) {
                    Modifier.clickable { onToggleSelect() }
                } else if (task.status == DownloadStatus.COMPLETED && onPlay != null) {
                    Modifier.clickable { onPlay() }
                } else {
                    Modifier
                },
            ),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectionMode && onToggleSelect != null) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelect() },
                        modifier = Modifier.padding(end = 4.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(width = 86.dp, height = 60.dp)
                        .clip(RoundedCornerShape(12.dp))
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
                            com.koy.videodownloader.utils.YouTubeUrlHelper.optimizeThumbnailUrl(
                                task.thumbnailUrl,
                                compact = true,
                            )
                        }
                        AsyncImage(
                            model = optThumb,
                            contentDescription = task.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                        )
                    } else if (localBitmap != null) {
                        Image(
                            bitmap = localBitmap!!.asImageBitmap(),
                            contentDescription = task.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                        )
                    } else {
                        Icon(
                            imageVector = if (task.isAudioOnly) Icons.Rounded.MusicNote else Icons.Rounded.VideoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (task.isAudioOnly) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .background(
                                    com.koy.videodownloader.ui.theme.KoyPrimary,
                                    androidx.compose.foundation.shape.CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                    if (task.durationSeconds > 0) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color.Black.copy(alpha = 0.82f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp),
                        ) {
                            Text(
                                text = Formatters.formatDuration(task.durationSeconds),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusChip(text = task.status.label, color = statusColor)
                        MetaBadge(text = task.selectedFormat.uppercase())
                        MetaBadge(text = task.selectedQuality)
                        if (task.status.isActive && threadCount > 0) {
                            MetaBadge(text = "$threadCount threads")
                        }
                        if (task.subtitleLang.isNotBlank()) {
                            MetaBadge(text = "CC ${task.subtitleLang.uppercase()}")
                        }
                    }
                }
                if (task.status == DownloadStatus.COMPLETED) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More actions",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            if (onPlay != null) {
                                DropdownMenuItem(
                                    text = { Text("Play") },
                                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    onClick = {
                                        menuExpanded = false
                                        onPlay()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Open") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpen()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Share") },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    onShare()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Delete", color = StatusError) },
                                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = StatusError, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                },
                            )
                        }
                    }
                }
            }

            if (task.status.isActive || task.status == DownloadStatus.PAUSED) {
                Spacer(modifier = Modifier.height(12.dp))
                val indeterminate = task.status == DownloadStatus.QUEUED ||
                    task.status == DownloadStatus.ANALYZING ||
                    (task.status == DownloadStatus.DOWNLOADING && task.totalBytes <= 0L && task.progress <= 0f)

                if (indeterminate) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = statusColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { (task.progress / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = statusColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val sizeText = if (task.totalBytes > 0L) {
                        "${Formatters.formatBytes(task.downloadedBytes)} / ${Formatters.formatBytes(task.totalBytes)}"
                    } else {
                        Formatters.formatBytes(task.downloadedBytes)
                    }
                    Text(
                        text = "$sizeText (${task.progress.toInt()}%)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val rightInfo = when (task.status) {
                        DownloadStatus.DOWNLOADING -> buildString {
                            if (task.speedBytesPerSec > 0L) append(Formatters.formatSpeed(task.speedBytesPerSec))
                            if (task.etaSeconds >= 0) {
                                if (isNotEmpty()) append(" · ")
                                append(Formatters.formatEta(task.etaSeconds))
                            }
                        }.ifEmpty { "Connecting…" }
                        DownloadStatus.PROCESSING -> "FFmpeg…"
                        DownloadStatus.PAUSED -> if (task.resumable) "Resumable" else "Restart on resume"
                        else -> task.websiteName
                    }
                    Text(
                        text = rightInfo,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (task.status == DownloadStatus.COMPLETED && task.totalBytes > 0L) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "${Formatters.formatBytes(task.totalBytes)} · ${task.filePath}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!task.errorMessage.isNullOrBlank() && task.status == DownloadStatus.FAILED) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = task.errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = StatusError,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (task.status != DownloadStatus.COMPLETED) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (task.status.canPause) {
                        TextButton(onClick = onPause) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pause")
                        }
                    }
                    if (task.status.canResume) {
                        TextButton(onClick = onResume) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Resume")
                        }
                    }
                    if (task.status.canCancel) {
                        TextButton(onClick = onCancel) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Cancel")
                        }
                    }
                    if (task.status.canRetry) {
                        TextButton(onClick = onRetry) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Retry")
                        }
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.16f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun MetaBadge(text: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

private fun statusAccentColor(status: DownloadStatus): Color = when (status) {
    DownloadStatus.COMPLETED -> StatusSuccess
    DownloadStatus.FAILED -> StatusError
    DownloadStatus.CANCELLED -> Color(0xFF94A3B8)
    DownloadStatus.PAUSED, DownloadStatus.PAUSING -> StatusWarning
    DownloadStatus.PROCESSING -> StatusProcessing
    DownloadStatus.DOWNLOADING, DownloadStatus.ANALYZING, DownloadStatus.QUEUED -> StatusInfo
}
