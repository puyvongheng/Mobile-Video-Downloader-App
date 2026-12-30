package com.koy.videodownloader.utils

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.koy.videodownloader.domain.model.ImportedMediaFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Reads user-selected local/shared media URIs via ContentResolver (Storage Access
 * Framework or Telegram ACTION_SEND/ACTION_SEND_MULTIPLE) and stages them into
 * app-specific temp storage for FFmpeg conversion or MediaStore saving.
 */
class LocalMediaImporter(private val context: Context) {

    fun inspectUris(uris: List<Uri>): List<ImportedMediaFile> {
        val resolver = context.contentResolver
        return uris.mapNotNull { uri ->
            runCatching {
                var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "shared_media"
                var sizeBytes = 0L
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                                displayName = cursor.getString(nameIdx)
                            }
                            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                                sizeBytes = cursor.getLong(sizeIdx)
                            }
                        }
                    }
                val mimeType = resolver.getType(uri)
                    ?: guessMimeFromName(displayName)
                ImportedMediaFile(
                    uriString = uri.toString(),
                    displayName = displayName,
                    mimeType = mimeType,
                    sizeBytes = sizeBytes,
                )
            }.getOrNull()
        }
    }

    suspend fun copyUriToTempFile(uriString: String, targetDir: File, fileName: String): File =
        withContext(Dispatchers.IO) {
            targetDir.mkdirs()
            val safeName = FileNameSanitizer.sanitizeBaseName(fileName.substringBeforeLast('.'))
            val ext = fileName.substringAfterLast('.', "mp4").lowercase().filter { it.isLetterOrDigit() }.ifBlank { "mp4" }
            val dest = File(targetDir, "$safeName.$ext")
            val uri = Uri.parse(uriString)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: throw IllegalStateException("Could not open selected media file.")
            dest
        }

    private fun guessMimeFromName(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        val isAudio = ext in setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac")
        return FileNameSanitizer.mimeTypeForExtension(ext, isAudio)
    }
}
