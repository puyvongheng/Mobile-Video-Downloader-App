package com.koy.videodownloader

import com.koy.videodownloader.domain.model.MediaSourceType
import org.junit.Assert.assertEquals
import org.junit.Test

class ForegroundAppMonitorTest {

    @Test
    fun mapsKnownAppPackagesToSourceTypes() {
        assertEquals(MediaSourceType.FACEBOOK, MediaSourceType.fromPackageName("com.facebook.katana"))
        assertEquals(MediaSourceType.TIKTOK, MediaSourceType.fromPackageName("com.zhiliaoapp.musically"))
        assertEquals(MediaSourceType.TELEGRAM, MediaSourceType.fromPackageName("org.telegram.messenger"))
        assertEquals(MediaSourceType.BROWSER, MediaSourceType.fromPackageName("com.android.chrome"))
        assertEquals(MediaSourceType.BROWSER, MediaSourceType.fromPackageName("org.mozilla.firefox"))
        assertEquals(MediaSourceType.HONGGUO, MediaSourceType.fromPackageName("com.phoenix.read.hongguo"))
        assertEquals(MediaSourceType.GENERIC, MediaSourceType.fromPackageName("com.example.notes"))
    }
}
