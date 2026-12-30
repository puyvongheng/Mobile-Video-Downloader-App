package com.koy.videodownloader.engine

import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.data.repository.DownloadRepository
import com.koy.videodownloader.domain.model.DetectionMethod
import com.koy.videodownloader.domain.model.DetectionStage
import com.koy.videodownloader.domain.model.DetectionState
import com.koy.videodownloader.domain.model.DownloadMode
import com.koy.videodownloader.domain.model.ForegroundAppInfo
import com.koy.videodownloader.domain.model.MediaDetectionInput
import com.koy.videodownloader.domain.model.MediaFormatOption
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.domain.model.SubtitleOption
import com.koy.videodownloader.domain.model.VideoMetadata
import com.koy.videodownloader.engine.adapters.MediaDetectionRouter
import com.koy.videodownloader.utils.ForegroundAppMonitor
import com.koy.videodownloader.utils.UrlValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FloatingAssistantState(
    val isServiceRunning: Boolean = false,
    val isExpanded: Boolean = false,
    val urlInput: String = "",
    val isAnalyzing: Boolean = false,
    val detectionStage: DetectionStage = DetectionStage.IDLE,
    val detectionState: DetectionState = DetectionState.IDLE,
    val detectedSource: MediaSourceType = MediaSourceType.GENERIC,
    val foregroundApp: ForegroundAppInfo = ForegroundAppInfo(),
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val detectedItems: List<VideoMetadata> = emptyList(),
    val activeMetadata: VideoMetadata? = null,
    val inspectionResult: VideoMetadata? = null,
    val selectedMode: DownloadMode = DownloadMode.VIDEO,
    val selectedSubtitle: SubtitleOption? = null,
    val selectedPlaylistQuality: String = "Best Available",
    val selectedPlaylistUrls: Set<String> = emptySet(),
    val enqueuingFormatIds: Set<String> = emptySet(),
    val isQueueingPlaylist: Boolean = false,
)

