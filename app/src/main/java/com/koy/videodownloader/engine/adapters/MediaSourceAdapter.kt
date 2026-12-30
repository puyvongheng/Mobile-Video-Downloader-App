package com.koy.videodownloader.engine.adapters

import com.koy.videodownloader.domain.model.AccessStatus
import com.koy.videodownloader.domain.model.DetectionMethod
import com.koy.videodownloader.domain.model.DetectionState
import com.koy.videodownloader.domain.model.MediaDetectionInput
import com.koy.videodownloader.domain.model.MediaDetectionResult
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.domain.model.RedirectInfo
import com.koy.videodownloader.domain.model.VideoMetadata
import java.net.URI
import java.util.Locale

interface MediaInspector {
    suspend fun inspectMedia(url: String, cookieFilePath: String? = null): VideoMetadata
    suspend fun resolveRedirectAndHeaders(url: String): RedirectInfo
}

interface MediaSourceAdapter {
    val sourceType: MediaSourceType
    val displayName: String
    fun supports(input: MediaDetectionInput): Boolean
    suspend fun detect(input: MediaDetectionInput): MediaDetectionResult
}

internal fun extractHost(url: String?): String {
    if (url.isNullOrBlank()) return ""
    return runCatching { URI(url).host?.lowercase(Locale.ROOT).orEmpty() }.getOrDefault("")
}

internal fun mapMetadataToDetectionResult(
    meta: VideoMetadata,
    source: MediaSourceType,
    method: DetectionMethod,
    hadCookies: Boolean = false,
): MediaDetectionResult {
    if (meta.canDownload && meta.formats.isNotEmpty()) {
        val state = if (meta.isPlaylist && meta.playlistEntries.size > 1) {
            DetectionState.MULTIPLE_VIDEOS_FOUND
        } else {
            DetectionState.VIDEO_FOUND
        }
        return MediaDetectionResult(
            state = state,
            source = source,
            method = method,
            primaryMedia = meta,
            items = listOf(meta),
            title = meta.title,
            message = if (state == DetectionState.MULTIPLE_VIDEOS_FOUND) {
                "Detected playlist with ${meta.playlistEntries.size} items"
            } else {
                "Detected ${meta.formats.size} format options"
            },
        )
    }

    val state = when (meta.parsedAccessStatus) {
        AccessStatus.DRM_PROTECTED -> DetectionState.DRM_PROTECTED
        AccessStatus.AUTH_REQUIRED,
        AccessStatus.MEMBERS_ONLY,
        AccessStatus.PRIVATE,
        AccessStatus.AGE_RESTRICTED,
        -> if (hadCookies) DetectionState.SESSION_EXPIRED else DetectionState.LOGIN_REQUIRED
        AccessStatus.UNSUPPORTED -> DetectionState.UNSUPPORTED_SOURCE
        AccessStatus.NO_FORMATS -> DetectionState.NO_MEDIA_FOUND
        AccessStatus.GEO_RESTRICTED,
        AccessStatus.UNAVAILABLE,
        AccessStatus.NETWORK_ERROR,
        -> DetectionState.ERROR
        AccessStatus.ACCESSIBLE -> DetectionState.NO_MEDIA_FOUND
    }

    return MediaDetectionResult(
        state = state,
        source = source,
        method = method,
        primaryMedia = meta,
        title = meta.unavailableTitle.ifBlank { state.label },
        message = meta.unavailableReason.ifBlank { "Unable to access downloadable media." },
    )
}
