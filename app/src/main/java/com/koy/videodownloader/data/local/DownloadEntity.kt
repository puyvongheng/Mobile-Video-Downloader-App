package com.koy.videodownloader.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.koy.videodownloader.domain.model.DownloadStatus

@Entity(
    tableName = "downloads",
    indices = [
        Index(value = ["status"]),
        Index(value = ["createdAt"]),
    ],
)
data class DownloadEntity(
    @PrimaryKey
    val taskId: String,
    val url: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val thumbnailUrl: String = "",
    val websiteName: String = "Web",
    val filePath: String = "",
    val contentUri: String = "",
    val tempDirPath: String = "",
    val mimeType: String = "video/mp4",
    val selectedFormat: String = "mp4",
    val selectedQuality: String = "Best Available",
    val selectedFormatId: String = "best",
    val audioFormatId: String? = null,
    val isAudioOnly: Boolean = false,
    val requiresMerge: Boolean = false,
    val audioBitrateKbps: Int = 192,
    val subtitleLang: String = "",
    val subtitleLabel: String = "",
    val subtitleAuto: Boolean = false,
    val durationSeconds: Int = 0,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Int = -1,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val errorMessage: String? = null,
    val resumable: Boolean = true,
    val retryCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
)
