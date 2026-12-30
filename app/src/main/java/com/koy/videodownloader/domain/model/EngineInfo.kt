package com.koy.videodownloader.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class EngineInfo(
    val ytDlpVersion: String = "unknown",
    val ytDlpEjsVersion: String = "unknown",
    val pythonVersion: String = "3.11",
    val jsRuntimeStatus: String = "Not initialized",
    val overlayActive: Boolean = false,
)

@Serializable
data class ExtractorUpdateResult(
    val success: Boolean,
    val updated: Boolean = false,
    val previousVersion: String = "",
    val newVersion: String = "",
    val message: String = "",
)
