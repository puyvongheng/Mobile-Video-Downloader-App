package com.koy.videodownloader.engine

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.data.preferences.SettingsDataStore
import com.koy.videodownloader.data.repository.DownloadRepository
import com.koy.videodownloader.domain.model.DownloadMode
import com.koy.videodownloader.domain.model.DownloadStatus
import com.koy.videodownloader.domain.model.ImportedMediaFile
import com.koy.videodownloader.domain.model.MediaFormatOption
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.domain.model.PlaylistEntry
import com.koy.videodownloader.domain.model.PythonDownloadConfig
import com.koy.videodownloader.domain.model.SubtitleOption
import com.koy.videodownloader.domain.model.VideoMetadata
import com.koy.videodownloader.notification.DownloadNotificationManager
import com.koy.videodownloader.security.EncryptedCookieStore
import com.koy.videodownloader.service.DownloadForegroundService
import com.koy.videodownloader.utils.AudioMetadataResolver
import com.koy.videodownloader.utils.FileNameSanitizer
import com.koy.videodownloader.utils.LocalDownloadsScanner
import com.koy.videodownloader.utils.LocalMediaImporter
import com.koy.videodownloader.utils.MediaStoreSaver
import com.koy.videodownloader.utils.NetworkMonitor
import com.koy.videodownloader.utils.ThumbnailCoverDownloader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class BatchEnqueueResult(
    val queuedCount: Int,
    val skippedDuplicates: Int,
)

