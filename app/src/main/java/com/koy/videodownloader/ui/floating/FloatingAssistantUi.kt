package com.koy.videodownloader.ui.floating

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.domain.model.DetectionStage
import com.koy.videodownloader.domain.model.DownloadMode
import com.koy.videodownloader.domain.model.MediaFormatOption
import com.koy.videodownloader.domain.model.SubtitleOption
import com.koy.videodownloader.domain.model.ThemeMode
import com.koy.videodownloader.domain.model.VideoMetadata
import com.koy.videodownloader.engine.FloatingAssistantState
import com.koy.videodownloader.engine.PlaylistFormatSelector
import com.koy.videodownloader.ui.components.DetectionPipelineStepper
import com.koy.videodownloader.ui.components.DetectionStateBadge
import com.koy.videodownloader.ui.components.KoyLogo
import com.koy.videodownloader.ui.components.SourceBadge
import com.koy.videodownloader.ui.components.UnavailableMediaCard
import com.koy.videodownloader.ui.theme.KoyPrimary
import com.koy.videodownloader.ui.theme.KoySecondary
import com.koy.videodownloader.ui.theme.KoyVideoDownloaderTheme
import com.koy.videodownloader.ui.theme.StatusError
import com.koy.videodownloader.utils.Formatters
import com.koy.videodownloader.utils.MediaUrlDetector

@Composable
fun FloatingAssistantOverlay(
    state: FloatingAssistantState,
    downloads: List<DownloadEntity>,
    themeMode: ThemeMode,
    onDragBy: (Float, Float) -> Unit,
    onExpand: () -> Unit,
    onMinimize: () -> Unit,
    onCloseOverlay: () -> Unit,
    onOpenFullApp: () -> Unit,
    onOpenInBrowser: (String) -> Unit = {},
    onUrlChanged: (String) -> Unit,
    onImportUrl: (String?) -> Unit,
    onAnalyze: () -> Unit,
    onRefreshApp: () -> Unit = {},
    onSelectDetectedItem: (VideoMetadata) -> Unit,
    onSelectMode: (DownloadMode) -> Unit,
    onSelectSubtitle: (SubtitleOption?) -> Unit = {},
    onFormatTap: (VideoMetadata, MediaFormatOption) -> Unit,
    onTogglePlaylistEntry: (String) -> Unit,
    onSelectAllPlaylist: () -> Unit,
    onDeselectAllPlaylist: () -> Unit,
    onPlaylistQualityChanged: (String) -> Unit,
    onDownloadSelectedPlaylist: () -> Unit,
    onClearError: () -> Unit,
) {
    val activeCount = downloads.count { it.status.isActive }

    KoyVideoDownloaderTheme(themeMode = themeMode) {
        if (!state.isExpanded) {
            FloatingBubble(
                activeCount = activeCount,
                isAnalyzing = state.isAnalyzing,
                onDragBy = onDragBy,
                onClick = onExpand,
            )
        } else {
            FloatingAssistantPanel(
                state = state,
                activeDownloads = downloads.filter { it.status.isActive },
                onDragBy = onDragBy,
                onMinimize = onMinimize,
                onCloseOverlay = onCloseOverlay,
                onOpenFullApp = onOpenFullApp,
                onOpenInBrowser = onOpenInBrowser,
                onUrlChanged = onUrlChanged,
                onImportUrl = onImportUrl,
                onAnalyze = onAnalyze,
                onRefreshApp = onRefreshApp,
                onSelectDetectedItem = onSelectDetectedItem,
                onSelectMode = onSelectMode,
                onSelectSubtitle = onSelectSubtitle,
                onFormatTap = onFormatTap,
                onTogglePlaylistEntry = onTogglePlaylistEntry,
                onSelectAllPlaylist = onSelectAllPlaylist,
                onDeselectAllPlaylist = onDeselectAllPlaylist,
                onPlaylistQualityChanged = onPlaylistQualityChanged,
                onDownloadSelectedPlaylist = onDownloadSelectedPlaylist,
                onClearError = onClearError,
            )
        }
    }
}

