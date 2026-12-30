package com.koy.videodownloader.engine.adapters

import com.koy.videodownloader.domain.model.DetectionState
import com.koy.videodownloader.domain.model.MediaDetectionInput
import com.koy.videodownloader.domain.model.MediaDetectionResult
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.utils.UrlValidator

class GenericAdapter(
    private val inspector: MediaInspector,
    private val cookieFileProvider: (String) -> String? = { null },
) : MediaSourceAdapter {

    override val sourceType = MediaSourceType.GENERIC
    override val displayName = "Generic Web"

    override fun supports(input: MediaDetectionInput): Boolean = !input.url.isNullOrBlank()

    override suspend fun detect(input: MediaDetectionInput): MediaDetectionResult {
        val rawUrl = input.url?.let { UrlValidator.sanitize(it) }.orEmpty()
        val validationError = UrlValidator.validateWithReason(rawUrl)
        if (validationError != null) {
            return MediaDetectionResult(
                state = DetectionState.UNSUPPORTED_SOURCE,
                source = sourceType,
                method = input.method,
                title = "Unsupported URL",
                message = validationError,
            )
        }

        val redirect = inspector.resolveRedirectAndHeaders(rawUrl)
        val targetUrl = if (redirect.success && UrlValidator.isValid(redirect.finalUrl)) redirect.finalUrl else rawUrl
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
