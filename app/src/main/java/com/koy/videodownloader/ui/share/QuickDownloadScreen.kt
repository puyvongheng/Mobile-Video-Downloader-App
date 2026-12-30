package com.koy.videodownloader.ui.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.koy.videodownloader.ui.components.AnalysisSkeletonCard
import com.koy.videodownloader.ui.components.DetectionPipelineStepper
import com.koy.videodownloader.ui.components.ErrorStateCard
import com.koy.videodownloader.ui.components.MediaSelectionSection
import com.koy.videodownloader.ui.components.UnavailableMediaCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickDownloadScreen(
    viewModel: QuickDownloadViewModel,
    onBack: () -> Unit,
    onOpenHome: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenInBrowser: (String) -> Unit = {},
    onShowMessage: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = "Quick Download",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (state.sourceUrl.isNotBlank()) {
                        Text(
                            text = state.sourceUrl,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = onOpenDownloads) {
                    Icon(Icons.Rounded.Download, contentDescription = "Downloads")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
            ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (state.isAnalyzing) {
                DetectionPipelineStepper(stage = state.detectionStage)
                AnalysisSkeletonCard()
            } else if (state.unavailableMetadata != null && state.metadata == null) {
                UnavailableMediaCard(
                    metadata = state.unavailableMetadata!!,
                    onRetry = if (state.sourceUrl.startsWith("http")) {
                        { viewModel.retry() }
                    } else null,
                    onReset = onOpenHome,
                    onOpenInBrowser = if (state.unavailableMetadata!!.url.startsWith("http")) {
                        { onOpenInBrowser(state.unavailableMetadata!!.url) }
                    } else null,
                )
            } else if (state.errorMessage != null && state.metadata == null) {
                ErrorStateCard(
                    message = state.errorMessage!!,
                    onRetry = if (state.sourceUrl.startsWith("http")) {
                        { viewModel.retry() }
                    } else null,
                )
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = "Could not load this shared link",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = onOpenHome) {
                                Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open Home")
                            }
                            if (state.sourceUrl.startsWith("http")) {
                                Button(onClick = { viewModel.retry() }) {
                                    Text("Try Again")
                                }
                            }
                        }
                    }
                }
            } else if (state.metadata != null) {
                MediaSelectionSection(
                    metadata = state.metadata!!,
                    selectedMode = state.selectedMode,
                    enqueuingFormatIds = state.enqueuingFormatIds,
                    existingDownloads = state.matchingDownloads,
                    selectedPlaylistUrls = state.selectedPlaylistUrls,
                    selectedPlaylistQuality = state.selectedPlaylistQuality,
                    selectedSubtitle = state.selectedSubtitle,
                    onModeSelected = viewModel::onModeSelected,
                    onSubtitleSelected = viewModel::onSubtitleSelected,
                    onFormatTap = { fmt ->
                        viewModel.onFormatOneTap(format = fmt, onMessage = onShowMessage)
                    },
                    onPlaylistEntryTap = viewModel::onPlaylistEntrySelected,
                    onTogglePlaylistEntry = viewModel::onTogglePlaylistEntry,
                    onSelectAllPlaylist = viewModel::onSelectAllPlaylist,
                    onDeselectAllPlaylist = viewModel::onDeselectAllPlaylist,
                    onPlaylistQualitySelected = viewModel::onPlaylistQualitySelected,
                    onDownloadSelectedPlaylist = { viewModel.onDownloadSelectedPlaylist(onShowMessage) },
                )

                if (state.matchingDownloads.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onOpenDownloads,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("View All Downloads (${state.matchingDownloads.size})")
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
