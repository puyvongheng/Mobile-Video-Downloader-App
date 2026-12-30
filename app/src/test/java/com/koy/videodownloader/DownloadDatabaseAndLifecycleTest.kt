package com.koy.videodownloader

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.koy.videodownloader.data.local.DownloadDatabase
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.data.repository.DownloadRepository
import com.koy.videodownloader.domain.model.DownloadStatus
import com.koy.videodownloader.engine.PythonDownloadCallback
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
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
class DownloadDatabaseAndLifecycleTest {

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
    fun persistsPauseResumeRetryAndCompletionLifecycle() = runTest {
        val entity = DownloadEntity(
            taskId = "t-1",
            url = "https://example.com/watch?v=1",
            title = "Lifecycle Test Video",
            selectedFormatId = "137",
            audioFormatId = "140",
            selectedFormat = "mp4",
            selectedQuality = "1080p",
            requiresMerge = true,
            audioBitrateKbps = 320,
            subtitleLang = "km",
            subtitleLabel = "Khmer (ខ្មែរ)",
            subtitleAuto = false,
            totalBytes = 1000L,
            status = DownloadStatus.QUEUED,
        )
        repository.upsert(entity)
        assertNotNull(repository.findActiveDuplicate("https://example.com/watch?v=1", "137", "mp4", "1080p"))
        assertNull(repository.findActiveDuplicate("https://example.com/watch?v=1", "137", "mp4", "720p"))

        val byUrl = repository.observeByUrl("https://example.com/watch?v=1").first()
        assertEquals(1, byUrl.size)
        assertEquals("km", byUrl.first().subtitleLang)
        assertEquals("Khmer (ខ្មែរ)", byUrl.first().subtitleLabel)

        repository.updateStatus("t-1", DownloadStatus.DOWNLOADING)
        repository.updateProgress("t-1", 45f, 450L, 1000L, 200L, 3)
        var current = repository.getById("t-1")!!
        assertEquals(DownloadStatus.DOWNLOADING, current.status)
        assertEquals(450L, current.downloadedBytes)

        repository.markPaused("t-1", 500L, 1000L, resumable = true)
        current = repository.getById("t-1")!!
        assertEquals(DownloadStatus.PAUSED, current.status)
        assertTrue(current.status.canResume)

        repository.markFailed("t-1", "Network timeout", resumable = true)
        current = repository.getById("t-1")!!
        assertEquals(DownloadStatus.FAILED, current.status)
        assertTrue(current.status.canRetry)

        repository.prepareRetry("t-1")
        current = repository.getById("t-1")!!
        assertEquals(DownloadStatus.QUEUED, current.status)
        assertEquals(1, current.retryCount)
        assertNull(current.errorMessage)

        repository.markCompleted(
            taskId = "t-1",
            filePath = "Movies/KoyDownloader/Lifecycle Test Video.mp4",
            contentUri = "content://media/external/video/media/99",
            mimeType = "video/mp4",
            finalSize = 1000L,
        )
        current = repository.getById("t-1")!!
        assertEquals(DownloadStatus.COMPLETED, current.status)
        assertEquals(100f, current.progress, 0.01f)
        assertNotNull(current.completedAt)
    }

    @Test
    fun clearHistoryPreservesActiveTasks() = runTest {
        repository.upsert(
            DownloadEntity(
                taskId = "done-1",
                url = "https://example.com/1",
                title = "Done",
                status = DownloadStatus.COMPLETED,
            ),
        )
        repository.upsert(
            DownloadEntity(
                taskId = "active-1",
                url = "https://example.com/2",
                title = "Active",
                status = DownloadStatus.DOWNLOADING,
            ),
        )
        repository.clearHistory()
        val remaining = repository.observeAll().first()
        assertEquals(1, remaining.size)
        assertEquals("active-1", remaining.first().taskId)
    }

    @Test
    fun pythonDownloadCallbackUsesPlainJvmContract() {
        val events = mutableListOf<String>()
        val cb = object : PythonDownloadCallback {
            override fun onProgress(taskId: String, percent: Double, downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long, etaSeconds: Int) {
                events.add("progress:$percent")
            }

            override fun onStreamsReady(taskId: String, videoPath: String, audioPath: String, outputExt: String, isAudioOnly: Boolean, requiresMerge: Boolean, durationSeconds: Int, title: String, subtitlePath: String) {
                events.add("ready:$outputExt:$subtitlePath")
            }

            override fun onPaused(taskId: String, downloadedBytes: Long, totalBytes: Long, resumable: Boolean) {
                events.add("paused:$downloadedBytes")
            }

            override fun onCancelled(taskId: String) {
                events.add("cancelled")
            }

            override fun onError(taskId: String, errorMessage: String, resumable: Boolean) {
                events.add("error:$errorMessage")
            }
        }
        cb.onProgress("id", 25.0, 250L, 1000L, 50L, 15)
        cb.onPaused("id", 250L, 1000L, true)
        cb.onStreamsReady("id", "/tmp/v.mp4", "/tmp/a.m4a", "mp4", false, true, 120, "Title", "/tmp/subtitle.srt")
        cb.onCancelled("id")
        cb.onError("id", "boom", false)
        assertEquals(5, events.size)
    }
}
