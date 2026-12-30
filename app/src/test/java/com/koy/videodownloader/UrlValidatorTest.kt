package com.koy.videodownloader

import com.koy.videodownloader.utils.UrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlValidatorTest {

    @Test
    fun acceptsValidHttpAndHttpsUrls() {
        assertTrue(UrlValidator.isValid("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(UrlValidator.isValid("http://example.com/media/sample.mp4"))
        assertNull(UrlValidator.validateWithReason("https://vimeo.com/123456"))
    }

    @Test
    fun rejectsUnsafeOrMalformedUrls() {
        assertFalse(UrlValidator.isValid(""))
        assertFalse(UrlValidator.isValid("file:///sdcard/video.mp4"))
        assertFalse(UrlValidator.isValid("javascript:alert(1)"))
        assertFalse(UrlValidator.isValid("not-a-url"))
        assertNotNull(UrlValidator.validateWithReason("ftp://example.com/file.mp4"))
    }

    @Test
    fun extractsFirstUrlFromSharedText() {
        val shared = "Check this clip! https://example.org/video/42, really cool."
        assertEquals("https://example.org/video/42", UrlValidator.extractFirstUrl(shared))
    }

    @Test
    fun stripsAttachedChineseShareTextWithoutSpaces() {
        val hongguoShare = "https://novelquickapp.com/s/uwzpEXk0oFQ/复制本条消息后，打开「红果短剧App」后免费看全集~"
        assertEquals("https://novelquickapp.com/s/uwzpEXk0oFQ/", UrlValidator.extractFirstUrl(hongguoShare))
    }

    @Test
    fun returnsNullWhenNoUrlInText() {
        assertNull(UrlValidator.extractFirstUrl("just plain text without links"))
    }
}
