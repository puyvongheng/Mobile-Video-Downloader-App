package com.koy.videodownloader.ui.watch

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import com.koy.videodownloader.utils.LocalThumbnailHelper
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.koy.videodownloader.domain.model.AppSettings
import com.koy.videodownloader.domain.model.StreamQualityPreference
import com.koy.videodownloader.domain.model.VideoComment
import com.koy.videodownloader.ui.components.ErrorStateCard
import com.koy.videodownloader.ui.components.MediaSelectionSection
import com.koy.videodownloader.ui.components.YouTubeVideoFeedCard
import com.koy.videodownloader.ui.theme.KoyPrimary
import com.koy.videodownloader.ui.theme.KoySecondary
import com.koy.videodownloader.utils.BrowserCookieSync
import com.koy.videodownloader.utils.ChannelAvatarResolver
import com.koy.videodownloader.utils.FileOpener
import com.koy.videodownloader.utils.Formatters
import com.koy.videodownloader.utils.YouTubeUrlHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
@Composable
fun WatchScreen(
    viewModel: WatchViewModel,
    onBack: () -> Unit,
    onOpenChannel: (String) -> Unit,
    onOpenRelatedVideo: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    isInPipMode: Boolean = false,
    onSetPipEligible: (Boolean) -> Unit = {},
    onEnterPip: () -> Unit = {},
    settings: AppSettings = AppSettings(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    var dragOffsetY by remember { mutableStateOf(0f) }
    var isDraggingDown by remember { mutableStateOf(false) }
    var isMinimizing by remember { mutableStateOf(false) }
    val animatedDragY by animateFloatAsState(
        targetValue = if (isMinimizing) 720f else dragOffsetY,
        animationSpec = spring(
            dampingRatio = 0.86f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "watch_drag_minimize",
    )
    val effectiveDragY = if (isDraggingDown && !isMinimizing) dragOffsetY else animatedDragY
    LaunchedEffect(isMinimizing) {
        if (isMinimizing) {
            delay(175L)
            onBack()
        }
    }
    val triggerSmoothMinimize: () -> Unit = {
        if (!isMinimizing) {
            isDraggingDown = false
            isMinimizing = true
        }
    }

    DisposableEffect(lifecycleOwner, playerViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    playerViewRef?.let { pv ->
                        if (pv.player !== viewModel.playerController.exoPlayer) {
                            pv.player = viewModel.playerController.exoPlayer
                        }
                        pv.onResume()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var qualityMenuOpen by remember { mutableStateOf(false) }
    var ccMenuOpen by remember { mutableStateOf(false) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    var overlayCcMenuOpen by remember { mutableStateOf(false) }
    var overlaySpeedMenuOpen by remember { mutableStateOf(false) }
    var overlayQualityMenuOpen by remember { mutableStateOf(false) }
    var overlayMoreMenuOpen by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var videoPositionMs by remember { mutableStateOf(0L) }
    var videoDurationMs by remember { mutableStateOf(0L) }
    var isVideoSeeking by remember { mutableStateOf(false) }
    var videoSeekFraction by remember { mutableStateOf(0f) }
    var playerSettingsMenuOpen by remember { mutableStateOf(false) }
    var sleepTimerMenuOpen by remember { mutableStateOf(false) }
    var sleepTimerMinutes by remember { mutableStateOf(0) }
    var isMuted by remember { mutableStateOf(false) }
    var isLooping by remember { mutableStateOf(false) }
    var seekFeedbackSide by remember { mutableStateOf(0) } // -1 left rewind, +1 right forward, 0 none
    var seekFeedbackSeconds by remember { mutableStateOf(0) }
    var seekFeedbackNonce by remember { mutableStateOf(0) }
    var forceExoPlayerForUrl by remember(state.sourceUrl) { mutableStateOf(false) }
    var isYouTubeSignedIn by remember { mutableStateOf(false) }

    LaunchedEffect(state.sourceUrl, settings.syncWatchHistoryWithYouTubePlayer) {
        isYouTubeSignedIn = withContext(Dispatchers.IO) {
            BrowserCookieSync.hasYouTubeBrowserSession()
        }
    }

    val youtubeVideoId = remember(state.metadata?.url, state.sourceUrl) {
        YouTubeUrlHelper.extractVideoId(state.metadata?.url)
            ?: YouTubeUrlHelper.extractVideoId(state.sourceUrl)
    }
    val useOfficialYouTubePlayer = settings.syncWatchHistoryWithYouTubePlayer &&
        !forceExoPlayerForUrl &&
        !state.audioOnlyPlayback &&
        state.localEntity == null &&
        isYouTubeSignedIn &&
        youtubeVideoId != null

    LaunchedEffect(useOfficialYouTubePlayer) {
        if (useOfficialYouTubePlayer) {
            viewModel.playerController.exoPlayer.pause()
        }
    }

    // Clear double-tap seek indicator shortly after the last tap.
    LaunchedEffect(seekFeedbackNonce) {
        if (seekFeedbackNonce == 0) return@LaunchedEffect
        delay(650L)
        seekFeedbackSide = 0
        seekFeedbackSeconds = 0
    }

    // Sync ExoPlayer loop mode when user toggles Loop.
    LaunchedEffect(isLooping, state.sourceUrl) {
        viewModel.playerController.exoPlayer.repeatMode = if (isLooping) {
            androidx.media3.common.Player.REPEAT_MODE_ONE
        } else {
            androidx.media3.common.Player.REPEAT_MODE_OFF
        }
    }

    // Sync mute indicator with actual ExoPlayer volume.
    LaunchedEffect(state.sourceUrl) {
        isMuted = viewModel.playerController.exoPlayer.volume == 0f
    }

    // Real Sleep Timer: pauses ExoPlayer when countdown completes.
    LaunchedEffect(sleepTimerMinutes) {
        if (sleepTimerMinutes <= 0) return@LaunchedEffect
        delay(sleepTimerMinutes * 60_000L)
        viewModel.playerController.exoPlayer.pause()
        sleepTimerMinutes = 0
        onShowMessage("Sleep timer paused playback.")
    }

    // Poll ExoPlayer progress smoothly for both Video and Audio/MP3 unified controls.
    LaunchedEffect(state.sourceUrl, state.audioOnlyPlayback, useOfficialYouTubePlayer) {
        if (useOfficialYouTubePlayer) return@LaunchedEffect
        val player = viewModel.playerController.exoPlayer
        while (true) {
            if (!isVideoSeeking) {
                videoPositionMs = player.currentPosition.coerceAtLeast(0L)
                videoDurationMs = player.duration.takeIf { it > 0L } ?: 0L
            }
            delay(400L)
        }
    }

    val anyOverlayMenuOpen = overlayCcMenuOpen ||
        overlaySpeedMenuOpen ||
        overlayQualityMenuOpen ||
        overlayMoreMenuOpen ||
        playerSettingsMenuOpen ||
        sleepTimerMenuOpen

    // Show controls immediately when paused.
    LaunchedEffect(state.playerSession.isPlaying) {
        if (!state.playerSession.isPlaying) {
            controlsVisible = true
        }
    }

    // Auto-hide YouTube overlay controls after 3.5s while playing video (always visible in Audio/MP3 mode or when any menu is open).
    LaunchedEffect(controlsVisible, state.audioOnlyPlayback, state.playerSession.isPlaying, isVideoSeeking, anyOverlayMenuOpen) {
        if (!state.audioOnlyPlayback && controlsVisible && state.playerSession.isPlaying && !isVideoSeeking && !anyOverlayMenuOpen) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    DisposableEffect(state.isFullscreen) {
        val window = activity?.window
        val insetsController = window?.let {
            androidx.core.view.WindowCompat.getInsetsController(it, it.decorView)
        }
        if (state.isFullscreen) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            insetsController?.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            insetsController?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            insetsController?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
    }

    val latestInPipMode by rememberUpdatedState(isInPipMode)
    DisposableEffect(Unit) {
        onSetPipEligible(true)
        viewModel.playerController.setVideoSurfaceVisible(true)
        onDispose {
            onSetPipEligible(false)
            if (!latestInPipMode) {
                viewModel.playerController.setVideoSurfaceVisible(false)
            }
            viewModel.onScreenDisposed()
        }
    }

    // Periodically persist exact watch position every 5 seconds while playing.
    LaunchedEffect(state.playerSession.isPlaying, state.sourceUrl) {
        if (!state.playerSession.isPlaying) return@LaunchedEffect
        while (true) {
            delay(5_000L)
            viewModel.persistCurrentWatchProgress()
        }
    }

    // Notify user once when auto-resumed from saved watch position.
    LaunchedEffect(state.resumedAtLabel) {
        if (state.resumedAtLabel.isNotBlank()) {
            onShowMessage("Resumed from ${state.resumedAtLabel}")
        }
    }

    // Stall watchdog: if ExoPlayer stays buffering at the same timestamp (e.g. 00:05) for 8s,
    // automatically reload fresh signed stream URLs and resume at that exact position.
    LaunchedEffect(state.playerSession.isBuffering, state.localEntity, state.isAutoReloading) {
        if (state.localEntity != null || !state.playerSession.isBuffering || state.isAutoReloading) {
            return@LaunchedEffect
        }
        val startPos = viewModel.playerController.exoPlayer.currentPosition
        delay(8_000L)
        val player = viewModel.playerController.exoPlayer
        if (player.playWhenReady &&
            player.playbackState == androidx.media3.common.Player.STATE_BUFFERING &&
            kotlin.math.abs(player.currentPosition - startPos) < 500L
        ) {
            viewModel.autoReloadRemoteVideo(player.currentPosition.coerceAtLeast(0L))
        }
    }

    BackHandler {
        if (state.isFullscreen) {
            viewModel.setFullscreen(false)
        } else {
            triggerSmoothMinimize()
        }
    }

    val ytRed = Color(0xFFFF0000)
    val speedOptions = remember { listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f) }

    val triggerDoubleTapSeek: (Int) -> Unit = { side ->
        val player = viewModel.playerController.exoPlayer
        val deltaMs = side * 10_000L
        val dur = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (player.currentPosition + deltaMs).coerceIn(0L, dur)
        player.seekTo(target)
        videoPositionMs = target
        seekFeedbackSeconds = if (seekFeedbackSide == side) seekFeedbackSeconds + 10 else 10
        seekFeedbackSide = side
        seekFeedbackNonce += 1
    }

    val playerBox: @Composable (Modifier) -> Unit = { boxModifier ->
        if (useOfficialYouTubePlayer && youtubeVideoId != null) {
            YouTubeOfficialPlayerView(
                videoId = youtubeVideoId,
                startSeconds = (state.resumePositionMs / 1000L).toInt(),
                isFullscreen = state.isFullscreen,
                isInPipMode = isInPipMode,
                onCustomFullscreenChanged = { fs -> viewModel.setFullscreen(fs) },
                onBack = {
                    if (state.isFullscreen) viewModel.setFullscreen(false) else triggerSmoothMinimize()
                },
                onDragDelta = { deltaY ->
                    if (!state.isFullscreen && !isInPipMode && !isMinimizing) {
                        isDraggingDown = true
                        dragOffsetY = (dragOffsetY + deltaY).coerceAtLeast(0f)
                    }
                },
                onDragEnd = {
                    if (!isMinimizing) {
                        isDraggingDown = false
                        if (dragOffsetY > 150f) {
                            triggerSmoothMinimize()
                        } else {
                            dragOffsetY = 0f
                        }
                    }
                },
                onSwitchToExoPlayer = {
                    forceExoPlayerForUrl = true
                    viewModel.startCurrentVideoInExoPlayer()
                    onShowMessage("Switched to Koy ExoPlayer (supports screen-off play & Data Saver).")
                },
                modifier = boxModifier.clipToBounds(),
            )
        } else {
            Box(
                modifier = boxModifier
                    .clipToBounds()
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                if (state.audioOnlyPlayback) {
                    val thumb = state.localEntity?.thumbnailUrl ?: state.metadata?.thumbnailUrl.orEmpty()
                    val localUri = state.localEntity?.contentUri.orEmpty()
                    val localPath = state.localEntity?.filePath.orEmpty()
                    val thumbKey = localUri.ifBlank { localPath }
                    var localCover by remember(thumbKey) {
                        mutableStateOf(LocalThumbnailHelper.getCached(thumbKey))
                    }
                    LaunchedEffect(thumb, thumbKey) {
                        if (thumb.isBlank() && localCover == null && thumbKey.isNotBlank()) {
                            localCover = LocalThumbnailHelper.loadThumbnail(
                                context = context,
                                contentUri = localUri,
                                filePath = localPath,
                                isAudioOnly = true,
                            )
                        }
                    }
                    when {
                        thumb.isNotBlank() -> AsyncImage(
                            model = thumb,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        localCover != null -> Image(
                            bitmap = localCover!!.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        else -> Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(48.dp),
                        )
                    }
                } else {
                    AndroidView(
                        factory = { ctx ->
                            val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop
                            val mainHandler = Handler(Looper.getMainLooper())
                            var downX = 0f
                            var downY = 0f
                            var longPressTriggered = false
                            var draggingDown = false
                            var lastTapTimeMs = 0L
                            var lastTapSide = 0
                            var pendingSingleTap: Runnable? = null
                            val longPressRunnable = Runnable {
                                longPressTriggered = true
                                viewModel.playerController.setHoldSpeedBoost(true)
                            }

                            PlayerView(ctx).apply {
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                                useController = false
                                setShowSubtitleButton(false)
                                player = viewModel.playerController.exoPlayer
                                keepScreenOn = settings.keepScreenOnWhilePlaying && state.playerSession.isPlaying && !state.audioOnlyPlayback

                                @SuppressLint("ClickableViewAccessibility")
                                setOnTouchListener { v, event ->
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_DOWN -> {
                                            downX = event.rawX
                                            downY = event.rawY
                                            longPressTriggered = false
                                            draggingDown = false
                                            mainHandler.postDelayed(longPressRunnable, 380L)
                                            true
                                        }
                                        MotionEvent.ACTION_MOVE -> {
                                            val dx = kotlin.math.abs(event.rawX - downX)
                                            val dy = event.rawY - downY
                                            if (dx > touchSlop || kotlin.math.abs(dy) > touchSlop) {
                                                mainHandler.removeCallbacks(longPressRunnable)
                                            }
                                            if (!longPressTriggered &&
                                                !state.isFullscreen &&
                                                !isInPipMode &&
                                                dy > touchSlop * 2 &&
                                                dy > dx * 1.4f
                                            ) {
                                                draggingDown = true
                                                isDraggingDown = true
                                                dragOffsetY = dy.coerceAtLeast(0f)
                                                true
                                            } else {
                                                false
                                            }
                                        }
                                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                            mainHandler.removeCallbacks(longPressRunnable)
                                            if (longPressTriggered) {
                                                longPressTriggered = false
                                                viewModel.playerController.setHoldSpeedBoost(false)
                                                true
                                            } else if (draggingDown) {
                                                draggingDown = false
                                                isDraggingDown = false
                                                val shouldMinimize = dragOffsetY > 150f
                                                if (shouldMinimize) {
                                                    triggerSmoothMinimize()
                                                } else {
                                                    dragOffsetY = 0f
                                                }
                                                true
                                            } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                                                val now = android.os.SystemClock.uptimeMillis()
                                                val tapSide = if (event.x < v.width / 2f) -1 else 1
                                                if (now - lastTapTimeMs <= 280L && lastTapSide == tapSide) {
                                                    pendingSingleTap?.let { mainHandler.removeCallbacks(it) }
                                                    pendingSingleTap = null
                                                    lastTapTimeMs = 0L
                                                    triggerDoubleTapSeek(tapSide)
                                                } else {
                                                    lastTapTimeMs = now
                                                    lastTapSide = tapSide
                                                    pendingSingleTap?.let { mainHandler.removeCallbacks(it) }
                                                    val r = Runnable {
                                                        controlsVisible = !controlsVisible
                                                        pendingSingleTap = null
                                                    }
                                                    pendingSingleTap = r
                                                    mainHandler.postDelayed(r, 230L)
                                                }
                                                true
                                            } else {
                                                true
                                            }
                                        }
                                        else -> false
                                    }
                                }

                                playerViewRef = this
                            }
                        },
                        update = { view ->
                            if (view.player !== viewModel.playerController.exoPlayer) {
                                view.player = viewModel.playerController.exoPlayer
                            }
                            view.keepScreenOn = settings.keepScreenOnWhilePlaying && state.playerSession.isPlaying && !state.audioOnlyPlayback
                            playerViewRef = view
                        },
                        onRelease = { view ->
                            view.setOnTouchListener(null)
                            view.keepScreenOn = false
                            view.player = null
                            if (playerViewRef === view) playerViewRef = null
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Double-tap Left/Right Seek (-10s / +10s) YouTube ripple feedback
                if (seekFeedbackSide != 0 && !isInPipMode) {
                    val isLeft = seekFeedbackSide < 0
                    Box(
                        modifier = Modifier
                            .fillMaxSize(),
                    ) {
                        Box(
                            modifier = Modifier
                                .align(if (isLeft) Alignment.CenterStart else Alignment.CenterEnd)
                                .fillMaxWidth(0.45f)
                                .fillMaxSize()
                                .background(
                                    Color.White.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(
                                        topStart = if (isLeft) 0.dp else 140.dp,
                                        bottomStart = if (isLeft) 0.dp else 140.dp,
                                        topEnd = if (isLeft) 140.dp else 0.dp,
                                        bottomEnd = if (isLeft) 140.dp else 0.dp,
                                    ),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    imageVector = if (isLeft) Icons.Rounded.Replay10 else Icons.Rounded.Forward10,
                                    contentDescription = if (isLeft) "Rewind 10 seconds" else "Forward 10 seconds",
                                    tint = Color.White,
                                    modifier = Modifier.size(32.dp),
                                )
                                Text(
                                    text = "${if (isLeft) "-" else "+"}${seekFeedbackSeconds}s",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }

                // YouTube-parity Overlay Controls (Top Bar + Center Transport + Bottom Scrubber Bar)
                if (!isInPipMode) {
                    val player = viewModel.playerController.exoPlayer
                    val displayedFraction = if (isVideoSeeking) {
                        videoSeekFraction
                    } else if (videoDurationMs > 0L) {
                        (videoPositionMs.toFloat() / videoDurationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val showControlsNow = state.audioOnlyPlayback || controlsVisible

                    AnimatedVisibility(
                        visible = showControlsNow,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.34f)),
                        ) {
                            // Top Bar: Back (left) · Loop, Cast/Browser, CC, Settings, Overflow (right)
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
                                        ),
                                    )
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                IconButton(
                                    onClick = {
                                        if (state.isFullscreen) viewModel.setFullscreen(false) else triggerSmoothMinimize()
                                    },
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Minimize",
                                        tint = Color.White,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    IconButton(
                                        onClick = {
                                            isLooping = !isLooping
                                            onShowMessage(if (isLooping) "Loop enabled" else "Loop off")
                                        },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (isLooping) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                            contentDescription = if (isLooping) "Loop On" else "Loop Off",
                                            tint = if (isLooping) ytRed else Color.White,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }

                                    if (state.sourceUrl.startsWith("http")) {
                                        IconButton(
                                            onClick = {
                                                onShowMessage("Opening in Koy Browser…")
                                                onOpenInBrowser(state.sourceUrl)
                                            },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Cast,
                                                contentDescription = "Cast / Open in Browser",
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }

                                    val subs = state.metadata?.subtitles.orEmpty()
                                    if (subs.isNotEmpty()) {
                                        Box {
                                            IconButton(
                                                onClick = { overlayCcMenuOpen = true },
                                                modifier = Modifier.size(34.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ClosedCaption,
                                                    contentDescription = "Captions",
                                                    tint = if (state.activeStreamSubtitle != null) ytRed else Color.White,
                                                    modifier = Modifier.size(21.dp),
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = overlayCcMenuOpen,
                                                onDismissRequest = { overlayCcMenuOpen = false },
                                                modifier = Modifier.background(Color(0xFF1E1E1E)),
                                            ) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            "Off",
                                                            color = if (state.activeStreamSubtitle == null) ytRed else Color.White,
                                                        )
                                                    },
                                                    onClick = {
                                                        viewModel.switchLiveSubtitle(null)
                                                        overlayCcMenuOpen = false
                                                    },
                                                )
                                                subs.forEach { sub ->
                                                    val lbl = if (sub.isAuto) "${sub.label} (Auto)" else sub.label
                                                    val isSelected = state.activeStreamSubtitle?.code == sub.code
                                                    DropdownMenuItem(
                                                        text = { Text(lbl, color = if (isSelected) ytRed else Color.White) },
                                                        onClick = {
                                                            viewModel.switchLiveSubtitle(sub)
                                                            overlayCcMenuOpen = false
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Box {
                                        IconButton(
                                            onClick = { playerSettingsMenuOpen = true },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Settings,
                                                contentDescription = "Player settings",
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = playerSettingsMenuOpen,
                                            onDismissRequest = { playerSettingsMenuOpen = false },
                                            modifier = Modifier.background(Color(0xFF1E1E1E)),
                                        ) {
                                            DropdownMenuItem(
                                                leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                                                text = {
                                                    Row(
                                                        modifier = Modifier.width(190.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Text("Quality", color = Color.White)
                                                        Text(
                                                            text = "${state.activeStreamQualityLabel} ›",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color(0xFFAAAAAA),
                                                        )
                                                    }
                                                },
                                                onClick = {
                                                    playerSettingsMenuOpen = false
                                                    overlayQualityMenuOpen = true
                                                },
                                            )
                                            DropdownMenuItem(
                                                leadingIcon = { Icon(Icons.Rounded.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                                                text = {
                                                    Row(
                                                        modifier = Modifier.width(190.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Text("Playback speed", color = Color.White)
                                                        Text(
                                                            text = if (state.playerSession.playbackSpeed == 1.0f) "Normal ›" else "${state.playerSession.playbackSpeed}x ›",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color(0xFFAAAAAA),
                                                        )
                                                    }
                                                },
                                                onClick = {
                                                    playerSettingsMenuOpen = false
                                                    overlaySpeedMenuOpen = true
                                                },
                                            )
                                            DropdownMenuItem(
                                                leadingIcon = { Icon(Icons.Rounded.NightlightRound, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                                                text = {
                                                    Row(
                                                        modifier = Modifier.width(190.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Text("Sleep timer", color = Color.White)
                                                        Text(
                                                            text = if (sleepTimerMinutes > 0) "${sleepTimerMinutes}m ›" else "Off ›",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color(0xFFAAAAAA),
                                                        )
                                                    }
                                                },
                                                onClick = {
                                                    playerSettingsMenuOpen = false
                                                    sleepTimerMenuOpen = true
                                                },
                                            )
                                            if (state.metadata != null) {
                                                DropdownMenuItem(
                                                    leadingIcon = { Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                                                    text = { Text(if (state.audioOnlyPlayback) "Switch to Video" else "Audio only", color = Color.White) },
                                                    onClick = {
                                                        playerSettingsMenuOpen = false
                                                        viewModel.toggleAudioOnlyMode()
                                                    },
                                                )
                                            }
                                        }
                                        DropdownMenu(
                                            expanded = overlaySpeedMenuOpen,
                                            onDismissRequest = { overlaySpeedMenuOpen = false },
                                            modifier = Modifier.background(Color(0xFF1E1E1E)),
                                        ) {
                                            speedOptions.forEach { spd ->
                                                val lbl = if (spd == 1.0f) "Normal" else "${spd}x"
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            lbl,
                                                            color = if (state.playerSession.playbackSpeed == spd) ytRed else Color.White,
                                                        )
                                                    },
                                                    onClick = {
                                                        viewModel.setPlaybackSpeed(spd)
                                                        overlaySpeedMenuOpen = false
                                                    },
                                                )
                                            }
                                        }
                                        DropdownMenu(
                                            expanded = overlayQualityMenuOpen,
                                            onDismissRequest = { overlayQualityMenuOpen = false },
                                            modifier = Modifier.background(Color(0xFF1E1E1E)),
                                        ) {
                                            listOf(
                                                StreamQualityPreference.ULTRA_SAVER_144P to "144p · Data Saver",
                                                StreamQualityPreference.SAVER_240P to "240p · Low Data",
                                                StreamQualityPreference.DATA_SAVER_360P to "360p · Saver",
                                            ).forEach { (preset, lbl) ->
                                                DropdownMenuItem(
                                                    text = { Text(lbl, color = Color.White) },
                                                    onClick = {
                                                        viewModel.applyDataSaverPreset(preset)
                                                        overlayQualityMenuOpen = false
                                                    },
                                                )
                                            }
                                            val fmts = state.metadata?.formats.orEmpty().filter {
                                                !it.isAudioOnly && it.streamUrl.startsWith("http")
                                            }
                                            if (fmts.isNotEmpty()) {
                                                HorizontalDivider(color = Color.White.copy(alpha = 0.15f))
                                                fmts.forEach { fmt ->
                                                    val active = state.activeStreamHeight == fmt.height && fmt.height != null
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                "${fmt.label} (${fmt.ext.uppercase()})",
                                                                color = if (active) ytRed else Color.White,
                                                            )
                                                        },
                                                        onClick = {
                                                            viewModel.switchStreamQuality(fmt)
                                                            overlayQualityMenuOpen = false
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                        DropdownMenu(
                                            expanded = sleepTimerMenuOpen,
                                            onDismissRequest = { sleepTimerMenuOpen = false },
                                            modifier = Modifier.background(Color(0xFF1E1E1E)),
                                        ) {
                                            listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 60 to "60 min").forEach { (mins, label) ->
                                                DropdownMenuItem(
                                                    text = { Text(label, color = if (sleepTimerMinutes == mins) ytRed else Color.White) },
                                                    onClick = {
                                                        sleepTimerMinutes = mins
                                                        sleepTimerMenuOpen = false
                                                        onShowMessage(if (mins > 0) "Sleep timer set for $mins min" else "Sleep timer turned off")
                                                    },
                                                )
                                            }
                                        }
                                    }

                                    Box {
                                        IconButton(
                                            onClick = { overlayMoreMenuOpen = true },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.MoreVert,
                                                contentDescription = "More options",
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = overlayMoreMenuOpen,
                                            onDismissRequest = { overlayMoreMenuOpen = false },
                                            modifier = Modifier.background(Color(0xFF1E1E1E)),
                                        ) {
                                            if (!state.audioOnlyPlayback) {
                                                DropdownMenuItem(
                                                    leadingIcon = { Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                                                    text = { Text("Picture-in-Picture", color = Color.White) },
                                                    onClick = {
                                                        overlayMoreMenuOpen = false
                                                        onEnterPip()
                                                    },
                                                )
                                            }
                                            DropdownMenuItem(
                                                leadingIcon = { Icon(Icons.Rounded.Repeat, contentDescription = null, tint = if (isLooping) ytRed else Color.White, modifier = Modifier.size(18.dp)) },
                                                text = { Text(if (isLooping) "Loop: On" else "Loop: Off", color = Color.White) },
                                                onClick = {
                                                    isLooping = !isLooping
                                                    overlayMoreMenuOpen = false
                                                    onShowMessage(if (isLooping) "Loop enabled" else "Loop off")
                                                },
                                            )
                                            if (state.sourceUrl.startsWith("http")) {
                                                DropdownMenuItem(
                                                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                                                    text = { Text("Share link", color = Color.White) },
                                                    onClick = {
                                                        overlayMoreMenuOpen = false
                                                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                            type = "text/plain"
                                                            putExtra(android.content.Intent.EXTRA_TEXT, state.sourceUrl)
                                                        }
                                                        runCatching {
                                                            context.startActivity(android.content.Intent.createChooser(send, "Share video"))
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Center Transport Controls: Previous · Large Play/Pause · Next
                            if (!state.isLoading && !state.isAutoReloading) {
                                Row(
                                    modifier = Modifier.align(Alignment.Center),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                                ) {
                                    IconButton(
                                        onClick = { viewModel.playPreviousVideo() },
                                        modifier = Modifier
                                            .size(44.dp)
                                            .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                                    ) {
                                        Icon(
                                            Icons.Rounded.SkipPrevious,
                                            contentDescription = "Previous video",
                                            tint = Color.White,
                                            modifier = Modifier.size(28.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = { if (player.isPlaying) player.pause() else player.play() },
                                        modifier = Modifier
                                            .size(60.dp)
                                            .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                                    ) {
                                        Icon(
                                            imageVector = if (state.playerSession.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (state.playerSession.isPlaying) "Pause" else "Play",
                                            tint = Color.White,
                                            modifier = Modifier.size(38.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.playNextVideo() },
                                        modifier = Modifier
                                            .size(44.dp)
                                            .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                                    ) {
                                        Icon(
                                            Icons.Rounded.SkipNext,
                                            contentDescription = "Next video",
                                            tint = Color.White,
                                            modifier = Modifier.size(28.dp),
                                        )
                                    }
                                }
                            }

                            // Bottom Bar: Timestamp + Mute (left) · Fullscreen (right) + #FF0000 Scrubber
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)),
                                        ),
                                    )
                                    .padding(top = 12.dp, bottom = 2.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(34.dp)
                                        .padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        val shownPos = if (isVideoSeeking && videoDurationMs > 0L) {
                                            (videoSeekFraction * videoDurationMs).toLong()
                                        } else {
                                            videoPositionMs
                                        }
                                        val timeLabel = if (videoDurationMs > 0L) {
                                            "${Formatters.formatDuration((shownPos / 1000L).toInt())} / ${Formatters.formatDuration((videoDurationMs / 1000L).toInt())}"
                                        } else {
                                            Formatters.formatDuration((shownPos / 1000L).toInt())
                                        }
                                        Text(
                                            text = timeLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            maxLines = 1,
                                        )
                                        IconButton(
                                            onClick = {
                                                isMuted = !isMuted
                                                player.volume = if (isMuted) 0f else 1f
                                            },
                                            modifier = Modifier.size(30.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                                contentDescription = if (isMuted) "Unmute" else "Mute",
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        IconButton(
                                            onClick = { viewModel.toggleFullscreen() },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (state.isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                                contentDescription = if (state.isFullscreen) "Exit Fullscreen" else "Fullscreen",
                                                tint = Color.White,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                    }
                                }

                                Slider(
                                    value = displayedFraction,
                                    onValueChange = { frac ->
                                        isVideoSeeking = true
                                        videoSeekFraction = frac
                                    },
                                    onValueChangeFinished = {
                                        if (videoDurationMs > 0L) {
                                            val target = (videoSeekFraction * videoDurationMs).toLong().coerceIn(0L, videoDurationMs)
                                            player.seekTo(target)
                                            videoPositionMs = target
                                        }
                                        isVideoSeeking = false
                                    },
                                    enabled = videoDurationMs > 0L,
                                    colors = SliderDefaults.colors(
                                        thumbColor = ytRed,
                                        activeTrackColor = ytRed,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.35f),
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(16.dp)
                                        .padding(horizontal = 4.dp),
                                )
                            }
                        }
                    }

                    // Thin #FF0000 progress line along the very bottom edge when controls are hidden
                    if (!showControlsNow && videoDurationMs > 0L) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(2.5.dp)
                                .background(Color.White.copy(alpha = 0.25f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(displayedFraction)
                                    .height(2.5.dp)
                                    .background(ytRed),
                            )
                        }
                    }
                }

                if (state.playerSession.isSpeedBoosting && !isInPipMode) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.Black.copy(alpha = 0.78f),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp),
                    ) {
                        Text(
                            text = "2x ▸▸",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                        )
                    }
                }

                if ((state.isLoading || state.isAutoReloading) && !isInPipMode) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CircularProgressIndicator(color = KoyPrimary)
                        if (state.isAutoReloading) {
                            Text(
                                text = "Reconnecting stream (${state.autoReloadAttempt}/3)…",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                            )
                        }
                    }
                }
            }
        }
    }

    val listState = rememberLazyListState()
    val shouldLoadMoreRelated by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 3
        }
    }
    LaunchedEffect(shouldLoadMoreRelated, state.hasMoreRelated) {
        if (shouldLoadMoreRelated && state.hasMoreRelated) {
            viewModel.loadMoreRelated()
        }
    }

    val isExpandedPlayer = state.isFullscreen || isInPipMode
    val dragProgress = if (isExpandedPlayer) 0f else (effectiveDragY / 420f).coerceIn(0f, 1f)
    Column(modifier = Modifier.fillMaxSize()) {
        playerBox(
            if (isExpandedPlayer) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (useOfficialYouTubePlayer) 16f / 10.6f else 16f / 9f)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(1f, 0.5f)
                        translationY = effectiveDragY
                        translationX = -dragProgress * 18f
                        val scale = 1f - (dragProgress * 0.44f)
                        scaleX = scale
                        scaleY = scale
                        alpha = (1f - dragProgress * 0.25f).coerceIn(0.65f, 1f)
                        shape = RoundedCornerShape((dragProgress * 16f).dp)
                        clip = dragProgress > 0.01f
                        shadowElevation = dragProgress * 16f
                    }
            },
        )

        if (!isExpandedPlayer) {
            LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = (1f - dragProgress * 1.45f).coerceIn(0f, 1f)
                    translationY = effectiveDragY * 0.35f
                },
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "watch_header") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                ErrorStateCard(message = err, onRetry = { viewModel.retry() })
            }
            state.playerSession.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                ErrorStateCard(message = err, onRetry = { viewModel.retry() })
            }

            val title = state.localEntity?.title ?: state.metadata?.title ?: if (state.isLoading) "Loading video…" else "Player"
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )

            val metaLine = buildList {
                state.localEntity?.let {
                    add("Offline · ${it.selectedFormat.uppercase()} · ${it.selectedQuality}")
                    if (it.subtitleLang.isNotBlank()) add("CC ${it.subtitleLang.uppercase()}")
                }
                state.metadata?.let { m ->
                    val views = Formatters.formatViews(m.viewCount)
                    if (views.isNotBlank()) add(views)
                    if (m.websiteName.isNotBlank()) add(m.websiteName)
                    add(if (state.isOnWifi) "Wi-Fi" else "Mobile Data")
                }
            }.joinToString(" · ")
            if (metaLine.isNotBlank()) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val currentMeta = state.metadata
            val currentLocal = state.localEntity

            // Official YouTube-style Channel row with real avatar, subscriber count, Subscribe + Notification Bell
            if (currentMeta != null && currentMeta.uploader.isNotBlank()) {
                var resolvedWatchAvatar by remember(currentMeta.channelUrl, state.channelAvatarUrl) {
                    mutableStateOf(
                        state.channelAvatarUrl.takeIf { it.startsWith("http") }
                            ?: currentMeta.channelAvatarUrl.takeIf { it.startsWith("http") }
                            ?: ChannelAvatarResolver.getCached(currentMeta.channelUrl).orEmpty(),
                    )
                }
                LaunchedEffect(currentMeta.channelUrl, state.channelAvatarUrl) {
                    if (state.channelAvatarUrl.startsWith("http")) {
                        resolvedWatchAvatar = state.channelAvatarUrl
                    } else if (resolvedWatchAvatar.isBlank() && currentMeta.channelUrl.startsWith("http")) {
                        val fetched = ChannelAvatarResolver.resolveAvatar(currentMeta.channelUrl)
                        if (fetched.isNotBlank()) resolvedWatchAvatar = fetched
                    }
                }

                val subBg by animateColorAsState(
                    targetValue = if (state.isChannelSubscribed) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onBackground
                    },
                    label = "watch_sub_bg",
                )
                val subFg by animateColorAsState(
                    targetValue = if (state.isChannelSubscribed) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.background
                    },
                    label = "watch_sub_fg",
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(enabled = currentMeta.channelUrl.isNotBlank()) {
                                onOpenChannel(currentMeta.channelUrl)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(KoyPrimary, KoySecondary))),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (resolvedWatchAvatar.startsWith("http")) {
                                val avatarReq = remember(resolvedWatchAvatar) {
                                    ImageRequest.Builder(context)
                                        .data(resolvedWatchAvatar)
                                        .size(120, 120)
                                        .crossfade(false)
                                        .build()
                                }
                                AsyncImage(
                                    model = avatarReq,
                                    contentDescription = currentMeta.uploader,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Text(
                                    text = currentMeta.uploader.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "C",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentMeta.uploader,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subCountLabel = Formatters.formatCount(state.channelSubscriberCount)
                            if (subCountLabel.isNotBlank()) {
                                Text(
                                    text = "$subCountLabel subscribers",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = subBg,
                        border = if (state.isChannelSubscribed) {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        } else null,
                        modifier = Modifier.clickable {
                            val nowSubscribed = viewModel.toggleChannelSubscription()
                            onShowMessage(
                                if (nowSubscribed) "Subscribed to ${currentMeta.uploader}"
                                else "Unsubscribed from ${currentMeta.uploader}",
                            )
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (state.isChannelSubscribed) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = subFg,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                            Text(
                                text = if (state.isChannelSubscribed) "Subscribed" else "Subscribe",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = subFg,
                                maxLines = 1,
                            )
                        }
                    }

                    AnimatedVisibility(visible = state.isChannelSubscribed) {
                        val bellBg by animateColorAsState(
                            targetValue = if (state.channelNotificationsEnabled) {
                                KoyPrimary.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            label = "watch_bell_bg",
                        )
                        Row {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = CircleShape,
                                color = bellBg,
                                border = BorderStroke(
                                    1.dp,
                                    if (state.channelNotificationsEnabled) {
                                        KoyPrimary
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                    },
                                ),
                                modifier = Modifier
                                    .size(32.dp)
                                    .clickable {
                                        val enabled = viewModel.toggleChannelNotifications()
                                        onShowMessage(
                                            if (enabled) "Notifications ON for ${currentMeta.uploader}"
                                            else "Notifications muted for ${currentMeta.uploader}",
                                        )
                                    },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (state.channelNotificationsEnabled) {
                                            Icons.Rounded.NotificationsActive
                                        } else {
                                            Icons.Outlined.Notifications
                                        },
                                        contentDescription = if (state.channelNotificationsEnabled) "Notifications On" else "Notifications Off",
                                        tint = if (state.channelNotificationsEnabled) {
                                            KoyPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Official YouTube-style dark pill Engagement & Controls Row
            val pillBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (currentMeta != null) {
                    if (!settings.hideLikeDislike) {
                        val baseLikes = currentMeta.likeCount + if (state.isLiked) 1L else 0L
                        val likeLabel = Formatters.formatCount(baseLikes).ifBlank { "Like" }
                        // Joined YouTube Like | Dislike pill
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = pillBg,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Row(
                                    modifier = Modifier
                                        .clickable {
                                            viewModel.toggleLike()
                                            if (!state.isLiked) {
                                                onShowMessage("Liked locally. Tap Save/Browser to sync with your Google account.")
                                            }
                                        }
                                        .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = if (state.isLiked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                                        contentDescription = "Like",
                                        tint = if (state.isLiked) KoyPrimary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = likeLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(18.dp)
                                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                                )
                                Box(
                                    modifier = Modifier
                                        .clickable { viewModel.toggleDislike() }
                                        .padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
                                ) {
                                    Icon(
                                        imageVector = if (state.isDisliked) Icons.Rounded.ThumbDown else Icons.Outlined.ThumbDown,
                                        contentDescription = "Dislike",
                                        tint = if (state.isDisliked) KoyPrimary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (state.showDownloadPanel) KoyPrimary else pillBg,
                        modifier = Modifier.clickable { viewModel.toggleDownloadPanel() },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = null,
                                tint = if (state.showDownloadPanel) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Download",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (state.showDownloadPanel) Color.White else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    if (state.sourceUrl.startsWith("http")) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = pillBg,
                            modifier = Modifier.clickable {
                                onShowMessage("Opening in Koy Browser to save/like on your Google account…")
                                onOpenInBrowser(state.sourceUrl)
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.BookmarkAdd,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    "Save",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                WatchActionPill(
                    label = "BG Play",
                    icon = Icons.Rounded.Headphones,
                    selected = state.playerSession.backgroundPlayEnabled,
                    pillBg = pillBg,
                    onClick = viewModel::toggleBackgroundPlay,
                )
                if (!state.audioOnlyPlayback) {
                    WatchActionPill(
                        label = "PiP",
                        icon = Icons.Rounded.PictureInPictureAlt,
                        selected = false,
                        pillBg = pillBg,
                        onClick = onEnterPip,
                    )
                }

                if (currentMeta != null) {
                    WatchActionPill(
                        label = "Audio Only",
                        icon = Icons.Rounded.MusicNote,
                        selected = state.audioOnlyPlayback,
                        pillBg = pillBg,
                        onClick = viewModel::toggleAudioOnlyMode,
                    )

                    val playableVideoFormats = currentMeta.formats.filter {
                        !it.isAudioOnly && it.streamUrl.startsWith("http")
                    }
                    if (playableVideoFormats.isNotEmpty()) {
                        Box {
                            val dataRate = Formatters.estimateDataRateLabel(state.activeStreamHeight)
                            WatchActionPill(
                                label = "${state.activeStreamQualityLabel} · $dataRate",
                                icon = if ((state.activeStreamHeight ?: 999) <= 360) {
                                    Icons.Rounded.DataSaverOn
                                } else {
                                    Icons.Rounded.Tune
                                },
                                selected = (state.activeStreamHeight ?: 999) <= 360,
                                pillBg = pillBg,
                                onClick = { qualityMenuOpen = true },
                            )
                            DropdownMenu(expanded = qualityMenuOpen, onDismissRequest = { qualityMenuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Ultra Saver (144p · ~1 MB/min)") },
                                    onClick = {
                                        viewModel.applyDataSaverPreset(StreamQualityPreference.ULTRA_SAVER_144P)
                                        qualityMenuOpen = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Low Data (240p · ~2 MB/min)") },
                                    onClick = {
                                        viewModel.applyDataSaverPreset(StreamQualityPreference.SAVER_240P)
                                        qualityMenuOpen = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Data Saver (360p · ~4 MB/min)") },
                                    onClick = {
                                        viewModel.applyDataSaverPreset(StreamQualityPreference.DATA_SAVER_360P)
                                        qualityMenuOpen = false
                                    },
                                )
                                HorizontalDivider()
                                playableVideoFormats.forEach { fmt ->
                                    val rate = Formatters.estimateDataRateLabel(fmt.height)
                                    DropdownMenuItem(
                                        text = { Text("${fmt.label} (${fmt.ext.uppercase()}) · $rate") },
                                        onClick = {
                                            viewModel.switchStreamQuality(fmt)
                                            qualityMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    if (currentMeta.subtitles.isNotEmpty()) {
                        Box {
                            WatchActionPill(
                                label = state.activeStreamSubtitle?.code?.uppercase() ?: "CC",
                                icon = Icons.Rounded.ClosedCaption,
                                selected = state.activeStreamSubtitle != null,
                                pillBg = pillBg,
                                onClick = { ccMenuOpen = true },
                            )
                            DropdownMenu(expanded = ccMenuOpen, onDismissRequest = { ccMenuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Off") },
                                    onClick = {
                                        viewModel.switchLiveSubtitle(null)
                                        ccMenuOpen = false
                                    },
                                )
                                currentMeta.subtitles.forEach { sub ->
                                    val label = if (sub.isAuto) "${sub.label} (Auto)" else sub.label
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        onClick = {
                                            viewModel.switchLiveSubtitle(sub)
                                            ccMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                Box {
                    WatchActionPill(
                        label = "${state.playerSession.playbackSpeed}x",
                        icon = Icons.Rounded.Speed,
                        selected = state.playerSession.playbackSpeed != 1.0f,
                        pillBg = pillBg,
                        onClick = { speedMenuOpen = true },
                    )
                    DropdownMenu(expanded = speedMenuOpen, onDismissRequest = { speedMenuOpen = false }) {
                        speedOptions.forEach { spd ->
                            val lbl = if (spd == 1.0f) "Normal (1.0x)" else "${spd}x"
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        lbl,
                                        color = if (state.playerSession.playbackSpeed == spd) ytRed else MaterialTheme.colorScheme.onSurface,
                                    )
                                },
                                onClick = {
                                    viewModel.setPlaybackSpeed(spd)
                                    speedMenuOpen = false
                                },
                            )
                        }
                    }
                }

                WatchActionPill(
                    label = if (isLooping) "Loop On" else "Loop",
                    icon = if (isLooping) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    selected = isLooping,
                    pillBg = pillBg,
                    onClick = {
                        isLooping = !isLooping
                        onShowMessage(if (isLooping) "Loop enabled" else "Loop off")
                    },
                )

                if (youtubeVideoId != null && state.localEntity == null && settings.syncWatchHistoryWithYouTubePlayer) {
                    WatchActionPill(
                        label = if (useOfficialYouTubePlayer) "YT Sync ON" else "YT Sync",
                        icon = Icons.Rounded.Cast,
                        selected = useOfficialYouTubePlayer,
                        pillBg = pillBg,
                        onClick = {
                            if (!isYouTubeSignedIn) {
                                onShowMessage("Sign in to Google/YouTube in Koy Browser to sync Watch History.")
                                onOpenInBrowser(BrowserCookieSync.YOUTUBE_SIGN_IN_URL)
                            } else if (useOfficialYouTubePlayer) {
                                forceExoPlayerForUrl = true
                                viewModel.startCurrentVideoInExoPlayer()
                                onShowMessage("Switched to Koy ExoPlayer for this video.")
                            } else {
                                forceExoPlayerForUrl = false
                                viewModel.playerController.exoPlayer.pause()
                                onShowMessage("Switched to official YouTube player for Watch History sync.")
                            }
                        },
                    )
                }

                if (currentLocal != null) {
                    WatchActionPill(
                        label = "Share",
                        icon = Icons.Rounded.Share,
                        selected = false,
                        pillBg = pillBg,
                        onClick = {
                            FileOpener.shareFile(
                                context,
                                currentLocal.contentUri,
                                currentLocal.filePath,
                                currentLocal.mimeType,
                                currentLocal.title,
                            ).onFailure { onShowMessage(it.message ?: "Unable to share file.") }
                        },
                    )
                } else if (state.sourceUrl.startsWith("http")) {
                    WatchActionPill(
                        label = "Share",
                        icon = Icons.Rounded.Share,
                        selected = false,
                        pillBg = pillBg,
                        onClick = {
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_TEXT, state.sourceUrl)
                            }
                            runCatching {
                                context.startActivity(android.content.Intent.createChooser(send, "Share video"))
                            }.onFailure { onShowMessage(it.message ?: "Unable to share link.") }
                        },
                    )
                }

                if (state.sourceUrl.startsWith("http")) {
                    WatchActionPill(
                        label = "Browser",
                        icon = Icons.Rounded.Language,
                        selected = false,
                        pillBg = pillBg,
                        onClick = { onOpenInBrowser(state.sourceUrl) },
                    )
                }
            }

            // Expandable Download Panel (MP4 / MP3 + CC Khmer/Chinese/English)
            AnimatedVisibility(visible = state.showDownloadPanel && currentMeta != null) {
                currentMeta?.let { meta ->
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MediaSelectionSection(
                            metadata = meta,
                            selectedMode = state.selectedMode,
                            enqueuingFormatIds = state.enqueuingFormatIds,
                            existingDownloads = state.matchingDownloads,
                            selectedSubtitle = state.selectedSubtitle,
                            onModeSelected = viewModel::onModeSelected,
                            onSubtitleSelected = viewModel::onSubtitleSelected,
                            onFormatTap = { fmt -> viewModel.onFormatOneTap(fmt, onShowMessage) },
                            onDeleteDownload = { taskId -> viewModel.deleteDownload(taskId, onShowMessage) },
                            onPlaylistEntryTap = { entry -> onOpenRelatedVideo(entry.url) },
                        )
                        if (state.matchingDownloads.isNotEmpty()) {
                            OutlinedButton(
                                onClick = onOpenDownloads,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Open Downloads (${state.matchingDownloads.size})")
                            }
                        }
                    }
                }
            }

            // Description preview
            if (!settings.hideDescription) {
                currentMeta?.description?.takeIf { it.isNotBlank() }?.let { desc ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            // YouTube-style Comments Card (lazy-loaded via yt-dlp)
            if (!settings.hideComments && currentMeta != null && state.sourceUrl.startsWith("http")) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.toggleComments() },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Comment,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                val countLabel = Formatters.formatCount(state.commentsTotalCount)
                                Text(
                                    text = if (countLabel.isNotBlank()) "Comments · $countLabel" else "Comments",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Icon(
                                imageVector = if (state.commentsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = "Toggle comments",
                            )
                        }

                        AnimatedVisibility(visible = state.commentsExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    TextButton(onClick = { onOpenInBrowser(state.sourceUrl) }) {
                                        Text("Like / Comment in Browser")
                                    }
                                }

                                if (state.isLoadingComments) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Loading comments…", style = MaterialTheme.typography.bodySmall)
                                    }
                                } else if (!state.commentsError.isNullOrBlank()) {
                                    ErrorStateCard(
                                        message = state.commentsError!!,
                                        onRetry = { viewModel.reloadComments() },
                                    )
                                } else if (state.comments.isEmpty()) {
                                    Text(
                                        text = "No comments returned for this video.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    state.comments.forEach { comment ->
                                        CommentItemRow(comment = comment)
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            } // end watch_header Column
            } // end watch_header item

            // YouTube-style Playlist Queue Card (when playing a multi-video playlist)
            val activePlaylistEntries = state.metadata?.playlistEntries.orEmpty()
            if (activePlaylistEntries.size > 1) {
                item(key = "watch_playlist_queue") {
                    var playlistExpanded by remember { mutableStateOf(true) }
                    val activeUrl = state.metadata?.url ?: state.sourceUrl
                    val currentIndex = activePlaylistEntries
                        .indexOfFirst { it.url == activeUrl || it.url == state.sourceUrl }
                        .coerceAtLeast(0)
                    val playlistTitle = state.metadata?.playlistTitle?.ifBlank { "Playlist" } ?: "Playlist"
                    val playlistAuthor = state.metadata?.uploader.orEmpty()

                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Header: Playlist title · 2/26 · Channel + expand toggle
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { playlistExpanded = !playlistExpanded }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlistTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sub = buildList {
                                        if (playlistAuthor.isNotBlank()) add(playlistAuthor)
                                        add("${currentIndex + 1} / ${activePlaylistEntries.size}")
                                    }.joinToString(" · ")
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.toggleDownloadPanel() },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = "Download playlist",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Icon(
                                    imageVector = if (playlistExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (playlistExpanded) "Collapse playlist" else "Expand playlist",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            AnimatedVisibility(visible = playlistExpanded) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                ) {
                                    activePlaylistEntries.forEachIndexed { idx, entry ->
                                        val isCurrent = idx == currentIndex
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(
                                                    if (isCurrent) {
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                                    } else {
                                                        Color.Transparent
                                                    },
                                                )
                                                .clickable { viewModel.openRemoteVideo(entry.url, preservePlaylist = true) }
                                                .padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = if (isCurrent) "▸" else "${idx + 1}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isCurrent) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.width(20.dp),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 112.dp, height = 63.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color.Black),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (entry.thumbnailUrl.startsWith("http")) {
                                                    val optThumb = remember(entry.thumbnailUrl) {
                                                        YouTubeUrlHelper.optimizeThumbnailUrl(entry.thumbnailUrl, compact = true)
                                                    }
                                                    AsyncImage(
                                                        model = optThumb,
                                                        contentDescription = entry.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                }
                                                if (isCurrent) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.BottomStart)
                                                            .padding(4.dp)
                                                            .clip(RoundedCornerShape(4.dp))
                                                            .background(Color(0xFFFF0033))
                                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.GraphicEq,
                                                            contentDescription = "Now playing",
                                                            tint = Color.White,
                                                            modifier = Modifier.size(12.dp),
                                                        )
                                                    }
                                                }
                                                if (entry.durationSeconds > 0) {
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = Color.Black.copy(alpha = 0.85f),
                                                        modifier = Modifier
                                                            .align(Alignment.BottomEnd)
                                                            .padding(4.dp),
                                                    ) {
                                                        Text(
                                                            text = Formatters.formatDuration(entry.durationSeconds),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color.White,
                                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = entry.title,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (playlistAuthor.isNotBlank()) {
                                                    Text(
                                                        text = playlistAuthor,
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
                    }
                }
            }

            // PlayTube-style Downloads Queue Card (when playing an offline download — includes active item like a playlist!)
            if (state.localEntity != null && state.otherLocalDownloads.isNotEmpty()) {
                item(key = "offline_playlist_queue") {
                    var queueExpanded by remember { mutableStateOf(true) }
                    val activeTaskId = state.localEntity?.taskId
                    val currentIndex = state.otherLocalDownloads
                        .indexOfFirst { it.taskId == activeTaskId }
                        .coerceAtLeast(0)

                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { queueExpanded = !queueExpanded }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                    contentDescription = null,
                                    tint = KoyPrimary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Downloads Queue",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "${currentIndex + 1} / ${state.otherLocalDownloads.size} · Offline",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    imageVector = if (queueExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (queueExpanded) "Collapse queue" else "Expand queue",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            AnimatedVisibility(visible = queueExpanded) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                ) {
                                    state.otherLocalDownloads.forEachIndexed { idx, dl ->
                                        val isCurrent = dl.taskId == activeTaskId
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(
                                                    if (isCurrent) KoyPrimary.copy(alpha = 0.14f) else Color.Transparent,
                                                )
                                                .clickable { viewModel.openLocalDownload(dl) }
                                                .padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = if (isCurrent) "▸" else "${idx + 1}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isCurrent) KoyPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.width(22.dp),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 104.dp, height = 58.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (dl.thumbnailUrl.isNotBlank()) {
                                                    val optThumb = remember(dl.thumbnailUrl) {
                                                        YouTubeUrlHelper.optimizeThumbnailUrl(dl.thumbnailUrl, compact = true)
                                                    }
                                                    AsyncImage(
                                                        model = optThumb,
                                                        contentDescription = dl.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                } else {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(30.dp)
                                                            .background(
                                                                if (dl.isAudioOnly) KoyPrimary else MaterialTheme.colorScheme.outline,
                                                                CircleShape,
                                                            ),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Icon(
                                                            imageVector = if (dl.isAudioOnly) Icons.Rounded.MusicNote else Icons.Rounded.GraphicEq,
                                                            contentDescription = null,
                                                            tint = Color.White,
                                                            modifier = Modifier.size(16.dp),
                                                        )
                                                    }
                                                }
                                                if (isCurrent) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.BottomStart)
                                                            .padding(4.dp)
                                                            .clip(RoundedCornerShape(4.dp))
                                                            .background(KoyPrimary)
                                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.GraphicEq,
                                                            contentDescription = "Now playing",
                                                            tint = Color.White,
                                                            modifier = Modifier.size(12.dp),
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = dl.title,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isCurrent) KoyPrimary else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = buildString {
                                                        if (isCurrent) append("Now playing · ")
                                                        append(dl.selectedFormat.uppercase())
                                                        append(" · ")
                                                        append(Formatters.formatBytes(dl.totalBytes))
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Up Next / Related YouTube videos (PlayTube Autoplay header + infinite scroll pagination)
            if (!settings.hideRelatedVideos && state.relatedItems.isNotEmpty()) {
                item(key = "up_next_title") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Up Next",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Autoplay",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Box(
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(20.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(KoyPrimary.copy(alpha = 0.28f))
                                    .padding(2.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(KoyPrimary),
                                )
                            }
                        }
                    }
                }
                itemsIndexed(
                    items = state.relatedItems,
                    key = { idx, related -> "rel_${idx}_${related.url}" },
                    contentType = { _, _ -> "video_card" },
                ) { _, related ->
                    YouTubeVideoFeedCard(
                        item = related,
                        onPlayClick = { onOpenRelatedVideo(related.url) },
                        onDownloadClick = { viewModel.openRemoteVideo(related.url, autoExpandDownload = true) },
                        onChannelClick = if (related.channelUrl.isNotBlank()) {
                            { onOpenChannel(related.channelUrl) }
                        } else null,
                    )
                }
                if (state.isLoadingMoreRelated) {
                    item(key = "related_loading_more") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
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

            item(key = "watch_bottom_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
        }
    }
}

@Composable
private fun WatchActionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    pillBg: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (selected) KoyPrimary else pillBg,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CommentItemRow(comment: VideoComment) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        if (comment.authorThumbnail.startsWith("http")) {
            AsyncImage(
                model = comment.authorThumbnail,
                contentDescription = comment.author,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = comment.author.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "V",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = comment.author,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (comment.isUploader) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (comment.timeText.isNotBlank()) {
                    Text(
                        text = comment.timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = comment.text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (comment.likeCount > 0L) {
                Text(
                    text = "👍 ${Formatters.formatCount(comment.likeCount)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
