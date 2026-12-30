package com.koy.videodownloader.utils

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Fast, lightweight fallback resolver for YouTube channel avatars when yt-dlp flat search/feed
 * extraction omits channel_thumbnail. Reads only the first ~80 KB of the channel page <head>
 * to extract og:image / image_src and caches results (including misses) in memory.
 */
object ChannelAvatarResolver {
    private val cache = ConcurrentHashMap<String, String>()
    private val ogImageRegex = Regex(
        """<meta[^>]+property=["']og:image["'][^>]+content=["'](https://[^"']+)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val ogImageAltRegex = Regex(
        """<meta[^>]+content=["'](https://[^"']+)["'][^>]+property=["']og:image["']""",
        RegexOption.IGNORE_CASE,
    )
    private val linkImageSrcRegex = Regex(
        """<link[^>]+rel=["']image_src["'][^>]+href=["'](https://[^"']+)["']""",
        RegexOption.IGNORE_CASE,
    )

    fun getCached(channelUrl: String): String? {
        val key = normalizeChannelUrl(channelUrl) ?: return null
        return cache[key]
    }

    suspend fun resolveAvatar(channelUrl: String): String = withContext(Dispatchers.IO) {
        val key = normalizeChannelUrl(channelUrl) ?: return@withContext ""
        cache[key]?.let { return@withContext it }

        val fetched = runCatching {
            val conn = (URL(key).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3_000
                readTimeout = 3_500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching ""
                val input = conn.inputStream
                val buf = ByteArray(4096)
                val out = ByteArrayOutputStream()
                val maxBytes = 80 * 1024
                while (out.size() < maxBytes) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    val soFar = out.toString(Charsets.UTF_8.name())
                    if (soFar.contains("</head>", ignoreCase = true) ||
                        soFar.contains("yt3.googleusercontent.com", ignoreCase = true) ||
                        soFar.contains("yt3.ggpht.com", ignoreCase = true)
                    ) {
                        if (ogImageRegex.containsMatchIn(soFar) ||
                            ogImageAltRegex.containsMatchIn(soFar) ||
                            linkImageSrcRegex.containsMatchIn(soFar) ||
                            soFar.contains("</head>", ignoreCase = true)
                        ) {
                            break
                        }
                    }
                }
                val head = out.toString(Charsets.UTF_8.name())
                val rawUrl = ogImageRegex.find(head)?.groupValues?.getOrNull(1)
                    ?: ogImageAltRegex.find(head)?.groupValues?.getOrNull(1)
                    ?: linkImageSrcRegex.find(head)?.groupValues?.getOrNull(1)
                    ?: ""
                val clean = rawUrl.replace("&amp;", "&").trim()
                if (clean.startsWith("https://yt3.") || clean.contains("googleusercontent.com") || clean.contains("ggpht.com")) {
                    // Request a crisp small square avatar (~176px) for fast loading & tiny memory footprint.
                    clean.replace(Regex("""=s\d+"""), "=s176")
                } else {
                    ""
                }
            } finally {
                conn.disconnect()
            }
        }.getOrDefault("")

        if (cache.size > 300) {
            cache.clear()
        }
        cache[key] = fetched
        fetched
    }

    private fun normalizeChannelUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return null
        val lower = trimmed.lowercase()
        if (!lower.contains("youtube.com/")) return null
        return trimmed
            .substringBefore('?')
            .substringBefore('#')
            .trimEnd('/')
            .replace("https://m.youtube.com/", "https://www.youtube.com/")
            .replace("http://", "https://")
    }
}
