package com.koy.videodownloader

import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.domain.model.AppSettings
import com.koy.videodownloader.domain.model.ChannelPageResponse
import com.koy.videodownloader.domain.model.CommentsResponse
import com.koy.videodownloader.domain.model.DownloadStatus
import com.koy.videodownloader.domain.model.MediaFormatOption
import com.koy.videodownloader.domain.model.StreamQualityPreference
import com.koy.videodownloader.domain.model.VideoMetadata
import com.koy.videodownloader.domain.model.YouTubeFeedResponse
import com.koy.videodownloader.engine.KoyPlayerController
import com.koy.videodownloader.ui.manager.DownloadFilter
import com.koy.videodownloader.ui.manager.DownloadManagerViewModel
import com.koy.videodownloader.ui.manager.DownloadSort
import com.koy.videodownloader.utils.BrowserCookieSync
import com.koy.videodownloader.utils.Formatters
import com.koy.videodownloader.utils.LocalDownloadsScanner
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedThreadsAndFeedModelsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun formatsViewsAndSpeedLimitPresets() {
        assertEquals("", Formatters.formatViews(0L))
        assertEquals("950 views", Formatters.formatViews(950L))
        assertEquals("12.5K views", Formatters.formatViews(12_500L))
        assertEquals("1.9M views", Formatters.formatViews(1_900_000L))

        assertEquals("Unlimited", Formatters.formatSpeedLimitKbps(0))
        assertEquals("512 KB/s", Formatters.formatSpeedLimitKbps(512))
        assertEquals("2 MB/s", Formatters.formatSpeedLimitKbps(2048))
        assertTrue(AppSettings.SPEED_LIMIT_OPTIONS.any { it.first == 0 && it.second == "Unlimited" })
        assertEquals(4, AppSettings().downloadThreads)
    }

    @Test
    fun parsesYouTubeFeedAndChannelJson() {
        val feedJson = """
            {
              "success": true,
              "category": "Khmer Music",
              "items": [
                {
                  "id": "abc12345678",
                  "title": "Test Song",
                  "url": "https://www.youtube.com/watch?v=abc12345678",
                  "thumbnailUrl": "https://i.ytimg.com/vi/abc12345678/hqdefault.jpg",
                  "channelName": "Artist",
                  "channelUrl": "https://www.youtube.com/@artist",
                  "viewCount": 120000,
                  "durationSeconds": 200
                }
              ]
            }
        """.trimIndent()
        val feed = json.decodeFromString<YouTubeFeedResponse>(feedJson)
        assertTrue(feed.success)
        assertEquals(1, feed.items.size)
        assertEquals("Artist", feed.items[0].channelName)

        val channelJson = """
            {
              "success": true,
              "channelName": "Demo Channel",
              "channelUrl": "https://www.youtube.com/@demo",
              "items": []
            }
        """.trimIndent()
        val ch = json.decodeFromString<ChannelPageResponse>(channelJson)
        assertTrue(ch.success)
        assertEquals("Demo Channel", ch.channelName)
    }

    @Test
    fun unifiedDownloadsFilterAndSortMergesHistoryAndActive() {
        val items = listOf(
            DownloadEntity(taskId = "1", url = "https://a", title = "Zebra", status = DownloadStatus.COMPLETED, totalBytes = 500, createdAt = 100),
            DownloadEntity(taskId = "2", url = "https://b", title = "Alpha", status = DownloadStatus.DOWNLOADING, totalBytes = 1000, createdAt = 50, subtitleLang = "km"),
            DownloadEntity(taskId = "3", url = "https://c", title = "Beta", status = DownloadStatus.FAILED, totalBytes = 200, createdAt = 200),
        )

        val allNewest = DownloadManagerViewModel.filterAndSort(items, "", DownloadFilter.ALL, DownloadSort.NEWEST)
        assertEquals(listOf("2", "3", "1"), allNewest.map { it.taskId }) // active pinned first

        val completedOnly = DownloadManagerViewModel.filterAndSort(items, "", DownloadFilter.COMPLETED, DownloadSort.NEWEST)
        assertEquals(listOf("1"), completedOnly.map { it.taskId })

        val failedOnly = DownloadManagerViewModel.filterAndSort(items, "", DownloadFilter.FAILED, DownloadSort.NEWEST)
        assertEquals(listOf("3"), failedOnly.map { it.taskId })

        val byCcQuery = DownloadManagerViewModel.filterAndSort(items, "km", DownloadFilter.ALL, DownloadSort.NEWEST)
        assertEquals(listOf("2"), byCcQuery.map { it.taskId })
    }

    @Test
    fun selectsStreamQualityForDataSaverAndWifiPreferences() {
        val meta = VideoMetadata(
            url = "https://www.youtube.com/watch?v=1",
            title = "Demo",
            formats = listOf(
                MediaFormatOption(id = "v144", label = "144p", quality = "144p", height = 144, ext = "mp4", streamUrl = "https://cdn/144.mp4"),
                MediaFormatOption(id = "v240", label = "240p", quality = "240p", height = 240, ext = "mp4", streamUrl = "https://cdn/240.mp4"),
                MediaFormatOption(id = "v360", label = "360p", quality = "360p", height = 360, ext = "mp4", streamUrl = "https://cdn/360.mp4"),
                MediaFormatOption(id = "v720", label = "720p", quality = "720p", height = 720, ext = "mp4", streamUrl = "https://cdn/720.mp4"),
                MediaFormatOption(id = "v1080", label = "1080p", quality = "1080p", height = 1080, ext = "mp4", streamUrl = "https://cdn/1080.mp4"),
            ),
        )
        assertEquals("144p", KoyPlayerController.selectStreamForPreference(meta, StreamQualityPreference.ULTRA_SAVER_144P, isOnWifi = true).second)
        assertEquals("240p", KoyPlayerController.selectStreamForPreference(meta, StreamQualityPreference.SAVER_240P, isOnWifi = true).second)
        assertEquals("360p", KoyPlayerController.selectStreamForPreference(meta, StreamQualityPreference.DATA_SAVER_360P, isOnWifi = true).second)
        assertEquals("360p", KoyPlayerController.selectStreamForPreference(meta, StreamQualityPreference.AUTO, isOnWifi = false).second)
        assertEquals("720p", KoyPlayerController.selectStreamForPreference(meta, StreamQualityPreference.AUTO, isOnWifi = true).second)
        assertEquals("1080p", KoyPlayerController.selectStreamForPreference(meta, StreamQualityPreference.FULL_HD_1080P, isOnWifi = true).second)
    }

    @Test
    fun parsesCommentsFormatsCountsAndConvertsBrowserCookies() {
        val rawComments = """
            {
              "success": true,
              "totalCount": 1400,
              "comments": [
                {"id": "c1", "author": "@khmerdev", "text": "Great!", "likeCount": 42, "timeText": "1d ago"}
              ]
            }
        """.trimIndent()
        val parsed = json.decodeFromString<CommentsResponse>(rawComments)
        assertTrue(parsed.success)
        assertEquals(1400L, parsed.totalCount)
        assertEquals("@khmerdev", parsed.comments.first().author)

        assertEquals("20.3K", Formatters.formatCount(20_300L))
        assertEquals("~1 MB/min", Formatters.estimateDataRateLabel(144))
        assertEquals("~2 MB/min", Formatters.estimateDataRateLabel(240))
        assertEquals("~4 MB/min", Formatters.estimateDataRateLabel(360))
        assertEquals("~15 MB/min", Formatters.estimateDataRateLabel(720))

        val netscape = BrowserCookieSync.convertHeaderToNetscape("SID=abc; SAPISID=xyz", "youtube.com", 2_000_000_000L)
        val lines = netscape.lines().filter { it.isNotBlank() }
        assertEquals(2, lines.size)
        assertEquals(7, lines[0].split('\t').size)
        assertTrue(lines[0].startsWith(".youtube.com\t"))
    }

    @Test
    fun buildsRestoredDownloadEntityFromMediaStoreRow() {
        val restored = LocalDownloadsScanner.buildRestoredEntity(
            mediaStoreId = 42L,
            displayName = "My Old Video.mp4",
            contentUri = "content://media/external/video/media/42",
            relativeOrFullPath = "Movies/KoyDownloader/",
            mimeType = "video/mp4",
            sizeBytes = 12_345_678L,
            durationMs = 125_000L,
            dateAddedSec = 1_700_000_000L,
            isAudioOnly = false,
        )
        assertEquals("restored_video_42", restored.taskId)
        assertEquals("My Old Video", restored.title)
        assertEquals("mp4", restored.selectedFormat)
        assertEquals("Movies/KoyDownloader/My Old Video.mp4", restored.filePath)
        assertEquals(125, restored.durationSeconds)
        assertEquals(DownloadStatus.COMPLETED, restored.status)
        assertEquals(100f, restored.progress, 0.01f)
    }
}
