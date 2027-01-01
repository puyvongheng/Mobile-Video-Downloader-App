package com.koy.videodownloader.ui.watch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.data.preferences.SettingsDataStore
import com.koy.videodownloader.data.preferences.SubscriptionStore
import com.koy.videodownloader.data.preferences.WatchHistoryStore
import com.koy.videodownloader.data.repository.DownloadRepository
import com.koy.videodownloader.domain.model.DownloadMode
import com.koy.videodownloader.domain.model.DownloadStatus
import com.koy.videodownloader.domain.model.MediaFormatOption
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.domain.model.StreamQualityPreference
import com.koy.videodownloader.domain.model.SubtitleOption
import com.koy.videodownloader.domain.model.VideoComment
import com.koy.videodownloader.domain.model.VideoMetadata
import com.koy.videodownloader.domain.model.YouTubeFeedItem
import com.koy.videodownloader.engine.DownloadCoordinator
import com.koy.videodownloader.engine.KoyPlayerController
import com.koy.videodownloader.engine.PlayerSessionState
import com.koy.videodownloader.engine.PythonEngine
import com.koy.videodownloader.security.EncryptedCookieStore
import com.koy.videodownloader.utils.NetworkMonitor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WatchUiState(
    val sourceUrl: String = "",
    val isLoading: Boolean = false,
    val isAutoReloading: Boolean = false,
    val autoReloadAttempt: Int = 0,
    val errorMessage: String? = null,
    val metadata: VideoMetadata? = null,
    val localEntity: DownloadEntity? = null,
    val selectedMode: DownloadMode = DownloadMode.VIDEO,
    val selectedSubtitle: SubtitleOption? = null,
    val activeStreamSubtitle: SubtitleOption? = null,
    val activeStreamQualityLabel: String = "Auto",
    val activeStreamHeight: Int? = null,
    val isOnWifi: Boolean = true,
    val audioOnlyPlayback: Boolean = false,
    val showDownloadPanel: Boolean = false,
    val isFullscreen: Boolean = false,
    val isLiked: Boolean = false,
    val isDisliked: Boolean = false,
    val channelAvatarUrl: String = "",
    val channelBannerUrl: String = "",
    val channelSubscriberCount: Long = 0L,
    val isChannelSubscribed: Boolean = false,
    val channelNotificationsEnabled: Boolean = false,
    val commentsExpanded: Boolean = false,
    val isLoadingComments: Boolean = false,
    val commentsError: String? = null,
    val commentsTotalCount: Long = 0L,
    val comments: List<VideoComment> = emptyList(),
    val relatedItems: List<YouTubeFeedItem> = emptyList(),
    val otherLocalDownloads: List<DownloadEntity> = emptyList(),
    val resumedAtLabel: String = "",
    val resumePositionMs: Long = 0L,
    val relatedQuery: String = "",
    val relatedNextOffset: Int = 0,
    val hasMoreRelated: Boolean = true,
    val isLoadingMoreRelated: Boolean = false,
    val enqueuingFormatIds: Set<String> = emptySet(),
    val matchingDownloads: List<DownloadEntity> = emptyList(),
    val playerSession: PlayerSessionState = PlayerSessionState(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class WatchViewModel(
    private val pythonEngine: PythonEngine,
    private val repository: DownloadRepository,
    private val coordinator: DownloadCoordinator,
    val playerController: KoyPlayerController,
    private val settingsDataStore: SettingsDataStore,
    private val networkMonitor: NetworkMonitor,
    private val cookieStore: EncryptedCookieStore,
    private val watchHistoryStore: WatchHistoryStore? = null,
    private val subscriptionStore: SubscriptionStore? = null,
) : ViewModel() {

    private val _baseState = MutableStateFlow(WatchUiState())
    private val activeUrlFlow = MutableStateFlow("")
    private var loadJob: Job? = null
    private var commentsJob: Job? = null
    private var relatedJob: Job? = null
    private var autoReloadJob: Job? = null

    init {
        viewModelScope.launch {
            playerController.autoReloadRequests.collect { resumePosMs ->
                autoReloadRemoteVideo(resumePosMs)
            }
        }
        viewModelScope.launch {
            playerController.videoEndedEvents.collect {
                playNextVideo()
            }
        }
    }

    fun playPreviousVideo() {
        val current = _baseState.value
        if (current.isLoading || current.isAutoReloading) return
        // If >3s into the current video/track, restart it like YouTube.
        if (playerController.exoPlayer.currentPosition > 3_000L) {
            playerController.exoPlayer.seekTo(0L)
            return
        }
        // 1) Active playlist previous entry
        val entries = current.metadata?.playlistEntries.orEmpty()
        if (entries.size > 1) {
            val activeUrl = current.metadata?.url ?: current.sourceUrl
            val idx = entries.indexOfFirst { it.url == activeUrl || it.url == current.sourceUrl }
            if (idx > 0) {
                openRemoteVideo(entries[idx - 1].url, preservePlaylist = true)
                return
            }
        }
        // 2) Offline downloads queue
        if (current.localEntity != null && current.otherLocalDownloads.isNotEmpty()) {
            openLocalDownload(current.otherLocalDownloads.last())
            return
        }
        playerController.exoPlayer.seekTo(0L)
    }

    fun playNextVideo() {
        val current = _baseState.value
        if (current.isLoading || current.isAutoReloading) return
        // 1) Offline downloads queue
        if (current.localEntity != null && current.otherLocalDownloads.isNotEmpty()) {
            openLocalDownload(current.otherLocalDownloads.first())
            return
        }
        // 2) Active playlist entries
        val entries = current.metadata?.playlistEntries.orEmpty()
        if (entries.size > 1) {
            val activeUrl = current.metadata?.url ?: current.sourceUrl
            val idx = entries.indexOfFirst { it.url == activeUrl || it.url == current.sourceUrl }
            val nextEntry = if (idx >= 0 && idx + 1 < entries.size) entries[idx + 1] else null
            if (nextEntry != null) {
                openRemoteVideo(nextEntry.url, preservePlaylist = true)
                return
            }
        }
        // 3) Up Next / related videos
        val nextRelated = current.relatedItems.firstOrNull()
        if (nextRelated != null) {
            openRemoteVideo(nextRelated.url)
        }
    }

    fun autoReloadRemoteVideo(resumePositionMs: Long) {
        val current = _baseState.value
        val targetUrl = current.metadata?.url ?: current.sourceUrl
        if (current.localEntity != null || !targetUrl.startsWith("http")) return
        if (current.isAutoReloading || current.autoReloadAttempt >= 3) {
            if (current.autoReloadAttempt >= 3) {
                val detail = playerController.sessionState.value.errorMessage?.takeIf { it.isNotBlank() }
                _baseState.update {
                    it.copy(
                        isAutoReloading = false,
                        errorMessage = if (detail != null) {
                            "Source error after 3 retries: $detail"
                        } else {
                            "Source error after 3 auto-retries. Tap Retry to try again."
                        },
                    )
                }
            }
            return
        }
        val nextAttempt = current.autoReloadAttempt + 1
        _baseState.update {
            it.copy(isAutoReloading = true, autoReloadAttempt = nextAttempt, errorMessage = null)
        }
        autoReloadJob?.cancel()
        autoReloadJob = viewModelScope.launch {
            val freshMeta = pythonEngine.inspectMediaFresh(targetUrl)
            if (freshMeta.playbackVideoUrl.isBlank() && freshMeta.playbackAudioUrl.isBlank()) {
                _baseState.update {
                    it.copy(
                        isAutoReloading = false,
                        errorMessage = freshMeta.unavailableReason.ifBlank { "Unable to reload stream." },
                    )
                }
                return@launch
            }
            val onWifi = networkMonitor.isOnWifiOrUnmetered()
            val settings = settingsDataStore.getSnapshot()
            val pref = if (onWifi) settings.wifiStreamQuality else settings.mobileStreamQuality
            val (chosenFormat, chosenLabel) = KoyPlayerController.selectStreamForPreference(freshMeta, pref, onWifi)
            _baseState.update {
                it.copy(
                    isAutoReloading = false,
                    metadata = freshMeta,
                    activeStreamQualityLabel = chosenLabel,
                    activeStreamHeight = chosenFormat?.height,
                    errorMessage = null,
                )
            }
            playerController.playRemote(
                metadata = freshMeta,
                videoUrlOverride = chosenFormat?.streamUrl?.takeIf { it.startsWith("http") },
                qualityLabel = chosenLabel,
                videoRequiresMerge = chosenFormat?.requiresMerge ?: true,
                subtitle = _baseState.value.activeStreamSubtitle,
                audioOnly = _baseState.value.audioOnlyPlayback,
                resumePositionMs = resumePositionMs,
            )
        }
    }

    val uiState: StateFlow<WatchUiState> = combine(
        _baseState,
        activeUrlFlow.flatMapLatest { url ->
            if (url.isBlank()) flowOf(emptyList()) else repository.observeByUrl(url)
        },
        playerController.sessionState,
        subscriptionStore?.subscriptionsFlow ?: flowOf(emptyList()),
    ) { base, downloads, session, subs ->
        val chUrl = base.metadata?.channelUrl.orEmpty()
        val chName = base.metadata?.uploader.orEmpty()
        val key = SubscriptionStore.normalizeKey(chUrl, chName)
        val matchedSub = if (key != "name:") subs.firstOrNull { it.key == key } else null
        base.copy(
            matchingDownloads = downloads,
            playerSession = session,
            channelAvatarUrl = base.channelAvatarUrl.ifBlank {
                base.metadata?.channelAvatarUrl.orEmpty().ifBlank { matchedSub?.avatarUrl.orEmpty() }
            },
            channelBannerUrl = base.channelBannerUrl.ifBlank {
                base.metadata?.channelBannerUrl.orEmpty().ifBlank { matchedSub?.bannerUrl.orEmpty() }
            },
            channelSubscriberCount = if (base.channelSubscriberCount > 0L) {
                base.channelSubscriberCount
            } else {
                base.metadata?.channelSubscriberCount?.takeIf { it > 0L } ?: (matchedSub?.subscriberCount ?: 0L)
            },
            isChannelSubscribed = matchedSub != null,
            channelNotificationsEnabled = matchedSub?.notificationsEnabled == true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WatchUiState(),
    )

    fun openRemoteVideo(
        url: String,
        autoExpandDownload: Boolean = false,
        preservePlaylist: Boolean = false,
    ) {
        if (url.isBlank()) return
        loadJob?.cancel()
        commentsJob?.cancel()
        autoReloadJob?.cancel()
        // Immediately stop Home feed preview so it doesn't compete for network or hardware decoder.
        playerController.stopFeedPreview()
        activeUrlFlow.value = url
        val onWifi = networkMonitor.isOnWifiOrUnmetered()
        val prevMeta = _baseState.value.metadata
        val keptPlaylist = if (preservePlaylist && prevMeta != null && prevMeta.playlistEntries.size > 1) {
            prevMeta.playlistEntries
        } else {
            emptyList()
        }
        val keptPlaylistTitle = if (keptPlaylist.isNotEmpty()) prevMeta?.playlistTitle.orEmpty() else ""
        val keptPlaylistThumb = if (keptPlaylist.isNotEmpty()) prevMeta?.playlistThumbnailUrl.orEmpty() else ""

        _baseState.update {
            WatchUiState(
                sourceUrl = url,
                isLoading = true,
                isOnWifi = onWifi,
                showDownloadPanel = autoExpandDownload,
                metadata = if (keptPlaylist.isNotEmpty()) {
                    prevMeta?.copy(url = url)
                } else {
                    null
                },
            )
        }
        loadJob = viewModelScope.launch {
            // If this URL is already downloaded locally and user just wants to watch,
            // play the local file immediately (works offline and without login).
            if (!autoExpandDownload && !preservePlaylist) {
                val localMatch = runCatching {
                    repository.getAll().firstOrNull {
                        it.status == DownloadStatus.COMPLETED &&
                            it.url.equals(url, ignoreCase = true) &&
                            (it.contentUri.isNotBlank() || it.filePath.isNotBlank())
                    }
                }.getOrNull()
                if (localMatch != null) {
                    openLocalDownload(localMatch)
                    return@launch
                }
            }

            val isMixUrl = url.contains("list=RD", ignoreCase = true)
            val isPlaylistUrl = !isMixUrl && (
                url.contains("/playlist", ignoreCase = true) ||
                    (url.contains("list=", ignoreCase = true) && !url.contains("watch?v=", ignoreCase = true) && !url.contains("youtu.be/", ignoreCase = true))
                )
            var rawMeta = if (isPlaylistUrl) {
                pythonEngine.inspectMedia(url)
            } else {
                pythonEngine.inspectMediaFast(url)
            }
            // Retry with full extractor if fast inspect couldn't resolve playable media (e.g. false LOGIN_REQUIRED).
            if (!isPlaylistUrl && !rawMeta.canDownload && rawMeta.playbackVideoUrl.isBlank() && rawMeta.playbackAudioUrl.isBlank()) {
                val fallbackMeta = pythonEngine.inspectMedia(url)
                if (fallbackMeta.canDownload || fallbackMeta.playbackVideoUrl.isNotBlank() || fallbackMeta.playbackAudioUrl.isNotBlank()) {
                    rawMeta = fallbackMeta
                }
            }
            val meta = if (keptPlaylist.isNotEmpty() && rawMeta.playlistEntries.size <= 1) {
                rawMeta.copy(
                    isPlaylist = true,
                    playlistTitle = rawMeta.playlistTitle.ifBlank { keptPlaylistTitle },
                    playlistThumbnailUrl = rawMeta.playlistThumbnailUrl.ifBlank { keptPlaylistThumb },
                    playlistCount = keptPlaylist.size,
                    playlistEntries = keptPlaylist,
                )
            } else {
                rawMeta
            }
            if (!meta.canDownload && meta.playbackVideoUrl.isBlank() && meta.playbackAudioUrl.isBlank()) {
                playerController.stopAndClear()
                _baseState.update {
                    it.copy(
                        isLoading = false,
                        metadata = meta,
                        errorMessage = meta.unavailableReason.ifBlank { "This video cannot be played or downloaded." },
                    )
                }
                return@launch
            }
            activeUrlFlow.value = meta.url
            val initialMode = if (meta.formats.any { !it.isAudioOnly }) DownloadMode.VIDEO else DownloadMode.AUDIO

            // Apply YouTube-style Data Saver / Wi-Fi quality preference automatically.
            val settings = settingsDataStore.getSnapshot()
            playerController.configurePrebufferMode(settings.prebufferMode)
            if (!playerController.sessionState.value.isSpeedBoosting) {
                playerController.setPlaybackSpeed(settings.defaultPlaybackSpeed)
            }
            val initialAudioOnly = initialMode == DownloadMode.AUDIO || settings.defaultAudioOnlyStreaming
            val pref = if (onWifi) settings.wifiStreamQuality else settings.mobileStreamQuality
            val (chosenFormat, chosenLabel) = KoyPlayerController.selectStreamForPreference(meta, pref, onWifi)
            val resumeMs = watchHistoryStore?.getResumePositionMs(meta.url) ?: 0L
            val youtubeVideoId = com.koy.videodownloader.utils.YouTubeUrlHelper.extractVideoId(meta.url)
                ?: com.koy.videodownloader.utils.YouTubeUrlHelper.extractVideoId(url)
            val willUseOfficialPlayer = settings.syncWatchHistoryWithYouTubePlayer &&
                !initialAudioOnly &&
                youtubeVideoId != null &&
                com.koy.videodownloader.utils.BrowserCookieSync.hasYouTubeBrowserSession()

            _baseState.update {
                it.copy(
                    isLoading = false,
                    metadata = meta,
                    selectedMode = initialMode,
                    activeStreamQualityLabel = chosenLabel,
                    activeStreamHeight = chosenFormat?.height,
                    commentsTotalCount = meta.commentCount,
                    resumedAtLabel = if (resumeMs > 0L) com.koy.videodownloader.utils.Formatters.formatDuration((resumeMs / 1000L).toInt()) else "",
                    resumePositionMs = resumeMs,
                    audioOnlyPlayback = initialAudioOnly,
                    errorMessage = null,
                )
            }
            if (willUseOfficialPlayer) {
                playerController.exoPlayer.pause()
            } else {
                playerController.playRemote(
                    metadata = meta,
                    videoUrlOverride = chosenFormat?.streamUrl?.takeIf { it.startsWith("http") },
                    qualityLabel = chosenLabel,
                    videoRequiresMerge = chosenFormat?.requiresMerge ?: true,
                    audioOnly = initialAudioOnly,
                    resumePositionMs = resumeMs,
                )
            }

            // Build diverse Up Next recommendations:
            // 1) When YouTube cookies are synced, pull personalized recommendations from the user's account feed.
            // 2) Blend with channel videos (or a keyword search fallback).
            // 3) Exclude the current video and recently watched items so Up Next stays fresh instead of repeating.
            val titleQuery = meta.title
                .replace(Regex("""\[.*?]|\(.*?\)"""), " ")
                .trim()
                .take(40)
            val fallbackQuery = meta.uploader.ifBlank { "trending music video" }
            val relQuery = titleQuery.ifBlank { fallbackQuery }
            _baseState.update { it.copy(relatedQuery = relQuery, relatedNextOffset = 0, hasMoreRelated = true) }

            val recentWatchedUrls = watchHistoryStore?.entriesFlow?.value
                ?.take(8)
                ?.map { it.url }
                ?.toSet()
                .orEmpty()
            val excludedUrls = recentWatchedUrls + meta.url + url

            val personalizedItems = mutableListOf<YouTubeFeedItem>()
            val channelOrSearchItems = mutableListOf<YouTubeFeedItem>()
            var nextOff = 0
            var hasMore = false

            val tempCookie = cookieStore.exportDomainScopedTempFile(
                MediaSourceType.YOUTUBE,
                "https://www.youtube.com/",
            )
            try {
                if (tempCookie != null) {
                    pythonEngine.fetchYouTubeFeed(
                        category = "Trending",
                        maxResults = 16,
                        offset = 0,
                        cookieFilePath = tempCookie.absolutePath,
                    ).onSuccess { resp ->
                        if (resp.personalized) {
                            personalizedItems.addAll(resp.items.filterNot { it.url in excludedUrls })
                            nextOff = resp.nextOffset
                            hasMore = resp.hasMore
                        }
                    }
                }
            } finally {
                tempCookie?.delete()
            }

            if (meta.channelUrl.isNotBlank()) {
                pythonEngine.fetchChannelVideos(meta.channelUrl, maxResults = 10, offset = 0).onSuccess { chResp ->
                    _baseState.update {
                        it.copy(
                            channelAvatarUrl = chResp.avatarUrl.ifBlank { it.channelAvatarUrl },
                            channelBannerUrl = chResp.bannerUrl.ifBlank { it.channelBannerUrl },
                            channelSubscriberCount = if (chResp.subscriberCount > 0L) chResp.subscriberCount else it.channelSubscriberCount,
                        )
                    }
                    subscriptionStore?.updateMetadata(
                        channelUrl = chResp.channelUrl.ifBlank { meta.channelUrl },
                        channelName = chResp.channelName.ifBlank { meta.uploader },
                        avatarUrl = chResp.avatarUrl,
                        bannerUrl = chResp.bannerUrl,
                        subscriberCount = chResp.subscriberCount,
                    )
                    channelOrSearchItems.addAll(chResp.items.filterNot { it.url in excludedUrls })
                    if (!hasMore) {
                        nextOff = chResp.nextOffset
                        hasMore = chResp.hasMore
                    }
                }
            }

            if (personalizedItems.size + channelOrSearchItems.size < 6 && titleQuery.isNotBlank()) {
                pythonEngine.searchYouTube(titleQuery, maxResults = 12, offset = 0).onSuccess { resp ->
                    channelOrSearchItems.addAll(resp.items.filterNot { it.url in excludedUrls })
                    if (nextOff == 0) {
                        nextOff = resp.nextOffset
                        hasMore = resp.hasMore
                    }
                }
            }

            if (personalizedItems.size + channelOrSearchItems.size < 3) {
                pythonEngine.searchYouTube(fallbackQuery, maxResults = 12, offset = 0).onSuccess { resp ->
                    channelOrSearchItems.addAll(resp.items.filterNot { it.url == meta.url || it.url == url })
                    _baseState.update { it.copy(relatedQuery = fallbackQuery) }
                    nextOff = resp.nextOffset
                    hasMore = resp.hasMore
                }
            }

            val seen = mutableSetOf<String>()
            val combined = buildList {
                // Lead with personalized account recommendations when available, mixed with channel videos.
                val pShuffled = personalizedItems.shuffled()
                val cShuffled = channelOrSearchItems.shuffled()
                var pi = 0
                var ci = 0
                while ((pi < pShuffled.size || ci < cShuffled.size) && size < 20) {
                    if (pi < pShuffled.size) {
                        val item = pShuffled[pi++]
                        if (seen.add(item.url)) add(item)
                    }
                    if (pi < pShuffled.size) {
                        val item = pShuffled[pi++]
                        if (seen.add(item.url)) add(item)
                    }
                    if (ci < cShuffled.size) {
                        val item = cShuffled[ci++]
                        if (seen.add(item.url)) add(item)
                    }
                }
            }
            _baseState.update {
                it.copy(
                    relatedItems = combined,
                    relatedNextOffset = nextOff,
                    hasMoreRelated = hasMore,
                )
            }
        }
    }

    fun loadMoreRelated() {
        val current = _baseState.value
        if (current.isLoadingMoreRelated || !current.hasMoreRelated || current.relatedQuery.isBlank() || current.relatedItems.size >= 80) {
            return
        }
        relatedJob?.cancel()
        _baseState.update { it.copy(isLoadingMoreRelated = true) }
        relatedJob = viewModelScope.launch {
            val activeUrl = current.metadata?.url ?: current.sourceUrl
            pythonEngine.searchYouTube(
                query = current.relatedQuery,
                maxResults = 12,
                offset = current.relatedNextOffset,
            ).fold(
                onSuccess = { resp ->
                    val existingUrls = current.relatedItems.map { it.url }.toSet() + activeUrl
                    val fresh = resp.items.filterNot { it.url in existingUrls }
                    _baseState.update {
                        it.copy(
                            isLoadingMoreRelated = false,
                            relatedItems = it.relatedItems + fresh,
                            relatedNextOffset = resp.nextOffset,
                            hasMoreRelated = resp.hasMore && fresh.isNotEmpty(),
                        )
                    }
                },
                onFailure = {
                    _baseState.update { it.copy(isLoadingMoreRelated = false, hasMoreRelated = false) }
                },
            )
        }
    }

    fun openLocalDownload(entity: DownloadEntity) {
        loadJob?.cancel()
        commentsJob?.cancel()
        autoReloadJob?.cancel()
        playerController.stopFeedPreview()
        activeUrlFlow.value = entity.url
        val resumeMs = watchHistoryStore?.getResumePositionMs(entity.url) ?: 0L
        _baseState.update {
            WatchUiState(
                sourceUrl = entity.url,
                isLoading = false,
                localEntity = entity,
                resumedAtLabel = if (resumeMs > 0L) com.koy.videodownloader.utils.Formatters.formatDuration((resumeMs / 1000L).toInt()) else "",
                audioOnlyPlayback = entity.isAudioOnly,
                activeStreamQualityLabel = entity.selectedQuality,
            )
        }
        playerController.playLocal(entity, resumePositionMs = resumeMs)
        viewModelScope.launch {
            val queue = repository.getAll()
                .filter { it.status == DownloadStatus.COMPLETED }
                .sortedByDescending { it.completedAt ?: it.createdAt }
            _baseState.update { it.copy(otherLocalDownloads = queue) }
        }
    }

    fun persistCurrentWatchProgress() {
        val store = watchHistoryStore ?: return
        val state = _baseState.value
        val player = runCatching { playerController.exoPlayer }.getOrNull() ?: return
        val posMs = runCatching { player.currentPosition }.getOrDefault(0L)
        val durMs = runCatching { player.duration }.getOrDefault(0L).coerceAtLeast(0L)
        if (posMs < 1_000L) return
        val local = state.localEntity
        val meta = state.metadata
        when {
            local != null -> store.saveProgress(
                url = local.url,
                title = local.title,
                thumbnailUrl = local.thumbnailUrl,
                channelName = local.artist.ifBlank { local.websiteName },
                isLocal = true,
                positionMs = posMs,
                durationMs = durMs,
            )
            meta != null -> store.saveProgress(
                url = meta.url,
                title = meta.title,
                thumbnailUrl = meta.thumbnailUrl,
                channelName = meta.uploader.ifBlank { meta.websiteName },
                isLocal = false,
                positionMs = posMs,
                durationMs = durMs,
            )
        }
    }

    fun startCurrentVideoInExoPlayer() {
        val current = _baseState.value
        val meta = current.metadata ?: return
        if (current.localEntity != null) return
        viewModelScope.launch {
            val onWifi = networkMonitor.isOnWifiOrUnmetered()
            val settings = settingsDataStore.getSnapshot()
            val pref = if (onWifi) settings.wifiStreamQuality else settings.mobileStreamQuality
            val (chosenFormat, chosenLabel) = KoyPlayerController.selectStreamForPreference(meta, pref, onWifi)
            playerController.playRemote(
                metadata = meta,
                videoUrlOverride = chosenFormat?.streamUrl?.takeIf { it.startsWith("http") },
                qualityLabel = chosenLabel,
                videoRequiresMerge = chosenFormat?.requiresMerge ?: true,
                subtitle = current.activeStreamSubtitle,
                audioOnly = current.audioOnlyPlayback,
                resumePositionMs = current.resumePositionMs,
            )
        }
    }

    fun deleteDownload(taskId: String, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            coordinator.deleteTask(taskId)
            onMessage("Removed from downloads.")
        }
    }

    fun retry() {
        val local = _baseState.value.localEntity
        if (local != null) {
            openLocalDownload(local)
        } else if (_baseState.value.sourceUrl.isNotBlank()) {
            openRemoteVideo(_baseState.value.sourceUrl, _baseState.value.showDownloadPanel)
        }
    }

    fun toggleDownloadPanel() {
        _baseState.update { it.copy(showDownloadPanel = !it.showDownloadPanel) }
    }

    fun toggleFullscreen() {
        _baseState.update { it.copy(isFullscreen = !it.isFullscreen) }
    }

    fun setFullscreen(fullscreen: Boolean) {
        _baseState.update { it.copy(isFullscreen = fullscreen) }
    }

    fun toggleLike() {
        _baseState.update {
            val next = !it.isLiked
            it.copy(isLiked = next, isDisliked = if (next) false else it.isDisliked)
        }
    }

    fun toggleDislike() {
        _baseState.update {
            val next = !it.isDisliked
            it.copy(isDisliked = next, isLiked = if (next) false else it.isLiked)
        }
    }

    fun toggleChannelSubscription(): Boolean {
        val current = _baseState.value
        val meta = current.metadata ?: return false
        val store = subscriptionStore ?: return false
        val created = store.toggleSubscribe(
            channelUrl = meta.channelUrl,
            channelName = meta.uploader,
            avatarUrl = current.channelAvatarUrl.ifBlank { meta.channelAvatarUrl },
            bannerUrl = current.channelBannerUrl.ifBlank { meta.channelBannerUrl },
            subscriberCount = if (current.channelSubscriberCount > 0L) current.channelSubscriberCount else meta.channelSubscriberCount,
        )
        return created != null
    }

    fun toggleChannelNotifications(): Boolean {
        val meta = _baseState.value.metadata ?: return false
        val store = subscriptionStore ?: return false
        return store.toggleNotifications(meta.channelUrl, meta.uploader)
    }

    fun toggleComments() {
        val current = _baseState.value
        val nextExpanded = !current.commentsExpanded
        _baseState.update { it.copy(commentsExpanded = nextExpanded) }
        if (nextExpanded && current.comments.isEmpty() && !current.isLoadingComments) {
            val targetUrl = current.metadata?.url ?: current.sourceUrl
            if (targetUrl.startsWith("http")) {
                loadComments(targetUrl)
            }
        }
    }

    fun reloadComments() {
        val targetUrl = _baseState.value.metadata?.url ?: _baseState.value.sourceUrl
        if (targetUrl.startsWith("http")) loadComments(targetUrl)
    }

    private fun loadComments(url: String) {
        commentsJob?.cancel()
        _baseState.update { it.copy(isLoadingComments = true, commentsError = null) }
        commentsJob = viewModelScope.launch {
            val tempCookie = if (url.contains("youtube.com", true) || url.contains("youtu.be", true)) {
                cookieStore.exportDomainScopedTempFile(MediaSourceType.YOUTUBE, url)
            } else null
            try {
                pythonEngine.fetchVideoComments(url, maxComments = 25, cookieFilePath = tempCookie?.absolutePath)
                    .fold(
                        onSuccess = { resp ->
                            _baseState.update {
                                it.copy(
                                    isLoadingComments = false,
                                    comments = resp.comments,
                                    commentsTotalCount = maxOf(it.commentsTotalCount, resp.totalCount),
                                    commentsError = null,
                                )
                            }
                        },
                        onFailure = { err ->
                            _baseState.update {
                                it.copy(
                                    isLoadingComments = false,
                                    commentsError = err.message ?: "Unable to load comments.",
                                )
                            }
                        },
                    )
            } finally {
                tempCookie?.delete()
            }
        }
    }

    fun toggleBackgroundPlay() {
        val next = !playerController.sessionState.value.backgroundPlayEnabled
        playerController.setBackgroundPlayEnabled(next)
    }

    fun toggleAudioOnlyMode() {
        val state = _baseState.value
        val meta = state.metadata ?: return
        val next = !state.audioOnlyPlayback
        _baseState.update { it.copy(audioOnlyPlayback = next) }
        playerController.playRemote(
            metadata = meta,
            subtitle = state.activeStreamSubtitle,
            audioOnly = next,
            preservePosition = true,
        )
    }

    fun setPlaybackSpeed(speed: Float) {
        playerController.setPlaybackSpeed(speed)
    }

    fun applyDataSaverPreset(pref: StreamQualityPreference) {
        val meta = _baseState.value.metadata ?: return
        val onWifi = networkMonitor.isOnWifiOrUnmetered()
        val (chosen, label) = KoyPlayerController.selectStreamForPreference(meta, pref, onWifi)
        if (chosen == null) return
        _baseState.update {
            it.copy(
                activeStreamQualityLabel = label,
                activeStreamHeight = chosen.height,
                audioOnlyPlayback = false,
            )
        }
        playerController.playRemote(
            metadata = meta,
            videoUrlOverride = chosen.streamUrl,
            qualityLabel = label,
            videoRequiresMerge = chosen.requiresMerge,
            subtitle = _baseState.value.activeStreamSubtitle,
            audioOnly = false,
            preservePosition = true,
        )
    }

    fun switchStreamQuality(format: MediaFormatOption) {
        val meta = _baseState.value.metadata ?: return
        if (format.streamUrl.isBlank()) return
        _baseState.update {
            it.copy(
                activeStreamQualityLabel = format.label,
                activeStreamHeight = format.height,
                audioOnlyPlayback = false,
            )
        }
        playerController.playRemote(
            metadata = meta,
            videoUrlOverride = format.streamUrl,
            qualityLabel = format.label,
            videoRequiresMerge = format.requiresMerge,
            subtitle = _baseState.value.activeStreamSubtitle,
            audioOnly = false,
            preservePosition = true,
        )
    }

    fun switchLiveSubtitle(subtitle: SubtitleOption?) {
        val meta = _baseState.value.metadata ?: return
        _baseState.update { it.copy(activeStreamSubtitle = subtitle, selectedSubtitle = subtitle) }
        playerController.playRemote(
            metadata = meta,
            qualityLabel = _baseState.value.activeStreamQualityLabel,
            subtitle = subtitle,
            audioOnly = _baseState.value.audioOnlyPlayback,
            preservePosition = true,
        )
    }

    fun onModeSelected(mode: DownloadMode) {
        _baseState.update { it.copy(selectedMode = mode) }
    }

    fun onSubtitleSelected(subtitle: SubtitleOption?) {
        _baseState.update { it.copy(selectedSubtitle = subtitle) }
    }

    fun onFormatOneTap(format: MediaFormatOption, onMessage: (String) -> Unit) {
        val meta = _baseState.value.metadata ?: return
        if (format.id in _baseState.value.enqueuingFormatIds) return
        _baseState.update { it.copy(enqueuingFormatIds = it.enqueuingFormatIds + format.id) }
        viewModelScope.launch {
            val chosenSub = if (!format.isAudioOnly) _baseState.value.selectedSubtitle else null
            val res = coordinator.enqueueDownload(meta, format, chosenSub)
            _baseState.update { it.copy(enqueuingFormatIds = it.enqueuingFormatIds - format.id) }
            res.fold(
                onSuccess = { onMessage("Downloading ${format.label}…") },
                onFailure = { err -> onMessage(err.message ?: "Could not start download.") },
            )
        }
    }

    fun onScreenDisposed() {
        persistCurrentWatchProgress()
        playerController.setHoldSpeedBoost(false)
        playerController.pauseIfNotBackground()
    }

    class Factory(
        private val pythonEngine: PythonEngine,
        private val repository: DownloadRepository,
        private val coordinator: DownloadCoordinator,
        private val playerController: KoyPlayerController,
        private val settingsDataStore: SettingsDataStore,
        private val networkMonitor: NetworkMonitor,
        private val cookieStore: EncryptedCookieStore,
        private val watchHistoryStore: WatchHistoryStore? = null,
        private val subscriptionStore: SubscriptionStore? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WatchViewModel(
                pythonEngine,
                repository,
                coordinator,
                playerController,
                settingsDataStore,
                networkMonitor,
                cookieStore,
                watchHistoryStore,
                subscriptionStore,
            ) as T
        }
    }
}
