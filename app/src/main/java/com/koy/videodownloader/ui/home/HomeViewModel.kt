package com.koy.videodownloader.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.data.preferences.HomeFeedCache
import com.koy.videodownloader.data.preferences.SettingsDataStore
import com.koy.videodownloader.data.repository.DownloadRepository
import com.koy.videodownloader.domain.model.DetectionStage
import com.koy.videodownloader.domain.model.DownloadMode
import com.koy.videodownloader.domain.model.FeedAutoplayMode
import com.koy.videodownloader.domain.model.MediaFormatOption
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.domain.model.PlaylistEntry
import com.koy.videodownloader.domain.model.PreviewStreamResponse
import com.koy.videodownloader.domain.model.SubtitleOption
import com.koy.videodownloader.domain.model.VideoMetadata
import com.koy.videodownloader.domain.model.YouTubeFeedItem
import com.koy.videodownloader.engine.DownloadCoordinator
import com.koy.videodownloader.engine.KoyPlayerController
import com.koy.videodownloader.engine.PythonEngine
import com.koy.videodownloader.security.EncryptedCookieStore
import com.koy.videodownloader.utils.NetworkMonitor
import com.koy.videodownloader.utils.UrlValidator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val urlInput: String = "",
    val detectedClipboardUrl: String? = null,
    val selectedCategory: String = "Trending",
    val isFeedLoading: Boolean = false,
    val isLoadingMoreFeed: Boolean = false,
    val hasMoreFeed: Boolean = true,
    val feedNextOffset: Int = 0,
    val feedErrorMessage: String? = null,
    val isOffline: Boolean = false,
    val feedItems: List<YouTubeFeedItem> = emptyList(),
    val activeSearchQuery: String = "",
    val searchSuggestions: List<String> = emptyList(),
    val isAnalyzing: Boolean = false,
    val detectionStage: DetectionStage = DetectionStage.IDLE,
    val enqueuingFormatIds: Set<String> = emptySet(),
    val errorMessage: String? = null,
    val metadata: VideoMetadata? = null,
    val unavailableMetadata: VideoMetadata? = null,
    val selectedMode: DownloadMode = DownloadMode.VIDEO,
    val selectedSubtitle: SubtitleOption? = null,
    val selectedPlaylistUrls: Set<String> = emptySet(),
    val selectedPlaylistQuality: String = "Best Available",
    val matchingDownloads: List<DownloadEntity> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val pythonEngine: PythonEngine,
    private val repository: DownloadRepository,
    private val coordinator: DownloadCoordinator,
    val settingsDataStore: SettingsDataStore,
    val playerController: KoyPlayerController? = null,
    private val networkMonitor: NetworkMonitor? = null,
    private val cookieStore: EncryptedCookieStore? = null,
    private val homeFeedCache: HomeFeedCache? = null,
) : ViewModel() {

    companion object {
        val FEED_CATEGORIES = listOf(
            "Trending",
            "Subscriptions",
            "Khmer Music",
            "Music",
            "Gaming",
            "Movies",
            "Tech",
            "Education",
            "Podcasts",
        )
    }

    private val _baseState = MutableStateFlow(HomeUiState())
    private val activeUrlFlow = MutableStateFlow("")
    private var feedJob: Job? = null
    private var previewJob: Job? = null
    private var suggestionsJob: Job? = null
    private val previewCache = mutableMapOf<String, PreviewStreamResponse>()

    fun requestFeedPreview(videoUrl: String) {
        val pc = playerController ?: return
        if (videoUrl.isBlank()) return
        if (pc.feedPreviewState.value.activeUrl == videoUrl) return
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            val mode = settingsDataStore.getSnapshot().feedAutoplayMode
            val allowed = when (mode) {
                FeedAutoplayMode.OFF -> false
                FeedAutoplayMode.ALWAYS -> true
                FeedAutoplayMode.WIFI_ONLY -> networkMonitor?.isOnWifiOrUnmetered() ?: true
            }
            if (!allowed) {
                pc.stopFeedPreview()
                return@launch
            }
            val cached = previewCache[videoUrl]
            if (cached != null && cached.success && cached.videoUrl.isNotBlank()) {
                pc.startFeedPreview(videoUrl, cached.videoUrl, cached.hasSubtitles)
                return@launch
            }
            pythonEngine.getPreviewStream(videoUrl).onSuccess { resp ->
                if (previewCache.size >= 40) previewCache.clear()
                previewCache[videoUrl] = resp
                if (resp.success && resp.videoUrl.isNotBlank()) {
                    pc.startFeedPreview(videoUrl, resp.videoUrl, resp.hasSubtitles)
                }
            }
        }
    }

    fun pauseFeedPreview() {
        previewJob?.cancel()
        playerController?.pauseFeedPreview()
    }

    fun stopFeedPreview() {
        previewJob?.cancel()
        playerController?.stopFeedPreview()
    }

    val uiState: StateFlow<HomeUiState> = combine(
        _baseState,
        activeUrlFlow.flatMapLatest { url ->
            if (url.isBlank()) flowOf(emptyList()) else repository.observeByUrl(url)
        },
    ) { base, downloads ->
        base.copy(matchingDownloads = downloads)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    private var lastIgnoredClipboardUrl: String? = null
    private var offlineAutoRedirected: Boolean = false

    fun consumeOfflineAutoRedirect(): Boolean {
        if (offlineAutoRedirected) return false
        offlineAutoRedirected = true
        return true
    }

    private fun isOfflineError(message: String?): Boolean {
        if (networkMonitor != null && !networkMonitor.isConnected()) return true
        val low = message?.lowercase().orEmpty()
        return low.contains("no address associated with hostname") ||
            low.contains("temporary failure in name resolution") ||
            low.contains("failed to establish a new connection") ||
            low.contains("network is unreachable") ||
            low.contains("unable to resolve host") ||
            low.contains("unknownhost") ||
            low.contains("errno 7") ||
            low.contains("errno 101") ||
            low.contains("transporterror")
    }

    init {
        loadCategoryFeed("Trending")
    }

    fun onUrlChanged(value: String) {
        _baseState.update { it.copy(urlInput = value, errorMessage = null) }
        suggestionsJob?.cancel()
        val trimmed = value.trim()
        if (trimmed.isEmpty() || UrlValidator.extractFirstUrl(trimmed) != null) {
            _baseState.update { it.copy(searchSuggestions = emptyList()) }
            return
        }
        suggestionsJob = viewModelScope.launch {
            delay(120L)
            val items = fetchFastSearchSuggestions(trimmed)
                .ifEmpty { pythonEngine.getSearchSuggestions(trimmed) }
            if (_baseState.value.urlInput.trim() == trimmed) {
                _baseState.update { it.copy(searchSuggestions = items) }
            }
        }
    }

    private suspend fun fetchFastSearchSuggestions(query: String, maxItems: Int = 8): List<String> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val encoded = java.net.URLEncoder.encode(query, Charsets.UTF_8.name())
                val endpoint = "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=km&gl=KH&q=$encoded"
                val conn = (java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 2000
                    readTimeout = 2000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android 14; Mobile) AppleWebKit/537.36")
                }
                try {
                    if (conn.responseCode != 200) return@runCatching emptyList()
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val arr = org.json.JSONArray(body)
                    if (arr.length() < 2) return@runCatching emptyList()
                    val list = arr.optJSONArray(1) ?: return@runCatching emptyList()
                    buildList {
                        for (i in 0 until minOf(list.length(), maxItems)) {
                            val item = list.optString(i).trim()
                            if (item.isNotEmpty()) add(item)
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            }.getOrDefault(emptyList())
        }

    fun clearSearchSuggestions() {
        suggestionsJob?.cancel()
        _baseState.update { it.copy(searchSuggestions = emptyList()) }
    }

    fun onClearUrl() {
        suggestionsJob?.cancel()
        activeUrlFlow.value = ""
        _baseState.update {
            it.copy(
                urlInput = "",
                activeSearchQuery = "",
                searchSuggestions = emptyList(),
                metadata = null,
                unavailableMetadata = null,
                selectedSubtitle = null,
                detectionStage = DetectionStage.IDLE,
                enqueuingFormatIds = emptySet(),
                errorMessage = null,
            )
        }
        if (_baseState.value.feedItems.isEmpty()) {
            loadCategoryFeed(_baseState.value.selectedCategory)
        }
    }

    fun onClipboardTextChecked(rawText: String?) {
        val extracted = UrlValidator.extractFirstUrl(rawText) ?: return
        val current = _baseState.value
        if (extracted == current.urlInput || extracted == lastIgnoredClipboardUrl) return
        _baseState.update { it.copy(detectedClipboardUrl = extracted) }
    }

    fun onAcceptClipboardUrl() {
        val detected = _baseState.value.detectedClipboardUrl ?: return
        _baseState.update {
            it.copy(
                urlInput = detected,
                detectedClipboardUrl = null,
                errorMessage = null,
            )
        }
    }

    fun onDismissClipboardBanner() {
        lastIgnoredClipboardUrl = _baseState.value.detectedClipboardUrl
        _baseState.update { it.copy(detectedClipboardUrl = null) }
    }

    fun onPasteUrl(rawText: String?) {
        val extracted = UrlValidator.extractFirstUrl(rawText) ?: UrlValidator.sanitize(rawText)
        if (extracted.isBlank()) {
            _baseState.update { it.copy(errorMessage = "Clipboard does not contain a URL.") }
            return
        }
        _baseState.update {
            it.copy(
                urlInput = extracted,
                detectedClipboardUrl = null,
                errorMessage = null,
            )
        }
        if (UrlValidator.validateWithReason(extracted) == null) {
            analyzeUrl(extracted)
        }
    }

    fun onDismissError() {
        _baseState.update { it.copy(errorMessage = null) }
    }

    fun submitSearchOrUrl(overrideInput: String? = null) {
        val raw = (overrideInput ?: _baseState.value.urlInput).trim()
        if (raw.isBlank()) {
            loadCategoryFeed(_baseState.value.selectedCategory)
            return
        }
        val maybeUrl = UrlValidator.extractFirstUrl(raw)
        if (maybeUrl != null && UrlValidator.validateWithReason(maybeUrl) == null) {
            analyzeUrl(maybeUrl)
        } else {
            searchYouTube(raw)
        }
    }

    fun loadCategoryFeed(category: String) {
        feedJob?.cancel()
        val cached = homeFeedCache?.get(category).orEmpty()
        if (networkMonitor != null && !networkMonitor.isConnected()) {
            _baseState.update {
                it.copy(
                    selectedCategory = category,
                    activeSearchQuery = "",
                    isFeedLoading = false,
                    isLoadingMoreFeed = false,
                    isOffline = true,
                    feedItems = cached,
                    feedErrorMessage = "No internet connection.",
                    metadata = null,
                    unavailableMetadata = null,
                )
            }
            return
        }
        // Instant stale-while-revalidate: show cached videos immediately in <50ms,
        // then refresh fresh videos silently in the background.
        _baseState.update {
            it.copy(
                selectedCategory = category,
                activeSearchQuery = "",
                isFeedLoading = cached.isEmpty(),
                isLoadingMoreFeed = false,
                hasMoreFeed = true,
                feedNextOffset = 0,
                feedItems = cached.ifEmpty { it.feedItems },
                feedErrorMessage = null,
                isOffline = false,
                metadata = null,
                unavailableMetadata = null,
            )
        }
        feedJob = viewModelScope.launch {
            val tempCookie = cookieStore?.exportDomainScopedTempFile(
                MediaSourceType.YOUTUBE,
                "https://www.youtube.com/",
            )
            try {
                pythonEngine.fetchYouTubeFeed(
                    category = category,
                    maxResults = 16,
                    offset = 0,
                    cookieFilePath = tempCookie?.absolutePath,
                ).fold(
                    onSuccess = { resp ->
                        offlineAutoRedirected = false
                        if (resp.items.isNotEmpty()) {
                            homeFeedCache?.put(category, resp.items)
                        }
                        _baseState.update {
                            it.copy(
                                isFeedLoading = false,
                                isOffline = false,
                                feedItems = resp.items.ifEmpty { it.feedItems },
                                feedNextOffset = resp.nextOffset,
                                hasMoreFeed = resp.hasMore,
                                feedErrorMessage = null,
                            )
                        }
                    },
                    onFailure = { exc ->
                        val offline = isOfflineError(exc.message)
                        _baseState.update {
                            it.copy(
                                isFeedLoading = false,
                                isOffline = offline,
                                feedErrorMessage = if (cached.isNotEmpty() && !offline) {
                                    null
                                } else if (offline) {
                                    "No internet connection."
                                } else {
                                    exc.message ?: "Unable to fetch live feed."
                                },
                            )
                        }
                    },
                )
            } finally {
                tempCookie?.delete()
            }
        }
    }

    fun searchYouTube(query: String) {
        val cleaned = query.trim()
        if (cleaned.isBlank()) return
        suggestionsJob?.cancel()
        feedJob?.cancel()
        if (networkMonitor != null && !networkMonitor.isConnected()) {
            _baseState.update {
                it.copy(
                    urlInput = cleaned,
                    activeSearchQuery = cleaned,
                    searchSuggestions = emptyList(),
                    isFeedLoading = false,
                    isLoadingMoreFeed = false,
                    isOffline = true,
                    feedErrorMessage = "No internet connection.",
                    metadata = null,
                    unavailableMetadata = null,
                    errorMessage = null,
                )
            }
            return
        }
        _baseState.update {
            it.copy(
                urlInput = cleaned,
                activeSearchQuery = cleaned,
                searchSuggestions = emptyList(),
                isFeedLoading = true,
                isLoadingMoreFeed = false,
                hasMoreFeed = true,
                feedNextOffset = 0,
                feedErrorMessage = null,
                isOffline = false,
                metadata = null,
                unavailableMetadata = null,
                errorMessage = null,
            )
        }
        feedJob = viewModelScope.launch {
            pythonEngine.searchYouTube(cleaned, maxResults = 16, offset = 0).fold(
                onSuccess = { resp ->
                    offlineAutoRedirected = false
                    _baseState.update {
                        it.copy(
                            isFeedLoading = false,
                            isOffline = false,
                            feedItems = resp.items,
                            feedNextOffset = resp.nextOffset,
                            hasMoreFeed = resp.hasMore,
                            feedErrorMessage = null,
                        )
                    }
                },
                onFailure = { exc ->
                    val offline = isOfflineError(exc.message)
                    _baseState.update {
                        it.copy(
                            isFeedLoading = false,
                            isOffline = offline,
                            feedErrorMessage = if (offline) {
                                "No internet connection."
                            } else {
                                exc.message ?: "Search failed."
                            },
                        )
                    }
                },
            )
        }
    }

    fun loadMoreFeed() {
        val current = _baseState.value
        if (current.isFeedLoading || current.isLoadingMoreFeed || !current.hasMoreFeed || current.metadata != null || current.feedItems.size >= 100) {
            return
        }
        _baseState.update { it.copy(isLoadingMoreFeed = true) }
        feedJob = viewModelScope.launch {
            val result = if (current.activeSearchQuery.isNotBlank()) {
                pythonEngine.searchYouTube(current.activeSearchQuery, maxResults = 16, offset = current.feedNextOffset)
            } else {
                val tempCookie = cookieStore?.exportDomainScopedTempFile(
                    MediaSourceType.YOUTUBE,
                    "https://www.youtube.com/",
                )
                try {
                    pythonEngine.fetchYouTubeFeed(
                        category = current.selectedCategory,
                        maxResults = 16,
                        offset = current.feedNextOffset,
                        cookieFilePath = tempCookie?.absolutePath,
                    )
                } finally {
                    tempCookie?.delete()
                }
            }
            result.fold(
                onSuccess = { resp ->
                    val existing = current.feedItems.map { it.url }.toSet()
                    val fresh = resp.items.filterNot { it.url in existing }
                    _baseState.update {
                        it.copy(
                            isLoadingMoreFeed = false,
                            feedItems = it.feedItems + fresh,
                            feedNextOffset = resp.nextOffset,
                            hasMoreFeed = resp.hasMore && fresh.isNotEmpty(),
                        )
                    }
                },
                onFailure = {
                    _baseState.update { it.copy(isLoadingMoreFeed = false, hasMoreFeed = false) }
                },
            )
        }
    }

    fun analyzeUrl(overrideUrl: String? = null) {
        val rawInput = overrideUrl ?: _baseState.value.urlInput
        val extracted = UrlValidator.extractFirstUrl(rawInput) ?: UrlValidator.sanitize(rawInput)
        val validationError = UrlValidator.validateWithReason(extracted)
        if (validationError != null) {
            _baseState.update { it.copy(errorMessage = validationError) }
            return
        }

        activeUrlFlow.value = extracted
        _baseState.update {
            it.copy(
                urlInput = extracted,
                isAnalyzing = true,
                detectionStage = DetectionStage.DETECTING_MEDIA,
                errorMessage = null,
                metadata = null,
                unavailableMetadata = null,
                selectedSubtitle = null,
                enqueuingFormatIds = emptySet(),
            )
        }

        viewModelScope.launch {
            val settings = settingsDataStore.getSnapshot()
            val stageJob = launch {
                delay(280)
                if (_baseState.value.isAnalyzing) {
                    _baseState.update { it.copy(detectionStage = DetectionStage.CHECKING_AUTH) }
                }
                delay(320)
                if (_baseState.value.isAnalyzing) {
                    _baseState.update { it.copy(detectionStage = DetectionStage.CHECKING_FORMATS) }
                }
            }
            val meta = pythonEngine.inspectMedia(extracted)
            stageJob.cancel()

            if (meta.canDownload && meta.formats.isNotEmpty()) {
                activeUrlFlow.value = meta.url
                val hasVideo = meta.formats.any { !it.isAudioOnly }
                val hasAudio = meta.formats.any { it.isAudioOnly }
                val preferAudio = settings.defaultQuality.equals("Audio Only", ignoreCase = true) ||
                    settings.defaultFormat.equals("mp3", ignoreCase = true) ||
                    settings.defaultFormat.equals("m4a", ignoreCase = true)
                val mode = when {
                    preferAudio && hasAudio -> DownloadMode.AUDIO
                    hasVideo -> DownloadMode.VIDEO
                    else -> DownloadMode.AUDIO
                }
                _baseState.update {
                    it.copy(
                        isAnalyzing = false,
                        detectionStage = DetectionStage.READY_TO_DOWNLOAD,
                        metadata = meta,
                        unavailableMetadata = null,
                        selectedMode = mode,
                        selectedSubtitle = null,
                        selectedPlaylistUrls = meta.playlistEntries.map { e -> e.url }.toSet(),
                        selectedPlaylistQuality = if (mode == DownloadMode.AUDIO) "MP3 192 kbps" else "Best Available",
                    )
                }
            } else {
                _baseState.update {
                    it.copy(
                        isAnalyzing = false,
                        detectionStage = DetectionStage.UNAVAILABLE,
                        metadata = null,
                        unavailableMetadata = meta,
                        errorMessage = null,
                    )
                }
            }
        }
    }

    fun onModeSelected(mode: DownloadMode) {
        _baseState.update {
            it.copy(
                selectedMode = mode,
                selectedPlaylistQuality = if (mode == DownloadMode.AUDIO) "MP3 192 kbps" else "Best Available",
            )
        }
    }

    fun onSubtitleSelected(subtitle: SubtitleOption?) {
        _baseState.update { it.copy(selectedSubtitle = subtitle) }
    }

    fun onTogglePlaylistEntry(url: String) {
        _baseState.update { current ->
            val next = current.selectedPlaylistUrls.toMutableSet()
            if (!next.add(url)) next.remove(url)
            current.copy(selectedPlaylistUrls = next)
        }
    }

    fun onSelectAllPlaylist() {
        val meta = _baseState.value.metadata ?: return
        _baseState.update { it.copy(selectedPlaylistUrls = meta.playlistEntries.map { e -> e.url }.toSet()) }
    }

    fun onDeselectAllPlaylist() {
        _baseState.update { it.copy(selectedPlaylistUrls = emptySet()) }
    }

    fun onPlaylistQualitySelected(quality: String) {
        _baseState.update { it.copy(selectedPlaylistQuality = quality) }
    }

    fun onDownloadSelectedPlaylist(onMessage: (String) -> Unit) {
        val state = _baseState.value
        val meta = state.metadata ?: return
        val selected = meta.playlistEntries.filter { it.url in state.selectedPlaylistUrls }
        if (selected.isEmpty()) {
            onMessage("Select at least one playlist item.")
            return
        }
        viewModelScope.launch {
            val result = coordinator.enqueuePlaylistEntries(
                entries = selected,
                preferredQuality = state.selectedPlaylistQuality,
                mode = state.selectedMode,
                sourceWebsite = meta.websiteName,
            )
            onMessage(
                "Queued ${result.queuedCount} item${if (result.queuedCount == 1) "" else "s"}" +
                    if (result.skippedDuplicates > 0) " (${result.skippedDuplicates} already queued)" else "",
            )
        }
    }

    fun onPlaylistEntrySelected(entry: PlaylistEntry) {
        analyzeUrl(overrideUrl = entry.url)
    }

    fun onFormatOneTap(format: MediaFormatOption, onMessage: (String) -> Unit) {
        val meta = _baseState.value.metadata ?: return
        if (format.id in _baseState.value.enqueuingFormatIds) return

        _baseState.update { it.copy(enqueuingFormatIds = it.enqueuingFormatIds + format.id) }
        viewModelScope.launch {
            val chosenSub = if (!format.isAudioOnly) _baseState.value.selectedSubtitle else null
            val result = coordinator.enqueueDownload(meta, format, chosenSub)
            _baseState.update { it.copy(enqueuingFormatIds = it.enqueuingFormatIds - format.id) }
            result.fold(
                onSuccess = {
                    onMessage("Downloading ${format.label}…")
                },
                onFailure = { exc ->
                    onMessage(exc.message ?: "Could not start download.")
                },
            )
        }
    }

    class Factory(
        private val pythonEngine: PythonEngine,
        private val repository: DownloadRepository,
        private val coordinator: DownloadCoordinator,
        private val settingsDataStore: SettingsDataStore,
        private val playerController: KoyPlayerController? = null,
        private val networkMonitor: NetworkMonitor? = null,
        private val cookieStore: EncryptedCookieStore? = null,
        private val homeFeedCache: HomeFeedCache? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HomeViewModel(
                pythonEngine,
                repository,
                coordinator,
                settingsDataStore,
                playerController,
                networkMonitor,
                cookieStore,
                homeFeedCache,
            ) as T
        }
    }
}
