package com.koy.videodownloader.utils

data class AudioTags(
    val title: String,
    val artist: String,
    val album: String,
)

/**
 * Resolves clean ID3v2.3 title, artist, and album tags from extractor metadata.
 * Never invents fake artists; cleans YouTube "- Topic" suffixes and splits
 * "Artist - Song Title" when no explicit artist field was provided.
 */
object AudioMetadataResolver {

    private val DASH_SPLIT_REGEX = Regex("""\s+[-–—]\s+""")
    private val GENERIC_ARTISTS = setOf("web", "unknown", "generic", "playlist", "youtube")

    fun resolveTags(
        rawTitle: String,
        rawArtist: String,
        rawAlbum: String = "",
        websiteName: String = "",
    ): AudioTags {
        var title = rawTitle.trim().ifBlank { "Untitled Audio" }
        var artist = cleanArtistName(rawArtist)
        val album = rawAlbum.trim()

        val artistLooksMissing = artist.isBlank() ||
            artist.lowercase() in GENERIC_ARTISTS ||
            (websiteName.isNotBlank() && artist.equals(websiteName, ignoreCase = true))

        if (artistLooksMissing) {
            val parts = DASH_SPLIT_REGEX.split(title, limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                artist = cleanArtistName(parts[0])
                title = parts[1].trim()
            }
        }

        return AudioTags(
            title = title,
            artist = artist,
            album = album,
        )
    }

    private fun cleanArtistName(raw: String): String {
        return raw.trim()
            .removeSuffix(" - Topic")
            .removeSuffix(" – Topic")
            .removeSuffix(" — Topic")
            .trim()
    }
}
