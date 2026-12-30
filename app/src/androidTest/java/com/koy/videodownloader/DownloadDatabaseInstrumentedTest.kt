package com.koy.videodownloader

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.koy.videodownloader.data.local.DownloadDatabase
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.domain.model.DownloadStatus
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadDatabaseInstrumentedTest {

    private lateinit var db: DownloadDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DownloadDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertsAndReadsDownloadRecord() = runTest {
        val dao = db.downloadDao()
        dao.upsert(
            DownloadEntity(
                taskId = "inst-1",
                url = "https://example.com/v",
                title = "Instrumented Clip",
                status = DownloadStatus.QUEUED,
            ),
        )
        val loaded = dao.getById("inst-1")
        assertEquals("Instrumented Clip", loaded?.title)
        assertEquals(DownloadStatus.QUEUED, loaded?.status)
    }
}
