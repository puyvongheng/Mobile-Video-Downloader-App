package com.koy.videodownloader.utils

import java.net.URI
import java.net.URLDecoder

/**
 * Helpers for identifying YouTube video URLs, extracting video IDs,
 * and constructing official YouTube embedded player URLs/HTML with proper
 * Referer/origin metadata to avoid YouTube Error 153 in Android WebView.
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

    fun buildEmbedUrl(
        videoId: String,
        startSeconds: Int = 0,
        origin: String? = null,
    ): String {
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
            if (!origin.isNullOrBlank()) {
                append("&origin=")
                append(java.net.URLEncoder.encode(origin, Charsets.UTF_8.name()))
            }
        }
        return "https://www.youtube.com/embed/$videoId?$params"
    }

    fun buildEmbedHtml(
        videoId: String,
        startSeconds: Int = 0,
        origin: String,
    ): String {
        val embedUrl = buildEmbedUrl(
            videoId = videoId,
            startSeconds = startSeconds,
            origin = origin,
        )
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
              <meta name="referrer" content="strict-origin-when-cross-origin" />
              <style>
                html, body {
                  margin: 0;
                  padding: 0;
                  width: 100%;
                  height: 100%;
                  background: #000000;
                  overflow: hidden;
                }
                iframe {
                  width: 100%;
                  height: 100%;
                  border: 0;
                  display: block;
                }
              </style>
            </head>
            <body>
              <iframe
                src="$embedUrl"
                title="YouTube video player"
                referrerpolicy="strict-origin-when-cross-origin"
                allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share; fullscreen"
                allowfullscreen>
              </iframe>
            </body>
            </html>
        """.trimIndent()
    }

    /**
     * Rewrites oversized YouTube thumbnail URLs (maxresdefault/sddefault/hq720) to smaller
     * compressed JPEG variants so mobile feeds, mini-players, and queues load much faster
     * and consume far less bandwidth.
     */
    fun optimizeThumbnailUrl(url: String?, compact: Boolean = false): String {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return raw
        val low = raw.lowercase()
        if (!low.contains("i.ytimg.com/vi/") && !low.contains("img.youtube.com/vi/")) {
            return raw
        }
        val targetVariant = if (compact) "mqdefault.jpg" else "hqdefault.jpg"
        return raw.replace(
            Regex("""/(maxresdefault|sddefault|hq720|hqdefault|mqdefault|default)(_[a-z0-9]+)?\.(jpg|webp)(\?.*)?$""", RegexOption.IGNORE_CASE),
            "/$targetVariant",
        )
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
