package com.koy.videodownloader.utils

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

data class DeviceMediaItem(
    val id: Long,
    val contentUri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val relativePath: String,
    val dateAddedSec: Long,
    val isVideo: Boolean,
) {
    val sourceLabel: String
        get() {
            val low = relativePath.lowercase()
            return when {
                "telegram" in low -> "Telegram"
                "whatsapp" in low -> "WhatsApp"
                "tiktok" in low -> "TikTok"
                "facebook" in low -> "Facebook"
                "download" in low -> "Downloads"
                "dcim" in low -> "Camera"
                else -> relativePath.trimEnd('/').substringAfterLast('/').ifBlank { "Device" }
            }
        }
}

/**
 * Android Scoped-Storage-compliant MediaStore browser for public videos and images
 * saved by apps like Telegram, WhatsApp, and browsers (Movies/Telegram, Pictures/Telegram,
 * Download, DCIM, etc.). Never accesses private /data/data or /Android/data directories.
 */
class DeviceMediaBrowser(private val context: Context) {

    fun loadRecentMedia(maxItems: Int = 120): List<DeviceMediaItem> {
        val results = mutableListOf<DeviceMediaItem>()
        results.addAll(queryCollection(isVideo = true, limit = maxItems / 2))
        results.addAll(queryCollection(isVideo = false, limit = maxItems / 2))
        return results.sortedByDescending { it.dateAddedSec }.take(maxItems)
    }

    private fun queryCollection(isVideo: Boolean, limit: Int): List<DeviceMediaItem> {
        val uri = if (isVideo) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
        }

        val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.MediaColumns.RELATIVE_PATH
        } else {
            MediaStore.MediaColumns.DATA
        }
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(relCol)
            if (isVideo) add(MediaStore.Video.Media.DURATION)
        }.toTypedArray()

        val list = mutableListOf<DeviceMediaItem>()
        runCatching {
            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC",
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val relIdx = cursor.getColumnIndexOrThrow(relCol)
                val durIdx = if (isVideo) cursor.getColumnIndex(MediaStore.Video.Media.DURATION) else -1

                while (cursor.moveToNext() && list.size < limit) {
                    val id = cursor.getLong(idIdx)
                    val rel = cursor.getString(relIdx).orEmpty()
                    // Skip files already saved inside KoyDownloader.
                    if (rel.contains("KoyDownloader", ignoreCase = true)) continue
                    val size = cursor.getLong(sizeIdx)
                    if (size <= 0L) continue
                    val itemUri = ContentUris.withAppendedId(uri, id)
                    list.add(
                        DeviceMediaItem(
                            id = id,
                            contentUri = itemUri,
                            displayName = cursor.getString(nameIdx) ?: if (isVideo) "video.mp4" else "image.jpg",
                            mimeType = cursor.getString(mimeIdx) ?: if (isVideo) "video/mp4" else "image/jpeg",
                            sizeBytes = size,
                            durationMs = if (durIdx >= 0) cursor.getLong(durIdx) else 0L,
                            relativePath = rel,
                            dateAddedSec = cursor.getLong(dateIdx),
                            isVideo = isVideo,
                        ),
                    )
                }
            }
        }
        return list
    }

    /**
     * Copies a user-selected public video or image into Movies/KoyDownloader or Pictures/KoyDownloader.
     */
    fun saveToKoyFolder(item: DeviceMediaItem): Result<String> = runCatching {
        val resolver = context.contentResolver
        val subfolder = if (item.isVideo) {
            "${Environment.DIRECTORY_MOVIES}/KoyDownloader"
        } else {
            "${Environment.DIRECTORY_PICTURES}/KoyDownloader"
        }
        val targetCollection = if (item.isVideo) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, item.displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, subfolder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            } else {
                val baseDir = Environment.getExternalStoragePublicDirectory(
                    if (item.isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES,
                )
                val destDir = File(baseDir, "KoyDownloader").apply { mkdirs() }
                put(MediaStore.MediaColumns.DATA, File(destDir, item.displayName).absolutePath)
            }
        }

        val outUri = resolver.insert(targetCollection, values)
            ?: throw IllegalStateException("Could not create destination file in $subfolder.")

        try {
            resolver.openInputStream(item.contentUri)?.use { input ->
                resolver.openOutputStream(outUri)?.use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                } ?: throw IllegalStateException("Could not open output stream.")
            } ?: throw IllegalStateException("Could not read source media file.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(outUri, done, null, null)
            }
            "$subfolder/${item.displayName}"
        } catch (exc: Throwable) {
            runCatching { resolver.delete(outUri, null, null) }
            throw exc
        }
    }
}
