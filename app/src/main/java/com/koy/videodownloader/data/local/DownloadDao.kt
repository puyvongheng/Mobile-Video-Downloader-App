package com.koy.videodownloader.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.koy.videodownloader.domain.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads")
    suspend fun getAll(): List<DownloadEntity>

    @Query(
        "SELECT * FROM downloads WHERE status IN (:statuses) ORDER BY " +
            "CASE status " +
            "WHEN 'DOWNLOADING' THEN 0 " +
            "WHEN 'PROCESSING' THEN 1 " +
            "WHEN 'PAUSING' THEN 2 " +
            "WHEN 'ANALYZING' THEN 3 " +
            "WHEN 'QUEUED' THEN 4 " +
            "WHEN 'PAUSED' THEN 5 " +
            "ELSE 6 END, createdAt DESC"
    )
    fun observeByStatuses(statuses: List<DownloadStatus>): Flow<List<DownloadEntity>>

    @Query("SELECT COUNT(*) FROM downloads WHERE status IN ('QUEUED', 'ANALYZING', 'DOWNLOADING', 'PAUSING', 'PROCESSING')")
    fun observeActiveCount(): Flow<Int>

    @Query("SELECT * FROM downloads WHERE taskId = :taskId LIMIT 1")
    suspend fun getById(taskId: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE status IN (:statuses) ORDER BY createdAt ASC")
    suspend fun getByStatuses(statuses: List<DownloadStatus>): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE url = :url ORDER BY createdAt DESC")
    fun observeByUrl(url: String): Flow<List<DownloadEntity>>

    @Query(
        "SELECT * FROM downloads WHERE url = :url AND selectedFormatId = :formatId " +
            "AND selectedFormat = :ext AND selectedQuality = :quality " +
            "AND status IN ('QUEUED', 'ANALYZING', 'DOWNLOADING', 'PAUSING', 'PAUSED', 'PROCESSING') LIMIT 1"
    )
    suspend fun findActiveDuplicate(url: String, formatId: String, ext: String, quality: String): DownloadEntity?

    @Query(
        "SELECT * FROM downloads WHERE url = :url " +
            "AND LOWER(selectedFormat) = LOWER(:ext) AND selectedQuality = :quality " +
            "AND status IN ('QUEUED', 'ANALYZING', 'DOWNLOADING', 'PAUSING', 'PAUSED', 'PROCESSING', 'COMPLETED') " +
            "ORDER BY CASE status WHEN 'COMPLETED' THEN 0 ELSE 1 END, createdAt DESC LIMIT 1"
    )
    suspend fun findExistingDuplicate(url: String, ext: String, quality: String): DownloadEntity?

    @Query(
        "SELECT * FROM downloads WHERE LOWER(TRIM(title)) = LOWER(TRIM(:title)) " +
            "AND LOWER(selectedFormat) = LOWER(:ext) AND selectedQuality = :quality " +
            "AND status = 'COMPLETED' LIMIT 1"
    )
    suspend fun findCompletedByTitle(title: String, ext: String, quality: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadEntity)

    @Update
    suspend fun update(entity: DownloadEntity)

    @Query(
        "UPDATE downloads SET progress = :progress, downloadedBytes = :downloadedBytes, " +
            "totalBytes = CASE WHEN :totalBytes > 0 THEN :totalBytes ELSE totalBytes END, " +
            "speedBytesPerSec = :speed, etaSeconds = :eta WHERE taskId = :taskId"
    )
    suspend fun updateProgress(
        taskId: String,
        progress: Float,
        downloadedBytes: Long,
        totalBytes: Long,
        speed: Long,
        eta: Int,
    )

    @Query(
        "UPDATE downloads SET status = :status, errorMessage = :errorMessage, " +
            "speedBytesPerSec = 0, etaSeconds = -1 WHERE taskId = :taskId"
    )
    suspend fun updateStatus(
        taskId: String,
        status: DownloadStatus,
        errorMessage: String? = null,
    )

    @Query(
        "UPDATE downloads SET status = 'PAUSED', downloadedBytes = :downloadedBytes, " +
            "totalBytes = CASE WHEN :totalBytes > 0 THEN :totalBytes ELSE totalBytes END, " +
            "resumable = :resumable, speedBytesPerSec = 0, etaSeconds = -1, errorMessage = NULL " +
            "WHERE taskId = :taskId"
    )
    suspend fun markPaused(
        taskId: String,
        downloadedBytes: Long,
        totalBytes: Long,
        resumable: Boolean,
    )

    @Query(
        "UPDATE downloads SET status = 'COMPLETED', progress = 100, " +
            "filePath = :filePath, contentUri = :contentUri, mimeType = :mimeType, " +
            "downloadedBytes = CASE WHEN :finalSize > 0 THEN :finalSize ELSE downloadedBytes END, " +
            "totalBytes = CASE WHEN :finalSize > 0 THEN :finalSize ELSE totalBytes END, " +
            "speedBytesPerSec = 0, etaSeconds = 0, errorMessage = NULL, completedAt = :completedAt " +
            "WHERE taskId = :taskId"
    )
    suspend fun markCompleted(
        taskId: String,
        filePath: String,
        contentUri: String,
        mimeType: String,
        finalSize: Long,
        completedAt: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE downloads SET status = 'FAILED', errorMessage = :errorMessage, " +
            "resumable = :resumable, speedBytesPerSec = 0, etaSeconds = -1 WHERE taskId = :taskId"
    )
    suspend fun markFailed(
        taskId: String,
        errorMessage: String,
        resumable: Boolean = true,
    )

    @Query("UPDATE downloads SET retryCount = retryCount + 1, status = 'QUEUED', errorMessage = NULL, speedBytesPerSec = 0, etaSeconds = -1 WHERE taskId = :taskId")
    suspend fun prepareRetry(taskId: String)

    @Query("DELETE FROM downloads WHERE taskId = :taskId")
    suspend fun deleteById(taskId: String)

    @Query("DELETE FROM downloads WHERE status IN ('COMPLETED', 'FAILED', 'CANCELLED')")
    suspend fun clearHistory()
}
