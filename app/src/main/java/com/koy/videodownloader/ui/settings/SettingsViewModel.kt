package com.koy.videodownloader.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.koy.videodownloader.data.preferences.SettingsDataStore
import com.koy.videodownloader.domain.model.AppSettings
import com.koy.videodownloader.domain.model.EngineInfo
import com.koy.videodownloader.domain.model.FeedAutoplayMode
import com.koy.videodownloader.domain.model.PrebufferMode
import com.koy.videodownloader.domain.model.StreamQualityPreference
import com.koy.videodownloader.domain.model.ThemeMode
import com.koy.videodownloader.engine.DownloadCoordinator
import com.koy.videodownloader.engine.ExtractorUpdater
import com.koy.videodownloader.engine.FFmpegProcessor
import com.koy.videodownloader.utils.Formatters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val engineInfo: EngineInfo = EngineInfo(),
    val ffmpegVersion: String = "Checking…",
    val tempFilesBytes: Long = 0L,
    val isUpdatingExtractor: Boolean = false,
    val statusBanner: String? = null,
)

class SettingsViewModel(
    private val settingsDataStore: SettingsDataStore,
    private val coordinator: DownloadCoordinator,
    private val extractorUpdater: ExtractorUpdater,
    private val ffmpegProcessor: FFmpegProcessor,
) : ViewModel() {

    private val engineInfoFlow = MutableStateFlow(EngineInfo())
    private val ffmpegVersionFlow = MutableStateFlow("Checking…")
    private val tempSizeFlow = MutableStateFlow(0L)
    private val updatingFlow = MutableStateFlow(false)
    private val bannerFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsDataStore.settingsFlow,
        engineInfoFlow,
        ffmpegVersionFlow,
        tempSizeFlow,
        updatingFlow,
    ) { settings, info, ffVer, tempBytes, updating ->
        SettingsUiState(
            settings = settings,
            engineInfo = info,
            ffmpegVersion = ffVer,
            tempFilesBytes = tempBytes,
            isUpdatingExtractor = updating,
            statusBanner = bannerFlow.value,
        )
    }.combine(bannerFlow) { state, banner ->
        state.copy(statusBanner = banner)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    init {
        refreshDiagnostics()
    }

    fun refreshDiagnostics() {
        viewModelScope.launch {
            ffmpegVersionFlow.value = ffmpegProcessor.getVersion()
            tempSizeFlow.value = coordinator.getTempFilesSizeBytes()
            engineInfoFlow.value = extractorUpdater.getCurrentInfo()
        }
    }

    fun setDownloadSubfolder(value: String) = viewModelScope.launch {
        settingsDataStore.setDownloadSubfolder(value)
    }

    fun setDefaultQuality(value: String) = viewModelScope.launch {
        settingsDataStore.setDefaultQuality(value)
    }

    fun setDefaultFormat(value: String) = viewModelScope.launch {
        settingsDataStore.setDefaultFormat(value)
    }

    fun setMaxConcurrentDownloads(value: Int) = viewModelScope.launch {
        settingsDataStore.setMaxConcurrentDownloads(value)
        coordinator.dispatchQueue()
    }

    fun setDownloadSpeedLimitKbps(kbps: Int) = viewModelScope.launch {
        settingsDataStore.setDownloadSpeedLimitKbps(kbps)
    }

    fun setDownloadThreads(threads: Int) = viewModelScope.launch {
        settingsDataStore.setDownloadThreads(threads)
    }

    fun setMobileStreamQuality(pref: StreamQualityPreference) = viewModelScope.launch {
        settingsDataStore.setMobileStreamQuality(pref)
    }

    fun setWifiStreamQuality(pref: StreamQualityPreference) = viewModelScope.launch {
        settingsDataStore.setWifiStreamQuality(pref)
    }

    fun setFeedAutoplayMode(mode: FeedAutoplayMode) = viewModelScope.launch {
        settingsDataStore.setFeedAutoplayMode(mode)
    }

    fun setPrebufferMode(mode: PrebufferMode) = viewModelScope.launch {
        settingsDataStore.setPrebufferMode(mode)
    }

    fun setHideDescription(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.setHideDescription(enabled)
    }

    fun setHideLikeDislike(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.setHideLikeDislike(enabled)
    }

    fun setHideComments(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.setHideComments(enabled)
    }

    fun setHideRelatedVideos(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.setHideRelatedVideos(enabled)
    }

    fun setHideFeedActionIcons(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.setHideFeedActionIcons(enabled)
    }

    fun setKeepScreenOnWhilePlaying(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.setKeepScreenOnWhilePlaying(enabled)
    }

    fun setDefaultAudioOnlyStreaming(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.setDefaultAudioOnlyStreaming(enabled)
    }

    fun setDefaultPlaybackSpeed(speed: Float) = viewModelScope.launch {
        settingsDataStore.setDefaultPlaybackSpeed(speed)
    }

    fun setWifiOnly(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.setWifiOnly(enabled)
        if (!enabled) coordinator.dispatchQueue()
    }

    fun setNotificationsEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.setNotificationsEnabled(enabled)
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch {
        settingsDataStore.setThemeMode(mode)
    }

    fun setAutoMediaScan(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.setAutoMediaScan(enabled)
    }

    fun setSyncWatchHistoryWithYouTubePlayer(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.setSyncWatchHistoryWithYouTubePlayer(enabled)
    }

    fun setAutoDropQualityInBackground(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.setAutoDropQualityInBackground(enabled)
    }

    fun clearTempFiles(onMessage: (String) -> Unit) = viewModelScope.launch {
        val freed = coordinator.clearTempFiles()
        tempSizeFlow.value = coordinator.getTempFilesSizeBytes()
        onMessage("Cleared ${Formatters.formatBytes(freed)} of temporary files.")
    }

    fun updateExtractor(onMessage: (String) -> Unit) {
        if (updatingFlow.value) return
        updatingFlow.value = true
        bannerFlow.value = "Checking PyPI for latest yt-dlp extractor…"
        viewModelScope.launch {
            val result = extractorUpdater.updateYtDlp()
            updatingFlow.value = false
            bannerFlow.value = result.message
            onMessage(result.message)
            engineInfoFlow.value = extractorUpdater.getCurrentInfo()
        }
    }

    class Factory(
        private val settingsDataStore: SettingsDataStore,
        private val coordinator: DownloadCoordinator,
        private val extractorUpdater: ExtractorUpdater,
        private val ffmpegProcessor: FFmpegProcessor,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(settingsDataStore, coordinator, extractorUpdater, ffmpegProcessor) as T
        }
    }
}
