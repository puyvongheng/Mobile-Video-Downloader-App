package com.koy.videodownloader.utils

import android.content.Intent
import android.net.Uri
import android.os.Build
import java.net.URI
import java.util.Locale

sealed interface ShareIntentResult {
    data class ValidUrl(val normalizedUrl: String, val rawInput: String) : ShareIntentResult
    data class SharedMediaFiles(val uris: List<Uri>) : ShareIntentResult
    data class InvalidUrl(val reason: String, val rawInput: String) : ShareIntentResult
    data object None : ShareIntentResult
}

data class ShareEvent(
    val id: Long,
    val result: ShareIntentResult,
)

object ShareIntentParser {

    fun parse(intent: Intent?): ShareIntentResult {
        if (intent == null) return ShareIntentResult.None
        return when (intent.action) {
            Intent.ACTION_SEND -> parseSendIntent(intent)
            Intent.ACTION_SEND_MULTIPLE -> parseSendMultipleIntent(intent)
            Intent.ACTION_VIEW -> parseViewIntent(intent)
            else -> ShareIntentResult.None
        }
    }

    private fun parseSendMultipleIntent(intent: Intent): ShareIntentResult {
        val uris = extractStreamUris(intent)
        return if (uris.isNotEmpty()) {
            ShareIntentResult.SharedMediaFiles(uris)
        } else {
            ShareIntentResult.InvalidUrl(
                reason = "No media files were found in the shared selection.",
                rawInput = "",
            )
        }
    }

    private fun parseSendIntent(intent: Intent): ShareIntentResult {
        val mime = intent.type.orEmpty().lowercase(Locale.ROOT)
        if (mime.startsWith("video/") || mime.startsWith("audio/")) {
            val uris = extractStreamUris(intent)
            if (uris.isNotEmpty()) {
                return ShareIntentResult.SharedMediaFiles(uris)
            }
        }

        val candidates = mutableListOf<String>()
        intent.getStringExtra(Intent.EXTRA_TEXT)?.let { if (it.isNotBlank()) candidates.add(it) }
        intent.getStringExtra(Intent.EXTRA_SUBJECT)?.let { if (it.isNotBlank()) candidates.add(it) }
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                val item = clip.getItemAt(i)
                item?.text?.toString()?.takeIf { it.isNotBlank() }?.let { candidates.add(it) }
                item?.uri?.toString()?.takeIf { it.isNotBlank() }?.let { candidates.add(it) }
            }
        }
        intent.dataString?.let { if (it.isNotBlank()) candidates.add(it) }

        if (candidates.isEmpty()) {
            return ShareIntentResult.InvalidUrl(
                reason = "No URL or media file was found in the shared content.",
                rawInput = "",
            )
        }

        for (candidate in candidates) {
            val extracted = UrlValidator.extractFirstUrl(candidate)
            if (extracted != null) {
                val normalized = normalizeUrl(extracted)
                if (normalized != null) {
                    return ShareIntentResult.ValidUrl(
                        normalizedUrl = normalized,
                        rawInput = candidate,
                    )
                }
            }
        }

        val primaryRaw = candidates.first()
        val reason = UrlValidator.validateWithReason(primaryRaw)
            ?: "The shared text does not contain a valid HTTP/HTTPS video URL."
        return ShareIntentResult.InvalidUrl(reason = reason, rawInput = primaryRaw)
    }

    private fun parseViewIntent(intent: Intent): ShareIntentResult {
        val raw = intent.dataString ?: intent.data?.toString() ?: ""
        if (raw.isBlank()) {
            return ShareIntentResult.InvalidUrl(
                reason = "The opened link did not contain a URL.",
                rawInput = "",
            )
        }
        val normalized = normalizeUrl(raw)
        if (normalized != null && UrlValidator.isValid(normalized)) {
            return ShareIntentResult.ValidUrl(normalizedUrl = normalized, rawInput = raw)
        }
        val reason = UrlValidator.validateWithReason(raw)
            ?: "Only valid HTTP and HTTPS URLs are supported."
        return ShareIntentResult.InvalidUrl(reason = reason, rawInput = raw)
    }

    private fun extractStreamUris(intent: Intent): List<Uri> {
        val result = mutableListOf<Uri>()
        if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
            }
            if (list != null) result.addAll(list)
        } else {
            val single = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (single != null) result.add(single)
        }
        if (result.isEmpty()) {
            intent.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) {
                    clip.getItemAt(i)?.uri?.let { result.add(it) }
                }
            }
        }
        return result.distinct()
    }

    fun normalizeUrl(rawUrl: String): String? {
        val cleaned = UrlValidator.sanitize(rawUrl)
        if (cleaned.isEmpty()) return null
        return try {
            val uri = URI(cleaned)
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.lowercase(Locale.ROOT) ?: return null
            if (host.isBlank() || (!host.contains('.') && host != "localhost")) return null

            val port = if (
                uri.port == -1 ||
                (scheme == "http" && uri.port == 80) ||
                (scheme == "https" && uri.port == 443)
            ) {
                ""
            } else {
                ":${uri.port}"
            }
            val userInfo = uri.rawUserInfo?.let { "$it@" } ?: ""
            val path = uri.rawPath ?: ""
            val query = uri.rawQuery?.let { "?$it" } ?: ""
            val fragment = uri.rawFragment?.let { "#$it" } ?: ""
            "$scheme://$userInfo$host$port$path$query$fragment"
        } catch (_: Exception) {
            if (UrlValidator.isValid(cleaned)) cleaned else null
        }
    }
}
