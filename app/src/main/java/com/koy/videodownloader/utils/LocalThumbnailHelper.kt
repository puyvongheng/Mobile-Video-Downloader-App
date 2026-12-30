package com.koy.videodownloader.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Extracts real embedded MP3 album artwork or a video frame thumbnail for offline/restored
 * downloads whose Room entity has no remote thumbnailUrl. Cached in memory to keep scrolling fast.
 */
object LocalThumbnailHelper {

    private val cache = LruCache<String, Bitmap>(48)

    fun getCached(key: String): Bitmap? = cache.get(key)

    suspend fun loadThumbnail(
        context: Context,
        contentUri: String,
        filePath: String,
        isAudioOnly: Boolean,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = contentUri.ifBlank { filePath }
        if (key.isBlank()) return@withContext null
        cache.get(key)?.let { return@withContext it }

        val retriever = MediaMetadataRetriever()
        try {
            val loaded = when {
                contentUri.startsWith("content://") -> {
                    retriever.setDataSource(context.applicationContext, Uri.parse(contentUri))
                    true
                }
                filePath.isNotBlank() && File(filePath).exists() -> {
                    retriever.setDataSource(filePath)
                    true
                }
                else -> false
            }
            if (!loaded) return@withContext null

            val bitmap = if (isAudioOnly) {
                val pic = retriever.embeddedPicture ?: return@withContext null
                BitmapFactory.decodeByteArray(pic, 0, pic.size)
            } else {
                retriever.embeddedPicture?.let { pic ->
                    BitmapFactory.decodeByteArray(pic, 0, pic.size)
                } ?: retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
            }
            if (bitmap != null) {
                cache.put(key, bitmap)
            }
            bitmap
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun loadEmbeddedArtBytes(
        context: Context,
        contentUri: String,
        filePath: String,
    ): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            when {
                contentUri.startsWith("content://") -> retriever.setDataSource(context.applicationContext, Uri.parse(contentUri))
                filePath.isNotBlank() && File(filePath).exists() -> retriever.setDataSource(filePath)
                else -> return null
            }
            retriever.embeddedPicture
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
