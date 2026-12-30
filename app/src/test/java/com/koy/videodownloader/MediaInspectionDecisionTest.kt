package com.koy.videodownloader

import com.koy.videodownloader.domain.model.AccessStatus
import com.koy.videodownloader.domain.model.AnalyzeUrlResponse
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaInspectionDecisionTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parsesYesBranchWithFormats() {
        val raw = """
            {
              "success": true,
              "url": "https://example.com/v/1",
              "title": "Accessible Clip",
              "mediaDetected": true,
              "authChecked": true,
              "formatsChecked": true,
              "canDownload": true,
              "accessStatus": "ACCESSIBLE",
              "formats": [
                {"id": "video_720", "label": "720p", "quality": "720p", "height": 720, "ext": "mp4", "videoFormatId": "22"}
              ]
            }
        """.trimIndent()
        val meta = json.decodeFromString<AnalyzeUrlResponse>(raw).toMetadata()
        assertTrue(meta.mediaDetected)
        assertTrue(meta.authChecked)
        assertTrue(meta.formatsChecked)
        assertTrue(meta.canDownload)
        assertEquals(AccessStatus.ACCESSIBLE, meta.parsedAccessStatus)
        assertEquals(1, meta.formats.size)
    }

    @Test
    fun parsesNoBranchForDrmAndAuthRestrictions() {
        val drmRaw = """
            {
              "success": true,
              "url": "https://example.com/drm",
              "title": "Protected Movie",
              "mediaDetected": true,
              "authChecked": true,
              "formatsChecked": true,
              "canDownload": false,
              "accessStatus": "DRM_PROTECTED",
              "unavailableTitle": "DRM Protected",
              "unavailableReason": "This media uses DRM copy protection and cannot be downloaded.",
              "formats": []
            }
        """.trimIndent()
        val drmMeta = json.decodeFromString<AnalyzeUrlResponse>(drmRaw).toMetadata()
        assertTrue(drmMeta.mediaDetected)
        assertFalse(drmMeta.canDownload)
        assertEquals(AccessStatus.DRM_PROTECTED, drmMeta.parsedAccessStatus)
        assertEquals("DRM Protected", drmMeta.unavailableTitle)
        assertTrue(drmMeta.formats.isEmpty())

        val authRaw = """
            {
              "success": false,
              "url": "https://example.com/private",
              "mediaDetected": true,
              "authChecked": true,
              "formatsChecked": false,
              "canDownload": false,
              "accessStatus": "AUTH_REQUIRED",
              "unavailableTitle": "Authentication Required",
              "unavailableReason": "Sign in required.",
              "formats": []
            }
        """.trimIndent()
        val authMeta = json.decodeFromString<AnalyzeUrlResponse>(authRaw).toMetadata()
        assertFalse(authMeta.canDownload)
        assertEquals(AccessStatus.AUTH_REQUIRED, authMeta.parsedAccessStatus)
    }
}
