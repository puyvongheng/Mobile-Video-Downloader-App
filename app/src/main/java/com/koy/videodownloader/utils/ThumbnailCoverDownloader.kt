package com.koy.videodownloader.utils

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.min

/**
 * Downloads a remote media thumbnail (JPEG/PNG/WebP), center-crops it to a
 * square up to 600x600 px, and saves it as baseline JPEG (`cover.jpg`) so
 * Telegram and Android music players reliably display MP3 ID3v2.3 APIC artwork.
 */
object ThumbnailCoverDownloader {

    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
    private const val MAX_COVER_SIZE_PX = 600

    suspend fun downloadSquareJpegCover(
        thumbnailUrl: String,
        targetDir: File,
    ): File? = withContext(Dispatchers.IO) {
        if (!UrlValidator.isValid(thumbnailUrl)) return@withContext null

        val rawBytes = fetchBytes(thumbnailUrl) ?: return@withContext null
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@withContext null

        var square: Bitmap? = null
        var scaled: Bitmap? = null
        return@withContext try {
            val side = min(decoded.width, decoded.height).coerceAtLeast(1)
            val startX = (decoded.width - side) / 2
            val startY = (decoded.height - side) / 2
            square = Bitmap.createBitmap(decoded, startX, startY, side, side)

            val outputBitmap = if (side > MAX_COVER_SIZE_PX) {
                Bitmap.createScaledBitmap(square, MAX_COVER_SIZE_PX, MAX_COVER_SIZE_PX, true).also {
                    scaled = it
                }
            } else {
                square
            }

            targetDir.mkdirs()
            val outFile = File(targetDir, "cover.jpg")
            FileOutputStream(outFile).use { fos ->
                outputBitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
                fos.flush()
            }
            if (outFile.exists() && outFile.length() > 0L) outFile else null
        } catch (_: Exception) {
            null
        } finally {
            scaled?.takeIf { it !== square && it !== decoded }?.recycle()
            square?.takeIf { it !== decoded }?.recycle()
            decoded.recycle()
        }
    }

    private fun fetchBytes(urlStr: String): ByteArray? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
            }
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_IMAGE_BYTES) return null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}
