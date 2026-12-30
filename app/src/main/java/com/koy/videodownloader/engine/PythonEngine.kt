package com.koy.videodownloader.engine

import android.content.Context
import com.chaquo.python.PyException
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.koy.videodownloader.domain.model.AccessStatus
import com.koy.videodownloader.domain.model.AnalyzeUrlResponse
import com.koy.videodownloader.domain.model.ChannelPageResponse
import com.koy.videodownloader.domain.model.ChannelPlaylistsResponse
import com.koy.videodownloader.domain.model.CommentsResponse
import com.koy.videodownloader.domain.model.EngineInfo
import com.koy.videodownloader.domain.model.ExtractorUpdateResult
import com.koy.videodownloader.domain.model.FormatsResponse
import com.koy.videodownloader.domain.model.MediaFormatOption
import com.koy.videodownloader.domain.model.PlaylistEntriesResponse
import com.koy.videodownloader.domain.model.PreviewStreamResponse
import com.koy.videodownloader.domain.model.PythonDownloadConfig
import com.koy.videodownloader.domain.model.RedirectInfo
import com.koy.videodownloader.domain.model.VideoMetadata
import com.koy.videodownloader.domain.model.YouTubeFeedItem
import com.koy.videodownloader.domain.model.YouTubeFeedResponse
import com.koy.videodownloader.engine.adapters.MediaInspector
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class EngineException(message: String, cause: Throwable? = null) : Exception(message, cause)

