package com.koy.videodownloader.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.koy.videodownloader.domain.model.AccessStatus
import com.koy.videodownloader.domain.model.DetectionStage
import com.koy.videodownloader.domain.model.VideoMetadata
import com.koy.videodownloader.ui.theme.StatusError
import com.koy.videodownloader.ui.theme.StatusSuccess
import com.koy.videodownloader.ui.theme.StatusWarning

@Composable
fun DetectionPipelineStepper(
    stage: DetectionStage,
    modifier: Modifier = Modifier,
) {
    val activeIdx = when (stage) {
        DetectionStage.DETECTING_MEDIA -> 0
        DetectionStage.CHECKING_AUTH -> 1
        DetectionStage.CHECKING_FORMATS -> 2
        DetectionStage.READY_TO_DOWNLOAD -> 3
        else -> -1
    }
    if (activeIdx < 0) return

    val steps = listOf(
        "Detect media",
        "Check auth",
        "Check formats",
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stage.label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                steps.forEachIndexed { idx, label ->
                    val completed = idx < activeIdx
                    val current = idx == activeIdx
                    val dotColor by animateColorAsState(
                        targetValue = when {
                            completed -> StatusSuccess
                            current -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outline
                        },
                        label = "step_dot_$idx",
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                completed -> Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp),
                                )
                                current -> CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.8.dp,
                                    color = Color.White,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                            color = if (current || completed) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun UnavailableMediaCard(
    metadata: VideoMetadata,
    onRetry: (() -> Unit)? = null,
    onReset: (() -> Unit)? = null,
    onOpenInBrowser: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val status = metadata.parsedAccessStatus
    val accentColor = when (status) {
        AccessStatus.AUTH_REQUIRED, AccessStatus.MEMBERS_ONLY, AccessStatus.AGE_RESTRICTED -> StatusWarning
        AccessStatus.DRM_PROTECTED, AccessStatus.PRIVATE, AccessStatus.GEO_RESTRICTED -> StatusError
        else -> StatusError
    }
    val statusIcon = when (status) {
        AccessStatus.DRM_PROTECTED -> Icons.Rounded.Security
        AccessStatus.AUTH_REQUIRED, AccessStatus.MEMBERS_ONLY, AccessStatus.PRIVATE, AccessStatus.AGE_RESTRICTED ->
            Icons.Rounded.Lock
        AccessStatus.GEO_RESTRICTED -> Icons.Rounded.PublicOff
        AccessStatus.NETWORK_ERROR -> Icons.Rounded.WifiOff
        AccessStatus.UNSUPPORTED -> Icons.Rounded.LinkOff
        else -> Icons.Rounded.Block
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (metadata.mediaDetected && (metadata.thumbnailUrl.isNotBlank() || metadata.title.isNotBlank()) &&
                metadata.title != metadata.unavailableTitle
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(width = 68.dp, height = 44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (metadata.thumbnailUrl.isNotBlank()) {
                            AsyncImage(
                                model = metadata.thumbnailUrl,
                                contentDescription = metadata.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize(),
                            )
                        } else {
                            Icon(Icons.Rounded.Videocam, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = metadata.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (metadata.websiteName.isNotBlank()) {
                            Text(
                                text = metadata.websiteName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Decision trail: Media -> Auth -> Formats
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CheckTrailChip(label = "Media", passed = metadata.mediaDetected, modifier = Modifier.weight(1f))
                CheckTrailChip(
                    label = "Auth",
                    passed = metadata.authChecked && status != AccessStatus.AUTH_REQUIRED &&
                        status != AccessStatus.MEMBERS_ONLY &&
                        status != AccessStatus.PRIVATE &&
                        status != AccessStatus.AGE_RESTRICTED,
                    modifier = Modifier.weight(1f),
                )
                CheckTrailChip(
                    label = "Formats",
                    passed = metadata.canDownload && metadata.formats.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accentColor.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Cannot Download · ${metadata.unavailableTitle.ifBlank { "Unavailable" }}",
                            style = MaterialTheme.typography.labelLarge,
                            color = accentColor,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = metadata.unavailableReason.ifBlank { "This media cannot be downloaded." },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            if (onOpenInBrowser != null && status == AccessStatus.UNSUPPORTED && metadata.url.startsWith("http")) {
                OutlinedButton(
                    onClick = onOpenInBrowser,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open in Koy Browser")
                }
            }

            if (onRetry != null || onReset != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (onReset != null) {
                        OutlinedButton(
                            onClick = onReset,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Try Another")
                        }
                    }
                    if (onRetry != null) {
                        Button(
                            onClick = onRetry,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckTrailChip(
    label: String,
    passed: Boolean,
    modifier: Modifier = Modifier,
) {
    val color = if (passed) StatusSuccess else StatusError
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.12f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (passed) Icons.Rounded.Check else Icons.Rounded.Close,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                maxLines = 1,
            )
        }
    }
}