@Composable
private fun FloatingBubble(
    activeCount: Int,
    isAnalyzing: Boolean,
    onDragBy: (Float, Float) -> Unit,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .padding(6.dp)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDragBy(dragAmount.x, dragAmount.y)
                }
            },
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .shadow(10.dp, CircleShape)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(KoyPrimary, KoySecondary)))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (isAnalyzing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.5.dp,
                    color = Color.White,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = "Open Koy Assistant",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        if (activeCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFEF4444)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = activeCount.coerceAtMost(9).toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun FloatingAssistantPanel(
    state: FloatingAssistantState,
    activeDownloads: List<DownloadEntity>,
    onDragBy: (Float, Float) -> Unit,
    onMinimize: () -> Unit,
    onCloseOverlay: () -> Unit,
    onOpenFullApp: () -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onUrlChanged: (String) -> Unit,
    onImportUrl: (String?) -> Unit,
    onAnalyze: () -> Unit,
    onRefreshApp: () -> Unit,
    onSelectDetectedItem: (VideoMetadata) -> Unit,
    onSelectMode: (DownloadMode) -> Unit,
    onSelectSubtitle: (SubtitleOption?) -> Unit,
    onFormatTap: (VideoMetadata, MediaFormatOption) -> Unit,
    onTogglePlaylistEntry: (String) -> Unit,
    onSelectAllPlaylist: () -> Unit,
    onDeselectAllPlaylist: () -> Unit,
    onPlaylistQualityChanged: (String) -> Unit,
    onDownloadSelectedPlaylist: () -> Unit,
    onClearError: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var qualityMenuOpen by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .shadow(14.dp, RoundedCornerShape(22.dp)),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Draggable Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onDragBy(dragAmount.x, dragAmount.y)
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KoyLogo(size = 28.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Koy Floating Detector",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Detect · Check Auth · Formats · MP4/MP3",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                IconButton(onClick = onRefreshApp, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh source", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onOpenFullApp, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open full app", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onMinimize, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Minimize, contentDescription = "Minimize", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onCloseOverlay, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close overlay", modifier = Modifier.size(18.dp))
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Source App + Detection State Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val sourceLabel = if (state.foregroundApp.appLabel.isNotBlank() && state.urlInput.isBlank()) {
                        state.foregroundApp.appLabel
                    } else null
                    SourceBadge(
                        source = state.detectedSource,
                        labelOverride = sourceLabel,
                    )
                    DetectionStateBadge(state = state.detectionState)
                }

                // URL Input + Paste + Analyze
                OutlinedTextField(
                    value = state.urlInput,
                    onValueChange = onUrlChanged,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Paste video, HLS, DASH, or playlist URL…") },
                    shape = RoundedCornerShape(12.dp),
                    textStyle = MaterialTheme.typography.bodyMedium,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val clip = runCatching { clipboard.getText()?.text }.getOrNull()
                            onImportUrl(clip)
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(38.dp),
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clipboard", style = MaterialTheme.typography.labelMedium)
                    }
                    Button(
                        onClick = onAnalyze,
                        enabled = !state.isAnalyzing && state.urlInput.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp),
                    ) {
                        if (state.isAnalyzing) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.White)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Analyzing…", style = MaterialTheme.typography.labelMedium)
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Analyze", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                // Live detected URL kind hint
                if (state.urlInput.isNotBlank()) {
                    val kind = MediaUrlDetector.classifyUrl(state.urlInput)
                    if (kind != com.koy.videodownloader.utils.DetectedUrlKind.INVALID) {
                        Text(
                            text = "Detected: ${MediaUrlDetector.friendlyLabel(kind)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                // Pipeline Stepper while analyzing (Detect -> Auth -> Formats)
                if (state.isAnalyzing) {
                    DetectionPipelineStepper(stage = state.detectionStage)
                }

                // NO Branch: Clear explanation when media cannot be downloaded
                if (!state.isAnalyzing && state.detectionStage == DetectionStage.UNAVAILABLE && state.inspectionResult != null) {
                    UnavailableMediaCard(
                        metadata = state.inspectionResult,
                        onRetry = if (state.urlInput.startsWith("http")) onAnalyze else null,
                        onReset = onClearError,
                        onOpenInBrowser = if (state.inspectionResult.url.startsWith("http")) {
                            { onOpenInBrowser(state.inspectionResult.url) }
                        } else null,
                    )
                }

                // Error / Status Banner
                AnimatedVisibility(visible = !state.errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StatusError.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = state.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.labelMedium,
                                color = StatusError,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onClearError, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }

                if (!state.statusMessage.isNullOrBlank()) {
                    Text(
                        text = state.statusMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                // Recent Detected Media Chips
                if (state.detectedItems.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.detectedItems.forEach { item ->
                            FilterChip(
                                selected = state.activeMetadata?.url == item.url,
                                onClick = { onSelectDetectedItem(item) },
                                label = {
                                    Text(
                                        text = item.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }

                // Active Metadata Card + Quality Buttons
                state.activeMetadata?.let { meta ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // Cover + Duration (min) + Size (MB) + Title
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(124.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (meta.thumbnailUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = meta.thumbnailUrl,
                                        contentDescription = meta.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.matchParentSize(),
                                    )
                                } else {
                                    Icon(
                                        Icons.Rounded.Videocam,
                                        contentDescription = null,
                                        modifier = Modifier.size(36.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (meta.websiteName.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color.Black.copy(alpha = 0.65f),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(6.dp),
                                    ) {
                                        Text(
                                            text = listOf(meta.websiteName, meta.streamType)
                                                .filter { it.isNotBlank() }
                                                .joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                if (meta.durationSeconds > 0L) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color.Black.copy(alpha = 0.72f),
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(6.dp),
                                    ) {
                                        Text(
                                            text = Formatters.formatDuration(meta.durationSeconds),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }

                            Text(
                                text = meta.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )

                            val primaryFormat = meta.formats.firstOrNull {
                                if (state.selectedMode == DownloadMode.AUDIO) it.isAudioOnly else !it.isAudioOnly
                            } ?: meta.formats.firstOrNull()
                            val primarySize = primaryFormat?.fileSizeBytes?.takeIf { it > 0L }?.let {
                                val s = Formatters.formatBytes(it)
                                if (primaryFormat.isEstimatedSize) "~$s" else s
                            }
                            val metaSummary = listOfNotNull(
                                meta.durationSeconds.takeIf { it > 0L }?.let { Formatters.formatDuration(it) },
                                primarySize,
                                meta.uploader.takeIf { it.isNotBlank() },
                            ).joinToString(" · ")
                            if (metaSummary.isNotBlank()) {
                                Text(
                                    text = metaSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            // Segmented Video / Audio Toggle
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    val isVideo = state.selectedMode == DownloadMode.VIDEO
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = if (isVideo) KoyPrimary else Color.Transparent,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(20.dp))
                                            .clickable { onSelectMode(DownloadMode.VIDEO) },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Videocam,
                                                contentDescription = null,
                                                tint = if (isVideo) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Video",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (isVideo) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = if (!isVideo) KoyPrimary else Color.Transparent,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(20.dp))
                                            .clickable { onSelectMode(DownloadMode.AUDIO) },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MusicNote,
                                                contentDescription = null,
                                                tint = if (!isVideo) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Audio",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (!isVideo) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }

                            if (state.selectedMode == DownloadMode.VIDEO && meta.subtitles.isNotEmpty()) {
                                val quickSubs = meta.subtitles.take(4)
                                val extraSubs = meta.subtitles.drop(4)
                                var subMenuOpen by remember(meta.url) { mutableStateOf(false) }
                                Text(
                                    text = "Subtitles / CC",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    FilterChip(
                                        selected = state.selectedSubtitle == null,
                                        onClick = { onSelectSubtitle(null) },
                                        label = { Text("Off", style = MaterialTheme.typography.labelSmall) },
                                    )
                                    quickSubs.forEach { sub ->
                                        val label = if (sub.isAuto) "${sub.label} (Auto)" else sub.label
                                        FilterChip(
                                            selected = state.selectedSubtitle?.code == sub.code &&
                                                state.selectedSubtitle.isAuto == sub.isAuto,
                                            onClick = { onSelectSubtitle(sub) },
                                            label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                                        )
                                    }
                                    if (extraSubs.isNotEmpty()) {
                                        val inExtra = extraSubs.firstOrNull {
                                            it.code == state.selectedSubtitle?.code &&
                                                it.isAuto == state.selectedSubtitle.isAuto
                                        }
                                        Box {
                                            FilterChip(
                                                selected = inExtra != null,
                                                onClick = { subMenuOpen = true },
                                                label = {
                                                    Text(
                                                        text = inExtra?.label ?: "More (${extraSubs.size})",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        maxLines = 1,
                                                    )
                                                },
                                            )
                                            DropdownMenu(
                                                expanded = subMenuOpen,
                                                onDismissRequest = { subMenuOpen = false },
                                            ) {
                                                extraSubs.forEach { sub ->
                                                    val label = if (sub.isAuto) "${sub.label} (Auto)" else sub.label
                                                    DropdownMenuItem(
                                                        text = { Text(label) },
                                                        onClick = {
                                                            onSelectSubtitle(sub)
                                                            subMenuOpen = false
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            val formatList = meta.formats.filter {
                                if (state.selectedMode == DownloadMode.AUDIO) it.isAudioOnly else !it.isAudioOnly
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                formatList.forEach { fmt ->
                                    val sizeLabel = fmt.fileSizeBytes?.takeIf { it > 0L }?.let {
                                        val s = Formatters.formatBytes(it)
                                        if (fmt.isEstimatedSize) "~$s" else s
                                    } ?: "Auto"
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surface)
                                            .clickable(enabled = fmt.id !in state.enqueuingFormatIds) {
                                                onFormatTap(meta, fmt)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = fmt.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            val metaSub = listOfNotNull(
                                                fmt.ext.uppercase(),
                                                if (fmt.isAudioOnly) fmt.acodec else fmt.vcodec,
                                                fmt.streamProtocol.takeIf { it.isNotBlank() },
                                            ).joinToString(" · ")
                                            Text(
                                                text = metaSub,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Text(
                                            text = sizeLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = "Download",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Compact Playlist Selector inside Floating Panel
                    if (meta.isPlaylist && meta.playlistEntries.size > 1) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Playlist (${state.selectedPlaylistUrls.size}/${meta.playlistEntries.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                            Row {
                                TextButton(onClick = onSelectAllPlaylist) { Text("All", style = MaterialTheme.typography.labelSmall) }
                                TextButton(onClick = onDeselectAllPlaylist) { Text("None", style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                        Box {
                            OutlinedButton(
                                onClick = { qualityMenuOpen = true },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Target Quality: ${state.selectedPlaylistQuality}", style = MaterialTheme.typography.labelMedium)
                            }
                            DropdownMenu(expanded = qualityMenuOpen, onDismissRequest = { qualityMenuOpen = false }) {
                                val choices = if (state.selectedMode == DownloadMode.AUDIO) {
                                    PlaylistFormatSelector.AUDIO_QUALITY_CHOICES
                                } else {
                                    PlaylistFormatSelector.VIDEO_QUALITY_CHOICES
                                }
                                choices.forEach { q ->
                                    DropdownMenuItem(
                                        text = { Text(q) },
                                        onClick = {
                                            onPlaylistQualityChanged(q)
                                            qualityMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }
                        meta.playlistEntries.take(20).forEach { entry ->
                            val checked = entry.url in state.selectedPlaylistUrls
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onTogglePlaylistEntry(entry.url) }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { onTogglePlaylistEntry(entry.url) },
                                )
                                Text(
                                    text = "${entry.index}. ${entry.title}",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        Button(
                            onClick = onDownloadSelectedPlaylist,
                            enabled = state.selectedPlaylistUrls.isNotEmpty() && !state.isQueueingPlaylist,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Download Selected (${state.selectedPlaylistUrls.size})")
                        }
                    }
                }

                // Active Downloads Live Status Strip
                if (activeDownloads.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    Text(
                        text = "Active Downloads (${activeDownloads.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    activeDownloads.take(3).forEach { task ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = task.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${task.progress.toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (task.progress / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                            )
                        }
                    }
                }
            }
        }
    }
}
