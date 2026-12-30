package com.koy.videodownloader

import com.koy.videodownloader.domain.model.AnalyzeUrlResponse
import com.koy.videodownloader.utils.FileNameSanitizer
import com.koy.videodownloader.utils.Formatters
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormattersAndSanitizerTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun formatsBytesSpeedEtaAndDuration() {
        assertEquals("0 B", Formatters.formatBytes(0))
        assertEquals("1.5 KB", Formatters.formatBytes(1536))
        assertEquals("2.0 MB", Formatters.formatBytes(2L * 1024 * 1024))
        assertEquals("1.00 GB", Formatters.formatBytes(1024L * 1024 * 1024))
        assertEquals("--", Formatters.formatSpeed(0))
        assertEquals("1.0 MB/s", Formatters.formatSpeed(1024L * 1024))
        assertEquals("1m 5s", Formatters.formatEta(65))
        assertEquals("1h 2m", Formatters.formatEta(3720))
        assertEquals("03:05", Formatters.formatDuration(185))
        assertEquals("1:01:05", Formatters.formatDuration(3665))
    }

    @Test
    fun sanitizesIllegalFilenameCharsAndPreservesExtension() {
        val result = FileNameSanitizer.buildFileName("My: Video* <Test>? / 2026", "MP4")
        assertFalse(result.contains(":"))
        assertFalse(result.contains("*"))
        assertFalse(result.contains("<"))
        assertFalse(result.contains("/"))
        assertTrue(result.endsWith(".mp4"))
        assertEquals("audio/mpeg", FileNameSanitizer.mimeTypeForExtension("mp3", true))
        assertEquals("video/mp4", FileNameSanitizer.mimeTypeForExtension("mp4", false))
    }

    @Test
    fun parsesExtractorJsonPayload() {
        val payload = """
            {
              "success": true,
              "url": "https://example.com/v/1",
              "title": "Sample Video",
              "thumbnailUrl": "https://example.com/t.jpg",
              "durationSeconds": 125,
              "websiteName": "Example",
              "formats": [
                {
                  "id": "video_720",
                  "label": "720p",
                  "quality": "720p",
                  "height": 720,
                  "ext": "mp4",
                  "isAudioOnly": false,
                  "requiresMerge": true,
                  "videoFormatId": "136",
                  "audioFormatId": "140",
                  "fileSizeBytes": 12345678
                }
              ]
            }
        """.trimIndent()
        val parsed = json.decodeFromString<AnalyzeUrlResponse>(payload)
        assertTrue(parsed.success)
        val meta = parsed.toMetadata()
        assertEquals("Sample Video", meta.title)
        assertEquals(1, meta.formats.size)
        assertTrue(meta.formats.first().requiresMerge)
        assertEquals("140", meta.formats.first().audioFormatId)
    }
}
