package com.koy.videodownloader.engine

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.core.content.ContextCompat
import com.google.common.util.concurrent.ListenableFuture
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.domain.model.MediaFormatOption
import com.koy.videodownloader.domain.model.PrebufferMode
import com.koy.videodownloader.domain.model.StreamQualityPreference
import com.koy.videodownloader.domain.model.SubtitleOption
import com.koy.videodownloader.domain.model.VideoMetadata
import com.koy.videodownloader.service.MediaPlaybackService
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

data class FeedPreviewState(
    val activeUrl: String? = null,
    val isLoading: Boolean = false,
    val isMuted: Boolean = true,
    val hasSubtitles: Boolean = false,
)

data class PlayerSessionState(
    val title: String = "",
    val subtitle: String = "",
    val thumbnailUrl: String = "",
    val sourceUrl: String = "",
    val isLocal: Boolean = false,
    val isAudioOnly: Boolean = false,
    val backgroundPlayEnabled: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    val activeSubtitleCode: String? = null,
    val activeQualityLabel: String = "Auto",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isSpeedBoosting: Boolean = false,
    val isBackgroundDataSaverActive: Boolean = false,
    val autoReloadCount: Int = 0,
    val errorMessage: String? = null,
)

@OptIn(UnstableApi::class)
class KoyPlayerController(private val context: Context) {

    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        /**
         * Selects the best playable video format matching a user's streaming quality /
         * Data Saver preference without exceeding the chosen height cap when possible.
         */
        fun selectStreamForPreference(
            metadata: VideoMetadata,
            preference: StreamQualityPreference,
            isOnWifi: Boolean,
        ): Pair<MediaFormatOption?, String> {
            val playable = metadata.formats.filter { !it.isAudioOnly && it.streamUrl.startsWith("http") }
            if (playable.isEmpty()) return null to "Auto"

            val targetMaxHeight = when (preference) {
                StreamQualityPreference.AUTO -> if (isOnWifi) 720 else 360
                else -> preference.maxHeight
            }
            val withHeight = playable.filter { (it.height ?: 0) > 0 }
            if (withHeight.isEmpty()) {
                val first = playable.first()
                return first to first.label
            }

            val withinCap = withHeight.filter { (it.height ?: 0) <= targetMaxHeight }
            val chosen = if (withinCap.isNotEmpty()) {
                withinCap.maxWithOrNull(
                    compareBy<MediaFormatOption>({ it.height ?: 0 }, { if (it.ext.equals("mp4", true)) 1 else 0 }, { if (!it.requiresMerge) 1 else 0 }),
                )
            } else {
                withHeight.minByOrNull { it.height ?: Int.MAX_VALUE }
            } ?: playable.first()

            return chosen to chosen.label
        }
    }

    private val _sessionState = MutableStateFlow(PlayerSessionState())
    val sessionState: StateFlow<PlayerSessionState> = _sessionState.asStateFlow()

    private val _autoReloadRequests = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    val autoReloadRequests: SharedFlow<Long> = _autoReloadRequests.asSharedFlow()

    private val _videoEndedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val videoEndedEvents: SharedFlow<Unit> = _videoEndedEvents.asSharedFlow()

    @Volatile
    var onSkipNext: (() -> Unit)? = null

    @Volatile
    var onSkipPrevious: (() -> Unit)? = null

    fun skipNext() {
        onSkipNext?.invoke()
    }

    fun skipPrevious() {
        onSkipPrevious?.invoke()
    }

    fun togglePlayPause() {
        val player = _exoPlayer ?: return
        if (player.isPlaying) player.pause() else player.play()
    }

    private val _feedPreviewState = MutableStateFlow(FeedPreviewState())
    val feedPreviewState: StateFlow<FeedPreviewState> = _feedPreviewState.asStateFlow()

    private val loadErrorPolicy = DefaultLoadErrorHandlingPolicy(4)

    @Volatile
    private var lastRemoteMeta: VideoMetadata? = null
    @Volatile
    private var fallbackStepForCurrentItem: Int = 0
    @Volatile
    private var lastPlaybackErrorDetail: String? = null

    private fun httpFactoryFor(userAgentOverride: String? = null): DefaultHttpDataSource.Factory {
        val ua = userAgentOverride?.takeIf { it.isNotBlank() } ?: USER_AGENT
        return DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(15_000)
    }

    private val httpFactory: DefaultHttpDataSource.Factory by lazy { httpFactoryFor(null) }

    private var _exoPlayer: ExoPlayer? = null
    private var _previewPlayer: ExoPlayer? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var activePrebufferMode: PrebufferMode = PrebufferMode.MIN_1
    private var speedBeforeBoost: Float = 1.0f
    private var autoBackgroundDataSaverEnabled: Boolean = true
    private var isAppBackgrounded: Boolean = false
    private var isWatchSurfaceVisible: Boolean = true
    private var isInPipModeActive: Boolean = false
    private var foregroundQualityLabel: String = "Auto"
    private var foregroundVideoUrlOverride: String? = null
    private var foregroundVideoRequiresMerge: Boolean? = null
    private var foregroundSubtitle: SubtitleOption? = null
    private var droppedToAudioOnlyForDataSaver: Boolean = false

    fun configurePrebufferMode(mode: PrebufferMode) {
        activePrebufferMode = mode
    }

    fun configureAutoBackgroundDataSaver(enabled: Boolean) {
        autoBackgroundDataSaverEnabled = enabled
        evaluateBackgroundDataSaver()
    }

    fun setAppBackgrounded(backgrounded: Boolean) {
        if (isAppBackgrounded == backgrounded) return
        isAppBackgrounded = backgrounded
        evaluateBackgroundDataSaver()
    }

    fun setVideoSurfaceVisible(visible: Boolean) {
        if (isWatchSurfaceVisible == visible) return
        isWatchSurfaceVisible = visible
        evaluateBackgroundDataSaver()
    }

    fun setInPipMode(inPip: Boolean) {
        if (isInPipModeActive == inPip) return
        isInPipModeActive = inPip
        evaluateBackgroundDataSaver()
    }

    /**
     * Automatically drops remote video quality to audio-only / 144p max when the user
     * turns off the screen, leaves the app, or minimizes to the horizontal mini-player bar
     * (unless watching in PiP), saving up to 90%+ mobile data. Seamlessly restores the
     * user's original video quality the moment they return.
     */
    private fun evaluateBackgroundDataSaver() {
        val player = _exoPlayer ?: return
        val session = _sessionState.value
        val shouldSave = autoBackgroundDataSaverEnabled &&
            !isInPipModeActive &&
            (isAppBackgrounded || !isWatchSurfaceVisible) &&
            !session.isLocal &&
            !session.isAudioOnly

        if (shouldSave == session.isBackgroundDataSaverActive) return

        runCatching {
            val builder = player.trackSelectionParameters.buildUpon()
            if (shouldSave) {
                // Immediately disable video track decoding & cap adaptive streams to 144p / 150kbps.
                builder
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                    .setMaxVideoSize(256, 144)
                    .setMaxVideoBitrate(150_000)
                player.trackSelectionParameters = builder.build()

                // For single progressive MP4 streams (where track disabling alone may still fetch video bytes),
                // seamlessly switch to audio-only when a dedicated audio stream exists.
                val meta = lastRemoteMeta
                if (meta != null &&
                    meta.playbackAudioUrl.startsWith("http") &&
                    meta.playbackAudioUrl != (foregroundVideoUrlOverride ?: meta.playbackVideoUrl) &&
                    player.playWhenReady &&
                    (foregroundVideoRequiresMerge == false)
                ) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    droppedToAudioOnlyForDataSaver = true
                    val audioSource = buildMediaSource(
                        meta.playbackAudioUrl,
                        MediaMetadata.Builder().setTitle(meta.title).build(),
                        userAgentOverride = meta.playbackUserAgent.ifBlank { null },
                    )
                    player.setMediaSource(audioSource, pos)
                    player.prepare()
                    player.playWhenReady = true
                }
            } else {
                // Restore full video track constraints.
                builder
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                    .clearVideoSizeConstraints()
                    .setMaxVideoBitrate(Int.MAX_VALUE)
                player.trackSelectionParameters = builder.build()

                val meta = lastRemoteMeta
                if (droppedToAudioOnlyForDataSaver && meta != null) {
                    droppedToAudioOnlyForDataSaver = false
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    playRemote(
                        metadata = meta,
                        videoUrlOverride = foregroundVideoUrlOverride,
                        qualityLabel = foregroundQualityLabel,
                        videoRequiresMerge = foregroundVideoRequiresMerge,
                        subtitle = foregroundSubtitle,
                        audioOnly = false,
                        resumePositionMs = pos,
                    )
                    return
                }
            }
        }
        _sessionState.update { it.copy(isBackgroundDataSaverActive = shouldSave) }
    }

    fun setHoldSpeedBoost(active: Boolean) {
        val player = _exoPlayer ?: return
        if (active && !_sessionState.value.isSpeedBoosting) {
            speedBeforeBoost = _sessionState.value.playbackSpeed
            player.setPlaybackSpeed(2.0f)
            _sessionState.update { it.copy(isSpeedBoosting = true, playbackSpeed = 2.0f) }
        } else if (!active && _sessionState.value.isSpeedBoosting) {
            player.setPlaybackSpeed(speedBeforeBoost)
            _sessionState.update { it.copy(isSpeedBoosting = false, playbackSpeed = speedBeforeBoost) }
        }
    }

    val previewExoPlayer: ExoPlayer
        get() = _previewPlayer ?: synchronized(this) {
            val previewLoadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(2_500, 6_000, 1_000, 1_500)
                .build()
            _previewPlayer ?: ExoPlayer.Builder(context.applicationContext)
                .setLoadControl(previewLoadControl)
                .build()
                .apply {
                    volume = 0f
                    repeatMode = Player.REPEAT_MODE_ONE
                    playWhenReady = false
                }.also { _previewPlayer = it }
        }

    fun startFeedPreview(videoUrl: String, streamUrl: String, hasSubtitles: Boolean) {
        if (streamUrl.isBlank()) return
        val player = previewExoPlayer
        val item = MediaItem.fromUri(Uri.parse(streamUrl))
        val source = if (streamUrl.contains(".m3u8", ignoreCase = true)) {
            HlsMediaSource.Factory(httpFactory).createMediaSource(item)
        } else {
            ProgressiveMediaSource.Factory(httpFactory).createMediaSource(item)
        }
        val muted = _feedPreviewState.value.isMuted
        runCatching {
            player.volume = if (muted) 0f else 1f
            player.setMediaSource(source)
            player.prepare()
            player.playWhenReady = true
            _feedPreviewState.value = FeedPreviewState(
                activeUrl = videoUrl,
                isLoading = false,
                isMuted = muted,
                hasSubtitles = hasSubtitles,
            )
        }
    }

    fun togglePreviewMute() {
        val nextMuted = !_feedPreviewState.value.isMuted
        _previewPlayer?.volume = if (nextMuted) 0f else 1f
        _feedPreviewState.update { it.copy(isMuted = nextMuted) }
    }

    fun pauseFeedPreview() {
        _previewPlayer?.playWhenReady = false
        _feedPreviewState.update { it.copy(activeUrl = null, isLoading = false) }
    }

    fun stopFeedPreview() {
        _previewPlayer?.playWhenReady = false
        _previewPlayer?.stop()
        _previewPlayer?.clearMediaItems()
        _feedPreviewState.update { it.copy(activeUrl = null, isLoading = false) }
    }

    val exoPlayer: ExoPlayer
        get() = _exoPlayer ?: synchronized(this) {
            _exoPlayer ?: createPlayer().also { _exoPlayer = it }
        }

    private fun createPlayer(): ExoPlayer {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                activePrebufferMode.minBufferMs,
                activePrebufferMode.maxBufferMs,
                250,
                1_000,
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        return ExoPlayer.Builder(context.applicationContext)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply {
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        _sessionState.update { it.copy(isPlaying = isPlaying) }
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        _sessionState.update {
                            it.copy(isBuffering = playbackState == Player.STATE_BUFFERING)
                        }
                        if (playbackState == Player.STATE_ENDED) {
                            _videoEndedEvents.tryEmit(Unit)
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        val posMs = runCatching { currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
                        val detail = buildString {
                            append(error.errorCodeName)
                            val causeMsg = error.cause?.localizedMessage?.take(80)
                            if (!causeMsg.isNullOrBlank()) {
                                append(" (").append(causeMsg).append(")")
                            }
                        }
                        lastPlaybackErrorDetail = detail
                        val meta = lastRemoteMeta
                        if (meta != null && !_sessionState.value.isLocal) {
                            playFallbackOrRequestReload(meta, posMs, detail)
                        } else {
                            val msg = error.localizedMessage ?: "Playback failed ($detail)."
                            _sessionState.update { it.copy(errorMessage = msg, isPlaying = false, isBuffering = false) }
                        }
                    }
                })
            }
    }

    private fun buildSubtitleConfigs(subtitle: SubtitleOption?): List<MediaItem.SubtitleConfiguration> {
        val sub = subtitle ?: return emptyList()
        val subUrl = sub.url.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return emptyList()
        val mime = when {
            sub.ext.equals("srt", ignoreCase = true) || subUrl.contains(".srt", ignoreCase = true) ->
                MimeTypes.APPLICATION_SUBRIP
            else -> MimeTypes.TEXT_VTT
        }
        return listOf(
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(subUrl))
                .setMimeType(mime)
                .setLanguage(sub.code)
                .setLabel(sub.label)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build(),
        )
    }

    private fun isHlsUrl(url: String): Boolean {
        val low = url.lowercase()
        return low.contains(".m3u8") || low.contains("mime=application%2fvnd.apple.mpegurl")
    }

    private fun buildMediaSource(
        url: String,
        mediaMetadata: MediaMetadata,
        subtitleConfigs: List<MediaItem.SubtitleConfiguration> = emptyList(),
        userAgentOverride: String? = null,
    ): MediaSource {
        val uri = Uri.parse(url)
        val item = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(mediaMetadata)
            .setSubtitleConfigurations(subtitleConfigs)
            .build()
        val factory = if (!userAgentOverride.isNullOrBlank()) httpFactoryFor(userAgentOverride) else httpFactory
        return when {
            subtitleConfigs.isNotEmpty() -> DefaultMediaSourceFactory(factory)
                .setLoadErrorHandlingPolicy(loadErrorPolicy)
                .createMediaSource(item)
            isHlsUrl(url) -> HlsMediaSource.Factory(factory)
                .setLoadErrorHandlingPolicy(loadErrorPolicy)
                .createMediaSource(item)
            else -> ProgressiveMediaSource.Factory(factory)
                .setLoadErrorHandlingPolicy(loadErrorPolicy)
                .createMediaSource(item)
        }
    }

    private fun playFallbackOrRequestReload(
        metadata: VideoMetadata,
        positionMs: Long,
        errorText: String?,
    ) {
        val ua = metadata.playbackUserAgent.ifBlank { null }
        val artistLabel = metadata.artist.ifBlank { metadata.uploader.ifBlank { metadata.websiteName } }
        val metaInfo = MediaMetadata.Builder()
            .setTitle(metadata.title)
            .setDisplayTitle(metadata.title)
            .setArtist(artistLabel)
            .setSubtitle(artistLabel)
            .setArtworkUri(metadata.thumbnailUrl.takeIf { it.startsWith("http") }?.let { Uri.parse(it) })
            .build()

        // Step 0 -> try metadata.playbackFallbackUrl (only merge audio if protocol matches!)
        if (fallbackStepForCurrentItem == 0 && !_sessionState.value.isAudioOnly) {
            fallbackStepForCurrentItem = 1
            val fallback = metadata.playbackFallbackUrl.takeIf { it.startsWith("http") }
            if (fallback != null) {
                val ok = runCatching {
                    val audioOk = metadata.playbackAudioUrl.startsWith("http") &&
                        metadata.playbackAudioUrl != fallback &&
                        isHlsUrl(metadata.playbackAudioUrl) == isHlsUrl(fallback)
                    val fbSource = if (audioOk) {
                        MergingMediaSource(
                            buildMediaSource(fallback, metaInfo, userAgentOverride = ua),
                            buildMediaSource(metadata.playbackAudioUrl, metaInfo, userAgentOverride = ua),
                        )
                    } else {
                        buildMediaSource(fallback, metaInfo, userAgentOverride = ua)
                    }
                    exoPlayer.volume = 1f
                    exoPlayer.setMediaSource(fbSource, positionMs)
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                }.isSuccess
                if (ok) {
                    _sessionState.update { it.copy(errorMessage = null, autoReloadCount = it.autoReloadCount + 1) }
                    return
                }
            }
        }

        // Step 1 -> try any self-contained progressive MP4/H.264 stream (no merge required)
        if (fallbackStepForCurrentItem == 1 && !_sessionState.value.isAudioOnly) {
            fallbackStepForCurrentItem = 2
            val prog = metadata.formats.firstOrNull { fmt ->
                !fmt.isAudioOnly &&
                    !fmt.requiresMerge &&
                    fmt.streamUrl.startsWith("http")
            }?.streamUrl?.takeIf { it.isNotBlank() }
                ?: metadata.playbackVideoUrl.takeIf { it.startsWith("http") && !isHlsUrl(it) }
            if (prog != null) {
                val ok = runCatching {
                    val src = buildMediaSource(prog, metaInfo, userAgentOverride = ua)
                    exoPlayer.volume = 1f
                    exoPlayer.setMediaSource(src, positionMs)
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                }.isSuccess
                if (ok) {
                    _sessionState.update { it.copy(errorMessage = null, autoReloadCount = it.autoReloadCount + 1) }
                    return
                }
            }
        }

        // Step 2 -> request fresh signed URLs from WatchViewModel (bypassing cache!)
        if (!_autoReloadRequests.tryEmit(positionMs)) {
            _sessionState.update {
                it.copy(
                    errorMessage = errorText ?: lastPlaybackErrorDetail ?: "Source error — tap Retry to reload.",
                    isPlaying = false,
                    isBuffering = false,
                )
            }
        }
    }

    fun playRemote(
        metadata: VideoMetadata,
        videoUrlOverride: String? = null,
        qualityLabel: String = "Auto",
        videoRequiresMerge: Boolean? = null,
        subtitle: SubtitleOption? = null,
        audioOnly: Boolean = false,
        preservePosition: Boolean = false,
        resumePositionMs: Long? = null,
    ) {
        stopFeedPreview()
        lastRemoteMeta = metadata
        foregroundQualityLabel = qualityLabel
        foregroundVideoUrlOverride = videoUrlOverride
        foregroundVideoRequiresMerge = videoRequiresMerge
        foregroundSubtitle = subtitle
        droppedToAudioOnlyForDataSaver = false
        fallbackStepForCurrentItem = 0
        lastPlaybackErrorDetail = null
        val player = exoPlayer
        val savedPos = resumePositionMs?.coerceAtLeast(0L)
            ?: if (preservePosition) player.currentPosition.coerceAtLeast(0L) else 0L
        val ua = metadata.playbackUserAgent.ifBlank { null }

        val artistLabel = metadata.artist.ifBlank { metadata.uploader.ifBlank { metadata.websiteName } }
        val metaInfo = MediaMetadata.Builder()
            .setTitle(metadata.title)
            .setDisplayTitle(metadata.title)
            .setArtist(artistLabel)
            .setSubtitle(artistLabel)
            .setArtworkUri(metadata.thumbnailUrl.takeIf { it.startsWith("http") }?.let { Uri.parse(it) })
            .build()

        val chosenVideoUrl = if (audioOnly) {
            ""
        } else {
            videoUrlOverride?.takeIf { it.startsWith("http") } ?: metadata.playbackVideoUrl
        }
        val chosenAudioUrl = metadata.playbackAudioUrl
        val subConfigs = buildSubtitleConfigs(subtitle)

        // Check protocol compatibility between video & audio streams.
        // If protocols mismatch (e.g. HLS video vs HTTPS audio), prefer the video-only's
        // paired audio URL if available, otherwise fall back to metadata.playbackVideoUrl
        // (progressive / protocol-matched) instead of dropping audio completely!
        val effectiveVideoUrl: String = chosenVideoUrl
        val matchingAudioUrl: String
        val effectiveRequiresMerge: Boolean
        if (!audioOnly &&
            chosenVideoUrl.isNotBlank() &&
            chosenAudioUrl.isNotBlank() &&
            isHlsUrl(chosenVideoUrl) != isHlsUrl(chosenAudioUrl) &&
            (videoRequiresMerge ?: true)
        ) {
            val altSameProtoAudio = metadata.formats.firstOrNull { fmt ->
                fmt.isAudioOnly &&
                    fmt.streamUrl.startsWith("http") &&
                    isHlsUrl(fmt.streamUrl) == isHlsUrl(chosenVideoUrl)
            }?.streamUrl.orEmpty()
            // Keep the user's exact resolution if matching-protocol audio exists;
            // never pass mismatched HLS + HTTPS into MergingMediaSource (which stalls/errors).
            matchingAudioUrl = altSameProtoAudio
            effectiveRequiresMerge = altSameProtoAudio.isNotBlank()
        } else {
            matchingAudioUrl = chosenAudioUrl
            effectiveRequiresMerge = videoRequiresMerge ?: true
        }

        val shouldMergeAudio = !audioOnly &&
            effectiveVideoUrl.isNotBlank() &&
            matchingAudioUrl.isNotBlank() &&
            matchingAudioUrl != effectiveVideoUrl &&
            effectiveRequiresMerge

        val finalSource: MediaSource = if (audioOnly) {
            val audioTarget = chosenAudioUrl.ifBlank {
                metadata.formats.firstOrNull { it.isAudioOnly && it.streamUrl.startsWith("http") }?.streamUrl.orEmpty()
            }.ifBlank { metadata.playbackVideoUrl }
            if (audioTarget.isBlank()) {
                _sessionState.update { it.copy(errorMessage = "No playable audio stream was returned for this video.") }
                return
            }
            buildMediaSource(audioTarget, metaInfo, userAgentOverride = ua)
        } else if (effectiveVideoUrl.isBlank() && chosenAudioUrl.isBlank()) {
            _sessionState.update { it.copy(errorMessage = "No playable stream URL was returned for this video.") }
            return
        } else if (effectiveVideoUrl.isBlank()) {
            buildMediaSource(chosenAudioUrl, metaInfo, userAgentOverride = ua)
        } else if (shouldMergeAudio) {
            val videoSrc = buildMediaSource(effectiveVideoUrl, metaInfo, subConfigs, userAgentOverride = ua)
            val audioSrc = buildMediaSource(matchingAudioUrl, metaInfo, userAgentOverride = ua)
            MergingMediaSource(videoSrc, audioSrc)
        } else {
            buildMediaSource(effectiveVideoUrl, metaInfo, subConfigs, userAgentOverride = ua)
        }

        val prepareResult = runCatching {
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subtitle == null)
                .apply {
                    if (subtitle != null) {
                        setPreferredTextLanguage(subtitle.code)
                        setSelectUndeterminedTextLanguage(true)
                    }
                }
                .build()
            player.volume = 1f
            player.setMediaSource(finalSource, savedPos)
            player.setPlaybackSpeed(_sessionState.value.playbackSpeed)
            player.prepare()
            player.playWhenReady = true
        }
        if (prepareResult.isFailure) {
            // Safe fallback: try playing the primary URL standalone instead of crashing.
            val fallbackUrl = chosenVideoUrl.ifBlank { chosenAudioUrl }
            if (fallbackUrl.isNotBlank()) {
                runCatching {
                    player.setMediaSource(buildMediaSource(fallbackUrl, metaInfo), savedPos)
                    player.prepare()
                    player.playWhenReady = true
                }.onFailure { err ->
                    _sessionState.update { it.copy(errorMessage = err.message ?: "Unable to start playback.", isPlaying = false) }
                    return
                }
            } else {
                _sessionState.update { it.copy(errorMessage = prepareResult.exceptionOrNull()?.message ?: "Unable to start playback.", isPlaying = false) }
                return
            }
        }

        _sessionState.update {
            it.copy(
                title = metadata.title,
                subtitle = metadata.uploader.ifBlank { metadata.websiteName },
                thumbnailUrl = metadata.thumbnailUrl,
                sourceUrl = metadata.url,
                isLocal = false,
                isAudioOnly = audioOnly,
                activeSubtitleCode = subtitle?.code,
                activeQualityLabel = if (audioOnly) "Audio" else qualityLabel,
                errorMessage = null,
            )
        }

        if (_sessionState.value.backgroundPlayEnabled || audioOnly) {
            ensureMediaSessionConnected()
        }
    }

    fun playLocal(entity: DownloadEntity, resumePositionMs: Long = 0L) {
        stopFeedPreview()
        lastRemoteMeta = null
        droppedToAudioOnlyForDataSaver = false
        fallbackStepForCurrentItem = 0
        _exoPlayer?.let { p ->
            p.trackSelectionParameters = p.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                .clearVideoSizeConstraints()
                .setMaxVideoBitrate(Int.MAX_VALUE)
                .build()
        }
        val uri = when {
            entity.contentUri.isNotBlank() -> Uri.parse(entity.contentUri)
            entity.filePath.isNotBlank() -> Uri.fromFile(File(entity.filePath))
            else -> {
                _sessionState.update { it.copy(errorMessage = "Downloaded file path is missing.") }
                return
            }
        }

        val artistLabel = entity.artist.ifBlank { entity.websiteName }
        val artBytes = if (entity.thumbnailUrl.isBlank()) {
            com.koy.videodownloader.utils.LocalThumbnailHelper.loadEmbeddedArtBytes(
                context = context,
                contentUri = entity.contentUri,
                filePath = entity.filePath,
            )
        } else {
            null
        }
        val metaInfo = MediaMetadata.Builder()
            .setTitle(entity.title)
            .setDisplayTitle(entity.title)
            .setArtist(artistLabel)
            .setSubtitle(artistLabel)
            .setAlbumTitle(entity.album)
            .setArtworkUri(entity.thumbnailUrl.takeIf { it.startsWith("http") }?.let { Uri.parse(it) })
            .apply {
                if (artBytes != null && artBytes.isNotEmpty()) {
                    setArtworkData(artBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                }
            }
            .build()

        val item = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(metaInfo)
            .build()

        val player = exoPlayer
        runCatching {
            player.setMediaItem(item, resumePositionMs.coerceAtLeast(0L))
            player.setPlaybackSpeed(_sessionState.value.playbackSpeed)
            player.prepare()
            player.playWhenReady = true
        }.onFailure { err ->
            _sessionState.update { it.copy(errorMessage = err.message ?: "Unable to play local file.", isPlaying = false) }
            return
        }

        _sessionState.update {
            it.copy(
                title = entity.title,
                subtitle = entity.artist.ifBlank { entity.websiteName },
                thumbnailUrl = entity.thumbnailUrl,
                sourceUrl = entity.url,
                isLocal = true,
                isAudioOnly = entity.isAudioOnly,
                activeSubtitleCode = entity.subtitleLang.ifBlank { null },
                activeQualityLabel = entity.selectedQuality,
                errorMessage = null,
            )
        }

        if (_sessionState.value.backgroundPlayEnabled || entity.isAudioOnly) {
            ensureMediaSessionConnected()
        }
    }

    fun setBackgroundPlayEnabled(enabled: Boolean) {
        _sessionState.update { it.copy(backgroundPlayEnabled = enabled) }
        if (enabled && _exoPlayer?.isPlaying == true) {
            ensureMediaSessionConnected()
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 2.5f)
        _exoPlayer?.setPlaybackSpeed(clamped)
        _sessionState.update { it.copy(playbackSpeed = clamped) }
    }

    fun pauseIfNotBackground() {
        val state = _sessionState.value
        if (!state.backgroundPlayEnabled && !state.isAudioOnly) {
            _exoPlayer?.pause()
        }
    }

    fun stopAndClear() {
        droppedToAudioOnlyForDataSaver = false
        lastRemoteMeta = null
        _exoPlayer?.let { p ->
            p.trackSelectionParameters = p.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                .clearVideoSizeConstraints()
                .setMaxVideoBitrate(Int.MAX_VALUE)
                .build()
            p.stop()
            p.clearMediaItems()
        }
        _sessionState.value = PlayerSessionState(
            backgroundPlayEnabled = _sessionState.value.backgroundPlayEnabled,
            playbackSpeed = _sessionState.value.playbackSpeed,
        )
    }

    /**
     * Connects to MediaPlaybackService via Media3's official SessionToken + MediaController API
     * so lock-screen media controls, artwork, and background audio stay active on Android 12–15
     * without ForegroundServiceDidNotStartInTimeException. Retries automatically if disconnected.
     */
    private fun ensureMediaSessionConnected() {
        val existing = controllerFuture
        if (existing != null && !existing.isCancelled) {
            if (!existing.isDone) return
            val ok = runCatching { existing.get()?.isConnected == true }.getOrDefault(false)
            if (ok) return
        }
        runCatching {
            val token = SessionToken(
                context.applicationContext,
                ComponentName(context.applicationContext, MediaPlaybackService::class.java),
            )
            val future = MediaController.Builder(context.applicationContext, token).buildAsync()
            future.addListener(
                {
                    val connected = runCatching { future.get()?.isConnected == true }.getOrDefault(false)
                    if (!connected) {
                        controllerFuture = null
                    }
                },
                ContextCompat.getMainExecutor(context.applicationContext),
            )
            controllerFuture = future
        }.onFailure {
            controllerFuture = null
        }
    }
}
