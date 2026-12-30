package com.koy.videodownloader.utils

import java.net.URI

object UrlValidator {

    // Match only valid RFC 3986 ASCII URL chars so attached CJK share text is excluded.
    private val URL_EXTRACT_REGEX = Regex("""https?://[A-Za-z0-9\-._~:/?#\[\]@!$&'()*+,;=%]+""", RegexOption.IGNORE_CASE)
    private val CONTROL_CHARS_REGEX = Regex("""[\u0000-\u001F\u007F]""")

    fun sanitize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return CONTROL_CHARS_REGEX.replace(raw, "").trim()
    }

    fun extractFirstUrl(text: String?): String? {
        val cleaned = sanitize(text)
        if (cleaned.isEmpty()) return null
        val match = URL_EXTRACT_REGEX.find(cleaned)?.value ?: return null
        val trimmed = match.trimEnd('.', ',', ';', ')', ']', '>', '!')
        return if (isValid(trimmed)) trimmed else null
    }

    fun isValid(raw: String?): Boolean {
        val cleaned = sanitize(raw)
        if (cleaned.isEmpty() || cleaned.length > 2048) return false
        return try {
            val uri = URI(cleaned)
            val scheme = uri.scheme?.lowercase() ?: return false
            if (scheme != "http" && scheme != "https") return false
            val host = uri.host ?: return false
            host.isNotBlank() && (host.contains('.') || host.equals("localhost", ignoreCase = true))
        } catch (_: Exception) {
            false
        }
    }

    fun validateWithReason(raw: String?): String? {
        val cleaned = sanitize(raw)
        if (cleaned.isEmpty()) return "Please enter a video URL."
        if (cleaned.length > 2048) return "URL is too long."
        val lower = cleaned.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return "Only HTTP and HTTPS URLs are supported."
        }
        return if (isValid(cleaned)) null else "Please enter a valid web URL."
    }
}
