package com.koy.videodownloader.engine

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

data class FFmpegResult(
    val success: Boolean,
    val outputFile: File? = null,
    val errorMessage: String? = null,
)

class FFmpegProcessor {

    private val activeSessionIds = ConcurrentHashMap<String, Long>()

    fun isAvailable(): Boolean {
        return runCatching {
            FFmpegKitConfig.getFFmpegVersion().isNotBlank()
        }.getOrDefault(false)
    }

    fun getVersion(): String {
        return runCatching {
            val v = FFmpegKitConfig.getFFmpegVersion()
            if (v.isBlank()) "Unavailable" else "FFmpeg $v"
        }.getOrDefault("Unavailable")
    }

    fun cancelTask(taskId: String) {
        val sessionId = activeSessionIds.remove(taskId) ?: return
        runCatching { FFmpegKit.cancel(sessionId) }
    }

    suspend fun mergeVideoAndAudio(
        taskId: String,
        videoFile: File,
        audioFile: File,
        outputFile: File,
        durationSeconds: Int,
        onProgress: (Float) -> Unit,
    ): FFmpegResult {
        if (!isAvailable()) {
            return FFmpegResult(false, errorMessage = "FFmpeg library is not available on this device.")
        }
        if (!videoFile.exists() || !audioFile.exists()) {
            return FFmpegResult(false, errorMessage = "Source video or audio stream is missing.")
        }
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val ext = outputFile.extension.lowercase()
        val fastStartArgs = if (ext == "mp4" || ext == "m4v") arrayOf("-movflags", "+faststart") else emptyArray()

        // First attempt: lossless stream copy (fast, preserves original quality).
        val copyArgs = arrayOf(
            "-y",
            "-i", videoFile.absolutePath,
            "-i", audioFile.absolutePath,
            "-map", "0:v:0",
            "-map", "1:a:0",
            "-c:v", "copy",
            "-c:a", "copy",
            "-shortest",
            *fastStartArgs,
            outputFile.absolutePath,
        )

        val copyResult = executeAsync(taskId, copyArgs, outputFile, durationSeconds, onProgress)
        if (copyResult.success) return copyResult

        // Fallback when container rejects raw audio codec (e.g., Opus inside MP4): copy video, transcode audio to AAC.
        if (ext == "mp4") {
            if (outputFile.exists()) outputFile.delete()
            val fallbackArgs = arrayOf(
                "-y",
                "-i", videoFile.absolutePath,
                "-i", audioFile.absolutePath,
                "-map", "0:v:0",
                "-map", "1:a:0",
                "-c:v", "copy",
                "-c:a", "aac",
                "-b:a", "192k",
                "-shortest",
                "-movflags", "+faststart",
                outputFile.absolutePath,
            )
            return executeAsync(taskId, fallbackArgs, outputFile, durationSeconds, onProgress)
        }

        return copyResult
    }

