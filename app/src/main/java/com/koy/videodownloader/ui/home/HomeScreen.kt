package com.koy.videodownloader.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.koy.videodownloader.engine.FeedPreviewState
import com.koy.videodownloader.ui.components.AnalysisSkeletonCard
import com.koy.videodownloader.ui.components.DetectionPipelineStepper
import com.koy.videodownloader.ui.components.ErrorStateCard
import com.koy.videodownloader.ui.components.MediaSelectionSection
import com.koy.videodownloader.ui.components.UnavailableMediaCard
import com.koy.videodownloader.ui.components.YouTubeFeedSkeletonCard
import com.koy.videodownloader.ui.components.YouTubeVideoFeedCard
import com.koy.videodownloader.ui.theme.KoyPrimary
import kotlinx.coroutines.FlowPreview

@OptIn(FlowPreview::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToDownloads: () -> Unit,
    onOpenVideo: (String, Boolean) -> Unit,
    onOpenChannel: (String) -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenYouTubeAccount: () -> Unit = onOpenBrowser,
    onOpenUrlInBrowser: (String) -> Unit = { onOpenBrowser() },
    onImportMediaClick: () -> Unit,
    onDeleteDownload: ((String) -> Unit)? = null,
    homeRetapNonce: Int = 0,
    hideFeedActionIcons: Boolean = false,
    onShowMessage: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val previewState = viewModel.playerController?.feedPreviewState?.collectAsStateWithLifecycle()?.value ?: FeedPreviewState()
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    var searchBarExpanded by remember { mutableStateOf(false) }
    var searchFilter by remember { mutableStateOf("All") }

    LaunchedEffect(Unit) {
        val clipText = runCatching { clipboardManager.getText()?.text }.getOrNull()
        viewModel.onClipboardTextChecked(clipText)
    }

    // When offline is detected, notify the user and jump once to the Downloads tab.
    LaunchedEffect(state.isOffline) {
        if (state.isOffline && viewModel.consumeOfflineAutoRedirect()) {
            onShowMessage("You're offline — showing Downloads")
            onNavigateToDownloads()
        }
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.stopFeedPreview() }
    }

    val listState = rememberLazyListState()

    // Re-tapping Home tab: scroll to top first; tap again at top to reload fresh videos.
    LaunchedEffect(homeRetapNonce) {
        if (homeRetapNonce <= 0) return@LaunchedEffect
        val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= 8
        if (atTop) {
            if (state.activeSearchQuery.isNotBlank()) {
                viewModel.searchYouTube(state.activeSearchQuery)
            } else {
                viewModel.loadCategoryFeed(state.selectedCategory)
            }
            onShowMessage("Refreshing feed…")
        } else {
            listState.animateScrollToItem(0)
        }
    }

    // Infinite scroll: derivedStateOf avoids per-pixel snapshot churn at 120Hz.
    val shouldLoadMore by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 3
        }
    }
    LaunchedEffect(shouldLoadMore, state.hasMoreFeed, state.metadata) {
        if (shouldLoadMore && state.hasMoreFeed && state.metadata == null) {
            viewModel.loadMoreFeed()
        }
    }

    // Pause inline SurfaceView immediately while scrolling so 120Hz scrolling stays silky smooth.
    LaunchedEffect(listState.isScrollInProgress, state.metadata, state.isFeedLoading, state.feedItems.size) {
        if (state.metadata != null || state.isFeedLoading || state.feedItems.isEmpty()) {
            viewModel.stopFeedPreview()
            return@LaunchedEffect
        }
        if (listState.isScrollInProgress) {
            viewModel.pauseFeedPreview()
            return@LaunchedEffect
        }
        delay(1000L)
        val focusedKey = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.key.toString().startsWith("feed_") }?.key?.toString()
        val idx = focusedKey?.removePrefix("feed_")?.substringBefore("_")?.toIntOrNull()
        val targetUrl = idx?.let { state.feedItems.getOrNull(it)?.url }
        if (!targetUrl.isNullOrBlank()) {
            viewModel.requestFeedPreview(targetUrl)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        // PlayTube-style Top Header Bar OR Search Header (Screenshots #1, #2, #5)
        item(key = "yt_top_bar") {
            if (searchBarExpanded || state.urlInput.isNotBlank()) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                focusManager.clearFocus()
                                searchBarExpanded = false
                                viewModel.clearSearchSuggestions()
                                if (state.activeSearchQuery.isBlank() && state.metadata == null) {
                                    viewModel.onClearUrl()
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Close search",
                                tint = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                        OutlinedTextField(
                            value = state.urlInput,
                            onValueChange = viewModel::onUrlChanged,
                            modifier = Modifier.weight(1f).padding(end = 6.dp),
                            placeholder = {
                                Text(
                                    "Search videos, channels, playlists",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingIcon = {
                                if (state.urlInput.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            viewModel.onClearUrl()
                                        },
                                    ) {
                                        Icon(Icons.Rounded.Clear, contentDescription = "Clear")
                                    }
                                } else {
                                    IconButton(
                                        onClick = {
                                            val text = runCatching { clipboardManager.getText()?.text }.getOrNull()
                                            viewModel.onPasteUrl(text)
                                        },
                                    ) {
                                        Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste URL")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(28.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    focusManager.clearFocus()
                                    viewModel.submitSearchOrUrl()
                                },
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.outline,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            ),
                        )
                    }

                    // Search Filter Pills: All (solid red) | Videos | Playlists | Channel
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("All", "Videos", "Playlists", "Channel").forEach { pill ->
                            val selected = searchFilter == pill
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (selected) KoyPrimary else Color.Transparent,
                                border = if (selected) null else BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.75f),
                                ),
                                modifier = Modifier.clickable {
                                    searchFilter = pill
                                    if (state.urlInput.isNotBlank()) {
                                        val suffix = when (pill) {
                                            "Playlists" -> " playlist"
                                            "Channel" -> " channel"
                                            else -> ""
                                        }
                                        viewModel.searchYouTube(state.urlInput.trim() + suffix)
                                    }
                                },
                            ) {
                                Text(
                                    text = pill,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Neon PlayTube-style logo badge
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .background(Color(0xFF101014), CircleShape)
                            .border(
                                width = 1.5.dp,
                                brush = Brush.linearGradient(
                                    listOf(Color(0xFFFF2E63), Color(0xFF6C63FF), Color(0xFF00D2FF)),
                                ),
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "KoyTube",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { searchBarExpanded = true }) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search or paste URL")
                    }
                    IconButton(onClick = onImportMediaClick) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = "Import media")
                    }
                    IconButton(onClick = onOpenBrowser) {
                        Icon(Icons.Rounded.Language, contentDescription = "Koy Browser")
                    }
                    IconButton(onClick = onOpenYouTubeAccount) {
                        Icon(Icons.Outlined.Notifications, contentDescription = "YouTube Account")
                    }
                }
            }
        }

        // Live Real-Time YouTube Search Suggestions (Screenshots #1 & #5)
        if ((searchBarExpanded || state.urlInput.isNotBlank()) && state.searchSuggestions.isNotEmpty() && state.metadata == null) {
            item(key = "search_suggestions") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    state.searchSuggestions.forEach { suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    focusManager.clearFocus()
                                    viewModel.searchYouTube(suggestion)
                                    searchBarExpanded = false
                                }
                                .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (state.urlInput.isBlank()) Icons.Rounded.History else Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = suggestion,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { viewModel.onUrlChanged(suggestion) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NorthEast,
                                    contentDescription = "Fill suggestion",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Auto-detected Clipboard URL Banner
        item(key = "clipboard_banner") {
            AnimatedVisibility(
                visible = state.detectedClipboardUrl != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                state.detectedClipboardUrl?.let { detectedUrl ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = KoyPrimary.copy(alpha = 0.12f),
                        ),
                        border = BorderStroke(1.dp, KoyPrimary.copy(alpha = 0.35f)),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = null, tint = KoyPrimary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Link in clipboard", style = MaterialTheme.typography.labelMedium, color = KoyPrimary)
                                Text(detectedUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TextButton(onClick = { viewModel.onDismissClipboardBanner() }) { Text("Ignore") }
                            TextButton(
                                onClick = {
                                    viewModel.onAcceptClipboardUrl()
                                    viewModel.analyzeUrl()
                                },
                            ) { Text("Open", fontWeight = FontWeight.Bold, color = KoyPrimary) }
                        }
                    }
                }
            }
        }

        // PlayTube Red-Underlined Category Tab Strip (Screenshot #2)
        if (!searchBarExpanded && state.metadata == null) {
            item(key = "category_strip") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        HomeViewModel.FEED_CATEGORIES.forEach { cat ->
                            val selected = state.activeSearchQuery.isBlank() && state.selectedCategory == cat
                            Column(
                                modifier = Modifier
                                    .clickable {
                                        focusManager.clearFocus()
                                        viewModel.loadCategoryFeed(cat)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = if (cat == "Trending") "All" else cat,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onBackground
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .width(if (selected) 28.dp else 0.dp)
                                        .height(2.5.dp)
                                        .background(if (selected) KoyPrimary else Color.Transparent, RoundedCornerShape(2.dp)),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }

        if (state.errorMessage != null) {
            item(key = "error_card") {
                Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    ErrorStateCard(
                        message = state.errorMessage!!,
                        onRetry = if (state.urlInput.isNotBlank()) { { viewModel.submitSearchOrUrl() } } else null,
                        onDismiss = viewModel::onDismissError,
                    )
                }
            }
        }

        if (state.isAnalyzing) {
            item(key = "analyzing_card") {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DetectionPipelineStepper(stage = state.detectionStage)
                    AnalysisSkeletonCard()
                }
            }
        }

        if (!state.isAnalyzing && state.unavailableMetadata != null) {
            item(key = "unavailable_card") {
                Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    UnavailableMediaCard(
                        metadata = state.unavailableMetadata!!,
                        onRetry = if (state.urlInput.isNotBlank()) { { viewModel.analyzeUrl() } } else null,
                        onReset = viewModel::onClearUrl,
                    )
                }
            }
        }

        if (!state.isAnalyzing && state.metadata != null) {
            item(key = "url_selection_panel") {
                val meta = state.metadata!!
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { onOpenVideo(meta.url, false) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Play Now")
                        }
                        if (state.matchingDownloads.isNotEmpty()) {
                            OutlinedButton(
                                onClick = onNavigateToDownloads,
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("${state.matchingDownloads.size}")
                            }
                        }
                    }

                    MediaSelectionSection(
                        metadata = meta,
                        selectedMode = state.selectedMode,
                        enqueuingFormatIds = state.enqueuingFormatIds,
                        existingDownloads = state.matchingDownloads,
                        selectedPlaylistUrls = state.selectedPlaylistUrls,
                        selectedPlaylistQuality = state.selectedPlaylistQuality,
                        selectedSubtitle = state.selectedSubtitle,
                        onModeSelected = viewModel::onModeSelected,
                        onSubtitleSelected = viewModel::onSubtitleSelected,
                        onFormatTap = { fmt -> viewModel.onFormatOneTap(fmt, onShowMessage) },
                        onDeleteDownload = onDeleteDownload,
                        onPlaylistEntryTap = viewModel::onPlaylistEntrySelected,
                        onTogglePlaylistEntry = viewModel::onTogglePlaylistEntry,
                        onSelectAllPlaylist = viewModel::onSelectAllPlaylist,
                        onDeselectAllPlaylist = viewModel::onDeselectAllPlaylist,
                        onPlaylistQualitySelected = viewModel::onPlaylistQualitySelected,
                        onDownloadSelectedPlaylist = { viewModel.onDownloadSelectedPlaylist(onShowMessage) },
                    )
                }
            }
        }

        // Edge-to-edge YouTube Feed with inline muted autoplay
        if (!state.isAnalyzing && state.metadata == null && state.unavailableMetadata == null) {
            if (state.activeSearchQuery.isNotBlank()) {
                item(key = "search_header") {
                    Text(
                        text = "Results for \"${state.activeSearchQuery}\"",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            if (state.isFeedLoading) {
                items(3) {
                    YouTubeFeedSkeletonCard()
                    Spacer(modifier = Modifier.height(6.dp))
                }
            } else if (state.isOffline) {
                item(key = "offline_state") {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 24.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudOff,
                                contentDescription = "Offline",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp),
                            )
                            Text(
                                text = "You're offline",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "No internet connection. Your saved videos and MP3s are ready in Downloads.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (state.activeSearchQuery.isNotBlank()) {
                                            viewModel.searchYouTube(state.activeSearchQuery)
                                        } else {
                                            viewModel.loadCategoryFeed(state.selectedCategory)
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Retry")
                                }
                                Button(
                                    onClick = onNavigateToDownloads,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Downloads")
                                }
                            }
                        }
                    }
                }
            } else if (!state.feedErrorMessage.isNullOrBlank()) {
                item(key = "feed_error") {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ErrorStateCard(
                            message = state.feedErrorMessage!!,
                            onRetry = {
                                if (state.activeSearchQuery.isNotBlank()) {
                                    viewModel.searchYouTube(state.activeSearchQuery)
                                } else {
                                    viewModel.loadCategoryFeed(state.selectedCategory)
                                }
                            },
                        )
                        if (state.selectedCategory == "Subscriptions") {
                            Button(
                                onClick = { onOpenUrlInBrowser("https://m.youtube.com/feed/subscriptions") },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open Subscriptions in Koy Browser")
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = state.feedItems,
                    key = { idx, item -> "feed_${idx}_${item.url}" },
                    contentType = { _, _ -> "video_card" },
                ) { _, feedItem ->
                    val isPreview = previewState.activeUrl == feedItem.url
                    YouTubeVideoFeedCard(
                        item = feedItem,
                        onPlayClick = { onOpenVideo(feedItem.url, false) },
                        onDownloadClick = { onOpenVideo(feedItem.url, true) },
                        onChannelClick = if (feedItem.channelUrl.isNotBlank()) {
                            { onOpenChannel(feedItem.channelUrl) }
                        } else null,
                        onLikeClick = if (hideFeedActionIcons) null else { { onOpenUrlInBrowser(feedItem.url) } },
                        onCommentClick = if (hideFeedActionIcons) null else { { onOpenUrlInBrowser(feedItem.url) } },
                        previewPlayer = if (isPreview) viewModel.playerController?.previewExoPlayer else null,
                        isPreviewActive = isPreview,
                        isPreviewMuted = previewState.isMuted,
                        previewHasSubtitles = previewState.hasSubtitles,
                        onTogglePreviewMute = { viewModel.playerController?.togglePreviewMute() },
                    )
                }
                if (state.isLoadingMoreFeed) {
                    item(key = "feed_loading_more") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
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

        item(key = "home_bottom_spacer") { Spacer(modifier = Modifier.height(14.dp)) }
    }
}
