package com.koy.videodownloader

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.koy.videodownloader.utils.MediaStoreSaver
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class MediaStoreSaverTest {

    @Test
    fun rejectsMissingSourceFile() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val saver = MediaStoreSaver(context)
        val missing = File(context.cacheDir, "does-not-exist.mp4")
        val result = runCatching {
            saver.saveToPublicMedia(
                sourceFile = missing,
                title = "Missing",
                extension = "mp4",
                isAudioOnly = false,
            )
        }
        assertTrue(result.isFailure)
    }

    @Test
    fun rejectsEmptySourceFile() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val saver = MediaStoreSaver(context)
        val empty = File(context.cacheDir, "empty.mp4").apply { writeBytes(ByteArray(0)) }
        val result = runCatching {
            saver.saveToPublicMedia(
                sourceFile = empty,
                title = "Empty",
                extension = "mp4",
                isAudioOnly = false,
            )
        }
        empty.delete()
        assertTrue(result.isFailure)
    }
}