    companion object {
        fun iso639LanguageCode(langCode: String): String {
            val clean = langCode.trim().lowercase().substringBefore('-').substringBefore('_')
            return when (clean) {
                "km", "kh", "khm" -> "khm"
                "zh", "zho", "chi" -> "zho"
                "en", "eng" -> "eng"
                "th", "tha" -> "tha"
                "vi", "vie" -> "vie"
                "ja", "jpn" -> "jpn"
                "ko", "kor" -> "kor"
                "fr", "fra", "fre" -> "fra"
                "es", "spa" -> "spa"
                "de", "deu", "ger" -> "deu"
                "pt", "por" -> "por"
                "ru", "rus" -> "rus"
                "ar", "ara" -> "ara"
                "id", "ind" -> "ind"
                "ms", "msa", "may" -> "msa"
                "lo", "lao" -> "lao"
                "my", "mya", "bur" -> "mya"
                "hi", "hin" -> "hin"
                else -> "und"
            }
        }

        fun subtitleCodecForContainer(ext: String): String = when (ext.trim().lowercase().trimStart('.')) {
            "mp4", "m4v", "mov" -> "mov_text"
            "webm" -> "webvtt"
            else -> "srt"
        }

        fun buildVideoSubtitleMuxArgs(
            videoPath: String,
            audioPath: String?,
            subtitlePath: String,
            outputPath: String,
            subtitleIso3: String,
            subtitleTitle: String = "",
            forceAacAudio: Boolean = false,
        ): Array<String> {
            val ext = outputPath.substringAfterLast('.', "mp4").lowercase()
            val hasSeparateAudio = !audioPath.isNullOrBlank()
            val args = mutableListOf("-y", "-i", videoPath)
            if (hasSeparateAudio) {
                args.addAll(listOf("-i", audioPath!!, "-i", subtitlePath))
                args.addAll(listOf("-map", "0:v:0", "-map", "1:a:0", "-map", "2:s:0"))
            } else {
                args.addAll(listOf("-i", subtitlePath))
                args.addAll(listOf("-map", "0:v:0", "-map", "0:a?", "-map", "1:s:0"))
            }

            args.addAll(listOf("-c:v", "copy"))
            if (forceAacAudio) {
                args.addAll(listOf("-c:a", "aac", "-b:a", "192k"))
            } else {
                args.addAll(listOf("-c:a", "copy"))
            }

            args.addAll(
                listOf(
                    "-c:s", subtitleCodecForContainer(ext),
                    "-metadata:s:s:0", "language=$subtitleIso3",
                    "-disposition:s:0", "default",
                )
            )
            if (subtitleTitle.isNotBlank()) {
                args.addAll(listOf("-metadata:s:s:0", "title=$subtitleTitle"))
            }
            if (ext == "mp4" || ext == "m4v") {
                args.addAll(listOf("-movflags", "+faststart"))
            }
            // Intentionally omit -shortest so subtitle tracks ending early never truncate video.
            args.add(outputPath)
            return args.toTypedArray()
        }

        fun buildMp3Args(
            inputPath: String,
            outputPath: String,
            bitrateKbps: Int,
            title: String = "",
            artist: String = "",
            album: String = "",
            coverImagePath: String? = null,
            copyAudioIfMp3: Boolean = false,
        ): Array<String> {
            val args = mutableListOf("-y", "-i", inputPath)
            val hasCover = !coverImagePath.isNullOrBlank()
            if (hasCover) {
                args.addAll(listOf("-i", coverImagePath!!))
                args.addAll(listOf("-map", "0:a:0", "-map", "1:v:0"))
            } else {
                args.add("-vn")
            }

            if (copyAudioIfMp3) {
                args.addAll(listOf("-c:a", "copy"))
            } else {
                args.addAll(listOf("-c:a", "libmp3lame", "-b:a", "${bitrateKbps}k"))
            }

            if (hasCover) {
                args.addAll(listOf("-c:v", "mjpeg", "-disposition:v:0", "attached_pic"))
                args.addAll(listOf("-metadata:s:v", "title=Album cover"))
                args.addAll(listOf("-metadata:s:v", "comment=Cover (front)"))
            }

            args.addAll(listOf("-id3v2_version", "3", "-write_id3v1", "1"))
            if (title.isNotBlank()) args.addAll(listOf("-metadata", "title=$title"))
            if (artist.isNotBlank()) args.addAll(listOf("-metadata", "artist=$artist"))
            if (album.isNotBlank()) args.addAll(listOf("-metadata", "album=$album"))

            args.add(outputPath)
            return args.toTypedArray()
        }
    }

    suspend fun convertSubtitleToSrt(
        taskId: String,
        inputSubtitleFile: File,
        outputSrtFile: File,
    ): FFmpegResult {
        if (!inputSubtitleFile.exists() || inputSubtitleFile.length() <= 0L) {
            return FFmpegResult(false, errorMessage = "Downloaded subtitle file is missing.")
        }
        outputSrtFile.parentFile?.mkdirs()
        if (outputSrtFile.exists()) outputSrtFile.delete()
        if (inputSubtitleFile.extension.equals("srt", ignoreCase = true)) {
            return runCatching {
                inputSubtitleFile.copyTo(outputSrtFile, overwrite = true)
                FFmpegResult(true, outputFile = outputSrtFile)
            }.getOrElse { exc ->
                FFmpegResult(false, errorMessage = exc.message ?: "Failed to copy SRT file.")
            }
        }
        if (!isAvailable()) {
            return FFmpegResult(false, errorMessage = "FFmpeg library is not available for subtitle conversion.")
        }
        val args = arrayOf("-y", "-i", inputSubtitleFile.absolutePath, "-c:s", "srt", outputSrtFile.absolutePath)
        return executeAsync(taskId, args, outputSrtFile, durationSeconds = 0, onProgress = {})
    }

