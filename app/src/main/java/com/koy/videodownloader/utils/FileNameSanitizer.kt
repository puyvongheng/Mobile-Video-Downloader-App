package com.koy.videodownloader.utils

import java.util.Locale

object FileNameSanitizer {

    private val ILLEGAL_CHARS_REGEX = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    fun sanitizeBaseName(rawTitle: String?, fallback: String = "Koy_Video"): String {
        val cleaned = (rawTitle ?: "")
            .let { ILLEGAL_CHARS_REGEX.replace(it, " ") }
            .let { MULTI_SPACE_REGEX.replace(it, " ") }
            .trim()
            .trim('.')
            .take(120)
            .trim()
        return cleaned.ifBlank { fallback }
    }

    fun buildFileName(title: String?, extension: String): String {
        val ext = extension.lowercase(Locale.ROOT).trimStart('.').filter { it.isLetterOrDigit() }.ifBlank { "mp4" }
        val base = sanitizeBaseName(title)
        return "$base.$ext"
    }

    fun mimeTypeForExtension(extension: String, isAudioOnly: Boolean): String {
        return when (extension.lowercase(Locale.ROOT).trimStart('.')) {
            "mp4" -> if (isAudioOnly) "audio/mp4" else "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> if (isAudioOnly) "audio/webm" else "video/webm"
            "mov" -> "video/quicktime"
            "flv" -> "video/x-flv"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "ogg" -> "audio/ogg"
            "opus" -> "audio/opus"
            "wav" -> "audio/wav"
            else -> if (isAudioOnly) "audio/*" else "video/*"
        }
    }
}
