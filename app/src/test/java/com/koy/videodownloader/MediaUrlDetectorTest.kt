package com.koy.videodownloader

import com.koy.videodownloader.utils.DetectedUrlKind
import com.koy.videodownloader.utils.MediaUrlDetector
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaUrlDetectorTest {

    @Test
    fun classifiesDirectAndStreamingUrls() {
        assertEquals(DetectedUrlKind.DIRECT_MP4, MediaUrlDetector.classifyUrl("https://cdn.example.com/movie.mp4"))
        assertEquals(DetectedUrlKind.DIRECT_WEBM, MediaUrlDetector.classifyUrl("https://cdn.example.com/clip.webm?token=1"))
        assertEquals(DetectedUrlKind.HLS_M3U8, MediaUrlDetector.classifyUrl("https://stream.example.com/live/master.m3u8"))
        assertEquals(DetectedUrlKind.DASH_MPD, MediaUrlDetector.classifyUrl("https://stream.example.com/video/manifest.mpd"))
        assertEquals(DetectedUrlKind.PLAYLIST, MediaUrlDetector.classifyUrl("https://www.youtube.com/playlist?list=PL123"))
        assertEquals(DetectedUrlKind.WEB_VIDEO, MediaUrlDetector.classifyUrl("https://vimeo.com/76979871"))
        assertEquals(DetectedUrlKind.INVALID, MediaUrlDetector.classifyUrl("file:///sdcard/a.mp4"))
        assertEquals(DetectedUrlKind.INVALID, MediaUrlDetector.classifyUrl("not a url"))
    }

    @Test
    fun returnsReadableLabels() {
        assertEquals("HLS (M3U8)", MediaUrlDetector.friendlyLabel(DetectedUrlKind.HLS_M3U8))
        assertEquals("DASH (MPD)", MediaUrlDetector.friendlyLabel(DetectedUrlKind.DASH_MPD))
        assertEquals("Playlist", MediaUrlDetector.friendlyLabel(DetectedUrlKind.PLAYLIST))
    }
}