class PythonEngine(private val context: Context) : MediaInspector {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val workerIndex = AtomicInteger(1)
    // Two interactive workers so feed loads and tapping a video never block each other.
    private val pythonExecutor = Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "koy-python-io-${workerIndex.getAndIncrement()}").apply { isDaemon = true }
    }
    private val pythonDispatcher = pythonExecutor.asCoroutineDispatcher()

    // Dedicated low-priority executor for background Home inline previews so they never stall taps/search.
    private val previewExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "koy-python-preview").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }
    private val previewDispatcher = previewExecutor.asCoroutineDispatcher()

    private val updatesDir: File
        get() = File(context.filesDir, "py_updates").apply { mkdirs() }

    @Volatile
    private var initialized = false
    private var configModule: PyObject? = null
    private var extractorModule: PyObject? = null
    private var managerModule: PyObject? = null

    /**
     * Pre-initializes Chaquopy and imports extractor/download modules in the background
     * during app startup so the first video tap or search never waits on Python boot.
     */
    suspend fun warmUp() = withContext(pythonDispatcher) {
        runCatching { ensureInitialized() }
    }

    private fun ensureInitialized() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            try {
                if (!Python.isStarted()) {
                    Python.start(AndroidPlatform(context.applicationContext))
                }
                val py = Python.getInstance()
                val cfg = py.getModule("config")
                val jsRuntimeCandidate = findOptionalJsRuntime()
                cfg.callAttr("configure_runtime", updatesDir.absolutePath, jsRuntimeCandidate)

                configModule = cfg
                extractorModule = py.getModule("extractor")
                managerModule = py.getModule("download_manager")
                initialized = true
            } catch (exc: Throwable) {
                throw EngineException("Failed to initialize Python download engine: ${exc.message}", exc)
            }
        }
    }

    /**
     * Checks nativeLibraryDir for an optionally packaged executable JS runtime
     * (e.g., libquickjs.so / libdeno.so) for YouTube EJS. Never copies executables
     * into writable filesDir due to Android 10+ W^X SELinux restrictions.
     */
    private fun findOptionalJsRuntime(): String? {
        val nativeDir = File(context.applicationInfo.nativeLibraryDir ?: return null)
        val candidates = listOf("libquickjs.so", "libqjs.so", "libdeno.so")
        return candidates
            .map { File(nativeDir, it) }
            .firstOrNull { it.exists() && it.canExecute() }
            ?.absolutePath
    }

    /**
     * Full Detect -> Check Auth -> Check Formats -> Can Download? inspection.
     * Always returns a structured VideoMetadata containing either real formats
     * (canDownload = true) or a clear restriction explanation (canDownload = false).
     */
    override suspend fun inspectMedia(url: String, cookieFilePath: String?): VideoMetadata =
        inspectMediaInternal(url, cookieFilePath, skipPlaylist = false, forceRefresh = false)

    /**
     * Fast path for Watch playback: skips blocking playlist scraping on single-video URLs
     * and reuses the in-memory extractor cache populated by Home inline previews.
     */
    suspend fun inspectMediaFast(url: String, cookieFilePath: String? = null): VideoMetadata =
        inspectMediaInternal(url, cookieFilePath, skipPlaylist = true, forceRefresh = false)

    /**
     * Force-refresh path used by auto-reload / retry after stream errors so expired or
     * rejected CDN URLs are never reused from the in-memory extractor cache.
     */
    suspend fun inspectMediaFresh(url: String, cookieFilePath: String? = null): VideoMetadata =
        inspectMediaInternal(url, cookieFilePath, skipPlaylist = true, forceRefresh = true)

    private suspend fun inspectMediaInternal(
        url: String,
        cookieFilePath: String?,
        skipPlaylist: Boolean,
        forceRefresh: Boolean,
    ): VideoMetadata =
        withContext(pythonDispatcher) {
            try {
                ensureInitialized()
                val mod = extractorModule ?: throw EngineException("Extractor module not loaded.")
                val rawJson = if (!cookieFilePath.isNullOrBlank()) {
                    mod.callAttr("inspect_media", url, cookieFilePath, skipPlaylist, forceRefresh).toString()
                } else {
                    mod.callAttr("inspect_media", url, null, skipPlaylist, forceRefresh).toString()
                }
                val response = json.decodeFromString<AnalyzeUrlResponse>(rawJson)
                response.toMetadata()
            } catch (exc: Throwable) {
                val mapped = mapPythonError("Unable to inspect media", exc)
                VideoMetadata(
                    url = url,
                    title = "Media Unavailable",
                    mediaDetected = false,
                    authChecked = false,
                    formatsChecked = false,
                    canDownload = false,
                    accessStatus = AccessStatus.UNAVAILABLE.name,
                    unavailableTitle = "Analysis Failed",
                    unavailableReason = mapped.message ?: "Unable to analyze this URL.",
                )
            }
        }

    override suspend fun resolveRedirectAndHeaders(url: String): RedirectInfo =
        withContext(pythonDispatcher) {
            runCatching {
                ensureInitialized()
                val mod = extractorModule ?: throw EngineException("Extractor module not loaded.")
                val raw = mod.callAttr("resolve_redirect_and_headers", url).toString()
                json.decodeFromString<RedirectInfo>(raw)
            }.getOrElse { exc ->
                RedirectInfo(success = false, finalUrl = url, error = exc.message ?: "Redirect check failed.")
            }
        }

    suspend fun analyzeUrl(url: String): Result<VideoMetadata> {
        val meta = inspectMedia(url, null)
        return if (meta.canDownload) {
            Result.success(meta)
        } else {
            Result.failure(
                EngineException(meta.unavailableReason.ifBlank { "Unable to download this media." }),
            )
        }
    }

    suspend fun getVideoFormats(url: String): Result<List<MediaFormatOption>> = withContext(pythonDispatcher) {
        runCatching {
            ensureInitialized()
            val mod = extractorModule ?: throw EngineException("Extractor module not loaded.")
            val rawJson = mod.callAttr("get_video_formats", url).toString()
            val response = json.decodeFromString<FormatsResponse>(rawJson)
            if (!response.success) {
                throw EngineException(response.error.ifBlank { "Unable to extract video formats." })
            }
            response.formats
        }.recoverCatching { exc ->
            throw mapPythonError("Failed to get video formats", exc)
        }
    }

    suspend fun getAudioFormats(url: String): Result<List<MediaFormatOption>> = withContext(pythonDispatcher) {
        runCatching {
            ensureInitialized()
            val mod = extractorModule ?: throw EngineException("Extractor module not loaded.")
            val rawJson = mod.callAttr("get_audio_formats", url).toString()
            val response = json.decodeFromString<FormatsResponse>(rawJson)
            if (!response.success) {
                throw EngineException(response.error.ifBlank { "Unable to extract audio formats." })
            }
            response.formats
        }.recoverCatching { exc ->
            throw mapPythonError("Failed to get audio formats", exc)
        }
    }

    suspend fun getPlaylistEntries(url: String): Result<PlaylistEntriesResponse> = withContext(pythonDispatcher) {
        runCatching {
            ensureInitialized()
            val mod = extractorModule ?: throw EngineException("Extractor module not loaded.")
            val rawJson = mod.callAttr("get_playlist_entries", url).toString()
            val response = json.decodeFromString<PlaylistEntriesResponse>(rawJson)
            if (!response.success) {
                throw EngineException(response.error.ifBlank { "Unable to inspect playlist." })
            }
            response
        }.recoverCatching { exc ->
            throw mapPythonError("Failed to get playlist entries", exc)
        }
    }

    suspend fun searchYouTube(
        query: String,
        maxResults: Int = 16,
        offset: Int = 0,
    ): Result<YouTubeFeedResponse> =
        withContext(pythonDispatcher) {
            runCatching {
                ensureInitialized()
                val mod = extractorModule ?: throw EngineException("Extractor module not loaded.")
                val rawJson = mod.callAttr("search_youtube", query, maxResults, offset).toString()
                val response = json.decodeFromString<YouTubeFeedResponse>(rawJson)
                if (!response.success) {
                    throw EngineException(response.error.ifBlank { "Search returned no results." })
                }
                response
            }.recoverCatching { exc ->
                throw mapPythonError("YouTube search failed", exc)
            }
        }

    suspend fun fetchYouTubeFeed(
        category: String,
        maxResults: Int = 16,
        offset: Int = 0,
        cookieFilePath: String? = null,
    ): Result<YouTubeFeedResponse> =
        withContext(pythonDispatcher) {
            runCatching {
                ensureInitialized()
                val mod = extractorModule ?: throw EngineException("Extractor module not loaded.")
                val rawJson = if (!cookieFilePath.isNullOrBlank()) {
                    mod.callAttr("fetch_youtube_feed", category, maxResults, offset, cookieFilePath).toString()
                } else {
                    mod.callAttr("fetch_youtube_feed", category, maxResults, offset).toString()
                }
                val response = json.decodeFromString<YouTubeFeedResponse>(rawJson)
                if (!response.success) {
                    throw EngineException(response.error.ifBlank { "Unable to load feed." })
                }
                response
            }.recoverCatching { exc ->
                throw mapPythonError("Failed to load feed", exc)
            }
        }

    suspend fun fetchChannelPlaylists(
        channelUrl: String,
        maxResults: Int = 24,
        offset: Int = 0,
    ): Result<ChannelPlaylistsResponse> =
        withContext(pythonDispatcher) {
            runCatching {
                ensureInitialized()
                val mod = extractorModule ?: throw EngineException("Extractor module not loaded.")
                val rawJson = mod.callAttr("fetch_channel_playlists", channelUrl, maxResults, offset).toString()
                val response = json.decodeFromString<ChannelPlaylistsResponse>(rawJson)
                if (!response.success) {
                    throw EngineException(response.error.ifBlank { "Unable to load channel playlists." })
                }
                response
            }.recoverCatching { exc ->
                throw mapPythonError("Failed to load playlists", exc)
            }
        }

    suspend fun fetchChannelVideos(
        channelUrl: String,
        maxResults: Int = 24,
        offset: Int = 0,
    ): Result<ChannelPageResponse> =
        withContext(pythonDispatcher) {
            runCatching {
                ensureInitialized()
                val mod = extractorModule ?: throw EngineException("Extractor module not loaded.")
                val rawJson = mod.callAttr("fetch_channel_videos", channelUrl, maxResults, offset).toString()
                val response = json.decodeFromString<ChannelPageResponse>(rawJson)
                if (!response.success) {
                    throw EngineException(response.error.ifBlank { "Unable to load channel videos." })
                }
                response
            }.recoverCatching { exc ->
                throw mapPythonError("Failed to load channel", exc)
            }
        }

    suspend fun fetchVideoComments(
        url: String,
        maxComments: Int = 25,
        cookieFilePath: String? = null,
    ): Result<CommentsResponse> = withContext(pythonDispatcher) {
        runCatching {
            ensureInitialized()
            val mod = extractorModule ?: throw EngineException("Extractor module not loaded.")
            val rawJson = if (!cookieFilePath.isNullOrBlank()) {
                mod.callAttr("fetch_video_comments", url, maxComments, cookieFilePath).toString()
            } else {
                mod.callAttr("fetch_video_comments", url, maxComments).toString()
            }
            val response = json.decodeFromString<CommentsResponse>(rawJson)
            if (!response.success) {
                throw EngineException(response.error.ifBlank { "Unable to load comments." })
            }
            response
        }.recoverCatching { exc ->
            throw mapPythonError("Failed to load comments", exc)
        }
    }

    suspend fun getSearchSuggestions(query: String, maxItems: Int = 8): List<String> =
        withContext(previewDispatcher) {
            runCatching {
                ensureInitialized()
                val mod = extractorModule ?: return@runCatching emptyList()
                val rawJson = mod.callAttr("get_search_suggestions", query, maxItems).toString()
                json.decodeFromString<List<String>>(rawJson)
            }.getOrDefault(emptyList())
        }

    suspend fun getPreviewStream(url: String): Result<PreviewStreamResponse> =
        withContext(previewDispatcher) {
            runCatching {
                ensureInitialized()
                val mod = extractorModule ?: throw EngineException("Extractor module not loaded.")
                val rawJson = mod.callAttr("get_preview_stream", url).toString()
                json.decodeFromString<PreviewStreamResponse>(rawJson)
            }
        }

    suspend fun startDownload(
        config: PythonDownloadConfig,
        callback: PythonDownloadCallback,
    ): Result<Boolean> = withContext(pythonDispatcher) {
        runCatching {
            ensureInitialized()
            val mod = managerModule ?: throw EngineException("Download manager module not loaded.")
            val payload = json.encodeToString(config)
            mod.callAttr("start_download", payload, callback).toBoolean()
        }.recoverCatching { exc ->
            throw mapPythonError("Failed to start download", exc)
        }
    }

    suspend fun startDownloadByFormat(
        url: String,
        formatId: String,
        taskId: String,
        callback: PythonDownloadCallback,
    ): Result<Boolean> = withContext(pythonDispatcher) {
        runCatching {
            ensureInitialized()
            val mod = managerModule ?: throw EngineException("Download manager module not loaded.")
            mod.callAttr("start_download", url, formatId, taskId, callback).toBoolean()
        }.recoverCatching { exc ->
            throw mapPythonError("Failed to start download", exc)
        }
    }

    suspend fun pauseDownload(taskId: String): Boolean = withContext(pythonDispatcher) {
        runCatching {
            ensureInitialized()
            managerModule?.callAttr("pause_download", taskId)?.toBoolean() ?: false
        }.getOrDefault(false)
    }

    suspend fun cancelDownload(taskId: String): Boolean = withContext(pythonDispatcher) {
        runCatching {
            ensureInitialized()
            managerModule?.callAttr("cancel_download", taskId)?.toBoolean() ?: false
        }.getOrDefault(false)
    }

    suspend fun isTaskRunning(taskId: String): Boolean = withContext(pythonDispatcher) {
        runCatching {
            if (!initialized) return@runCatching false
            managerModule?.callAttr("is_running", taskId)?.toBoolean() ?: false
        }.getOrDefault(false)
    }

    suspend fun cleanupTempDir(tempDir: String) = withContext(pythonDispatcher) {
        runCatching {
            if (initialized) {
                managerModule?.callAttr("cleanup_temp_dir", tempDir)
            } else {
                File(tempDir).deleteRecursively()
            }
        }
    }

    suspend fun getEngineInfo(): EngineInfo = withContext(pythonDispatcher) {
        runCatching {
            ensureInitialized()
            val raw = configModule?.callAttr("get_engine_info")?.toString()
                ?: return@runCatching EngineInfo()
            json.decodeFromString<EngineInfo>(raw)
        }.getOrElse { exc ->
            EngineInfo(
                ytDlpVersion = "Error",
                ytDlpEjsVersion = "Unknown",
                pythonVersion = "3.11",
                jsRuntimeStatus = exc.message ?: "Initialization failed",
            )
        }
    }

    suspend fun checkAndUpdateExtractor(): ExtractorUpdateResult = withContext(pythonDispatcher) {
        runCatching {
            ensureInitialized()
            val raw = configModule?.callAttr("check_and_update_extractor", updatesDir.absolutePath)
                ?.toString()
                ?: return@runCatching ExtractorUpdateResult(
                    success = false,
                    message = "Engine config module unavailable.",
                )
            json.decodeFromString<ExtractorUpdateResult>(raw)
        }.getOrElse { exc ->
            ExtractorUpdateResult(
                success = false,
                message = mapPythonError("Update failed", exc).message ?: "Update failed.",
            )
        }
    }

    private fun mapPythonError(prefix: String, exc: Throwable): EngineException {
        if (exc is EngineException) return exc
        val rawMsg = if (exc is PyException) {
            exc.message?.lineSequence()?.lastOrNull { it.isNotBlank() } ?: "Python engine error"
        } else {
            exc.message ?: "Unexpected error"
        }
        val clean = rawMsg
            .removePrefix("ValueError:")
            .removePrefix("RuntimeError:")
            .trim()
        return EngineException(if (clean.isNotBlank()) clean else prefix, exc)
    }
}