    suspend fun muxVideoWithSubtitles(
        taskId: String,
        videoFile: File,
        audioFile: File?,
        subtitleFile: File,
        outputFile: File,
        durationSeconds: Int,
        subtitleLangCode: String,
        subtitleTitle: String = "",
        onProgress: (Float) -> Unit,
    ): FFmpegResult {
        if (!isAvailable()) {
            return FFmpegResult(false, errorMessage = "FFmpeg library is not available on this device.")
        }
        if (!videoFile.exists() || !subtitleFile.exists()) {
            return FFmpegResult(false, errorMessage = "Video or subtitle file is missing.")
        }
        if (audioFile != null && !audioFile.exists()) {
            return FFmpegResult(false, errorMessage = "Audio stream file is missing.")
        }
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val iso3 = iso639LanguageCode(subtitleLangCode)
        val args = buildVideoSubtitleMuxArgs(
            videoPath = videoFile.absolutePath,
            audioPath = audioFile?.absolutePath,
            subtitlePath = subtitleFile.absolutePath,
            outputPath = outputFile.absolutePath,
            subtitleIso3 = iso3,
            subtitleTitle = subtitleTitle,
            forceAacAudio = false,
        )
        val result = executeAsync(taskId, args, outputFile, durationSeconds, onProgress)
        if (result.success) return result

        if (outputFile.extension.equals("mp4", ignoreCase = true)) {
            if (outputFile.exists()) outputFile.delete()
            val fallbackArgs = buildVideoSubtitleMuxArgs(
                videoPath = videoFile.absolutePath,
                audioPath = audioFile?.absolutePath,
                subtitlePath = subtitleFile.absolutePath,
                outputPath = outputFile.absolutePath,
                subtitleIso3 = iso3,
                subtitleTitle = subtitleTitle,
                forceAacAudio = true,
            )
            return executeAsync(taskId, fallbackArgs, outputFile, durationSeconds, onProgress)
        }
        return result
    }

    suspend fun convertAudioToMp3(
        taskId: String,
        inputFile: File,
        outputFile: File,
        durationSeconds: Int,
        bitrateKbps: Int = 192,
        title: String = "",
        artist: String = "",
        album: String = "",
        coverImageFile: File? = null,
        copyAudioIfMp3: Boolean = false,
        onProgress: (Float) -> Unit,
    ): FFmpegResult {
        if (!isAvailable()) {
            return FFmpegResult(false, errorMessage = "FFmpeg library is not available for MP3 conversion.")
        }
        if (!inputFile.exists()) {
            return FFmpegResult(false, errorMessage = "Downloaded audio source file is missing.")
        }
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val validCoverPath = coverImageFile
            ?.takeIf { it.exists() && it.length() > 0L }
            ?.absolutePath

        val args = buildMp3Args(
            inputPath = inputFile.absolutePath,
            outputPath = outputFile.absolutePath,
            bitrateKbps = bitrateKbps,
            title = title,
            artist = artist,
            album = album,
            coverImagePath = validCoverPath,
            copyAudioIfMp3 = copyAudioIfMp3,
        )

        val result = executeAsync(taskId, args, outputFile, durationSeconds, onProgress)
        if (result.success || validCoverPath == null) return result

        // Fallback: retry embedding ID3v2.3 text tags without cover art if cover muxing fails.
        if (outputFile.exists()) outputFile.delete()
        val fallbackArgs = buildMp3Args(
            inputPath = inputFile.absolutePath,
            outputPath = outputFile.absolutePath,
            bitrateKbps = bitrateKbps,
            title = title,
            artist = artist,
            album = album,
            coverImagePath = null,
            copyAudioIfMp3 = copyAudioIfMp3,
        )
        return executeAsync(taskId, fallbackArgs, outputFile, durationSeconds, onProgress)
    }

    private suspend fun executeAsync(
        taskId: String,
        arguments: Array<String>,
        outputFile: File,
        durationSeconds: Int,
        onProgress: (Float) -> Unit,
    ): FFmpegResult = suspendCancellableCoroutine { continuation ->
        val durationMs = durationSeconds * 1000.0
        val session = FFmpegKit.executeWithArgumentsAsync(
            arguments,
            { completedSession ->
                activeSessionIds.remove(taskId)
                if (!continuation.isActive) return@executeWithArgumentsAsync
                val rc = completedSession.returnCode
                when {
                    ReturnCode.isSuccess(rc) && outputFile.exists() && outputFile.length() > 0L -> {
                        onProgress(100f)
                        continuation.resume(FFmpegResult(true, outputFile = outputFile))
                    }
                    ReturnCode.isCancel(rc) -> {
                        continuation.resume(FFmpegResult(false, errorMessage = "Media processing cancelled."))
                    }
                    else -> {
                        val tail = completedSession.allLogsAsString
                            ?.lineSequence()
                            ?.filter { it.isNotBlank() }
                            ?.toList()
                            ?.takeLast(3)
                            ?.joinToString(" ")
                            ?: "FFmpeg exited with code ${rc?.value ?: -1}."
                        continuation.resume(FFmpegResult(false, errorMessage = tail.take(220)))
                    }
                }
            },
            { /* log callback unused */ },
            { stats ->
                if (durationMs > 0.0 && stats.time > 0.0) {
                    val pct = ((stats.time / durationMs) * 100.0).toFloat().coerceIn(0f, 99f)
                    onProgress(pct)
                }
            },
        )
        activeSessionIds[taskId] = session.sessionId

        continuation.invokeOnCancellation {
            activeSessionIds.remove(taskId)
            runCatching { FFmpegKit.cancel(session.sessionId) }
        }
    }
}
