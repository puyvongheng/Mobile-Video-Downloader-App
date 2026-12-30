package com.koy.videodownloader.utils

import java.net.URI
import java.net.URLDecoder

/**
 * Helpers for identifying YouTube video URLs, extracting video IDs,
 * and constructing official YouTube embedded player URLs so playback
 * is attributed to the signed-in Google/YouTube WebView session.
 */
object YouTubeUrlHelper {

    private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")

    fun isYouTubeUrl(url: String?): Boolean {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return false
        val low = raw.lowercase()
        return low.contains("youtube.com") || low.contains("youtu.be")
    }

    fun extractVideoId(url: String?): String? {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
        val path = uri.path.orEmpty()

        val candidate = when {
            host == "youtu.be" -> path.trim('/').substringBefore('/').takeIf { it.isNotBlank() }
            host == "youtube.com" || host == "music.youtube.com" || host == "youtube-nocookie.com" -> {
                when {
                    path.startsWith("/shorts/") -> path.removePrefix("/shorts/").substringBefore('/')
                    path.startsWith("/embed/") -> path.removePrefix("/embed/").substringBefore('/')
                    path.startsWith("/live/") -> path.removePrefix("/live/").substringBefore('/')
                    else -> parseQueryParam(uri.rawQuery, "v")
                }
            }
            else -> null
        }

        return candidate?.takeIf { VIDEO_ID_REGEX.matches(it) }
    }

    fun buildEmbedUrl(videoId: String, startSeconds: Int = 0): String {
        val safeStart = startSeconds.coerceAtLeast(0)
        val params = buildString {
            append("autoplay=1")
            append("&playsinline=1")
            append("&rel=0")
            append("&modestbranding=1")
            append("&enablejsapi=1")
            if (safeStart > 0) {
                append("&start=$safeStart")
            }
        }
        return "https://www.youtube.com/embed/$videoId?$params"
    }

    private fun parseQueryParam(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrBlank()) return null
        for (pair in rawQuery.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val k = pair.substring(0, idx)
            if (k == key) {
                return runCatching {
                    URLDecoder.decode(pair.substring(idx + 1), Charsets.UTF_8.name())
                }.getOrNull()
            }
        }
        return null
    }
}
