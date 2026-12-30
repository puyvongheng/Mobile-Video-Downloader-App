package com.koy.videodownloader

import com.koy.videodownloader.utils.YouTubeUrlHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeUrlHelperTest {

    @Test
    fun isYouTubeUrl_identifiesStandardAndShortUrls() {
        assertTrue(YouTubeUrlHelper.isYouTubeUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(YouTubeUrlHelper.isYouTubeUrl("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(YouTubeUrlHelper.isYouTubeUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertFalse(YouTubeUrlHelper.isYouTubeUrl("https://vimeo.com/123456"))
        assertFalse(YouTubeUrlHelper.isYouTubeUrl(""))
        assertFalse(YouTubeUrlHelper.isYouTubeUrl(null))
    }

    @Test
    fun extractVideoId_handlesAllYouTubeFormats() {
        assertEquals("dQw4w9WgXcQ", YouTubeUrlHelper.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlHelper.extractVideoId("https://m.youtube.com/watch?list=PL123&v=dQw4w9WgXcQ&t=12s"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlHelper.extractVideoId("https://youtu.be/dQw4w9WgXcQ?si=abc"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlHelper.extractVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlHelper.extractVideoId("https://www.youtube.com/embed/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlHelper.extractVideoId("https://www.youtube.com/live/dQw4w9WgXcQ?feature=share"))
        assertNull(YouTubeUrlHelper.extractVideoId("https://www.youtube.com/channel/UC123456"))
        assertNull(YouTubeUrlHelper.extractVideoId("https://www.youtube.com/watch?v=short"))
        assertNull(YouTubeUrlHelper.extractVideoId("https://example.com/watch?v=dQw4w9WgXcQ"))
    }

    @Test
    fun buildEmbedUrl_includesAutoplayStartSecondsAndOrigin() {
        assertEquals(
            "https://www.youtube.com/embed/dQw4w9WgXcQ?autoplay=1&playsinline=1&rel=0&modestbranding=1&enablejsapi=1",
            YouTubeUrlHelper.buildEmbedUrl("dQw4w9WgXcQ", startSeconds = 0),
        )
        assertEquals(
            "https://www.youtube.com/embed/dQw4w9WgXcQ?autoplay=1&playsinline=1&rel=0&modestbranding=1&enablejsapi=1&start=95&origin=https%3A%2F%2Fcom.koy.videodownloader",
            YouTubeUrlHelper.buildEmbedUrl(
                "dQw4w9WgXcQ",
                startSeconds = 95,
                origin = "https://com.koy.videodownloader",
            ),
        )
    }

    @Test
    fun buildEmbedHtml_setsStrictReferrerAndIframeAttributes() {
        val html = YouTubeUrlHelper.buildEmbedHtml(
            videoId = "dQw4w9WgXcQ",
            startSeconds = 30,
            origin = "https://com.koy.videodownloader",
        )
        assertTrue(html.contains("<meta name=\"referrer\" content=\"strict-origin-when-cross-origin\" />"))
        assertTrue(html.contains("referrerpolicy=\"strict-origin-when-cross-origin\""))
        assertTrue(html.contains("https://www.youtube.com/embed/dQw4w9WgXcQ"))
        assertTrue(html.contains("start=30"))
        assertTrue(html.contains("origin=https%3A%2F%2Fcom.koy.videodownloader"))
    }

    @Test
    fun optimizeThumbnailUrl_downgradesLargeYouTubeThumbnails() {
        assertEquals(
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg",
            YouTubeUrlHelper.optimizeThumbnailUrl(
                "https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg",
                compact = true,
            ),
        )
        assertEquals(
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
            YouTubeUrlHelper.optimizeThumbnailUrl(
                "https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg?sqp=abc",
                compact = false,
            ),
        )
        assertEquals(
            "https://example.com/poster.jpg",
            YouTubeUrlHelper.optimizeThumbnailUrl("https://example.com/poster.jpg", compact = true),
        )
    }
}
