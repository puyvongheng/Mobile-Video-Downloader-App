package com.koy.videodownloader.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.koy.videodownloader.domain.model.AppSettings
import com.koy.videodownloader.domain.model.FeedAutoplayMode
import com.koy.videodownloader.domain.model.PrebufferMode
import com.koy.videodownloader.domain.model.StreamQualityPreference
import com.koy.videodownloader.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "koy_settings")

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val DOWNLOAD_SUBFOLDER = stringPreferencesKey("download_subfolder")
        val DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        val DEFAULT_FORMAT = stringPreferencesKey("default_format")
        val MAX_CONCURRENT = intPreferencesKey("max_concurrent_downloads")
        val DOWNLOAD_SPEED_LIMIT_KBPS = intPreferencesKey("download_speed_limit_kbps")
        val DOWNLOAD_THREADS = intPreferencesKey("download_threads")
        val MOBILE_STREAM_QUALITY = stringPreferencesKey("mobile_stream_quality")
        val WIFI_STREAM_QUALITY = stringPreferencesKey("wifi_stream_quality")
        val FEED_AUTOPLAY_MODE = stringPreferencesKey("feed_autoplay_mode")
        val PREBUFFER_MODE = stringPreferencesKey("prebuffer_mode")
        val HIDE_DESCRIPTION = booleanPreferencesKey("hide_description")
        val HIDE_LIKE_DISLIKE = booleanPreferencesKey("hide_like_dislike")
        val HIDE_COMMENTS = booleanPreferencesKey("hide_comments")
        val HIDE_RELATED_VIDEOS = booleanPreferencesKey("hide_related_videos")
        val HIDE_FEED_ACTION_ICONS = booleanPreferencesKey("hide_feed_action_icons")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on_playing")
        val DEFAULT_AUDIO_ONLY_STREAM = booleanPreferencesKey("default_audio_only_stream")
        val DEFAULT_PLAYBACK_SPEED = floatPreferencesKey("default_playback_speed")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AUTO_MEDIA_SCAN = booleanPreferencesKey("auto_media_scan")
        val SYNC_WATCH_HISTORY_YT_PLAYER = booleanPreferencesKey("sync_watch_history_yt_player")
        val AUTO_DROP_QUALITY_BG = booleanPreferencesKey("auto_drop_quality_bg")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name
        val mobileQualStr = prefs[Keys.MOBILE_STREAM_QUALITY] ?: StreamQualityPreference.DATA_SAVER_360P.name
        val wifiQualStr = prefs[Keys.WIFI_STREAM_QUALITY] ?: StreamQualityPreference.HD_720P.name
        val autoplayStr = prefs[Keys.FEED_AUTOPLAY_MODE] ?: FeedAutoplayMode.WIFI_ONLY.name
        val prebufferStr = prefs[Keys.PREBUFFER_MODE] ?: PrebufferMode.MIN_1.name
        AppSettings(
            downloadSubfolder = prefs[Keys.DOWNLOAD_SUBFOLDER]?.ifBlank { "KoyDownloader" } ?: "KoyDownloader",
            defaultQuality = prefs[Keys.DEFAULT_QUALITY] ?: "Best Available",
            defaultFormat = prefs[Keys.DEFAULT_FORMAT] ?: "mp4",
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT] ?: 2).coerceIn(1, 5),
            downloadSpeedLimitKbps = (prefs[Keys.DOWNLOAD_SPEED_LIMIT_KBPS] ?: 0).coerceAtLeast(0),
            downloadThreads = (prefs[Keys.DOWNLOAD_THREADS] ?: 4).coerceIn(1, 16),
            mobileStreamQuality = runCatching { StreamQualityPreference.valueOf(mobileQualStr) }
                .getOrDefault(StreamQualityPreference.DATA_SAVER_360P),
            wifiStreamQuality = runCatching { StreamQualityPreference.valueOf(wifiQualStr) }
                .getOrDefault(StreamQualityPreference.HD_720P),
            feedAutoplayMode = runCatching { FeedAutoplayMode.valueOf(autoplayStr) }
                .getOrDefault(FeedAutoplayMode.WIFI_ONLY),
            prebufferMode = runCatching { PrebufferMode.valueOf(prebufferStr) }
                .getOrDefault(PrebufferMode.MIN_1),
            hideDescription = prefs[Keys.HIDE_DESCRIPTION] ?: false,
            hideLikeDislike = prefs[Keys.HIDE_LIKE_DISLIKE] ?: false,
            hideComments = prefs[Keys.HIDE_COMMENTS] ?: false,
            hideRelatedVideos = prefs[Keys.HIDE_RELATED_VIDEOS] ?: false,
            hideFeedActionIcons = prefs[Keys.HIDE_FEED_ACTION_ICONS] ?: false,
            keepScreenOnWhilePlaying = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            defaultAudioOnlyStreaming = prefs[Keys.DEFAULT_AUDIO_ONLY_STREAM] ?: false,
            defaultPlaybackSpeed = (prefs[Keys.DEFAULT_PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.25f, 2.5f),
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            themeMode = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.DARK),
            autoMediaScan = prefs[Keys.AUTO_MEDIA_SCAN] ?: true,
            syncWatchHistoryWithYouTubePlayer = prefs[Keys.SYNC_WATCH_HISTORY_YT_PLAYER] ?: true,
            autoDropQualityInBackground = prefs[Keys.AUTO_DROP_QUALITY_BG] ?: true,
        )
    }

    suspend fun getSnapshot(): AppSettings = settingsFlow.first()

    suspend fun setDownloadSubfolder(subfolder: String) {
        val safe = subfolder.replace(Regex("[^A-Za-z0-9._-]"), "").ifBlank { "KoyDownloader" }
        context.settingsDataStore.edit { it[Keys.DOWNLOAD_SUBFOLDER] = safe }
    }

    suspend fun setDefaultQuality(quality: String) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_QUALITY] = quality }
    }

    suspend fun setDefaultFormat(format: String) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_FORMAT] = format }
    }

    suspend fun setMaxConcurrentDownloads(value: Int) {
        context.settingsDataStore.edit { it[Keys.MAX_CONCURRENT] = value.coerceIn(1, 5) }
    }

    suspend fun setDownloadSpeedLimitKbps(kbps: Int) {
        context.settingsDataStore.edit { it[Keys.DOWNLOAD_SPEED_LIMIT_KBPS] = kbps.coerceAtLeast(0) }
    }

    suspend fun setDownloadThreads(threads: Int) {
        context.settingsDataStore.edit { it[Keys.DOWNLOAD_THREADS] = threads.coerceIn(1, 16) }
    }

    suspend fun setMobileStreamQuality(pref: StreamQualityPreference) {
        context.settingsDataStore.edit { it[Keys.MOBILE_STREAM_QUALITY] = pref.name }
    }

    suspend fun setWifiStreamQuality(pref: StreamQualityPreference) {
        context.settingsDataStore.edit { it[Keys.WIFI_STREAM_QUALITY] = pref.name }
    }

    suspend fun setFeedAutoplayMode(mode: FeedAutoplayMode) {
        context.settingsDataStore.edit { it[Keys.FEED_AUTOPLAY_MODE] = mode.name }
    }

    suspend fun setPrebufferMode(mode: PrebufferMode) {
        context.settingsDataStore.edit { it[Keys.PREBUFFER_MODE] = mode.name }
    }

    suspend fun setHideDescription(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HIDE_DESCRIPTION] = enabled }
    }

    suspend fun setHideLikeDislike(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HIDE_LIKE_DISLIKE] = enabled }
    }

    suspend fun setHideComments(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HIDE_COMMENTS] = enabled }
    }

    suspend fun setHideRelatedVideos(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HIDE_RELATED_VIDEOS] = enabled }
    }

    suspend fun setHideFeedActionIcons(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HIDE_FEED_ACTION_ICONS] = enabled }
    }

    suspend fun setKeepScreenOnWhilePlaying(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setDefaultAudioOnlyStreaming(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_AUDIO_ONLY_STREAM] = enabled }
    }

    suspend fun setDefaultPlaybackSpeed(speed: Float) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_PLAYBACK_SPEED] = speed.coerceIn(0.25f, 2.5f) }
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAutoMediaScan(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_MEDIA_SCAN] = enabled }
    }

    suspend fun setSyncWatchHistoryWithYouTubePlayer(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SYNC_WATCH_HISTORY_YT_PLAYER] = enabled }
    }

    suspend fun setAutoDropQualityInBackground(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_DROP_QUALITY_BG] = enabled }
    }
}
