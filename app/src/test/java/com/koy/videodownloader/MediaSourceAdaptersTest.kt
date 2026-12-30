package com.koy.videodownloader

import com.koy.videodownloader.domain.model.AccessStatus
import com.koy.videodownloader.domain.model.DetectionMethod
import com.koy.videodownloader.domain.model.DetectionState
import com.koy.videodownloader.domain.model.ImportedMediaFile
import com.koy.videodownloader.domain.model.MediaDetectionInput
import com.koy.videodownloader.domain.model.MediaFormatOption
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.domain.model.PlaylistEntry
import com.koy.videodownloader.domain.model.RedirectInfo
import com.koy.videodownloader.domain.model.VideoMetadata
import com.koy.videodownloader.engine.adapters.BrowserAdapter
import com.koy.videodownloader.engine.adapters.FacebookAdapter
import com.koy.videodownloader.engine.adapters.GenericAdapter
import com.koy.videodownloader.engine.adapters.HongguoAdapter
import com.koy.videodownloader.engine.adapters.MediaDetectionRouter
import com.koy.videodownloader.engine.adapters.MediaInspector
import com.koy.videodownloader.engine.adapters.TelegramAdapter
import com.koy.videodownloader.engine.adapters.TikTokAdapter
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSourceAdaptersTest {

    private class FakeInspector(
        private val onInspect: (String, String?) -> VideoMetadata,
        private val onRedirect: (String) -> RedirectInfo = { RedirectInfo(true, it, "video/mp4", 1024L, 200) },
    ) : MediaInspector {
        override suspend fun inspectMedia(url: String, cookieFilePath: String?): VideoMetadata =
            onInspect(url, cookieFilePath)

        override suspend fun resolveRedirectAndHeaders(url: String): RedirectInfo =
            onRedirect(url)
    }

    private fun sampleMeta(url: String, title: String = "Sample"): VideoMetadata = VideoMetadata(
        url = url,
        title = title,
        canDownload = true,
        accessStatus = AccessStatus.ACCESSIBLE.name,
        formats = listOf(
            MediaFormatOption(id = "video_720", label = "720p", quality = "720p", height = 720, ext = "mp4", videoFormatId = "22"),
        ),
    )

    @Test
    fun facebookAdapterDetectsPublicAndExpiredSessions() = runTest {
        val publicAdapter = FacebookAdapter(FakeInspector({ url, _ -> sampleMeta(url, "FB Reel") }))
        val pubRes = publicAdapter.detect(MediaDetectionInput(url = "https://www.facebook.com/watch/?v=123"))
        assertEquals(DetectionState.VIDEO_FOUND, pubRes.state)
        assertEquals(MediaSourceType.FACEBOOK, pubRes.source)

        val authMeta = VideoMetadata(
            url = "https://fb.watch/abc",
            title = "Private Video",
            canDownload = false,
            accessStatus = AccessStatus.AUTH_REQUIRED.name,
            unavailableTitle = "Login Required",
            unavailableReason = "Auth needed",
        )
        val noCookie = FacebookAdapter(FakeInspector({ _, _ -> authMeta }), cookieFileProvider = { null })
        assertEquals(DetectionState.LOGIN_REQUIRED, noCookie.detect(MediaDetectionInput(url = "https://fb.watch/abc")).state)

        val expiredCookie = FacebookAdapter(FakeInspector({ _, _ -> authMeta }), cookieFileProvider = { "/tmp/fb.txt" })
        assertEquals(DetectionState.SESSION_EXPIRED, expiredCookie.detect(MediaDetectionInput(url = "https://fb.watch/abc")).state)
    }

    @Test
    fun tiktokAdapterResolvesShortLinkRedirect() = runTest {
        var seenUrl = ""
        val inspector = FakeInspector(
            onInspect = { url, _ ->
                seenUrl = url
                sampleMeta(url, "TikTok Clip")
            },
            onRedirect = { RedirectInfo(true, "https://www.tiktok.com/@user/video/999", "text/html", -1, 200) },
        )
        val adapter = TikTokAdapter(inspector)
        assertTrue(adapter.supports(MediaDetectionInput(url = "https://vm.tiktok.com/ZM123/")))
        val res = adapter.detect(MediaDetectionInput(url = "https://vm.tiktok.com/ZM123/"))
        assertEquals(DetectionState.VIDEO_FOUND, res.state)
        assertEquals("https://www.tiktok.com/@user/video/999", seenUrl)
    }

    @Test
    fun telegramAdapterHandlesMultiFileImportsAndPrivateChannels() = runTest {
        val adapter = TelegramAdapter(FakeInspector({ url, _ -> sampleMeta(url) }))
        val multiInput = MediaDetectionInput(
            importedFiles = listOf(
                ImportedMediaFile("content://media/1", "clip1.mp4", "video/mp4", 1000L),
                ImportedMediaFile("content://media/2", "clip2.mp4", "video/mp4", 2000L),
            ),
        )
        val multiRes = adapter.detect(multiInput)
        assertEquals(DetectionState.MULTIPLE_VIDEOS_FOUND, multiRes.state)
        assertEquals(2, multiRes.importedFiles.size)

        val privRes = adapter.detect(MediaDetectionInput(url = "https://t.me/c/12345/67"))
        assertEquals(DetectionState.LOGIN_REQUIRED, privRes.state)
    }

    @Test
    fun browserAdapterEnrichesHlsStreamTypeFromContentType() = runTest {
        val inspector = FakeInspector(
            onInspect = { url, _ -> sampleMeta(url).copy(streamType = "Stream") },
            onRedirect = { RedirectInfo(true, it, "application/vnd.apple.mpegurl", -1, 200) },
        )
        val adapter = BrowserAdapter(inspector)
        val res = adapter.detect(
            MediaDetectionInput(url = "https://cdn.example.com/live/master.m3u8", method = DetectionMethod.BROWSER_MEDIA_URL),
        )
        assertEquals(DetectionState.VIDEO_FOUND, res.state)
        assertEquals("HLS (M3U8)", res.primaryMedia?.streamType)
    }

    @Test
    fun hongguoAdapterReturnsUnsupportedOrDrmWithoutBypassing() = runTest {
        val unsupportedMeta = VideoMetadata(
            url = "https://hongguoduanju.com/drama/42",
            title = "Unsupported",
            canDownload = false,
            accessStatus = AccessStatus.UNSUPPORTED.name,
        )
        val adapter = HongguoAdapter(FakeInspector({ _, _ -> unsupportedMeta }))
        assertTrue(adapter.supports(MediaDetectionInput(url = "https://hongguoduanju.com/drama/42")))
        assertEquals(DetectionState.UNSUPPORTED_SOURCE, adapter.detect(MediaDetectionInput(url = "https://hongguoduanju.com/drama/42")).state)

        val drmMeta = unsupportedMeta.copy(accessStatus = AccessStatus.DRM_PROTECTED.name)
        val drmAdapter = HongguoAdapter(FakeInspector({ _, _ -> drmMeta }))
        assertEquals(DetectionState.DRM_PROTECTED, drmAdapter.detect(MediaDetectionInput(url = "https://hongguoduanju.com/drama/42")).state)
    }

    @Test
    fun genericAdapterDetectsPlaylistAndRejectsUnsafeScheme() = runTest {
        val playlistMeta = sampleMeta("https://example.com/pl").copy(
            isPlaylist = true,
            playlistEntries = listOf(
                PlaylistEntry(1, "1", "Ep 1", "https://example.com/1"),
                PlaylistEntry(2, "2", "Ep 2", "https://example.com/2"),
            ),
        )
        val adapter = GenericAdapter(FakeInspector({ _, _ -> playlistMeta }))
        assertEquals(DetectionState.MULTIPLE_VIDEOS_FOUND, adapter.detect(MediaDetectionInput(url = "https://example.com/pl")).state)
        assertEquals(DetectionState.UNSUPPORTED_SOURCE, adapter.detect(MediaDetectionInput(url = "file:///etc/passwd")).state)
    }

    @Test
    fun routerSelectsExpectedPlatformAdapter() = runTest {
        val inspector = FakeInspector({ url, _ -> sampleMeta(url) })
        val router = MediaDetectionRouter(
            adapters = listOf(
                TelegramAdapter(inspector),
                FacebookAdapter(inspector),
                TikTokAdapter(inspector),
                HongguoAdapter(inspector),
                BrowserAdapter(inspector),
            ),
            genericAdapter = GenericAdapter(inspector),
        )
        assertEquals(MediaSourceType.FACEBOOK, router.identifySource(MediaDetectionInput(url = "https://www.facebook.com/watch?v=1")))
        assertEquals(MediaSourceType.TIKTOK, router.identifySource(MediaDetectionInput(url = "https://vt.tiktok.com/abc")))
        assertEquals(MediaSourceType.TELEGRAM, router.identifySource(MediaDetectionInput(url = "https://t.me/channel/10")))
        assertEquals(MediaSourceType.HONGGUO, router.identifySource(MediaDetectionInput(url = "https://hongguoduanju.com/d/1")))
        assertEquals(MediaSourceType.BROWSER, router.identifySource(MediaDetectionInput(url = "https://cdn.example.com/video.mp4")))
        assertEquals(MediaSourceType.GENERIC, router.identifySource(MediaDetectionInput(url = "https://vimeo.com/12345")))
    }
}
