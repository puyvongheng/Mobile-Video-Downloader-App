package com.koy.videodownloader

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.security.EncryptedCookieStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EncryptedCookieStoreTest {

    private lateinit var store: EncryptedCookieStore

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        store = EncryptedCookieStore(context)
        store.clearAll()
    }

    @After
    fun tearDown() {
        store.clearAll()
    }

    @Test
    fun encryptsPersistsScopesByDomainAndDeletes() {
        val futureEpoch = (System.currentTimeMillis() / 1000L) + 86_400L
        val sampleNetscape = """
            # Netscape HTTP Cookie File
            .facebook.com	TRUE	/	TRUE	$futureEpoch	c_user	123456
            .evil.com	TRUE	/	TRUE	$futureEpoch	steal	nope
        """.trimIndent()

        val saved = store.saveCookies(MediaSourceType.FACEBOOK, sampleNetscape).getOrThrow()
        assertEquals(2, saved.cookieCount)
        assertFalse(saved.hasExpiredEntries)

        // Never exports Facebook cookies to unrelated domain.
        assertNull(store.exportDomainScopedTempFile(MediaSourceType.FACEBOOK, "https://example.org/video"))
        assertNull(store.exportDomainScopedTempFile(MediaSourceType.FACEBOOK, "https://evil.com/video"))

        // Exports ONLY matching facebook.com cookies to facebook.com URLs.
        val exported = store.exportDomainScopedTempFile(MediaSourceType.FACEBOOK, "https://www.facebook.com/watch/?v=1")
        assertNotNull(exported)
        val content = exported!!.readText()
        assertTrue(content.contains(".facebook.com"))
        assertFalse(content.contains("evil.com"))

        store.purgeTempFiles()
        assertFalse(exported.exists())

        store.deleteCookies(MediaSourceType.FACEBOOK)
        assertNull(store.getSessionInfo(MediaSourceType.FACEBOOK))
    }

    @Test
    fun detectsExpiredCookieSessions() {
        val pastEpoch = 1_600_000_000L
        val expired = ".tiktok.com\tTRUE\t/\tTRUE\t$pastEpoch\tsessionid\tabc"
        val info = store.saveCookies(MediaSourceType.TIKTOK, expired).getOrThrow()
        assertTrue(info.hasExpiredEntries)
    }
}
