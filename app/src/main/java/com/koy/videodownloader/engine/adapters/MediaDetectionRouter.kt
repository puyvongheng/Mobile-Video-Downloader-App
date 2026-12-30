package com.koy.videodownloader.engine.adapters

import com.koy.videodownloader.domain.model.DetectionState
import com.koy.videodownloader.domain.model.MediaDetectionInput
import com.koy.videodownloader.domain.model.MediaDetectionResult
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.security.EncryptedCookieStore

/**
 * Routes media detection inputs across independent platform adapters in priority order,
 * supplying short-lived domain-scoped cookie files when explicitly imported by the user
 * and purging ephemeral cookie temp files immediately after analysis.
 */
class MediaDetectionRouter(
    private val adapters: List<MediaSourceAdapter>,
    private val genericAdapter: MediaSourceAdapter,
    private val cookieStore: EncryptedCookieStore? = null,
) {

    fun identifySource(input: MediaDetectionInput): MediaSourceType {
        return adapters.firstOrNull { it.supports(input) }?.sourceType ?: MediaSourceType.GENERIC
    }

    suspend fun detect(input: MediaDetectionInput): MediaDetectionResult {
        if (input.url.isNullOrBlank() && input.fileUris.isEmpty() && input.importedFiles.isEmpty()) {
            return MediaDetectionResult(
                state = DetectionState.NO_MEDIA_FOUND,
                source = input.sourceHint ?: MediaSourceType.GENERIC,
                method = input.method,
                title = "No Media Provided",
                message = "Share a link, paste a URL, or select media files to scan.",
            )
        }

        val chosen = adapters.firstOrNull { it.supports(input) } ?: genericAdapter
        return try {
            chosen.detect(input)
        } finally {
            cookieStore?.purgeTempFiles()
        }
    }

    companion object {
        fun createDefault(
            inspector: MediaInspector,
            cookieStore: EncryptedCookieStore,
        ): MediaDetectionRouter {
            fun scopedCookie(source: MediaSourceType): (String) -> String? = { url ->
                cookieStore.exportDomainScopedTempFile(source, url)?.absolutePath
            }

            val telegram = TelegramAdapter(inspector, scopedCookie(MediaSourceType.TELEGRAM))
            val facebook = FacebookAdapter(inspector, scopedCookie(MediaSourceType.FACEBOOK))
            val tiktok = TikTokAdapter(inspector, scopedCookie(MediaSourceType.TIKTOK))
            val hongguo = HongguoAdapter(inspector, scopedCookie(MediaSourceType.HONGGUO))
            val browser = BrowserAdapter(inspector)
            val generic = GenericAdapter(inspector)

            return MediaDetectionRouter(
                adapters = listOf(telegram, facebook, tiktok, hongguo, browser),
                genericAdapter = generic,
                cookieStore = cookieStore,
            )
        }
    }
}
