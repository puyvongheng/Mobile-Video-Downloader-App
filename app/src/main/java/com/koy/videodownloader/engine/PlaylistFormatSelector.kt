package com.koy.videodownloader.engine

import com.koy.videodownloader.domain.model.MediaFormatOption

object PlaylistFormatSelector {

    val VIDEO_QUALITY_CHOICES = listOf(
        "Best Available",
        "4K (2160p)",
        "1440p",
        "1080p",
        "720p",
        "480p",
        "360p",
    )

    val AUDIO_QUALITY_CHOICES = listOf(
        "MP3 320 kbps",
        "MP3 192 kbps",
        "MP3 128 kbps",
        "Best Available Audio",
    )

    /**
     * Picks the best real extracted format matching preferredQuality and mode.
     * Never fabricates an unavailable quality or codec.
     */
    fun resolveFormat(
        formats: List<MediaFormatOption>,
        preferredQuality: String,
        isAudioOnly: Boolean,
    ): MediaFormatOption? {
        if (formats.isEmpty()) return null
        val pool = formats.filter { it.isAudioOnly == isAudioOnly }
        if (pool.isEmpty()) return formats.firstOrNull()

        if (isAudioOnly) {
            return pool.firstOrNull {
                it.label.equals(preferredQuality, ignoreCase = true) ||
                    it.quality.equals(preferredQuality, ignoreCase = true)
            } ?: pool.firstOrNull { it.id == "audio_best" }
                ?: pool.first()
        }

        // Exact label/quality match first.
        pool.firstOrNull {
            it.label.equals(preferredQuality, ignoreCase = true) ||
                it.quality.equals(preferredQuality, ignoreCase = true)
        }?.let { return it }

        // If user asked for a specific height (e.g., 1080p), pick highest real height <= target.
        val targetHeight = parseTargetHeight(preferredQuality)
        if (targetHeight != null) {
            val candidates = pool.filter { it.height != null && it.height <= targetHeight }
            candidates
                .filterNot { it.id == "best_video" }
                .maxByOrNull { it.height ?: 0 }
                ?.let { return it }
            candidates
                .maxByOrNull { it.height ?: 0 }
                ?.let { return it }
        }

        // Fallback to Best Available or first real format.
        return pool.firstOrNull { it.id == "best_video" }
            ?: pool.maxByOrNull { it.height ?: 0 }
            ?: pool.first()
    }

    private fun parseTargetHeight(quality: String): Int? {
        val low = quality.lowercase()
        return when {
            "2160" in low || "4k" in low -> 2160
            "1440" in low -> 1440
            "1080" in low -> 1080
            "720" in low -> 720
            "480" in low -> 480
            "360" in low -> 360
            else -> Regex("""(\d{3,4})p""").find(low)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }
    }
}
