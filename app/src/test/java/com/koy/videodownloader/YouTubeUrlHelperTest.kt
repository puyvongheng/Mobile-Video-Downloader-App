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
    fun buildEmbedUrl_includesAutoplayAndStartSeconds() {
        assertEquals(
            "https://www.youtube.com/embed/dQw4w9WgXcQ?autoplay=1&playsinline=1&rel=0&modestbranding=1&enablejsapi=1",
            YouTubeUrlHelper.buildEmbedUrl("dQw4w9WgXcQ", startSeconds = 0),
        )
        assertEquals(
            "https://www.youtube.com/embed/dQw4w9WgXcQ?autoplay=1&playsinline=1&rel=0&modestbranding=1&enablejsapi=1&start=95",
            YouTubeUrlHelper.buildEmbedUrl("dQw4w9WgXcQ", startSeconds = 95),
        )
    }
}
