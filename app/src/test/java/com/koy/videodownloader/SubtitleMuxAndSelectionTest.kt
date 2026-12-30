package com.koy.videodownloader

import com.koy.videodownloader.domain.model.AnalyzeUrlResponse
import com.koy.videodownloader.engine.FFmpegProcessor
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleMuxAndSelectionTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parsesSubtitlesFromAnalyzeUrlResponseJson() {
        val raw = """
            {
              "success": true,
              "url": "https://example.com/watch?v=1",
              "title": "Demo",
              "canDownload": true,
              "accessStatus": "ACCESSIBLE",
              "subtitles": [
                {"code": "km", "label": "Khmer (ខ្មែរ)", "isAuto": false, "ext": "srt"},
                {"code": "zh-Hans", "label": "Chinese Simplified (中文)", "isAuto": true, "ext": "vtt"},
                {"code": "en", "label": "English", "isAuto": false, "ext": "vtt"}
              ]
            }
        """.trimIndent()
        val meta = json.decodeFromString<AnalyzeUrlResponse>(raw).toMetadata()
        assertEquals(3, meta.subtitles.size)
        assertEquals("km", meta.subtitles[0].code)
        assertFalse(meta.subtitles[0].isAuto)
        assertEquals("zh-Hans", meta.subtitles[1].code)
        assertTrue(meta.subtitles[1].isAuto)
        assertEquals("en", meta.subtitles[2].code)
    }

    @Test
    fun mapsIso639LanguageCodesCorrectly() {
        assertEquals("khm", FFmpegProcessor.iso639LanguageCode("km"))
        assertEquals("khm", FFmpegProcessor.iso639LanguageCode("km-KH"))
        assertEquals("zho", FFmpegProcessor.iso639LanguageCode("zh-Hans"))
        assertEquals("zho", FFmpegProcessor.iso639LanguageCode("zh-TW"))
        assertEquals("eng", FFmpegProcessor.iso639LanguageCode("en-US"))
        assertEquals("tha", FFmpegProcessor.iso639LanguageCode("th"))
        assertEquals("und", FFmpegProcessor.iso639LanguageCode("zz-unknown"))
    }

    @Test
    fun buildsSubtitleMuxArgsForMp4MkvAndWebmWithoutShortest() {
        val mp4Args = FFmpegProcessor.buildVideoSubtitleMuxArgs(
            videoPath = "/tmp/v.mp4",
            audioPath = "/tmp/a.m4a",
            subtitlePath = "/tmp/sub.srt",
            outputPath = "/tmp/out.mp4",
            subtitleIso3 = "khm",
            subtitleTitle = "Khmer (ខ្មែរ)",
        ).toList()
        assertTrue(mp4Args.contains("mov_text"))
        assertTrue(mp4Args.contains("language=khm"))
        assertTrue(mp4Args.contains("title=Khmer (ខ្មែរ)"))
        assertTrue(mp4Args.contains("+faststart"))
        assertTrue(mp4Args.contains("2:s:0"))
        assertFalse(mp4Args.contains("-shortest"))

        val mkvArgs = FFmpegProcessor.buildVideoSubtitleMuxArgs(
            videoPath = "/tmp/v.mkv",
            audioPath = null,
            subtitlePath = "/tmp/sub.srt",
            outputPath = "/tmp/out.mkv",
            subtitleIso3 = "zho",
        ).toList()
        assertTrue(mkvArgs.contains("srt"))
        assertTrue(mkvArgs.contains("language=zho"))
        assertTrue(mkvArgs.contains("0:a?"))
        assertTrue(mkvArgs.contains("1:s:0"))
        assertFalse(mkvArgs.contains("-shortest"))

        val webmArgs = FFmpegProcessor.buildVideoSubtitleMuxArgs(
            videoPath = "/tmp/v.webm",
            audioPath = null,
            subtitlePath = "/tmp/sub.vtt",
            outputPath = "/tmp/out.webm",
            subtitleIso3 = "eng",
        ).toList()
        assertTrue(webmArgs.contains("webvtt"))
        assertTrue(webmArgs.contains("language=eng"))
        assertFalse(webmArgs.contains("-shortest"))
    }
}
