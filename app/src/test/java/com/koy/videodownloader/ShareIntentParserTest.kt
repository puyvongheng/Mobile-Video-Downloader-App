package com.koy.videodownloader

import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import com.koy.videodownloader.utils.ShareIntentParser
import com.koy.videodownloader.utils.ShareIntentResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ShareIntentParserTest {

    @Test
    fun parsesActionSendExtraTextAndNormalizesHost() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Watch this awesome clip: HTTPS://WWW.YouTube.COM/watch?v=abc123!")
        }
        val result = ShareIntentParser.parse(intent)
        assertTrue(result is ShareIntentResult.ValidUrl)
        val valid = result as ShareIntentResult.ValidUrl
        assertEquals("https://www.youtube.com/watch?v=abc123", valid.normalizedUrl)
    }

    @Test
    fun parsesActionSendFallbackClipDataAndSubject() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            clipData = ClipData.newPlainText("url", "https://vimeo.com/76979871")
        }
        val result = ShareIntentParser.parse(intent)
        assertTrue(result is ShareIntentResult.ValidUrl)
        assertEquals("https://vimeo.com/76979871", (result as ShareIntentResult.ValidUrl).normalizedUrl)
    }

    @Test
    fun parsesActionViewDataUri() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse("https://youtu.be/dQw4w9WgXcQ")
        }
        val result = ShareIntentParser.parse(intent)
        assertTrue(result is ShareIntentResult.ValidUrl)
        assertEquals("https://youtu.be/dQw4w9WgXcQ", (result as ShareIntentResult.ValidUrl).normalizedUrl)
    }

    @Test
    fun handlesMissingOrInvalidSharedUrlsGracefully() {
        val emptySend = Intent(Intent.ACTION_SEND).apply { type = "text/plain" }
        assertTrue(ShareIntentParser.parse(emptySend) is ShareIntentResult.InvalidUrl)

        val plainTextSend = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "no link here at all")
        }
        assertTrue(ShareIntentParser.parse(plainTextSend) is ShareIntentResult.InvalidUrl)

        val badSchemeView = Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse("file:///sdcard/secret.mp4")
        }
        assertTrue(ShareIntentParser.parse(badSchemeView) is ShareIntentResult.InvalidUrl)
    }

    @Test
    fun returnsNoneForLauncherIntent() {
        val launcher = Intent(Intent.ACTION_MAIN)
        assertEquals(ShareIntentResult.None, ShareIntentParser.parse(launcher))
        assertEquals(ShareIntentResult.None, ShareIntentParser.parse(null))
    }
}
