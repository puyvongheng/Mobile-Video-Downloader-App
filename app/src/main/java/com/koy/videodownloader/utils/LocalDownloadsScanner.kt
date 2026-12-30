package com.koy.videodownloader.utils

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.domain.model.DownloadStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Discovers previously saved videos and MP3s inside Movies/<subfolder> and Music/<subfolder>
 * so reinstalling the app restores old downloads back into Room & the Downloads tab.
 */
class LocalDownloadsScanner(private val context: Context) {

    companion object {
        fun requiredMediaReadPermissions(): Array<String> {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                arrayOf(
                    Manifest.permission.READ_MEDIA_VIDEO,
                    Manifest.permission.READ_MEDIA_AUDIO,
                )
            } else {
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }

        fun buildRestoredEntity(
            mediaStoreId: Long,
            displayName: String,
            contentUri: String,
            relativeOrFullPath: String,
            mimeType: String,
            sizeBytes: Long,
            durationMs: Long,
            dateAddedSec: Long,
            isAudioOnly: Boolean,
            artist: String = "",
            album: String = "",
        ): DownloadEntity {
            val ext = displayName.substringAfterLast('.', if (isAudioOnly) "mp3" else "mp4")
                .lowercase()
                .ifBlank { if (isAudioOnly) "mp3" else "mp4" }
            val title = displayName.substringBeforeLast('.').ifBlank { displayName }
            val timestampMs = if (dateAddedSec > 0L) dateAddedSec * 1000L else System.currentTimeMillis()
            val normalizedPath = if (relativeOrFullPath.endsWith("/")) {
                "$relativeOrFullPath$displayName"
            } else {
                relativeOrFullPath.ifBlank { displayName }
            }
            return DownloadEntity(
                taskId = "restored_${if (isAudioOnly) "audio" else "video"}_$mediaStoreId",
                url = contentUri,
                title = title,
                artist = artist,
                album = album,
                websiteName = "Device Storage",
                filePath = normalizedPath,
                contentUri = contentUri,
                mimeType = mimeType.ifBlank { FileNameSanitizer.mimeTypeForExtension(ext, isAudioOnly) },
                selectedFormat = ext,
                selectedQuality = "Saved on Device",
                selectedFormatId = "restored",
                isAudioOnly = isAudioOnly,
                durationSeconds = (durationMs / 1000L).toInt().coerceAtLeast(0),
                progress = 100f,
                downloadedBytes = sizeBytes.coerceAtLeast(0L),
                totalBytes = sizeBytes.coerceAtLeast(0L),
                status = DownloadStatus.COMPLETED,
                resumable = false,
                createdAt = timestampMs,
                completedAt = timestampMs,
            )
        }
    }

    fun hasMediaReadPermission(): Boolean {
        return requiredMediaReadPermissions().all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    suspend fun scanExistingMedia(subfolder: String = "KoyDownloader"): List<DownloadEntity> =
        withContext(Dispatchers.IO) {
            val safeSubfolder = subfolder.replace(Regex("[^A-Za-z0-9._-]"), "").ifBlank { "KoyDownloader" }
            val found = mutableListOf<DownloadEntity>()
            found.addAll(queryCollection(isAudio = false, safeSubfolder = safeSubfolder))
            found.addAll(queryCollection(isAudio = true, safeSubfolder = safeSubfolder))
            found
        }

    private fun queryCollection(isAudio: Boolean, safeSubfolder: String): List<DownloadEntity> {
        val results = mutableListOf<DownloadEntity>()
        val collection = if (isAudio) {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val rootDir = if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES

        val projectionList = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.MediaColumns.RELATIVE_PATH)
            projectionList.add(MediaStore.MediaColumns.DURATION)
        } else {
            @Suppress("DEPRECATION")
            projectionList.add(MediaStore.MediaColumns.DATA)
        }
        if (isAudio) {
            projectionList.add(MediaStore.Audio.Media.ARTIST)
            projectionList.add(MediaStore.Audio.Media.ALBUM)
        }

        val (selection, selectionArgs) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? OR ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?" to
                arrayOf("%$rootDir/$safeSubfolder%", "%KOY SHARE%")
        } else {
            @Suppress("DEPRECATION")
            "${MediaStore.MediaColumns.DATA} LIKE ? OR ${MediaStore.MediaColumns.DATA} LIKE ?" to
                arrayOf("%/$rootDir/$safeSubfolder/%", "%/KOY SHARE/%")
        }

        runCatching {
            context.contentResolver.query(
                collection,
                projectionList.toTypedArray(),
                selection,
                selectionArgs,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC",
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val dateIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val pathIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else {
                    @Suppress("DEPRECATION")
                    cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                }
                val durIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)
                } else -1
                val artistIdx = if (isAudio) cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST) else -1
                val albumIdx = if (isAudio) cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM) else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val displayName = cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: continue
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    if (size <= 0L) continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    val dateAdded = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                    val path = if (pathIdx >= 0) cursor.getString(pathIdx).orEmpty() else "$rootDir/$safeSubfolder/"
                    val durMs = if (durIdx >= 0) cursor.getLong(durIdx) else 0L
                    val artist = if (artistIdx >= 0) cursor.getString(artistIdx).orEmpty() else ""
                    val album = if (albumIdx >= 0) cursor.getString(albumIdx).orEmpty() else ""
                    val uri = ContentUris.withAppendedId(collection, id).toString()

                    results.add(
                        buildRestoredEntity(
                            mediaStoreId = id,
                            displayName = displayName,
                            contentUri = uri,
                            relativeOrFullPath = path,
                            mimeType = mime,
                            sizeBytes = size,
                            durationMs = durMs,
                            dateAddedSec = dateAdded,
                            isAudioOnly = isAudio,
                            artist = artist,
                            album = album,
                        ),
                    )
                }
            }
        }
        return results
    }
}
