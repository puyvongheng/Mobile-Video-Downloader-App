package com.koy.videodownloader.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicVideo
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.koy.videodownloader.domain.model.DetectionState
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.ui.theme.StatusError
import com.koy.videodownloader.ui.theme.StatusInfo
import com.koy.videodownloader.ui.theme.StatusSuccess
import com.koy.videodownloader.ui.theme.StatusWarning

fun sourceIcon(source: MediaSourceType): ImageVector = when (source) {
    MediaSourceType.YOUTUBE -> Icons.Rounded.PlayCircle
    MediaSourceType.FACEBOOK -> Icons.Rounded.Public
    MediaSourceType.TIKTOK -> Icons.Rounded.MusicVideo
    MediaSourceType.TELEGRAM -> Icons.Rounded.Send
    MediaSourceType.BROWSER -> Icons.Rounded.Language
    MediaSourceType.HONGGUO -> Icons.Rounded.Movie
    MediaSourceType.GENERIC -> Icons.Rounded.Share
}

fun sourceColor(source: MediaSourceType): Color = when (source) {
    MediaSourceType.YOUTUBE -> Color(0xFFFF0033)
    MediaSourceType.FACEBOOK -> Color(0xFF1877F2)
    MediaSourceType.TIKTOK -> Color(0xFF00B8D4)
    MediaSourceType.TELEGRAM -> Color(0xFF26A5E4)
    MediaSourceType.BROWSER -> Color(0xFF2D9BD9)
    MediaSourceType.HONGGUO -> Color(0xFFFF5722)
    MediaSourceType.GENERIC -> Color(0xFF64748B)
}

@Composable
fun SourceBadge(
    source: MediaSourceType,
    labelOverride: String? = null,
    modifier: Modifier = Modifier,
) {
    val accent = sourceColor(source)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = 0.16f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = sourceIcon(source),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = labelOverride ?: source.displayName,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun DetectionStateBadge(
    state: DetectionState,
    modifier: Modifier = Modifier,
) {
    val color = when (state) {
        DetectionState.VIDEO_FOUND, DetectionState.MULTIPLE_VIDEOS_FOUND -> StatusSuccess
        DetectionState.SCANNING -> StatusInfo
        DetectionState.LOGIN_REQUIRED, DetectionState.SESSION_EXPIRED -> StatusWarning
        DetectionState.DRM_PROTECTED, DetectionState.ERROR -> StatusError
        DetectionState.UNSUPPORTED_SOURCE, DetectionState.NO_MEDIA_FOUND -> Color(0xFF94A3B8)
        DetectionState.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val icon = when (state) {
        DetectionState.VIDEO_FOUND -> Icons.Rounded.CheckCircle
        DetectionState.MULTIPLE_VIDEOS_FOUND -> Icons.Rounded.PlaylistPlay
        DetectionState.LOGIN_REQUIRED -> Icons.Rounded.Lock
        DetectionState.SESSION_EXPIRED -> Icons.Rounded.TimerOff
        DetectionState.DRM_PROTECTED -> Icons.Rounded.Security
        DetectionState.NO_MEDIA_FOUND -> Icons.Rounded.SearchOff
        DetectionState.UNSUPPORTED_SOURCE -> Icons.Rounded.Block
        DetectionState.ERROR -> Icons.Rounded.ErrorOutline
        else -> null
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.14f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state == DetectionState.SCANNING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.8.dp,
                    color = color,
                )
                Spacer(modifier = Modifier.width(5.dp))
            } else if (icon != null) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = state.label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                maxLines = 1,
            )
        }
    }
}
