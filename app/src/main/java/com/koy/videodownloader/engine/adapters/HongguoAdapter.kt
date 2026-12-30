package com.koy.videodownloader.engine.adapters

import com.koy.videodownloader.domain.model.DetectionState
import com.koy.videodownloader.domain.model.MediaDetectionInput
import com.koy.videodownloader.domain.model.MediaDetectionResult
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.utils.UrlValidator

/**
 * Dedicated adapter for Hongguo Duanju (红果短剧) shared drama links.
 * Strictly respects platform DRM, encryption, and authentication controls.
 * Never reverse-engineers private tokens or bypasses download restrictions.
 */
class HongguoAdapter(
    private val inspector: MediaInspector,
    private val cookieFileProvider: (String) -> String? = { null },
) : MediaSourceAdapter {

    override val sourceType = MediaSourceType.HONGGUO
    override val displayName = "Hongguo Duanju"

    override fun supports(input: MediaDetectionInput): Boolean {
        if (input.sourceHint == MediaSourceType.HONGGUO) return true
        val host = extractHost(input.url)
        val raw = input.url.orEmpty().lowercase()
        return host.contains("hongguo") ||
            host.contains("novelquickapp") ||
            host.contains("changdunovel") ||
            host.contains("fqnovel") ||
            host.contains("duanju") ||
            raw.contains("红果短剧")
    }

    override suspend fun detect(input: MediaDetectionInput): MediaDetectionResult {
        val url = input.url?.let { UrlValidator.sanitize(it) }.orEmpty()
        if (!UrlValidator.isValid(url)) {
            return MediaDetectionResult(
                state = DetectionState.UNSUPPORTED_SOURCE,
                source = sourceType,
                method = input.method,
                title = "Hongguo Duanju Link Needed",
                message = "Share a valid public drama link from Hongguo Duanju. Protected or encrypted episodes cannot be bypassed.",
            )
        }

        val redirect = inspector.resolveRedirectAndHeaders(url)
        val targetUrl = if (redirect.success && UrlValidator.isValid(redirect.finalUrl)) redirect.finalUrl else url
        val cookieFile = cookieFileProvider(targetUrl)
        val meta = inspector.inspectMedia(targetUrl, cookieFile)

        if (meta.canDownload && meta.formats.isNotEmpty()) {
            return mapMetadataToDetectionResult(
                meta = meta.copy(websiteName = "Hongguo Duanju"),
                source = sourceType,
                method = input.method,
                hadCookies = cookieFile != null,
            )
        }

        val state = when (meta.parsedAccessStatus) {
            com.koy.videodownloader.domain.model.AccessStatus.DRM_PROTECTED -> DetectionState.DRM_PROTECTED
            com.koy.videodownloader.domain.model.AccessStatus.AUTH_REQUIRED,
            com.koy.videodownloader.domain.model.AccessStatus.MEMBERS_ONLY,
            com.koy.videodownloader.domain.model.AccessStatus.PRIVATE,
            -> if (cookieFile != null) DetectionState.SESSION_EXPIRED else DetectionState.LOGIN_REQUIRED
            else -> DetectionState.UNSUPPORTED_SOURCE
        }

        return MediaDetectionResult(
            state = state,
            source = sourceType,
            method = input.method,
            primaryMedia = meta.copy(websiteName = "Hongguo Duanju"),
            title = if (state == DetectionState.UNSUPPORTED_SOURCE) {
                "Hongguo Duanju Not Accessible"
            } else {
                meta.unavailableTitle.ifBlank { state.label }
            },
            message = if (state == DetectionState.UNSUPPORTED_SOURCE) {
                "This Hongguo Duanju episode uses proprietary delivery or is not supported by yt-dlp. Koy does not bypass encryption or platform restrictions."
            } else {
                meta.unavailableReason
            },
        )
    }
}
