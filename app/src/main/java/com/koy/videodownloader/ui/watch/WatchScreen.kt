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
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.BookmarkAdd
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
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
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
import com.koy.videodownloader.domain.model.AppSettings
import com.koy.videodownloader.domain.model.StreamQualityPreference
import com.koy.videodownloader.domain.model.VideoComment
import com.koy.videodownloader.ui.components.ErrorStateCard
import com.koy.videodownloader.ui.components.MediaSelectionSection
import com.koy.videodownloader.ui.components.YouTubeVideoFeedCard
import com.koy.videodownloader.ui.theme.KoyPrimary
import com.koy.videodownloader.ui.theme.KoySecondary
import com.koy.videodownloader.utils.FileOpener
import com.koy.videodownloader.utils.Formatters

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
    val animatedDragY by animateFloatAsState(
        targetValue = dragOffsetY,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "watch_drag_minimize",
    )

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
    var controlsVisible by remember { mutableStateOf(true) }
    var videoPositionMs by remember { mutableStateOf(0L) }
    var videoDurationMs by remember { mutableStateOf(0L) }
    var isVideoSeeking by remember { mutableStateOf(false) }
    var videoSeekFraction by remember { mutableStateOf(0f) }
    var playerSettingsMenuOpen by remember { mutableStateOf(false) }
    var sleepTimerMenuOpen by remember { mutableStateOf(false) }
    var sleepTimerMinutes by remember { mutableStateOf(0) }
    var isMuted by remember { mutableStateOf(false) }

    // Real Sleep Timer: pauses ExoPlayer when countdown completes.
    LaunchedEffect(sleepTimerMinutes) {
        if (sleepTimerMinutes <= 0) return@LaunchedEffect
        delay(sleepTimerMinutes * 60_000L)
        viewModel.playerController.exoPlayer.pause()
        sleepTimerMinutes = 0
        onShowMessage("Sleep timer paused playback.")
    }

    // Poll ExoPlayer progress smoothly for both Video and Audio/MP3 unified controls.
    LaunchedEffect(state.sourceUrl, state.audioOnlyPlayback) {
        val player = viewModel.playerController.exoPlayer
        while (true) {
            if (!isVideoSeeking) {
                videoPositionMs = player.currentPosition.coerceAtLeast(0L)
                videoDurationMs = player.duration.takeIf { it > 0L } ?: 0L
            }
            delay(400L)
        }
    }

    // Auto-hide YouTube overlay controls after 3.5s while playing video (always visible in Audio/MP3 mode).
    LaunchedEffect(controlsVisible, state.audioOnlyPlayback, state.playerSession.isPlaying, isVideoSeeking, ccMenuOpen, playerSettingsMenuOpen, sleepTimerMenuOpen) {
        if (!state.audioOnlyPlayback && controlsVisible && state.playerSession.isPlaying && !isVideoSeeking && !ccMenuOpen && !playerSettingsMenuOpen && !sleepTimerMenuOpen) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    DisposableEffect(state.isFullscreen) {
        activity?.requestedOrientation = if (state.isFullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    DisposableEffect(Unit) {
        onSetPipEligible(true)
        onDispose {
            onSetPipEligible(false)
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
            viewModel.toggleFullscreen()
        } else {
            onBack()
        }
    }

    val playerBox: @Composable (Modifier) -> Unit = { boxModifier ->
        Box(
            modifier = boxModifier
                .clipToBounds()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onLongPress = {
                            viewModel.playerController.setHoldSpeedBoost(true)
                        },
                        onPress = {
                            tryAwaitRelease()
                            viewModel.playerController.setHoldSpeedBoost(false)
                        },
                    )
                },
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
                            setOnTouchListener { _, event ->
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
                                            val shouldMinimize = dragOffsetY > 180f
                                            dragOffsetY = 0f
                                            if (shouldMinimize) {
                                                onBack()
                                            }
                                            true
                                        } else {
                                            if (event.actionMasked == MotionEvent.ACTION_UP) {
                                                controlsVisible = !controlsVisible
                                            }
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
                        // Release surface binding so rotation/fullscreen/audio toggles never crash ExoPlayer.
                        view.setOnTouchListener(null)
                        view.keepScreenOn = false
                        view.player = null
                        if (playerViewRef === view) playerViewRef = null
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Unified compact YouTube-style bottom control bar for BOTH Video and Audio/MP3
            if (!isInPipMode) {
                val ytRed = Color(0xFFFF0033)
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
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Subtle top back button
                        IconButton(
                            onClick = { if (state.isFullscreen) viewModel.toggleFullscreen() else onBack() },
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(4.dp)
                                .size(34.dp)
                                .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        // Compact bottom gradient container (red scrubber + single control bar row)
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)),
                                    ),
                                )
                                .padding(top = 12.dp),
                        ) {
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

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(38.dp)
                                    .padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                // Left: Play/Pause · Prev · Next · Volume · Time
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    IconButton(
                                        onClick = { if (player.isPlaying) player.pause() else player.play() },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (state.playerSession.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (state.playerSession.isPlaying) "Pause" else "Play",
                                            tint = Color.White,
                                            modifier = Modifier.size(21.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.playPreviousVideo() },
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.SkipPrevious,
                                            contentDescription = "Previous video",
                                            tint = Color.White,
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.playNextVideo() },
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.SkipNext,
                                            contentDescription = "Next",
                                            tint = Color.White,
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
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
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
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
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = timeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White,
                                        maxLines = 1,
                                    )
                                }

                                // Right: CC · Settings · PiP · Fullscreen
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    val subs = state.metadata?.subtitles.orEmpty()
                                    if (subs.isNotEmpty()) {
                                        Box {
                                            IconButton(
                                                onClick = { ccMenuOpen = true },
                                                modifier = Modifier.size(30.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ClosedCaption,
                                                    contentDescription = "Subtitles",
                                                    tint = if (state.activeStreamSubtitle != null) ytRed else Color.White,
                                                    modifier = Modifier.size(19.dp),
                                                )
                                            }
                                            DropdownMenu(expanded = ccMenuOpen, onDismissRequest = { ccMenuOpen = false }) {
                                                DropdownMenuItem(
                                                    text = { Text("Off") },
                                                    onClick = {
                                                        viewModel.switchLiveSubtitle(null)
                                                        ccMenuOpen = false
                                                    },
                                                )
                                                subs.forEach { sub ->
                                                    val lbl = if (sub.isAuto) "${sub.label} (Auto)" else sub.label
                                                    DropdownMenuItem(
                                                        text = { Text(lbl) },
                                                        onClick = {
                                                            viewModel.switchLiveSubtitle(sub)
                                                            ccMenuOpen = false
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Box {
                                        IconButton(
                                            onClick = { playerSettingsMenuOpen = true },
                                            modifier = Modifier.size(30.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Settings,
                                                contentDescription = "Player settings",
                                                tint = Color.White,
                                                modifier = Modifier.size(19.dp),
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = playerSettingsMenuOpen,
                                            onDismissRequest = { playerSettingsMenuOpen = false },
                                            modifier = Modifier.background(Color(0xFF1E1E1E)),
                                        ) {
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
                                                    speedMenuOpen = true
                                                },
                                            )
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
                                                    qualityMenuOpen = true
                                                },
                                            )
                                            if (state.metadata != null) {
                                                DropdownMenuItem(
                                                    leadingIcon = { Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                                                    text = { Text("Audio only", color = Color.White) },
                                                    onClick = {
                                                        playerSettingsMenuOpen = false
                                                        viewModel.toggleAudioOnlyMode()
                                                    },
                                                )
                                            }
                                        }
                                        DropdownMenu(
                                            expanded = sleepTimerMenuOpen,
                                            onDismissRequest = { sleepTimerMenuOpen = false },
                                            modifier = Modifier.background(Color(0xFF1E1E1E)),
                                        ) {
                                            listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 60 to "60 min").forEach { (mins, label) ->
                                                DropdownMenuItem(
                                                    text = { Text(label, color = if (sleepTimerMinutes == mins) KoyPrimary else Color.White) },
                                                    onClick = {
                                                        sleepTimerMinutes = mins
                                                        sleepTimerMenuOpen = false
                                                        onShowMessage(if (mins > 0) "Sleep timer set for $mins min" else "Sleep timer turned off")
                                                    },
                                                )
                                            }
                                        }
                                    }
                                    IconButton(
                                        onClick = onEnterPip,
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.PictureInPictureAlt,
                                            contentDescription = "Picture-in-Picture",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.toggleFullscreen() },
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (state.isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                            contentDescription = "Fullscreen",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Thin red progress line along the very bottom edge when controls are hidden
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

    if (state.isFullscreen || isInPipMode) {
        playerBox(Modifier.fillMaxSize())
        return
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

    val dragProgress = (animatedDragY / 420f).coerceIn(0f, 1f)
    Column(modifier = Modifier.fillMaxSize()) {
        playerBox(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(1f, 0.5f)
                    translationY = animatedDragY
                    translationX = -dragProgress * 18f
                    val scale = 1f - (dragProgress * 0.44f)
                    scaleX = scale
                    scaleY = scale
                    shape = RoundedCornerShape((dragProgress * 16f).dp)
                    clip = dragProgress > 0.01f
                    shadowElevation = dragProgress * 16f
                },
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = (1f - dragProgress * 1.45f).coerceIn(0f, 1f)
                    translationY = animatedDragY * 0.35f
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

            // Official YouTube-style flat Channel row + white pill button
            if (currentMeta != null && currentMeta.uploader.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = currentMeta.channelUrl.isNotBlank()) {
                            onOpenChannel(currentMeta.channelUrl)
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(KoyPrimary, KoySecondary))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = currentMeta.uploader.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "C",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = currentMeta.uploader,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (currentMeta.channelUrl.isNotBlank()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.clickable { onOpenChannel(currentMeta.channelUrl) },
                        ) {
                            Text(
                                text = "Channel",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.background,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            )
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
                        listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                            DropdownMenuItem(
                                text = { Text("${spd}x") },
                                onClick = {
                                    viewModel.setPlaybackSpeed(spd)
                                    speedMenuOpen = false
                                },
                            )
                        }
                    }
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
                                                    AsyncImage(
                                                        model = entry.thumbnailUrl,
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

            // More Downloaded Videos (when playing an offline download)
            if (state.localEntity != null && state.otherLocalDownloads.isNotEmpty()) {
                item(key = "more_offline_title") {
                    Text(
                        text = "More Downloaded Videos (${state.otherLocalDownloads.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                itemsIndexed(
                    items = state.otherLocalDownloads,
                    key = { idx, item -> "off_${idx}_${item.taskId}" },
                    contentType = { _, _ -> "offline_card" },
                ) { _, dl ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable { viewModel.openLocalDownload(dl) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 112.dp, height = 63.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (dl.thumbnailUrl.isNotBlank()) {
                                AsyncImage(
                                    model = dl.thumbnailUrl,
                                    contentDescription = dl.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    imageVector = if (dl.isAudioOnly) Icons.Rounded.MusicNote else Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = dl.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${dl.selectedFormat.uppercase()} · ${Formatters.formatBytes(dl.totalBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Up Next / Related YouTube videos (infinite scroll pagination)
            if (!settings.hideRelatedVideos && state.relatedItems.isNotEmpty()) {
                item(key = "up_next_title") {
                    Text(
                        text = "Up Next",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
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
