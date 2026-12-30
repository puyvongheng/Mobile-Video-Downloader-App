package com.koy.videodownloader.domain.model

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light"),
}

enum class StreamQualityPreference(
    val label: String,
    val maxHeight: Int,
    val approxMbPerMin: String,
) {
    AUTO("Auto (Smart)", 0, "Adapts to network"),
    ULTRA_SAVER_144P("Ultra Saver (144p)", 144, "~1 MB/min"),
    SAVER_240P("Low Data (240p)", 240, "~2 MB/min"),
    DATA_SAVER_360P("Data Saver (360p)", 360, "~4 MB/min"),
    STANDARD_480P("Standard (480p)", 480, "~8 MB/min"),
    HD_720P("HD (720p)", 720, "~15 MB/min"),
    FULL_HD_1080P("Full HD (1080p)", 1080, "~28 MB/min"),
    HIGHEST("Highest Available", 4320, "Max quality"),
}

enum class FeedAutoplayMode(val label: String) {
    WIFI_ONLY("Wi-Fi Only"),
    ALWAYS("Always On"),
    OFF("Off"),
}

enum class PrebufferMode(val label: String, val minBufferMs: Int, val maxBufferMs: Int) {
    AUTO("Auto (Smart 45s)", 45_000, 90_000),
    OFF("Minimal (15s)", 15_000, 30_000),
    SEC_30("30 seconds", 30_000, 60_000),
    MIN_1("1 minute", 60_000, 120_000),
    MIN_2("2 minutes", 120_000, 180_000),
    MIN_3("3 minutes", 180_000, 240_000),
}

data class AppSettings(
    val downloadSubfolder: String = "KoyDownloader",
    val defaultQuality: String = "Best Available",
    val defaultFormat: String = "mp4",
    val maxConcurrentDownloads: Int = 2,
    val downloadSpeedLimitKbps: Int = 0,
    val downloadThreads: Int = 4,
    val mobileStreamQuality: StreamQualityPreference = StreamQualityPreference.DATA_SAVER_360P,
    val wifiStreamQuality: StreamQualityPreference = StreamQualityPreference.HD_720P,
    val feedAutoplayMode: FeedAutoplayMode = FeedAutoplayMode.WIFI_ONLY,
    val prebufferMode: PrebufferMode = PrebufferMode.MIN_1,
    val hideDescription: Boolean = false,
    val hideLikeDislike: Boolean = false,
    val hideComments: Boolean = false,
    val hideRelatedVideos: Boolean = false,
    val hideFeedActionIcons: Boolean = false,
    val keepScreenOnWhilePlaying: Boolean = true,
    val defaultAudioOnlyStreaming: Boolean = false,
    val defaultPlaybackSpeed: Float = 1.0f,
    val wifiOnly: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val autoMediaScan: Boolean = true,
    val syncWatchHistoryWithYouTubePlayer: Boolean = true,
    val autoDropQualityInBackground: Boolean = true,
) {
    companion object {
        val PLAYBACK_SPEED_OPTIONS = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        val QUALITY_OPTIONS = listOf(
            "Best Available",
            "2160p (4K)",
            "1440p",
            "1080p",
            "720p",
            "480p",
            "360p",
            "240p",
            "144p",
            "Audio Only",
        )

        val FORMAT_OPTIONS = listOf("mp4", "mkv", "webm", "mp3", "m4a")

        val SPEED_LIMIT_OPTIONS: List<Pair<Int, String>> = listOf(
            0 to "Unlimited",
            512 to "500 KB/s",
            1024 to "1 MB/s",
            2048 to "2 MB/s",
            5120 to "5 MB/s",
            10240 to "10 MB/s",
            20480 to "20 MB/s",
        )
    }
}
