package com.koy.videodownloader.engine.adapters

import com.koy.videodownloader.domain.model.DetectionState
import com.koy.videodownloader.domain.model.MediaDetectionInput
import com.koy.videodownloader.domain.model.MediaDetectionResult
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.utils.UrlValidator

class FacebookAdapter(
    private val inspector: MediaInspector,
    private val cookieFileProvider: (String) -> String? = { null },
) : MediaSourceAdapter {

    override val sourceType = MediaSourceType.FACEBOOK
    override val displayName = "Facebook"

    override fun supports(input: MediaDetectionInput): Boolean {
        val host = extractHost(input.url)
        return host == "facebook.com" ||
            host.endsWith(".facebook.com") ||
            host == "fb.watch" ||
            host == "fb.gg"
    }

    override suspend fun detect(input: MediaDetectionInput): MediaDetectionResult {
        val url = input.url?.let { UrlValidator.sanitize(it) }.orEmpty()
        if (!UrlValidator.isValid(url)) {
            return MediaDetectionResult(
                state = DetectionState.ERROR,
                source = sourceType,
                method = input.method,
                title = "Invalid Facebook URL",
                message = "Please provide a valid HTTPS Facebook video link.",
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
