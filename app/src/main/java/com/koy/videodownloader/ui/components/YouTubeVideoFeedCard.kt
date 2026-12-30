package com.koy.videodownloader.ui.components

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.koy.videodownloader.domain.model.YouTubeFeedItem
import com.koy.videodownloader.ui.theme.KoyPrimary
import com.koy.videodownloader.ui.theme.KoySecondary
import com.koy.videodownloader.utils.ChannelAvatarResolver
import com.koy.videodownloader.utils.Formatters

private val YouTubeRed = Color(0xFFFF0033)

/**
 * Full-bleed edge-to-edge YouTube-style dark feed item with optional muted inline autoplay
 * preview, floating Mute/CC badges, red progress bar, and Like/Comment/Download action icons.
 */
@OptIn(UnstableApi::class)
@Composable
fun YouTubeVideoFeedCard(
    item: YouTubeFeedItem,
    onPlayClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onChannelClick: (() -> Unit)? = null,
    onLikeClick: (() -> Unit)? = null,
    onCommentClick: (() -> Unit)? = null,
    previewPlayer: ExoPlayer? = null,
    isPreviewActive: Boolean = false,
    isPreviewMuted: Boolean = true,
    previewHasSubtitles: Boolean = false,
    onTogglePreviewMute: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .clickable(onClick = onPlayClick),
    ) {
        // Rounded 16:9 Thumbnail / Inline Autoplay Preview matching PlayTube cards
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black),
        ) {
            if (isPreviewActive && previewPlayer != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            useController = false
                            player = previewPlayer
                        }
                    },
                    update = { view ->
                        if (view.player !== previewPlayer) {
                            view.player = previewPlayer
                        }
                    },
                    onRelease = { view -> view.player = null },
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (item.thumbnailUrl.isNotBlank()) {
                val context = LocalContext.current
                val optimizedUrl = remember(item.thumbnailUrl) {
                    com.koy.videodownloader.utils.YouTubeUrlHelper.optimizeThumbnailUrl(
                        item.thumbnailUrl,
                        compact = false,
                    )
                }
                val imageRequest = remember(optimizedUrl) {
                    ImageRequest.Builder(context)
                        .data(optimizedUrl)
                        .size(480, 270)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = imageRequest,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier
                        .size(48.dp)
                        .align(Alignment.Center),
                )
            }

            // Floating Mute & CC badges on right when inline preview is active
            if (isPreviewActive) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier.clickable { onTogglePreviewMute?.invoke() },
                    ) {
                        Icon(
                            imageVector = if (isPreviewMuted) {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = "Toggle mute",
                            tint = Color.White,
                            modifier = Modifier.padding(6.dp).size(18.dp),
                        )
                    }
                    if (previewHasSubtitles) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color.Black.copy(alpha = 0.72f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ClosedCaption,
                                contentDescription = "CC available",
                                tint = Color.White,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp).size(16.dp),
                            )
                        }
                    }
                }
            }

            // Duration pill (bottom-right)
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = if (item.isLive) YouTubeRed else Color.Black.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Text(
                    text = if (item.isLive) "LIVE" else Formatters.formatDuration(item.durationSeconds),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }

            // YouTube-style thin red bar along bottom edge when autoplaying preview
            if (isPreviewActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.25f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.35f)
                            .height(3.dp)
                            .background(YouTubeRed),
                    )
                }
            }
        }

        // Metadata row: Avatar + Title + Channel/Views + More
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            val initial = item.channelName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "Y"
            var resolvedAvatarUrl by remember(item.channelUrl, item.channelAvatarUrl) {
                mutableStateOf(
                    item.channelAvatarUrl.takeIf { it.startsWith("http") }
                        ?: ChannelAvatarResolver.getCached(item.channelUrl).orEmpty(),
                )
            }
            LaunchedEffect(item.channelUrl, item.channelAvatarUrl) {
                if (resolvedAvatarUrl.isBlank() && item.channelUrl.startsWith("http")) {
                    val fetched = ChannelAvatarResolver.resolveAvatar(item.channelUrl)
                    if (fetched.isNotBlank()) {
                        resolvedAvatarUrl = fetched
                    }
                }
            }
            val context = LocalContext.current
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(KoyPrimary, KoySecondary)))
                    .then(
                        if (onChannelClick != null && item.channelUrl.isNotBlank()) {
                            Modifier.clickable(onClick = onChannelClick)
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (resolvedAvatarUrl.startsWith("http")) {
                    val avatarReq = remember(resolvedAvatarUrl) {
                        ImageRequest.Builder(context)
                            .data(resolvedAvatarUrl)
                            .size(120, 120)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = avatarReq,
                        contentDescription = item.channelName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = initial,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val metaLine = buildList {
                    if (item.channelName.isNotBlank()) add(item.channelName)
                    val views = Formatters.formatViews(item.viewCount)
                    if (views.isNotBlank()) add(views)
                }.joinToString(" · ")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .then(
                                if (onChannelClick != null && item.channelUrl.isNotBlank()) {
                                    Modifier.clickable(onClick = onChannelClick)
                                } else Modifier
                            ),
                    )
                    if (onLikeClick != null) {
                        IconButton(onClick = onLikeClick, modifier = Modifier.size(30.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.ThumbUp,
                                contentDescription = "Like in browser",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    if (onCommentClick != null) {
                        IconButton(onClick = onCommentClick, modifier = Modifier.size(30.dp)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Comment,
                                contentDescription = "Comment in browser",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    IconButton(onClick = onDownloadClick, modifier = Modifier.size(30.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Download",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            IconButton(
                onClick = onDownloadClick,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun YouTubeFeedSkeletonCard(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
                )
            }
        }
    }
}
