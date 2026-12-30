package com.koy.videodownloader.ui.share

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.data.preferences.SettingsDataStore
import com.koy.videodownloader.data.repository.DownloadRepository
import com.koy.videodownloader.domain.model.DetectionStage
import com.koy.videodownloader.domain.model.DownloadMode
import com.koy.videodownloader.domain.model.MediaFormatOption
import com.koy.videodownloader.domain.model.PlaylistEntry
import com.koy.videodownloader.domain.model.SubtitleOption
import com.koy.videodownloader.domain.model.VideoMetadata
import com.koy.videodownloader.engine.DownloadCoordinator
import com.koy.videodownloader.engine.PythonEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class QuickDownloadUiState(
    val sourceUrl: String = "",
    val isAnalyzing: Boolean = false,
    val detectionStage: DetectionStage = DetectionStage.IDLE,
    val errorMessage: String? = null,
    val metadata: VideoMetadata? = null,
    val unavailableMetadata: VideoMetadata? = null,
    val selectedMode: DownloadMode = DownloadMode.VIDEO,
    val selectedSubtitle: SubtitleOption? = null,
    val selectedPlaylistUrls: Set<String> = emptySet(),
    val selectedPlaylistQuality: String = "Best Available",
    val enqueuingFormatIds: Set<String> = emptySet(),
    val matchingDownloads: List<DownloadEntity> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class QuickDownloadViewModel(
    private val pythonEngine: PythonEngine,
    private val repository: DownloadRepository,
    private val coordinator: DownloadCoordinator,
    private val settingsDataStore: SettingsDataStore,
) : ViewModel() {

    private val _baseState = MutableStateFlow(QuickDownloadUiState())
    private val activeUrlFlow = MutableStateFlow("")
    private var analyzeJob: Job? = null

    val uiState: StateFlow<QuickDownloadUiState> = combine(
        _baseState,
        activeUrlFlow.flatMapLatest { url ->
            if (url.isBlank()) flowOf(emptyList()) else repository.observeByUrl(url)
        },
    ) { base, downloads ->
        base.copy(matchingDownloads = downloads)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = QuickDownloadUiState(),
    )

    fun onValidSharedUrl(normalizedUrl: String) {
        if (normalizedUrl.isBlank()) return
        analyzeJob?.cancel()
        activeUrlFlow.value = normalizedUrl
        _baseState.update {
            it.copy(
                sourceUrl = normalizedUrl,
                isAnalyzing = true,
                detectionStage = DetectionStage.DETECTING_MEDIA,
                errorMessage = null,
                metadata = null,
                unavailableMetadata = null,
                selectedSubtitle = null,
                enqueuingFormatIds = emptySet(),
            )
        }
        analyzeJob = viewModelScope.launch {
            val settings = settingsDataStore.getSnapshot()
            val stageJob = launch {
                delay(280)
                if (_baseState.value.isAnalyzing) {
                    _baseState.update { it.copy(detectionStage = DetectionStage.CHECKING_AUTH) }
                }
                delay(320)
                if (_baseState.value.isAnalyzing) {
                    _baseState.update { it.copy(detectionStage = DetectionStage.CHECKING_FORMATS) }
                }
            }
            val meta = pythonEngine.inspectMedia(normalizedUrl)
            stageJob.cancel()

            if (meta.canDownload && meta.formats.isNotEmpty()) {
                activeUrlFlow.value = meta.url
                val hasVideo = meta.formats.any { !it.isAudioOnly }
                val hasAudio = meta.formats.any { it.isAudioOnly }
                val preferAudio = settings.defaultQuality.equals("Audio Only", ignoreCase = true) ||
                    settings.defaultFormat.equals("mp3", ignoreCase = true) ||
                    settings.defaultFormat.equals("m4a", ignoreCase = true)
                val mode = when {
                    preferAudio && hasAudio -> DownloadMode.AUDIO
                    hasVideo -> DownloadMode.VIDEO
                    else -> DownloadMode.AUDIO
                }
                _baseState.update {
                    it.copy(
                        isAnalyzing = false,
                        detectionStage = DetectionStage.READY_TO_DOWNLOAD,
                        metadata = meta,
                        unavailableMetadata = null,
                        selectedMode = mode,
                        selectedSubtitle = null,
                        selectedPlaylistUrls = meta.playlistEntries.map { e -> e.url }.toSet(),
                        selectedPlaylistQuality = if (mode == DownloadMode.AUDIO) "MP3 192 kbps" else "Best Available",
                        errorMessage = null,
                    )
                }
            } else {
                _baseState.update {
                    it.copy(
                        isAnalyzing = false,
                        detectionStage = DetectionStage.UNAVAILABLE,
                        metadata = null,
                        unavailableMetadata = meta,
                        errorMessage = null,
                    )
                }
            }
        }
    }

    fun onInvalidSharedUrl(reason: String, rawInput: String) {
        analyzeJob?.cancel()
        activeUrlFlow.value = ""
        _baseState.update {
            it.copy(
                sourceUrl = rawInput,
                isAnalyzing = false,
                detectionStage = DetectionStage.UNAVAILABLE,
                metadata = null,
                unavailableMetadata = null,
                errorMessage = reason,
            )
        }
    }

    fun retry() {
        val url = _baseState.value.sourceUrl
        if (url.isNotBlank()) {
            onValidSharedUrl(url)
        }
    }

    fun onModeSelected(mode: DownloadMode) {
        _baseState.update {
            it.copy(
                selectedMode = mode,
                selectedPlaylistQuality = if (mode == DownloadMode.AUDIO) "MP3 192 kbps" else "Best Available",
            )
        }
    }

    fun onSubtitleSelected(subtitle: SubtitleOption?) {
        _baseState.update { it.copy(selectedSubtitle = subtitle) }
    }

    fun onTogglePlaylistEntry(url: String) {
        _baseState.update { current ->
            val next = current.selectedPlaylistUrls.toMutableSet()
            if (!next.add(url)) next.remove(url)
            current.copy(selectedPlaylistUrls = next)
        }
    }

    fun onSelectAllPlaylist() {
        val meta = _baseState.value.metadata ?: return
        _baseState.update { it.copy(selectedPlaylistUrls = meta.playlistEntries.map { e -> e.url }.toSet()) }
    }

    fun onDeselectAllPlaylist() {
        _baseState.update { it.copy(selectedPlaylistUrls = emptySet()) }
    }

    fun onPlaylistQualitySelected(quality: String) {
        _baseState.update { it.copy(selectedPlaylistQuality = quality) }
    }

    fun onDownloadSelectedPlaylist(onMessage: (String) -> Unit) {
        val state = _baseState.value
        val meta = state.metadata ?: return
        val selected = meta.playlistEntries.filter { it.url in state.selectedPlaylistUrls }
        if (selected.isEmpty()) {
            onMessage("Select at least one playlist item.")
            return
        }
        viewModelScope.launch {
            val result = coordinator.enqueuePlaylistEntries(
                entries = selected,
                preferredQuality = state.selectedPlaylistQuality,
                mode = state.selectedMode,
                sourceWebsite = meta.websiteName,
            )
            onMessage(
                "Queued ${result.queuedCount} item${if (result.queuedCount == 1) "" else "s"}" +
                    if (result.skippedDuplicates > 0) " (${result.skippedDuplicates} already queued)" else "",
            )
        }
    }

    fun onPlaylistEntrySelected(entry: PlaylistEntry) {
        onValidSharedUrl(entry.url)
    }

    fun onFormatOneTap(format: MediaFormatOption, onMessage: (String) -> Unit) {
        val meta = _baseState.value.metadata ?: return
        if (format.id in _baseState.value.enqueuingFormatIds) return

        _baseState.update { it.copy(enqueuingFormatIds = it.enqueuingFormatIds + format.id) }
        viewModelScope.launch {
            val chosenSub = if (!format.isAudioOnly) _baseState.value.selectedSubtitle else null
            val result = coordinator.enqueueDownload(meta, format, chosenSub)
            _baseState.update { it.copy(enqueuingFormatIds = it.enqueuingFormatIds - format.id) }
            result.fold(
                onSuccess = {
                    onMessage("Downloading ${format.label}…")
                },
                onFailure = { exc ->
                    onMessage(exc.message ?: "Could not start download.")
                },
            )
        }
    }

    class Factory(
        private val pythonEngine: PythonEngine,
        private val repository: DownloadRepository,
        private val coordinator: DownloadCoordinator,
        private val settingsDataStore: SettingsDataStore,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return QuickDownloadViewModel(pythonEngine, repository, coordinator, settingsDataStore) as T
        }
    }
}