class FloatingAssistantController(
    private val pythonEngine: PythonEngine,
    private val repository: DownloadRepository,
    private val coordinator: DownloadCoordinator,
    private val detectionRouter: MediaDetectionRouter? = null,
    private val foregroundAppMonitor: ForegroundAppMonitor? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var analyzeJob: Job? = null

    private val _state = MutableStateFlow(FloatingAssistantState())
    val state: StateFlow<FloatingAssistantState> = _state.asStateFlow()

    val managerDownloads: Flow<List<DownloadEntity>> = repository.observeManagerItems()

    fun setServiceRunning(running: Boolean) {
        _state.update {
            it.copy(
                isServiceRunning = running,
                isExpanded = if (!running) false else it.isExpanded,
            )
        }
        if (running) refreshForegroundApp()
    }

    fun refreshForegroundApp() {
        val info = foregroundAppMonitor?.getCurrentForegroundApp() ?: return
        _state.update {
            it.copy(
                foregroundApp = info,
                detectedSource = if (it.urlInput.isBlank()) info.sourceType else it.detectedSource,
            )
        }
    }

    fun expand() {
        refreshForegroundApp()
        _state.update { it.copy(isExpanded = true) }
    }

    fun minimize() {
        _state.update { it.copy(isExpanded = false) }
    }

    fun onUrlChanged(value: String) {
        _state.update { it.copy(urlInput = value, errorMessage = null) }
    }

    fun clearError() {
        _state.update {
            it.copy(
                errorMessage = null,
                statusMessage = null,
                inspectionResult = null,
                detectionStage = if (it.activeMetadata != null) DetectionStage.READY_TO_DOWNLOAD else DetectionStage.IDLE,
                detectionState = if (it.activeMetadata != null) DetectionState.VIDEO_FOUND else DetectionState.IDLE,
            )
        }
    }

    fun importAndAnalyze(rawText: String?, autoExpand: Boolean = true) {
        val extracted = UrlValidator.extractFirstUrl(rawText) ?: UrlValidator.sanitize(rawText)
        if (extracted.isBlank()) {
            _state.update {
                it.copy(
                    isExpanded = if (autoExpand) true else it.isExpanded,
                    detectionState = DetectionState.NO_MEDIA_FOUND,
                    errorMessage = "No valid URL found to analyze.",
                )
            }
            return
        }
        _state.update {
            it.copy(
                urlInput = extracted,
                isExpanded = if (autoExpand) true else it.isExpanded,
                errorMessage = null,
                statusMessage = null,
            )
        }
        analyzeCurrentUrl()
    }

    fun analyzeCurrentUrl() {
        val raw = _state.value.urlInput
        val extracted = UrlValidator.extractFirstUrl(raw) ?: UrlValidator.sanitize(raw)
        val validationError = UrlValidator.validateWithReason(extracted)
        if (validationError != null) {
            _state.update {
                it.copy(
                    detectionState = DetectionState.UNSUPPORTED_SOURCE,
                    errorMessage = validationError,
                )
            }
            return
        }

        val input = MediaDetectionInput(
            url = extracted,
            sourceHint = _state.value.foregroundApp.sourceType.takeIf { it != MediaSourceType.GENERIC },
            method = DetectionMethod.USER_SELECTED_FILE_OR_URL,
        )
        val predictedSource = detectionRouter?.identifySource(input) ?: MediaSourceType.GENERIC

        analyzeJob?.cancel()
        _state.update {
            it.copy(
                urlInput = extracted,
                isAnalyzing = true,
                detectionStage = DetectionStage.DETECTING_MEDIA,
                detectionState = DetectionState.SCANNING,
                detectedSource = predictedSource,
                errorMessage = null,
                statusMessage = null,
                inspectionResult = null,
            )
        }

        analyzeJob = scope.launch {
            val stageJob = launch {
                delay(280)
                if (_state.value.isAnalyzing) {
                    _state.update { it.copy(detectionStage = DetectionStage.CHECKING_AUTH) }
                }
                delay(320)
                if (_state.value.isAnalyzing) {
                    _state.update { it.copy(detectionStage = DetectionStage.CHECKING_FORMATS) }
                }
            }

            val resultMeta: VideoMetadata
            val finalState: DetectionState
            val finalSource: MediaSourceType

            if (detectionRouter != null) {
                val routed = detectionRouter.detect(input)
                finalState = routed.state
                finalSource = routed.source
                resultMeta = routed.primaryMedia ?: VideoMetadata(
                    url = extracted,
                    title = routed.title.ifBlank { routed.state.label },
                    websiteName = routed.source.displayName,
                    mediaDetected = routed.state != DetectionState.UNSUPPORTED_SOURCE,
                    authChecked = routed.state != DetectionState.UNSUPPORTED_SOURCE,
                    formatsChecked = false,
                    canDownload = false,
                    accessStatus = when (routed.state) {
                        DetectionState.DRM_PROTECTED -> "DRM_PROTECTED"
                        DetectionState.LOGIN_REQUIRED -> "AUTH_REQUIRED"
                        DetectionState.SESSION_EXPIRED -> "AUTH_REQUIRED"
                        DetectionState.UNSUPPORTED_SOURCE -> "UNSUPPORTED"
                        DetectionState.NO_MEDIA_FOUND -> "NO_FORMATS"
                        else -> "UNAVAILABLE"
                    },
                    unavailableTitle = routed.title.ifBlank { routed.state.label },
                    unavailableReason = routed.message,
                )
            } else {
                resultMeta = pythonEngine.inspectMedia(extracted, null)
                finalSource = MediaSourceType.GENERIC
                finalState = if (resultMeta.canDownload && resultMeta.formats.isNotEmpty()) {
                    if (resultMeta.isPlaylist && resultMeta.playlistEntries.size > 1) {
                        DetectionState.MULTIPLE_VIDEOS_FOUND
                    } else {
                        DetectionState.VIDEO_FOUND
                    }
                } else {
                    DetectionState.ERROR
                }
            }
            stageJob.cancel()

            if (resultMeta.canDownload && resultMeta.formats.isNotEmpty()) {
                val updatedList = (listOf(resultMeta) + _state.value.detectedItems.filterNot { it.url == resultMeta.url })
                    .take(10)
                val mode = if (resultMeta.formats.any { !it.isAudioOnly }) DownloadMode.VIDEO else DownloadMode.AUDIO
                val defaultQuality = if (mode == DownloadMode.AUDIO) {
                    PlaylistFormatSelector.AUDIO_QUALITY_CHOICES.first()
                } else {
                    PlaylistFormatSelector.VIDEO_QUALITY_CHOICES.first()
                }
                val allUrls = resultMeta.playlistEntries.map { it.url }.toSet()
                _state.update {
                    it.copy(
                        isAnalyzing = false,
                        detectionStage = DetectionStage.READY_TO_DOWNLOAD,
                        detectionState = finalState,
                        detectedSource = finalSource,
                        detectedItems = updatedList,
                        activeMetadata = resultMeta,
                        inspectionResult = resultMeta,
                        selectedMode = mode,
                        selectedSubtitle = null,
                        selectedPlaylistQuality = defaultQuality,
                        selectedPlaylistUrls = allUrls,
                        errorMessage = null,
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        isAnalyzing = false,
                        detectionStage = DetectionStage.UNAVAILABLE,
                        detectionState = finalState,
                        detectedSource = finalSource,
                        activeMetadata = null,
                        inspectionResult = resultMeta,
                        errorMessage = null,
                    )
                }
            }
        }
    }

    fun selectDetectedItem(meta: VideoMetadata) {
        val mode = if (meta.formats.any { !it.isAudioOnly }) DownloadMode.VIDEO else DownloadMode.AUDIO
        val defaultQuality = if (mode == DownloadMode.AUDIO) {
            PlaylistFormatSelector.AUDIO_QUALITY_CHOICES.first()
        } else {
            PlaylistFormatSelector.VIDEO_QUALITY_CHOICES.first()
        }
        _state.update {
            it.copy(
                activeMetadata = meta,
                inspectionResult = meta,
                detectionStage = DetectionStage.READY_TO_DOWNLOAD,
                detectionState = if (meta.isPlaylist && meta.playlistEntries.size > 1) {
                    DetectionState.MULTIPLE_VIDEOS_FOUND
                } else {
                    DetectionState.VIDEO_FOUND
                },
                selectedMode = mode,
                selectedSubtitle = null,
                selectedPlaylistQuality = defaultQuality,
                selectedPlaylistUrls = meta.playlistEntries.map { e -> e.url }.toSet(),
                errorMessage = null,
            )
        }
    }

    fun selectMode(mode: DownloadMode) {
        val defaultQuality = if (mode == DownloadMode.AUDIO) {
            PlaylistFormatSelector.AUDIO_QUALITY_CHOICES.first()
        } else {
            PlaylistFormatSelector.VIDEO_QUALITY_CHOICES.first()
        }
        _state.update { it.copy(selectedMode = mode, selectedPlaylistQuality = defaultQuality) }
    }

    fun selectSubtitle(subtitle: SubtitleOption?) {
        _state.update { it.copy(selectedSubtitle = subtitle) }
    }

    fun setPlaylistQuality(quality: String) {
        _state.update { it.copy(selectedPlaylistQuality = quality) }
    }

    fun togglePlaylistEntry(url: String) {
        _state.update { current ->
            val updated = current.selectedPlaylistUrls.toMutableSet()
            if (!updated.add(url)) updated.remove(url)
            current.copy(selectedPlaylistUrls = updated)
        }
    }

    fun selectAllPlaylistEntries() {
        val meta = _state.value.activeMetadata ?: return
        _state.update { it.copy(selectedPlaylistUrls = meta.playlistEntries.map { e -> e.url }.toSet()) }
    }

    fun deselectAllPlaylistEntries() {
        _state.update { it.copy(selectedPlaylistUrls = emptySet()) }
    }

    fun downloadFormatOneTap(metadata: VideoMetadata, format: MediaFormatOption) {
        if (format.id in _state.value.enqueuingFormatIds) return
        _state.update { it.copy(enqueuingFormatIds = it.enqueuingFormatIds + format.id, errorMessage = null) }
        scope.launch {
            val chosenSub = if (!format.isAudioOnly) _state.value.selectedSubtitle else null
            val result = coordinator.enqueueDownload(metadata, format, chosenSub)
            _state.update { it.copy(enqueuingFormatIds = it.enqueuingFormatIds - format.id) }
            result.fold(
                onSuccess = {
                    _state.update { it.copy(statusMessage = "Started: ${format.label}") }
                },
                onFailure = { exc ->
                    _state.update { it.copy(errorMessage = exc.message ?: "Could not start download.") }
                },
            )
        }
    }

    fun downloadSelectedPlaylistEntries() {
        val current = _state.value
        val meta = current.activeMetadata ?: return
        if (current.isQueueingPlaylist) return
        val selected = meta.playlistEntries.filter { it.url in current.selectedPlaylistUrls }
        if (selected.isEmpty()) {
            _state.update { it.copy(errorMessage = "Select at least one playlist entry to download.") }
            return
        }

        _state.update { it.copy(isQueueingPlaylist = true, errorMessage = null) }
        scope.launch {
            val res = coordinator.enqueuePlaylistEntries(
                entries = selected,
                preferredQuality = current.selectedPlaylistQuality,
                mode = current.selectedMode,
                sourceWebsite = meta.websiteName,
            )
            _state.update {
                it.copy(
                    isQueueingPlaylist = false,
                    statusMessage = "Queued ${res.queuedCount} item${if (res.queuedCount == 1) "" else "s"}" +
                        if (res.skippedDuplicates > 0) " (${res.skippedDuplicates} skipped)" else "",
                )
            }
        }
    }
}
