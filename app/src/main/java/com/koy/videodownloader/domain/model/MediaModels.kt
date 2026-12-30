package com.koy.videodownloader.domain.model

import kotlinx.serialization.Serializable

enum class DownloadMode(val label: String) {
    VIDEO("Video"),
    AUDIO("Audio"),
}

enum class DetectionStage(val label: String) {
    IDLE("Idle"),
    DETECTING_MEDIA("Detecting available media…"),
    CHECKING_AUTH("Checking authentication…"),
    CHECKING_FORMATS("Checking media formats…"),
    READY_TO_DOWNLOAD("Ready to download"),
    UNAVAILABLE("Unavailable"),
}

enum class AccessStatus {
    ACCESSIBLE,
    AUTH_REQUIRED,
    MEMBERS_ONLY,
    PRIVATE,
    AGE_RESTRICTED,
    GEO_RESTRICTED,
    DRM_PROTECTED,
    NO_FORMATS,
    UNSUPPORTED,
    UNAVAILABLE,
    NETWORK_ERROR;

    companion object {
        fun fromCode(code: String?): AccessStatus =
            runCatching { valueOf(code.orEmpty().uppercase()) }.getOrDefault(UNAVAILABLE)
    }
}

@Serializable
data class SubtitleOption(
    val code: String,
    val label: String,
    val isAuto: Boolean = false,
    val ext: String = "vtt",
    val url: String = "",
)

@Serializable
data class MediaFormatOption(
    val id: String,
    val label: String,
    val quality: String,
    val height: Int? = null,
    val ext: String = "mp4",
    val isAudioOnly: Boolean = false,
    val requiresMerge: Boolean = false,
    val videoFormatId: String = "best",
    val audioFormatId: String? = null,
    val fileSizeBytes: Long? = null,
    val isEstimatedSize: Boolean = false,
    val targetBitrateKbps: Int? = null,
    val fps: Int? = null,
    val vcodec: String? = null,
    val acodec: String? = null,
    val abr: Double? = null,
    val streamProtocol: String = "",
    val streamUrl: String = "",
    val note: String = "",
)

@Serializable
data class PlaylistEntry(
    val index: Int,
    val id: String = "",
    val title: String,
    val url: String,
    val durationSeconds: Int = 0,
    val thumbnailUrl: String = "",
    val uploader: String = "",
)

@Serializable
data class VideoMetadata(
    val url: String,
    val title: String,
    val thumbnailUrl: String = "",
    val durationSeconds: Int = 0,
    val websiteName: String = "Web",
    val uploader: String = "",
    val channelUrl: String = "",
    val channelAvatarUrl: String = "",
    val channelBannerUrl: String = "",
    val channelSubscriberCount: Long = 0L,
    val viewCount: Long = 0L,
    val likeCount: Long = 0L,
    val commentCount: Long = 0L,
    val uploadDate: String = "",
    val description: String = "",
    val artist: String = "",
    val album: String = "",
    val isLive: Boolean = false,
    val streamType: String = "",
    val playbackVideoUrl: String = "",
    val playbackAudioUrl: String = "",
    val playbackFallbackUrl: String = "",
    val playbackUserAgent: String = "",
    val isPlaylist: Boolean = false,
    val playlistTitle: String = "",
    val playlistThumbnailUrl: String = "",
    val playlistCount: Int = 0,
    val playlistEntries: List<PlaylistEntry> = emptyList(),
    val mediaDetected: Boolean = true,
    val authChecked: Boolean = true,
    val formatsChecked: Boolean = true,
    val canDownload: Boolean = true,
    val accessStatus: String = AccessStatus.ACCESSIBLE.name,
    val unavailableTitle: String = "",
    val unavailableReason: String = "",
    val formats: List<MediaFormatOption> = emptyList(),
    val subtitles: List<SubtitleOption> = emptyList(),
) {
    val parsedAccessStatus: AccessStatus
        get() = AccessStatus.fromCode(accessStatus)
}