class DownloadCoordinator(
    private val context: Context,
    private val repository: DownloadRepository,
    private val settingsDataStore: SettingsDataStore,
    private val pythonEngine: PythonEngine,
    private val ffmpegProcessor: FFmpegProcessor,
    private val mediaStoreSaver: MediaStoreSaver,
    private val networkMonitor: NetworkMonitor,
    private val notificationManager: DownloadNotificationManager,
    private val cookieStore: EncryptedCookieStore? = null,
    private val localMediaImporter: LocalMediaImporter? = null,
) {
    companion object {
        const val AUTO_RESOLVE_FORMAT_ID = "__AUTO_RESOLVE__"
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dispatchMutex = Mutex()
    private val inFlightTasks = ConcurrentHashMap.newKeySet<String>()
    private val lastProgressWriteMs = ConcurrentHashMap<String, Long>()
    private val lastNotificationUpdateMs = ConcurrentHashMap<String, Long>()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val tempRootDir: File
        get() = File(context.filesDir, "downloads_tmp").apply { mkdirs() }

    private fun tempDirFor(taskId: String): File = File(tempRootDir, taskId)

    suspend fun enqueueDownload(
        metadata: VideoMetadata,
        format: MediaFormatOption,
        subtitle: SubtitleOption? = null,
    ): Result<String> {
        val duplicate = repository.findExistingDuplicate(
            url = metadata.url,
            ext = format.ext,
            quality = format.quality,
        ) ?: metadata.title.trim().takeIf { it.length >= 4 }?.let { cleanTitle ->
            repository.findCompletedByTitle(
                title = cleanTitle,
                ext = format.ext,
                quality = format.quality,
            )
        }
        if (duplicate != null) {
            val msg = if (duplicate.status == DownloadStatus.COMPLETED) {
                "Already downloaded (${format.label})."
            } else {
                "${format.label} is already downloading or queued."
            }
            return Result.failure(IllegalStateException(msg))
        }

        val taskId = UUID.randomUUID().toString()
        val tempDir = tempDirFor(taskId)
        tempDir.mkdirs()

        val effectiveSub = if (!format.isAudioOnly) subtitle else null
        val tags = AudioMetadataResolver.resolveTags(
            rawTitle = metadata.title,
            rawArtist = metadata.artist.ifBlank { metadata.uploader },
            rawAlbum = metadata.album.ifBlank { metadata.playlistTitle },
            websiteName = metadata.websiteName,
        )
        val entity = DownloadEntity(
            taskId = taskId,
            url = metadata.url,
            title = metadata.title,
            artist = tags.artist,
            album = tags.album,
            thumbnailUrl = metadata.thumbnailUrl,
            websiteName = metadata.websiteName,
            tempDirPath = tempDir.absolutePath,
            mimeType = FileNameSanitizer.mimeTypeForExtension(format.ext, format.isAudioOnly),
            selectedFormat = format.ext,
            selectedQuality = format.quality,
            selectedFormatId = format.videoFormatId,
            audioFormatId = format.audioFormatId,
            isAudioOnly = format.isAudioOnly,
            requiresMerge = format.requiresMerge,
            audioBitrateKbps = format.targetBitrateKbps ?: 192,
            subtitleLang = effectiveSub?.code.orEmpty(),
            subtitleLabel = effectiveSub?.label.orEmpty(),
            subtitleAuto = effectiveSub?.isAuto ?: false,
            durationSeconds = metadata.durationSeconds,
            totalBytes = format.fileSizeBytes ?: 0L,
            status = DownloadStatus.QUEUED,
        )

        repository.upsert(entity)
        ensureServiceStarted()
        dispatchQueue()
        val ccTag = if (effectiveSub != null) " · CC ${effectiveSub.code.uppercase()}" else ""
        _events.tryEmit("Started: ${entity.title} (${format.label}$ccTag)")
        return Result.success(taskId)
    }

    suspend fun enqueuePlaylistEntries(
        entries: List<PlaylistEntry>,
        preferredQuality: String,
        mode: DownloadMode,
        sourceWebsite: String,
    ): BatchEnqueueResult {
        if (entries.isEmpty()) return BatchEnqueueResult(0, 0)
        val isAudioOnly = mode == DownloadMode.AUDIO
        val defaultExt = if (isAudioOnly) {
            if (preferredQuality.contains("MP3", ignoreCase = true)) "mp3" else "m4a"
        } else {
            "mp4"
        }
        val targetBitrate = Regex("""(\d{2,3})\s*kbps""", RegexOption.IGNORE_CASE)
            .find(preferredQuality)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?: 192

        var queued = 0
        var skipped = 0

        for (entry in entries) {
            val duplicate = repository.findExistingDuplicate(
                url = entry.url,
                ext = defaultExt,
                quality = preferredQuality,
            ) ?: entry.title.trim().takeIf { it.length >= 4 }?.let { cleanTitle ->
                repository.findCompletedByTitle(
                    title = cleanTitle,
                    ext = defaultExt,
                    quality = preferredQuality,
                )
            }
            if (duplicate != null) {
                skipped++
                continue
            }

            val taskId = UUID.randomUUID().toString()
            val tempDir = tempDirFor(taskId)
            tempDir.mkdirs()

            val entity = DownloadEntity(
                taskId = taskId,
                url = entry.url,
                title = entry.title.ifBlank { "Playlist Item #${entry.index}" },
                thumbnailUrl = entry.thumbnailUrl,
                websiteName = sourceWebsite.ifBlank { "Playlist" },
                tempDirPath = tempDir.absolutePath,
                mimeType = FileNameSanitizer.mimeTypeForExtension(defaultExt, isAudioOnly),
                selectedFormat = defaultExt,
                selectedQuality = preferredQuality,
                selectedFormatId = AUTO_RESOLVE_FORMAT_ID,
                audioFormatId = null,
                isAudioOnly = isAudioOnly,
                requiresMerge = false,
                audioBitrateKbps = targetBitrate,
                durationSeconds = entry.durationSeconds,
                totalBytes = 0L,
                status = DownloadStatus.QUEUED,
            )
            repository.upsert(entity)
            queued++
        }

        if (queued > 0) {
            ensureServiceStarted()
            dispatchQueue()
            _events.tryEmit("Queued $queued playlist item${if (queued == 1) "" else "s"} ($preferredQuality)")
        }
        return BatchEnqueueResult(queuedCount = queued, skippedDuplicates = skipped)
    }

    suspend fun importLocalMediaFiles(
        files: List<ImportedMediaFile>,
        extractMp3: Boolean = false,
        sourceLabel: String = "Telegram / SAF",
    ): Int {
        val importer = localMediaImporter ?: return 0
        var savedCount = 0
        val settings = settingsDataStore.getSnapshot()

        for (file in files) {
            val taskId = UUID.randomUUID().toString()
            val tempDir = tempDirFor(taskId).apply { mkdirs() }
            val isAudio = extractMp3 || file.mimeType.startsWith("audio/")
            val ext = if (extractMp3) {
                "mp3"
            } else {
                file.displayName.substringAfterLast('.', if (isAudio) "m4a" else "mp4").lowercase()
            }

            val entity = DownloadEntity(
                taskId = taskId,
                url = file.uriString,
                title = file.displayName.substringBeforeLast('.').ifBlank { file.displayName },
                websiteName = sourceLabel,
                tempDirPath = tempDir.absolutePath,
                mimeType = FileNameSanitizer.mimeTypeForExtension(ext, isAudio),
                selectedFormat = ext,
                selectedQuality = if (extractMp3) "MP3 192 kbps" else "Imported Original",
                selectedFormatId = "local_import",
                isAudioOnly = isAudio,
                totalBytes = file.sizeBytes,
                status = DownloadStatus.PROCESSING,
            )
            repository.upsert(entity)
            try {
                val staged = importer.copyUriToTempFile(file.uriString, tempDir, file.displayName)
                val finalFile = if (extractMp3 && !staged.extension.equals("mp3", ignoreCase = true)) {
                    val outMp3 = File(tempDir, "output.mp3")
                    val res = ffmpegProcessor.convertAudioToMp3(
                        taskId = taskId,
                        inputFile = staged,
                        outputFile = outMp3,
                        durationSeconds = 0,
                        bitrateKbps = 192,
                        onProgress = {},
                    )
                    if (res.success && res.outputFile != null) res.outputFile else staged
                } else {
                    staged
                }
                val saved = mediaStoreSaver.saveToPublicMedia(
                    sourceFile = finalFile,
                    title = entity.title,
                    extension = finalFile.extension.ifBlank { ext },
                    isAudioOnly = isAudio,
                    subfolder = settings.downloadSubfolder,
                    autoMediaScan = settings.autoMediaScan,
                )
                repository.markCompleted(
                    taskId = taskId,
                    filePath = saved.displayPath,
                    contentUri = saved.contentUri.toString(),
                    mimeType = saved.mimeType,
                    finalSize = saved.fileSizeBytes,
                )
                savedCount++
            } catch (exc: Exception) {
                repository.markFailed(taskId, exc.message ?: "Failed to import media file.", resumable = false)
            } finally {
                tempDir.deleteRecursively()
            }
        }
        if (savedCount > 0) {
            _events.tryEmit("Imported $savedCount media file${if (savedCount == 1) "" else "s"}")
        }
        return savedCount
    }

    suspend fun restoreExistingSavedDownloads(): Int {
        val settings = settingsDataStore.getSnapshot()
        val scanner = LocalDownloadsScanner(context)
        val discovered = scanner.scanExistingMedia(settings.downloadSubfolder)
        if (discovered.isEmpty()) return 0

        val existing = repository.getAll()
        val existingUris = existing.mapNotNull { it.contentUri.takeIf(String::isNotBlank) }.toSet()
        val existingPaths = existing.mapNotNull { it.filePath.takeIf(String::isNotBlank) }.toSet()
        val existingKeys = existing.map {
            Triple(it.title.lowercase(), it.selectedFormat.lowercase(), it.totalBytes)
        }.toSet()

        var restored = 0
        for (item in discovered) {
            val matchKey = Triple(item.title.lowercase(), item.selectedFormat.lowercase(), item.totalBytes)
            if (item.contentUri in existingUris || item.filePath in existingPaths || matchKey in existingKeys) {
                continue
            }
            repository.upsert(item)
            restored++
        }
        return restored
    }

    suspend fun recoverInterruptedDownloads() {
        val interrupted = repository.getByStatuses(
            listOf(
                DownloadStatus.DOWNLOADING,
                DownloadStatus.PAUSING,
                DownloadStatus.ANALYZING,
                DownloadStatus.PROCESSING,
            )
        )
        for (entity in interrupted) {
            if (inFlightTasks.contains(entity.taskId)) continue
            val dir = File(entity.tempDirPath.ifBlank { tempDirFor(entity.taskId).absolutePath })
            val onDiskBytes = computeDirectoryBytes(dir)
            repository.markPaused(
                taskId = entity.taskId,
                downloadedBytes = maxOf(entity.downloadedBytes, onDiskBytes),
                totalBytes = entity.totalBytes,
                resumable = true,
            )
        }
        val queued = repository.getByStatuses(listOf(DownloadStatus.QUEUED))
        if (queued.isNotEmpty()) {
            ensureServiceStarted()
            dispatchQueue()
        }
    }

    suspend fun pauseTask(taskId: String) {
        val entity = repository.getById(taskId) ?: return
        when (entity.status) {
            DownloadStatus.QUEUED -> {
                val onDisk = computeDirectoryBytes(File(entity.tempDirPath))
                repository.markPaused(taskId, maxOf(entity.downloadedBytes, onDisk), entity.totalBytes, entity.resumable)
            }
            DownloadStatus.DOWNLOADING -> {
                repository.updateStatus(taskId, DownloadStatus.PAUSING)
                val signalled = pythonEngine.pauseDownload(taskId)
                if (!signalled && !pythonEngine.isTaskRunning(taskId)) {
                    inFlightTasks.remove(taskId)
                    val onDisk = computeDirectoryBytes(File(entity.tempDirPath))
                    repository.markPaused(taskId, maxOf(entity.downloadedBytes, onDisk), entity.totalBytes, entity.resumable)
                }
            }
            else -> Unit
        }
        dispatchQueue()
    }

    suspend fun resumeTask(taskId: String) {
        val entity = repository.getById(taskId) ?: return
        if (entity.status != DownloadStatus.PAUSED) return
        if (!entity.resumable) {
            // Non-resumable stream starts fresh cleanly.
            pythonEngine.cleanupTempDir(entity.tempDirPath)
            repository.updateProgress(taskId, 0f, 0L, entity.totalBytes, 0L, -1)
        }
        repository.updateStatus(taskId, DownloadStatus.QUEUED)
        ensureServiceStarted()
        dispatchQueue()
    }

    suspend fun cancelTask(taskId: String) {
        val entity = repository.getById(taskId) ?: return
        val wasInPython = pythonEngine.cancelDownload(taskId)
        ffmpegProcessor.cancelTask(taskId)
        if (!wasInPython) {
            inFlightTasks.remove(taskId)
            pythonEngine.cleanupTempDir(entity.tempDirPath)
            repository.updateStatus(taskId, DownloadStatus.CANCELLED)
            lastProgressWriteMs.remove(taskId)
            lastNotificationUpdateMs.remove(taskId)
        } else {
            // Python worker cleans up tempDir and triggers onCancelled callback.
            repository.updateStatus(taskId, DownloadStatus.CANCELLED)
        }
        dispatchQueue()
    }

    suspend fun retryTask(taskId: String) {
        val entity = repository.getById(taskId) ?: return
        if (entity.status != DownloadStatus.FAILED && entity.status != DownloadStatus.CANCELLED) return
        repository.prepareRetry(taskId)
        ensureServiceStarted()
        dispatchQueue()
    }

    suspend fun deleteTask(taskId: String) {
        val entity = repository.getById(taskId) ?: return
        if (entity.status.isRunning) {
            pythonEngine.cancelDownload(taskId)
            ffmpegProcessor.cancelTask(taskId)
        }
        inFlightTasks.remove(taskId)
        if (entity.tempDirPath.isNotBlank()) {
            pythonEngine.cleanupTempDir(entity.tempDirPath)
        }
        repository.deleteById(taskId)
        lastProgressWriteMs.remove(taskId)
        lastNotificationUpdateMs.remove(taskId)
        dispatchQueue()
    }

    suspend fun clearHistory() {
        repository.clearHistory()
    }

    suspend fun clearTempFiles(): Long {
        val activeIds = repository.getByStatuses(
            listOf(
                DownloadStatus.DOWNLOADING,
                DownloadStatus.PAUSING,
                DownloadStatus.PAUSED,
                DownloadStatus.PROCESSING,
                DownloadStatus.QUEUED,
                DownloadStatus.ANALYZING,
            )
        ).map { it.taskId }.toSet()

        var freedBytes = 0L
        tempRootDir.listFiles()?.forEach { child ->
            if (child.name !in activeIds) {
                freedBytes += computeDirectoryBytes(child)
                child.deleteRecursively()
            }
        }
        return freedBytes
    }

    fun getTempFilesSizeBytes(): Long = computeDirectoryBytes(tempRootDir)

    suspend fun dispatchQueue() = dispatchMutex.withLock {
        val settings = settingsDataStore.getSnapshot()
        val maxConcurrent = settings.maxConcurrentDownloads.coerceIn(1, 5)
        val runningCount = inFlightTasks.size

        if (runningCount >= maxConcurrent) return@withLock

        val queued = repository.getByStatuses(listOf(DownloadStatus.QUEUED))
        if (queued.isEmpty()) return@withLock

        if (!networkMonitor.canDownload(settings.wifiOnly)) {
            if (settings.wifiOnly && networkMonitor.isConnected()) {
                _events.tryEmit("Waiting for Wi-Fi connection (Wi-Fi only mode enabled)")
            }
            return@withLock
        }

        val slotsAvailable = maxConcurrent - runningCount
        val toStart = queued.filter { it.taskId !in inFlightTasks }.take(slotsAvailable)
        for (entity in toStart) {
            startEntityInternal(entity)
        }
    }

    private suspend fun startEntityInternal(entity: DownloadEntity) {
        if (!inFlightTasks.add(entity.taskId)) return
        val tempDir = entity.tempDirPath.ifBlank { tempDirFor(entity.taskId).absolutePath }
        File(tempDir).mkdirs()

        ensureServiceStarted()

        var activeEntity = entity
        if (entity.selectedFormatId == AUTO_RESOLVE_FORMAT_ID) {
            repository.updateStatus(entity.taskId, DownloadStatus.ANALYZING)
            val analysis = pythonEngine.analyzeUrl(entity.url)
            val meta = analysis.getOrNull()
            if (meta == null) {
                inFlightTasks.remove(entity.taskId)
                val err = analysis.exceptionOrNull()?.message ?: "Failed to analyze playlist item."
                repository.markFailed(entity.taskId, err, resumable = true)
                notifyFailureIfEnabled(entity.taskId)
                return
            }
            val chosen = PlaylistFormatSelector.resolveFormat(
                formats = meta.formats,
                preferredQuality = entity.selectedQuality,
                isAudioOnly = entity.isAudioOnly,
            )
            if (chosen == null) {
                inFlightTasks.remove(entity.taskId)
                repository.markFailed(entity.taskId, "No compatible formats available for this item.", resumable = false)
                notifyFailureIfEnabled(entity.taskId)
                return
            }
            val tags = AudioMetadataResolver.resolveTags(
                rawTitle = meta.title.ifBlank { entity.title },
                rawArtist = meta.artist.ifBlank { meta.uploader },
                rawAlbum = meta.album.ifBlank { meta.playlistTitle },
                websiteName = meta.websiteName,
            )
            activeEntity = entity.copy(
                url = meta.url.ifBlank { entity.url },
                title = meta.title.ifBlank { entity.title },
                artist = tags.artist,
                album = tags.album,
                thumbnailUrl = meta.thumbnailUrl.ifBlank { entity.thumbnailUrl },
                websiteName = meta.websiteName.ifBlank { entity.websiteName },
                mimeType = FileNameSanitizer.mimeTypeForExtension(chosen.ext, chosen.isAudioOnly),
                selectedFormat = chosen.ext,
                selectedQuality = chosen.quality,
                selectedFormatId = chosen.videoFormatId,
                audioFormatId = chosen.audioFormatId,
                isAudioOnly = chosen.isAudioOnly,
                requiresMerge = chosen.requiresMerge,
                audioBitrateKbps = chosen.targetBitrateKbps ?: entity.audioBitrateKbps,
                durationSeconds = if (meta.durationSeconds > 0) meta.durationSeconds else entity.durationSeconds,
                totalBytes = chosen.fileSizeBytes ?: 0L,
                status = DownloadStatus.DOWNLOADING,
            )
            repository.update(activeEntity)
        } else {
            repository.updateStatus(entity.taskId, DownloadStatus.DOWNLOADING)
        }

        val settings = settingsDataStore.getSnapshot()
        val scopedCookiePath = findScopedCookieFile(activeEntity.url)?.absolutePath
        val config = PythonDownloadConfig(
            taskId = activeEntity.taskId,
            url = activeEntity.url,
            tempDir = tempDir,
            videoFormatId = activeEntity.selectedFormatId,
            audioFormatId = activeEntity.audioFormatId,
            outputExt = activeEntity.selectedFormat,
            isAudioOnly = activeEntity.isAudioOnly,
            requiresMerge = activeEntity.requiresMerge,
            totalBytes = activeEntity.totalBytes,
            title = activeEntity.title,
            durationSeconds = activeEntity.durationSeconds,
            cookieFilePath = scopedCookiePath,
            subtitleLang = activeEntity.subtitleLang.ifBlank { null },
            subtitleAuto = activeEntity.subtitleAuto,
            speedLimitBytesPerSec = settings.downloadSpeedLimitKbps.coerceAtLeast(0) * 1024L,
            downloadThreads = settings.downloadThreads.coerceIn(1, 16),
        )

        val callback = createCallback(activeEntity)
        val result = pythonEngine.startDownload(config, callback)
        if (result.isFailure) {
            inFlightTasks.remove(activeEntity.taskId)
            val err = result.exceptionOrNull()?.message ?: "Could not start download."
            repository.markFailed(activeEntity.taskId, err, resumable = true)
            notifyFailureIfEnabled(activeEntity.taskId)
        } else if (result.getOrNull() == false) {
            inFlightTasks.add(activeEntity.taskId)
        }
    }

    private fun createCallback(entity: DownloadEntity): PythonDownloadCallback {
        return object : PythonDownloadCallback {
            override fun onProgress(
                taskId: String,
                percent: Double,
                downloadedBytes: Long,
                totalBytes: Long,
                speedBytesPerSec: Long,
                etaSeconds: Int,
            ) {
                val now = System.currentTimeMillis()
                val lastWrite = lastProgressWriteMs[taskId] ?: 0L
                if (percent < 100.0 && (now - lastWrite) < 500L) return
                lastProgressWriteMs[taskId] = now

                scope.launch {
                    repository.updateProgress(
                        taskId = taskId,
                        progress = percent.toFloat().coerceIn(0f, 100f),
                        downloadedBytes = downloadedBytes,
                        totalBytes = totalBytes,
                        speedBytesPerSec = speedBytesPerSec,
                        etaSeconds = etaSeconds,
                    )
                    maybeRefreshNotification(taskId)
                }
            }

            override fun onStreamsReady(
                taskId: String,
                videoPath: String,
                audioPath: String,
                outputExt: String,
                isAudioOnly: Boolean,
                requiresMerge: Boolean,
                durationSeconds: Int,
                title: String,
                subtitlePath: String,
            ) {
                scope.launch {
                    handleStreamsReady(
                        taskId = taskId,
                        videoPath = videoPath,
                        audioPath = audioPath,
                        outputExt = outputExt,
                        isAudioOnly = isAudioOnly,
                        requiresMerge = requiresMerge,
                        durationSeconds = durationSeconds,
                        title = title,
                        subtitlePath = subtitlePath,
                    )
                }
            }

            override fun onPaused(
                taskId: String,
                downloadedBytes: Long,
                totalBytes: Long,
                resumable: Boolean,
            ) {
                scope.launch {
                    inFlightTasks.remove(taskId)
                    repository.markPaused(taskId, downloadedBytes, totalBytes, resumable)
                    lastProgressWriteMs.remove(taskId)
                    refreshNotificationNow()
                    dispatchQueue()
                }
            }

            override fun onCancelled(taskId: String) {
                scope.launch {
                    inFlightTasks.remove(taskId)
                    repository.updateStatus(taskId, DownloadStatus.CANCELLED)
                    lastProgressWriteMs.remove(taskId)
                    refreshNotificationNow()
                    dispatchQueue()
                }
            }

            override fun onError(taskId: String, errorMessage: String, resumable: Boolean) {
                scope.launch {
                    inFlightTasks.remove(taskId)
                    repository.markFailed(taskId, errorMessage, resumable)
                    lastProgressWriteMs.remove(taskId)
                    notifyFailureIfEnabled(taskId)
                    refreshNotificationNow()
                    dispatchQueue()
                }
            }
        }
    }

    private suspend fun handleStreamsReady(
        taskId: String,
        videoPath: String,
        audioPath: String,
        outputExt: String,
        isAudioOnly: Boolean,
        requiresMerge: Boolean,
        durationSeconds: Int,
        title: String,
        subtitlePath: String = "",
    ) {
        val current = repository.getById(taskId)
        if (current == null || current.status == DownloadStatus.CANCELLED) {
            inFlightTasks.remove(taskId)
            pythonEngine.cleanupTempDir(current?.tempDirPath ?: tempDirFor(taskId).absolutePath)
            dispatchQueue()
            return
        }

        try {
            val settings = settingsDataStore.getSnapshot()
            val primaryInput = File(videoPath)
            val tempDir = primaryInput.parentFile ?: tempDirFor(taskId)
            var finalSourceFile = primaryInput
            var finalExt = outputExt.lowercase().ifBlank { if (isAudioOnly) "m4a" else "mp4" }

            val resolvedTags = AudioMetadataResolver.resolveTags(
                rawTitle = title.ifBlank { current.title },
                rawArtist = current.artist,
                rawAlbum = current.album,
                websiteName = current.websiteName,
            )

            val isAlreadyMp3 = primaryInput.extension.equals("mp3", ignoreCase = true)
            val needsMp3Processing = isAudioOnly && finalExt == "mp3"
            val needsStreamMerge = requiresMerge && audioPath.isNotBlank() && File(audioPath).exists()
            val subtitleFile = subtitlePath
                .takeIf { it.isNotBlank() && !isAudioOnly }
                ?.let { File(it) }
                ?.takeIf { it.exists() && it.length() > 0L }
            val progressCallback: (Float) -> Unit = { pct ->
                val now = System.currentTimeMillis()
                val last = lastProgressWriteMs[taskId] ?: 0L
                if (pct >= 99f || now - last >= 500L) {
                    lastProgressWriteMs[taskId] = now
                    scope.launch {
                        repository.updateProgress(taskId, pct, current.downloadedBytes, current.totalBytes, 0L, -1)
                        maybeRefreshNotification(taskId)
                    }
                }
            }

            if (needsStreamMerge || needsMp3Processing || subtitleFile != null) {
                repository.updateStatus(taskId, DownloadStatus.PROCESSING)
                repository.updateProgress(taskId, 0f, current.downloadedBytes, current.totalBytes, 0L, -1)
                refreshNotificationNow()

                val processedFile = File(tempDir, "output.$finalExt")
                if (!isAudioOnly && subtitleFile != null) {
                    val convertedSrt = File(tempDir, "subtitle_out.srt")
                    val srtRes = ffmpegProcessor.convertSubtitleToSrt(taskId, subtitleFile, convertedSrt)
                    val srtToSave = if (srtRes.success && srtRes.outputFile != null) srtRes.outputFile else subtitleFile

                    runCatching {
                        mediaStoreSaver.saveSubtitleToDownloads(
                            sourceSrtFile = srtToSave,
                            title = title.ifBlank { current.title },
                            langCode = current.subtitleLang.ifBlank { "sub" },
                            subfolder = settings.downloadSubfolder,
                        )
                    }

                    val muxSubInput = if (finalExt == "webm" && subtitleFile.extension.equals("vtt", ignoreCase = true)) {
                        subtitleFile
                    } else {
                        srtToSave
                    }
                    val muxRes = ffmpegProcessor.muxVideoWithSubtitles(
                        taskId = taskId,
                        videoFile = primaryInput,
                        audioFile = if (needsStreamMerge) File(audioPath) else null,
                        subtitleFile = muxSubInput,
                        outputFile = processedFile,
                        durationSeconds = durationSeconds,
                        subtitleLangCode = current.subtitleLang,
                        subtitleTitle = current.subtitleLabel,
                        onProgress = progressCallback,
                    )
                    if (muxRes.success && muxRes.outputFile != null) {
                        finalSourceFile = muxRes.outputFile
                    } else if (needsStreamMerge) {
                        // Fallback: still merge audio+video even if embedding CC failed; .srt was already saved.
                        val fallbackMerge = ffmpegProcessor.mergeVideoAndAudio(
                            taskId = taskId,
                            videoFile = primaryInput,
                            audioFile = File(audioPath),
                            outputFile = processedFile,
                            durationSeconds = durationSeconds,
                            onProgress = progressCallback,
                        )
                        if (fallbackMerge.success && fallbackMerge.outputFile != null) {
                            finalSourceFile = fallbackMerge.outputFile
                            _events.tryEmit("Saved .srt subtitle; video saved without embedded CC track.")
                        } else {
                            throw IllegalStateException(fallbackMerge.errorMessage ?: "FFmpeg media processing failed.")
                        }
                    } else {
                        _events.tryEmit("Saved .srt subtitle; video saved without embedded CC track.")
                    }
                } else {
                    val ffResult = if (needsStreamMerge) {
                        ffmpegProcessor.mergeVideoAndAudio(
                            taskId = taskId,
                            videoFile = primaryInput,
                            audioFile = File(audioPath),
                            outputFile = processedFile,
                            durationSeconds = durationSeconds,
                            onProgress = progressCallback,
                        )
                    } else {
                        val coverFile = if (current.thumbnailUrl.isNotBlank()) {
                            ThumbnailCoverDownloader.downloadSquareJpegCover(
                                thumbnailUrl = current.thumbnailUrl,
                                targetDir = tempDir,
                            )
                        } else null

                        ffmpegProcessor.convertAudioToMp3(
                            taskId = taskId,
                            inputFile = primaryInput,
                            outputFile = processedFile,
                            durationSeconds = durationSeconds,
                            bitrateKbps = current.audioBitrateKbps.coerceIn(64, 320),
                            title = resolvedTags.title,
                            artist = resolvedTags.artist,
                            album = resolvedTags.album,
                            coverImageFile = coverFile,
                            copyAudioIfMp3 = isAlreadyMp3,
                            onProgress = progressCallback,
                        )
                    }

                    if (ffResult.success && ffResult.outputFile != null) {
                        finalSourceFile = ffResult.outputFile
                    } else if (needsMp3Processing && !ffmpegProcessor.isAvailable()) {
                        // Graceful fallback when FFmpeg is unavailable: preserve original downloaded audio.
                        finalExt = primaryInput.extension.lowercase().ifBlank { "m4a" }
                        _events.tryEmit("FFmpeg unavailable; saved original ${finalExt.uppercase()} audio.")
                    } else {
                        throw IllegalStateException(ffResult.errorMessage ?: "FFmpeg media processing failed.")
                    }
                }
            }

            val saved = mediaStoreSaver.saveToPublicMedia(
                sourceFile = finalSourceFile,
                title = title.ifBlank { current.title },
                extension = finalExt,
                isAudioOnly = isAudioOnly,
                subfolder = settings.downloadSubfolder,
                autoMediaScan = settings.autoMediaScan,
                artist = resolvedTags.artist,
                album = resolvedTags.album,
            )

            repository.markCompleted(
                taskId = taskId,
                filePath = saved.displayPath,
                contentUri = saved.contentUri.toString(),
                mimeType = saved.mimeType,
                finalSize = saved.fileSizeBytes,
            )

            pythonEngine.cleanupTempDir(current.tempDirPath.ifBlank { tempDir.absolutePath })
            val completedEntity = repository.getById(taskId)
            if (completedEntity != null) {
                notificationManager.showCompletedNotification(completedEntity, settings.notificationsEnabled)
                _events.tryEmit("Saved: ${completedEntity.title}")
            }
        } catch (exc: Exception) {
            val latest = repository.getById(taskId)
            if (latest?.status != DownloadStatus.CANCELLED) {
                repository.markFailed(
                    taskId = taskId,
                    errorMessage = exc.message ?: "Failed to finalize download.",
                    resumable = true,
                )
                notifyFailureIfEnabled(taskId)
            }
        } finally {
            inFlightTasks.remove(taskId)
            lastProgressWriteMs.remove(taskId)
            lastNotificationUpdateMs.remove(taskId)
            refreshNotificationNow()
            dispatchQueue()
        }
    }

    private suspend fun notifyFailureIfEnabled(taskId: String) {
        val entity = repository.getById(taskId) ?: return
        val settings = settingsDataStore.getSnapshot()
        notificationManager.showFailedNotification(entity, settings.notificationsEnabled)
    }

    private suspend fun maybeRefreshNotification(taskId: String) {
        val now = System.currentTimeMillis()
        val last = lastNotificationUpdateMs[taskId] ?: 0L
        if (now - last < 750L) return
        lastNotificationUpdateMs[taskId] = now
        refreshNotificationNow()
    }

    private suspend fun refreshNotificationNow() {
        val active = repository.getByStatuses(
            listOf(
                DownloadStatus.DOWNLOADING,
                DownloadStatus.PROCESSING,
                DownloadStatus.PAUSING,
                DownloadStatus.ANALYZING,
                DownloadStatus.QUEUED,
                DownloadStatus.PAUSED,
            )
        )
        if (active.any { it.status.isActive }) {
            notificationManager.updateForegroundNotification(active)
        }
    }

    private fun ensureServiceStarted() {
        val intent = Intent(context, DownloadForegroundService::class.java).apply {
            action = DownloadForegroundService.ACTION_START
        }
        runCatching {
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private fun findScopedCookieFile(url: String): File? {
        val store = cookieStore ?: return null
        val low = url.lowercase()
        val source = when {
            "youtube.com" in low || "youtu.be" in low -> MediaSourceType.YOUTUBE
            "facebook.com" in low || "fb.watch" in low -> MediaSourceType.FACEBOOK
            "tiktok.com" in low -> MediaSourceType.TIKTOK
            "t.me" in low || "telegram." in low -> MediaSourceType.TELEGRAM
            "hongguo" in low || "changdunovel" in low || "fqnovel" in low -> MediaSourceType.HONGGUO
            else -> return null
        }
        return store.exportDomainScopedTempFile(source, url)
    }

    private fun computeDirectoryBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var total = 0L
        dir.walkTopDown().forEach { file ->
            if (file.isFile) total += file.length()
        }
        return total
    }
}
