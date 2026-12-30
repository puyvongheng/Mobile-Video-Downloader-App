package com.koy.videodownloader.utils

import java.net.URI
import java.util.Locale

enum class DetectedUrlKind {
    DIRECT_MP4,
    DIRECT_WEBM,
    HLS_M3U8,
    DASH_MPD,
    PLAYLIST,
    WEB_VIDEO,
    INVALID,
}

/**
 * Classifies explicitly provided URLs (shared, pasted, or clipboard) without
 * inspecting or intercepting any other app's protected network traffic.
 */
object MediaUrlDetector {

    fun classifyUrl(rawUrl: String?): DetectedUrlKind {
        if (!UrlValidator.isValid(rawUrl)) return DetectedUrlKind.INVALID
        val cleaned = UrlValidator.sanitize(rawUrl)
        val lower = cleaned.lowercase(Locale.ROOT)
        val path = try {
            URI(cleaned).rawPath?.lowercase(Locale.ROOT) ?: ""
        } catch (_: Exception) {
            lower
        }

        return when {
            path.endsWith(".m3u8") || lower.contains(".m3u8?") -> DetectedUrlKind.HLS_M3U8
            path.endsWith(".mpd") || lower.contains(".mpd?") -> DetectedUrlKind.DASH_MPD
            path.endsWith(".mp4") || lower.contains(".mp4?") -> DetectedUrlKind.DIRECT_MP4
            path.endsWith(".webm") || lower.contains(".webm?") -> DetectedUrlKind.DIRECT_WEBM
            lower.contains("list=") || path.contains("/playlist") || path.contains("/sets/") || path.contains("/album/") ->
                DetectedUrlKind.PLAYLIST
            else -> DetectedUrlKind.WEB_VIDEO
        }
    }

    fun friendlyLabel(kind: DetectedUrlKind): String = when (kind) {
        DetectedUrlKind.DIRECT_MP4 -> "Direct MP4"
        DetectedUrlKind.DIRECT_WEBM -> "Direct WebM"
        DetectedUrlKind.HLS_M3U8 -> "HLS (M3U8)"
        DetectedUrlKind.DASH_MPD -> "DASH (MPD)"
        DetectedUrlKind.PLAYLIST -> "Playlist"
        DetectedUrlKind.WEB_VIDEO -> "Web Media"
        DetectedUrlKind.INVALID -> "Invalid URL"
    }
}
