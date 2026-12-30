package com.koy.videodownloader.utils

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

data class SavedMediaResult(
    val contentUri: Uri,
    val displayPath: String,
    val mimeType: String,
    val fileSizeBytes: Long,
)

class MediaStoreSaver(private val context: Context) {

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
        const val MIN_FREE_SPACE_MARGIN = 10L * 1024L * 1024L // 10 MB safety margin
    }

    suspend fun saveToPublicMedia(
        sourceFile: File,
        title: String,
        extension: String,
        isAudioOnly: Boolean,
        subfolder: String = "KoyDownloader",
        autoMediaScan: Boolean = true,
        artist: String = "",
        album: String = "",
    ): SavedMediaResult = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            throw IOException("Processed media file is missing or empty.")
        }

        val fileSize = sourceFile.length()
        ensureEnoughSpace(fileSize)

        val safeSubfolder = subfolder.replace(Regex("[^A-Za-z0-9._-]"), "").ifBlank { "KoyDownloader" }
        val mimeType = FileNameSanitizer.mimeTypeForExtension(extension, isAudioOnly)
        val baseFileName = FileNameSanitizer.buildFileName(title, extension)
        val rootDirName = if (isAudioOnly) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        val relativePath = "$rootDirName/$safeSubfolder"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveViaMediaStoreQ(
                sourceFile = sourceFile,
                fileName = baseFileName,
                mimeType = mimeType,
                isAudioOnly = isAudioOnly,
                relativePath = relativePath,
                fileSize = fileSize,
                title = title,
                artist = artist,
                album = album,
            )
        } else {
            saveLegacyExternal(
                sourceFile = sourceFile,
                fileName = baseFileName,
                mimeType = mimeType,
                rootDirName = rootDirName,
                subfolder = safeSubfolder,
                fileSize = fileSize,
                autoMediaScan = autoMediaScan,
            )
        }
    }

    suspend fun saveSubtitleToDownloads(
        sourceSrtFile: File,
        title: String,
        langCode: String,
        subfolder: String = "KoyDownloader",
    ): SavedMediaResult = withContext(Dispatchers.IO) {
        if (!sourceSrtFile.exists() || sourceSrtFile.length() <= 0L) {
            throw IOException("Subtitle file is missing or empty.")
        }
        val fileSize = sourceSrtFile.length()
        val safeSubfolder = subfolder.replace(Regex("[^A-Za-z0-9._-]"), "").ifBlank { "KoyDownloader" }
        val safeLang = langCode.replace(Regex("[^A-Za-z0-9_-]"), "").ifBlank { "sub" }
        val ext = sourceSrtFile.extension.lowercase().ifBlank { "srt" }
        val mimeType = if (ext == "vtt") "text/vtt" else "application/x-subrip"
        val stem = FileNameSanitizer.sanitizeBaseName(title)
        val fileName = "${stem}.${safeLang}.${ext}"
        val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$safeSubfolder"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveSubtitleViaMediaStoreQ(
                sourceFile = sourceSrtFile,
                fileName = fileName,
                mimeType = mimeType,
                relativePath = relativePath,
                fileSize = fileSize,
            )
        } else {
            saveLegacyExternal(
                sourceFile = sourceSrtFile,
                fileName = fileName,
                mimeType = mimeType,
                rootDirName = Environment.DIRECTORY_DOWNLOADS,
                subfolder = safeSubfolder,
                fileSize = fileSize,
                autoMediaScan = false,
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveSubtitleViaMediaStoreQ(
        sourceFile: File,
        fileName: String,
        mimeType: String,
        relativePath: String,
        fileSize: Long,
    ): SavedMediaResult {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uniqueName = deduplicateMediaStoreName(collection, fileName, relativePath)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, uniqueName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val itemUri = resolver.insert(collection, values)
            ?: throw IOException("Failed to create MediaStore entry for $uniqueName.")
        try {
            resolver.openOutputStream(itemUri, "w")?.use { output ->
                FileInputStream(sourceFile).use { input ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: throw IOException("Unable to open output stream for $itemUri.")

            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(itemUri, publishValues, null, null)

            return SavedMediaResult(
                contentUri = itemUri,
                displayPath = "$relativePath/$uniqueName",
                mimeType = mimeType,
                fileSizeBytes = fileSize,
            )
        } catch (exc: Exception) {
            runCatching { resolver.delete(itemUri, null, null) }
            throw exc
        }
    }

    private fun ensureEnoughSpace(requiredBytes: Long) {
        try {
            val target = context.getExternalFilesDir(null) ?: context.filesDir
            val stat = StatFs(target.absolutePath)
            if (stat.availableBytes < requiredBytes + MIN_FREE_SPACE_MARGIN) {
                throw IOException("Not enough storage space available to save this file.")
            }
        } catch (io: IOException) {
            throw io
        } catch (_: Exception) {
            // StatFs failure shouldn't block valid writes.
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveViaMediaStoreQ(
        sourceFile: File,
        fileName: String,
        mimeType: String,
        isAudioOnly: Boolean,
        relativePath: String,
        fileSize: Long,
        title: String = "",
        artist: String = "",
        album: String = "",
    ): SavedMediaResult {
        val resolver = context.contentResolver
        val collection = if (isAudioOnly) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }

        val uniqueName = deduplicateMediaStoreName(collection, fileName, relativePath)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, uniqueName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            if (isAudioOnly) {
                if (title.isNotBlank()) put(MediaStore.Audio.Media.TITLE, title)
                if (artist.isNotBlank()) put(MediaStore.Audio.Media.ARTIST, artist)
                if (album.isNotBlank()) put(MediaStore.Audio.Media.ALBUM, album)
            }
        }

        val itemUri = resolver.insert(collection, values)
            ?: throw IOException("Failed to create MediaStore entry for $uniqueName.")

        try {
            resolver.openOutputStream(itemUri, "w")?.use { output ->
                FileInputStream(sourceFile).use { input ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: throw IOException("Unable to open output stream for $itemUri.")

            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(itemUri, publishValues, null, null)

            return SavedMediaResult(
                contentUri = itemUri,
                displayPath = "$relativePath/$uniqueName",
                mimeType = mimeType,
                fileSizeBytes = fileSize,
            )
        } catch (exc: Exception) {
            runCatching { resolver.delete(itemUri, null, null) }
            throw exc
        }
    }

    private fun deduplicateMediaStoreName(collection: Uri, fileName: String, relativePath: String): String {
        val dotIdx = fileName.lastIndexOf('.')
        val stem = if (dotIdx > 0) fileName.substring(0, dotIdx) else fileName
        val ext = if (dotIdx > 0) fileName.substring(dotIdx) else ""
        var candidate = fileName
        var counter = 1

        while (counter <= 999) {
            val exists = runCatching {
                context.contentResolver.query(
                    collection,
                    arrayOf(MediaStore.MediaColumns._ID),
                    "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                    arrayOf(candidate, "$relativePath%"),
                    null,
                )?.use { cursor -> cursor.moveToFirst() } ?: false
            }.getOrDefault(false)

            if (!exists) return candidate
            candidate = "$stem ($counter)$ext"
            counter++
        }
        return "${stem}_${System.currentTimeMillis()}$ext"
    }

    @Suppress("DEPRECATION")
    private fun saveLegacyExternal(
        sourceFile: File,
        fileName: String,
        mimeType: String,
        rootDirName: String,
        subfolder: String,
        fileSize: Long,
        autoMediaScan: Boolean,
    ): SavedMediaResult {
        val baseDir = Environment.getExternalStoragePublicDirectory(rootDirName)
        val targetDir = File(baseDir, subfolder)
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw IOException("Could not create destination folder: ${targetDir.absolutePath}")
        }

        val uniqueFile = deduplicateFile(targetDir, fileName)
        FileInputStream(sourceFile).use { input ->
            FileOutputStream(uniqueFile).use { output ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        }

        if (autoMediaScan) {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(uniqueFile.absolutePath),
                arrayOf(mimeType),
                null,
            )
        }

        val contentUri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", uniqueFile)
        }.getOrElse { Uri.fromFile(uniqueFile) }

        return SavedMediaResult(
            contentUri = contentUri,
            displayPath = uniqueFile.absolutePath,
            mimeType = mimeType,
            fileSizeBytes = fileSize,
        )
    }

    private fun deduplicateFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val dotIdx = fileName.lastIndexOf('.')
        val stem = if (dotIdx > 0) fileName.substring(0, dotIdx) else fileName
        val ext = if (dotIdx > 0) fileName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists() && counter <= 999) {
            candidate = File(dir, "$stem ($counter)$ext")
            counter++
        }
        return candidate
    }
}
