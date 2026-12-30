package com.koy.videodownloader.engine.adapters

import com.koy.videodownloader.domain.model.DetectionState
import com.koy.videodownloader.domain.model.MediaDetectionInput
import com.koy.videodownloader.domain.model.MediaDetectionResult
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.utils.UrlValidator

class TikTokAdapter(
    private val inspector: MediaInspector,
    private val cookieFileProvider: (String) -> String? = { null },
) : MediaSourceAdapter {

    override val sourceType = MediaSourceType.TIKTOK
    override val displayName = "TikTok"

    override fun supports(input: MediaDetectionInput): Boolean {
        val host = extractHost(input.url)
        return host == "tiktok.com" ||
            host.endsWith(".tiktok.com") ||
            host == "vm.tiktok.com" ||
            host == "vt.tiktok.com"
    }

    override suspend fun detect(input: MediaDetectionInput): MediaDetectionResult {
        val rawUrl = input.url?.let { UrlValidator.sanitize(it) }.orEmpty()
        if (!UrlValidator.isValid(rawUrl)) {
            return MediaDetectionResult(
                state = DetectionState.ERROR,
                source = sourceType,
                method = input.method,
                title = "Invalid TikTok URL",
                message = "Please provide a valid HTTPS TikTok link.",
            )
        }

        // Safely resolve short-link redirects (e.g., vm.tiktok.com / vt.tiktok.com).
        val host = extractHost(rawUrl)
        val targetUrl = if (host.startsWith("vm.") || host.startsWith("vt.")) {
            val redirect = inspector.resolveRedirectAndHeaders(rawUrl)
            if (redirect.success && UrlValidator.isValid(redirect.finalUrl)) redirect.finalUrl else rawUrl
        } else {
            rawUrl
        }

        val cookieFile = cookieFileProvider(targetUrl)
        val meta = inspector.inspectMedia(targetUrl, cookieFile)
        return mapMetadataToDetectionResult(
            meta = meta,
            source = sourceType,
            method = input.method,
            hadCookies = cookieFile != null,
        )
    }
}
