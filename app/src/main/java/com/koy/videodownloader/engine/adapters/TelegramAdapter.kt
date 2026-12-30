package com.koy.videodownloader.engine.adapters

import com.koy.videodownloader.domain.model.DetectionState
import com.koy.videodownloader.domain.model.MediaDetectionInput
import com.koy.videodownloader.domain.model.MediaDetectionResult
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.utils.UrlValidator

class TelegramAdapter(
    private val inspector: MediaInspector,
    private val cookieFileProvider: (String) -> String? = { null },
) : MediaSourceAdapter {

    override val sourceType = MediaSourceType.TELEGRAM
    override val displayName = "Telegram"

    override fun supports(input: MediaDetectionInput): Boolean {
        if (input.importedFiles.isNotEmpty() || input.fileUris.isNotEmpty()) {
            return input.sourceHint == null || input.sourceHint == MediaSourceType.TELEGRAM
        }
        val host = extractHost(input.url)
        return host == "t.me" || host == "telegram.me" || host.endsWith(".telegram.org")
    }

    override suspend fun detect(input: MediaDetectionInput): MediaDetectionResult {
        if (input.importedFiles.isNotEmpty()) {
            val state = if (input.importedFiles.size > 1) {
                DetectionState.MULTIPLE_VIDEOS_FOUND
            } else {
                DetectionState.VIDEO_FOUND
            }
            return MediaDetectionResult(
                state = state,
                source = sourceType,
                method = input.method,
                importedFiles = input.importedFiles,
                title = if (input.importedFiles.size > 1) {
                    "${input.importedFiles.size} Telegram / local media files ready"
                } else {
                    input.importedFiles.first().displayName
                },
                message = "Ready to save to Gallery or extract MP3 audio.",
            )
        }

        val url = input.url?.let { UrlValidator.sanitize(it) }.orEmpty()
        if (!UrlValidator.isValid(url)) {
            return MediaDetectionResult(
                state = DetectionState.NO_MEDIA_FOUND,
                source = sourceType,
                method = input.method,
                title = "Select Telegram Media",
                message = "Share a public t.me link or import video/audio files from Telegram using the file picker.",
            )
        }

        // Private invite links (t.me/+... or t.me/c/...) require Telegram authorization.
        if (url.contains("/c/") || url.contains("t.me/+") || url.contains("/joinchat/")) {
            return MediaDetectionResult(
                state = DetectionState.LOGIN_REQUIRED,
                source = sourceType,
                method = input.method,
                title = "Private Telegram Channel",
                message = "Private Telegram channels require in-app authorization. Use Share or Import Media to save files you already have access to.",
            )
        }

        val cookieFile = cookieFileProvider(url)
        val meta = inspector.inspectMedia(url, cookieFile)
        return mapMetadataToDetectionResult(
            meta = meta,
            source = sourceType,
            method = input.method,
            hadCookies = cookieFile != null,
        )
    }
}
