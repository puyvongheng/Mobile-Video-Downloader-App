package com.koy.videodownloader.data.repository

import com.koy.videodownloader.data.local.DownloadDao
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.domain.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

class DownloadRepository(private val dao: DownloadDao) {

    fun observeAll(): Flow<List<DownloadEntity>> = dao.observeAll()

    suspend fun getAll(): List<DownloadEntity> = dao.getAll()

    fun observeManagerItems(): Flow<List<DownloadEntity>> = dao.observeByStatuses(
        listOf(
            DownloadStatus.DOWNLOADING,
            DownloadStatus.PROCESSING,
            DownloadStatus.PAUSING,
            DownloadStatus.ANALYZING,
            DownloadStatus.QUEUED,
            DownloadStatus.PAUSED,
            DownloadStatus.FAILED,
        )
    )

    fun observeActiveCount(): Flow<Int> = dao.observeActiveCount()

    fun observeByUrl(url: String): Flow<List<DownloadEntity>> = dao.observeByUrl(url)

    suspend fun getById(taskId: String): DownloadEntity? = dao.getById(taskId)

    suspend fun getByStatuses(statuses: List<DownloadStatus>): List<DownloadEntity> =
        dao.getByStatuses(statuses)

    suspend fun findActiveDuplicate(url: String, formatId: String, ext: String, quality: String): DownloadEntity? =
        dao.findActiveDuplicate(url, formatId, ext, quality)

    suspend fun findExistingDuplicate(url: String, ext: String, quality: String): DownloadEntity? =
        dao.findExistingDuplicate(url, ext, quality)

    suspend fun findCompletedByTitle(title: String, ext: String, quality: String): DownloadEntity? =
        dao.findCompletedByTitle(title, ext, quality)

    suspend fun upsert(entity: DownloadEntity) = dao.upsert(entity)

    suspend fun update(entity: DownloadEntity) = dao.update(entity)

    suspend fun updateProgress(
        taskId: String,
        progress: Float,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long,
        etaSeconds: Int,
    ) = dao.updateProgress(taskId, progress, downloadedBytes, totalBytes, speedBytesPerSec, etaSeconds)

    suspend fun updateStatus(
        taskId: String,
        status: DownloadStatus,
        errorMessage: String? = null,
    ) = dao.updateStatus(taskId, status, errorMessage)

    suspend fun markPaused(
        taskId: String,
        downloadedBytes: Long,
        totalBytes: Long,
        resumable: Boolean,
    ) = dao.markPaused(taskId, downloadedBytes, totalBytes, resumable)

    suspend fun markCompleted(
        taskId: String,
        filePath: String,
        contentUri: String,
        mimeType: String,
        finalSize: Long,
    ) = dao.markCompleted(taskId, filePath, contentUri, mimeType, finalSize)

    suspend fun markFailed(
        taskId: String,
        errorMessage: String,
        resumable: Boolean = true,
    ) = dao.markFailed(taskId, errorMessage, resumable)

    suspend fun prepareRetry(taskId: String) = dao.prepareRetry(taskId)

    suspend fun deleteById(taskId: String) = dao.deleteById(taskId)

    suspend fun clearHistory() = dao.clearHistory()
}
