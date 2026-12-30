package com.koy.videodownloader

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.koy.videodownloader.data.local.DownloadDatabase
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.data.repository.DownloadRepository
import com.koy.videodownloader.domain.model.DownloadStatus
import com.koy.videodownloader.domain.model.MediaFormatOption
import com.koy.videodownloader.engine.DownloadCoordinator
import com.koy.videodownloader.engine.PlaylistFormatSelector
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PlaylistQueueAndSelectionTest {

    private lateinit var db: DownloadDatabase
    private lateinit var repository: DownloadRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DownloadDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DownloadRepository(db.downloadDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun selectorPicksExactOrHighestLowerRealQualityWithoutInventing() {
        val formats = listOf(
            MediaFormatOption(id = "best_video", label = "Best Available", quality = "Best Available", height = 720, ext = "mp4"),
            MediaFormatOption(id = "video_720", label = "720p", quality = "720p", height = 720, ext = "mp4"),
            MediaFormatOption(id = "video_480", label = "480p", quality = "480p", height = 480, ext = "mp4"),
            MediaFormatOption(id = "audio_mp3_320", label = "MP3 320 kbps", quality = "MP3 320 kbps", ext = "mp3", isAudioOnly = true, targetBitrateKbps = 320),
            MediaFormatOption(id = "audio_mp3_128", label = "MP3 128 kbps", quality = "MP3 128 kbps", ext = "mp3", isAudioOnly = true, targetBitrateKbps = 128),
            MediaFormatOption(id = "audio_best", label = "Best Available Audio", quality = "Best Audio (M4A)", ext = "m4a", isAudioOnly = true),
        )

        // Exact video match
        assertEquals("video_480", PlaylistFormatSelector.resolveFormat(formats, "480p", false)?.id)
        // Asked for 1080p when max real is 720p -> picks 720p real format
        assertEquals("video_720", PlaylistFormatSelector.resolveFormat(formats, "1080p", false)?.id)
        // Audio exact bitrate match
        assertEquals("audio_mp3_320", PlaylistFormatSelector.resolveFormat(formats, "MP3 320 kbps", true)?.id)
        // Audio missing tier falls back to real audio_best
        assertEquals("audio_best", PlaylistFormatSelector.resolveFormat(formats, "MP3 192 kbps", true)?.id)
        // Empty list returns null
        assertNull(PlaylistFormatSelector.resolveFormat(emptyList(), "720p", false))
    }

    @Test
    fun roomPersistsAutoResolvePlaylistItemsAndPreventsDuplicates() = runTest {
        val e1 = DownloadEntity(
            taskId = "pl-1",
            url = "https://example.com/v1",
            title = "Episode 1",
            selectedFormat = "mp4",
            selectedQuality = "720p",
            selectedFormatId = DownloadCoordinator.AUTO_RESOLVE_FORMAT_ID,
            status = DownloadStatus.QUEUED,
        )
        repository.upsert(e1)

        val dup = repository.findActiveDuplicate(
            url = "https://example.com/v1",
            formatId = DownloadCoordinator.AUTO_RESOLVE_FORMAT_ID,
            ext = "mp4",
            quality = "720p",
        )
        assertNotNull(dup)

        val all = repository.observeAll().first()
        assertEquals(1, all.size)
        assertEquals(DownloadCoordinator.AUTO_RESOLVE_FORMAT_ID, all.first().selectedFormatId)
    }
}
