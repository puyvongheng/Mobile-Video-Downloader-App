package com.koy.videodownloader.domain.model

import kotlinx.serialization.Serializable

enum class DetectionState(val label: String) {
    IDLE("Ready"),
    SCANNING("Scanning"),
    VIDEO_FOUND("Video Found"),
    MULTIPLE_VIDEOS_FOUND("Multiple Videos Found"),
    LOGIN_REQUIRED("Login Required"),
    SESSION_EXPIRED("Session Expired"),
    NO_MEDIA_FOUND("No Media Found"),
    UNSUPPORTED_SOURCE("Unsupported Source"),
    DRM_PROTECTED("DRM Protected"),
    ERROR("Error");

    companion object {
        fun fromCode(code: String?): DetectionState =
            runCatching { valueOf(code.orEmpty().uppercase()) }.getOrDefault(ERROR)
    }
}

enum class MediaSourceType(
    val displayName: String,
    val allowedCookieDomains: List<String>,
) {
    YOUTUBE("YouTube", listOf("youtube.com", "youtu.be", "googlevideo.com", "google.com")),
    FACEBOOK("Facebook", listOf("facebook.com", "fb.watch", "fbcdn.net")),
    TIKTOK("TikTok", listOf("tiktok.com", "vm.tiktok.com", "vt.tiktok.com")),
    TELEGRAM("Telegram", listOf("t.me", "telegram.me", "telegram.org")),
    BROWSER("Browser", emptyList()),
    HONGGUO("Hongguo Duanju", listOf("hongguoduanju.com", "changdunovel.com", "fqnovel.com")),
    GENERIC("Generic Web", emptyList());

    companion object {
        fun fromPackageName(pkg: String?): MediaSourceType {
            val low = pkg.orEmpty().lowercase()
            return when {
                low.contains("facebook") || low.contains("katana") || low.contains("fb.lite") -> FACEBOOK
                low.contains("tiktok") || low.contains("musically") || low.contains("aweme") -> TIKTOK
                low.contains("telegram") || low.contains("nekox") || low.contains("plus.messenger") -> TELEGRAM
                low.contains("dragon.read") || low.contains("phoenix") || low.contains("hongguo") || low.contains("duanju") -> HONGGUO
                low.contains("chrome") || low.contains("firefox") || low.contains("edge") ||
                    low.contains("opera") || low.contains("brave") || low.contains("samsung") && low.contains("browser") ||
                    low.contains("sbrowser") || low.contains("duckduckgo") || low.contains("kiwibrowser") ||
                    low.contains("vivaldi") -> BROWSER
                else -> GENERIC
            }
        }
    }
}

enum class DetectionMethod(val label: String) {
    ACTION_SEND("Shared Link"),
    ACTION_VIEW("Opened Link"),
    USER_SELECTED_FILE_OR_URL("User Selection"),
    BROWSER_MEDIA_URL("Browser Media URL"),
    SOURCE_ADAPTER("Platform Adapter"),
    YTDLP_GENERIC("yt-dlp Generic"),
}

data class ImportedMediaFile(
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
)

data class MediaDetectionInput(
    val url: String? = null,
    val fileUris: List<String> = emptyList(),
    val importedFiles: List<ImportedMediaFile> = emptyList(),
    val sourceHint: MediaSourceType? = null,
    val method: DetectionMethod = DetectionMethod.USER_SELECTED_FILE_OR_URL,
)

data class MediaDetectionResult(
    val state: DetectionState,
    val source: MediaSourceType,
    val method: DetectionMethod,
    val primaryMedia: VideoMetadata? = null,
    val items: List<VideoMetadata> = emptyList(),
    val importedFiles: List<ImportedMediaFile> = emptyList(),
    val title: String = "",
    val message: String = "",
)

data class ForegroundAppInfo(
    val packageName: String = "",
    val appLabel: String = "",
    val sourceType: MediaSourceType = MediaSourceType.GENERIC,
    val hasUsagePermission: Boolean = false,
)

@Serializable
data class RedirectInfo(
    val success: Boolean = false,
    val finalUrl: String = "",
    val contentType: String = "",
    val contentLength: Long = -1L,
    val statusCode: Int = 0,
    val error: String = "",
)
