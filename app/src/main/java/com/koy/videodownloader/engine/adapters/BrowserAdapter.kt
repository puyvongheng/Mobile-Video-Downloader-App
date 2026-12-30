package com.koy.videodownloader.engine.adapters

import com.koy.videodownloader.domain.model.DetectionMethod
import com.koy.videodownloader.domain.model.DetectionState
import com.koy.videodownloader.domain.model.MediaDetectionInput
import com.koy.videodownloader.domain.model.MediaDetectionResult
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.utils.DetectedUrlKind
import com.koy.videodownloader.utils.MediaUrlDetector
import com.koy.videodownloader.utils.UrlValidator

class BrowserAdapter(
    private val inspector: MediaInspector,
    private val cookieFileProvider: (String) -> String? = { null },
) : MediaSourceAdapter {

    override val sourceType = MediaSourceType.BROWSER
    override val displayName = "Browser"

    override fun supports(input: MediaDetectionInput): Boolean {
        if (input.method == DetectionMethod.BROWSER_MEDIA_URL) return true
        if (input.sourceHint == MediaSourceType.BROWSER) return true
        val kind = MediaUrlDetector.classifyUrl(input.url)
        return kind == DetectedUrlKind.DIRECT_MP4 ||
            kind == DetectedUrlKind.DIRECT_WEBM ||
            kind == DetectedUrlKind.HLS_M3U8 ||
            kind == DetectedUrlKind.DASH_MPD
    }

    override suspend fun detect(input: MediaDetectionInput): MediaDetectionResult {
        val rawUrl = input.url?.let { UrlValidator.sanitize(it) }.orEmpty()
        if (!UrlValidator.isValid(rawUrl)) {
            return MediaDetectionResult(
                state = DetectionState.ERROR,
                source = sourceType,
                method = input.method,
                title = "Invalid Browser URL",
                message = "Please enter or share a valid HTTP/HTTPS page or media URL.",
            )
        }

        val redirect = inspector.resolveRedirectAndHeaders(rawUrl)
        val targetUrl = if (redirect.success && UrlValidator.isValid(redirect.finalUrl)) redirect.finalUrl else rawUrl
        val cookieFile = cookieFileProvider(targetUrl)
        val meta = inspector.inspectMedia(targetUrl, cookieFile)

        // Annotate stream type from Content-Type header when extractor left it generic.
        val ct = redirect.contentType.lowercase()
        val enriched = if (meta.streamType.isBlank() || meta.streamType == "Stream") {
            val inferred = when {
                ct.contains("mpegurl") -> "HLS (M3U8)"
                ct.contains("dash+xml") -> "DASH (MPD)"
                ct.contains("video/webm") -> "WebM"
                ct.contains("video/mp4") -> "MP4"
                else -> meta.streamType
            }
            meta.copy(streamType = inferred)
        } else {
            meta
        }

        return mapMetadataToDetectionResult(
            meta = enriched,
            source = sourceType,
            method = input.method,
            hadCookies = cookieFile != null,
        )
    }
}
