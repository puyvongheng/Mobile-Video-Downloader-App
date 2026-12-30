package com.koy.videodownloader

import com.koy.videodownloader.engine.FFmpegProcessor
import com.koy.videodownloader.utils.AudioMetadataResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioMetadataAndMp3TagsTest {

    @Test
    fun splitsArtistFromTitleWhenArtistMissingOrGeneric() {
        val tags = AudioMetadataResolver.resolveTags(
            rawTitle = "M-Fatt - Leave (Official Video)",
            rawArtist = "Web",
            rawAlbum = "",
            websiteName = "Web",
        )
        assertEquals("M-Fatt", tags.artist)
        assertEquals("Leave (Official Video)", tags.title)
    }

    @Test
    fun cleansYouTubeTopicSuffixAndPreservesExplicitTags() {
        val tags = AudioMetadataResolver.resolveTags(
            rawTitle = "Sunset Drive",
            rawArtist = "LONG WAY - Topic",
            rawAlbum = "Khmer Sweet Song",
            websiteName = "Youtube",
        )
        assertEquals("LONG WAY", tags.artist)
        assertEquals("Sunset Drive", tags.title)
        assertEquals("Khmer Sweet Song", tags.album)
    }

    @Test
    fun buildsMp3ArgsWithEmbeddedCoverArtAndId3v23Tags() {
        val args = FFmpegProcessor.buildMp3Args(
            inputPath = "/tmp/media.m4a",
            outputPath = "/tmp/output.mp3",
            bitrateKbps = 320,
            title = "Leave",
            artist = "M-Fatt",
            album = "Khmer Hits",
            coverImagePath = "/tmp/cover.jpg",
            copyAudioIfMp3 = false,
        ).toList()

        assertTrue(args.contains("-i") && args.contains("/tmp/cover.jpg"))
        assertTrue(args.contains("mjpeg"))
        assertTrue(args.contains("attached_pic"))
        assertTrue(args.contains("-id3v2_version") && args.contains("3"))
        assertTrue(args.contains("-write_id3v1") && args.contains("1"))
        assertTrue(args.contains("title=Leave"))
        assertTrue(args.contains("artist=M-Fatt"))
        assertTrue(args.contains("album=Khmer Hits"))
        assertTrue(args.contains("comment=Cover (front)"))
        assertTrue(args.contains("libmp3lame"))
    }

    @Test
    fun buildsFallbackArgsWithoutCoverArt() {
        val args = FFmpegProcessor.buildMp3Args(
            inputPath = "/tmp/media.mp3",
            outputPath = "/tmp/output.mp3",
            bitrateKbps = 192,
            title = "Leave",
            artist = "M-Fatt",
            coverImagePath = null,
            copyAudioIfMp3 = true,
        ).toList()

        assertFalse(args.contains("attached_pic"))
        assertTrue(args.contains("-vn"))
        assertTrue(args.contains("copy"))
        assertTrue(args.contains("title=Leave"))
        assertTrue(args.contains("artist=M-Fatt"))
    }
}