@Serializable
data class AnalyzeUrlResponse(
    val success: Boolean,
    val url: String = "",
    val title: String = "",
    val thumbnailUrl: String = "",
    val durationSeconds: Int = 0,
    val websiteName: String = "Web",
    val uploader: String = "",
    val channelUrl: String = "",
    val viewCount: Long = 0L,
    val likeCount: Long = 0L,
    val commentCount: Long = 0L,
    val uploadDate: String = "",
    val description: String = "",
    val artist: String = "",
    val album: String = "",
    val isLive: Boolean = false,
    val streamType: String = "",
    val playbackVideoUrl: String = "",
    val playbackAudioUrl: String = "",
    val playbackFallbackUrl: String = "",
    val playbackUserAgent: String = "",
    val isPlaylist: Boolean = false,
    val playlistTitle: String = "",
    val playlistThumbnailUrl: String = "",
    val playlistCount: Int = 0,
    val playlistEntries: List<PlaylistEntry> = emptyList(),
    val mediaDetected: Boolean = false,
    val authChecked: Boolean = false,
    val formatsChecked: Boolean = false,
    val canDownload: Boolean = false,
    val accessStatus: String = AccessStatus.UNAVAILABLE.name,
    val unavailableTitle: String = "",
    val unavailableReason: String = "",
    val formats: List<MediaFormatOption> = emptyList(),
    val subtitles: List<SubtitleOption> = emptyList(),
    val error: String = "",
) {
    fun toMetadata(): VideoMetadata = VideoMetadata(
        url = url,
        title = title.ifBlank { unavailableTitle.ifBlank { "Media Unavailable" } },
        thumbnailUrl = thumbnailUrl,
        durationSeconds = durationSeconds,
        websiteName = websiteName,
        uploader = uploader,
        channelUrl = channelUrl,
        viewCount = viewCount,
        likeCount = likeCount,
        commentCount = commentCount,
        uploadDate = uploadDate,
        description = description,
        artist = artist,
        album = album,
        isLive = isLive,
        streamType = streamType,
        playbackVideoUrl = playbackVideoUrl,
        playbackAudioUrl = playbackAudioUrl,
        playbackFallbackUrl = playbackFallbackUrl,
        playbackUserAgent = playbackUserAgent,
        isPlaylist = isPlaylist,
        playlistTitle = playlistTitle,
        playlistThumbnailUrl = playlistThumbnailUrl,
        playlistCount = playlistCount,
        playlistEntries = playlistEntries,
        mediaDetected = mediaDetected || (success && title.isNotBlank()),
        authChecked = authChecked || success,
        formatsChecked = formatsChecked || (success && formats.isNotEmpty()),
        canDownload = canDownload || (success && formats.isNotEmpty()),
        accessStatus = if (success && formats.isNotEmpty() && accessStatus == AccessStatus.UNAVAILABLE.name) {
            AccessStatus.ACCESSIBLE.name
        } else {
            accessStatus
        },
        unavailableTitle = unavailableTitle,
        unavailableReason = unavailableReason.ifBlank { error },
        formats = formats,
        subtitles = subtitles,
    )
}

@Serializable
data class FormatsResponse(
    val success: Boolean,
    val url: String = "",
    val formats: List<MediaFormatOption> = emptyList(),
    val error: String = "",
)

@Serializable
data class PlaylistEntriesResponse(
    val success: Boolean,
    val isPlaylist: Boolean = false,
    val playlistTitle: String = "",
    val playlistThumbnailUrl: String = "",
    val totalCount: Int = 0,
    val entries: List<PlaylistEntry> = emptyList(),
    val error: String = "",
)

@Serializable
data class PythonDownloadConfig(
    val taskId: String,
    val url: String,
    val tempDir: String,
    val videoFormatId: String,
    val audioFormatId: String? = null,
    val outputExt: String,
    val isAudioOnly: Boolean,
    val requiresMerge: Boolean,
    val totalBytes: Long = 0L,
    val title: String = "Untitled Video",
    val durationSeconds: Int = 0,
    val cookieFilePath: String? = null,
    val subtitleLang: String? = null,
    val subtitleAuto: Boolean = false,
    val speedLimitBytesPerSec: Long = 0L,
    val downloadThreads: Int = 4,
)

@Serializable
data class YouTubeFeedItem(
    val id: String,
    val title: String,
    val url: String,
    val thumbnailUrl: String = "",
    val channelName: String = "",
    val channelUrl: String = "",
    val channelAvatarUrl: String = "",
    val viewCount: Long = 0L,
    val durationSeconds: Int = 0,
    val uploadDate: String = "",
    val isLive: Boolean = false,
)

@Serializable
data class YouTubeFeedResponse(
    val success: Boolean,
    val query: String = "",
    val category: String = "",
    val personalized: Boolean = false,
    val items: List<YouTubeFeedItem> = emptyList(),
    val hasMore: Boolean = false,
    val nextOffset: Int = 0,
    val error: String = "",
)

@Serializable
data class ChannelPlaylistItem(
    val id: String = "",
    val title: String = "Untitled Playlist",
    val url: String = "",
    val thumbnailUrl: String = "",
    val itemCount: Int = 0,
)

@Serializable
data class ChannelPlaylistsResponse(
    val success: Boolean,
    val channelUrl: String = "",
    val playlists: List<ChannelPlaylistItem> = emptyList(),
    val hasMore: Boolean = false,
    val nextOffset: Int = 0,
    val error: String = "",
)

@Serializable
data class ChannelPageResponse(
    val success: Boolean,
    val channelName: String = "",
    val channelUrl: String = "",
    val avatarUrl: String = "",
    val bannerUrl: String = "",
    val subscriberCount: Long = 0L,
    val items: List<YouTubeFeedItem> = emptyList(),
    val hasMore: Boolean = false,
    val nextOffset: Int = 0,
    val error: String = "",
)

@Serializable
data class VideoComment(
    val id: String = "",
    val author: String = "Viewer",
    val authorThumbnail: String = "",
    val text: String = "",
    val likeCount: Long = 0L,
    val timeText: String = "",
    val isPinned: Boolean = false,
    val isUploader: Boolean = false,
)

@Serializable
data class CommentsResponse(
    val success: Boolean,
    val totalCount: Long = 0L,
    val comments: List<VideoComment> = emptyList(),
    val error: String = "",
)

@Serializable
data class PreviewStreamResponse(
    val success: Boolean = false,
    val videoUrl: String = "",
    val hasSubtitles: Boolean = false,
    val durationSeconds: Int = 0,
)
