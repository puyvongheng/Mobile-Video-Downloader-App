package com.koy.videodownloader.domain.model

enum class DownloadStatus(val label: String) {
    QUEUED("Queued"),
    ANALYZING("Analyzing"),
    DOWNLOADING("Downloading"),
    PAUSING("Pausing"),
    PAUSED("Paused"),
    PROCESSING("Processing"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled");

    val isActive: Boolean
        get() = this == QUEUED || this == ANALYZING || this == DOWNLOADING || this == PAUSING || this == PROCESSING

    val isRunning: Boolean
        get() = this == ANALYZING || this == DOWNLOADING || this == PAUSING || this == PROCESSING

    val isTerminal: Boolean
        get() = this == COMPLETED || this == FAILED || this == CANCELLED

    val canPause: Boolean
        get() = this == DOWNLOADING || this == QUEUED

    val canResume: Boolean
        get() = this == PAUSED

    val canCancel: Boolean
        get() = this == QUEUED || this == ANALYZING || this == DOWNLOADING || this == PAUSING || this == PAUSED || this == PROCESSING

    val canRetry: Boolean
        get() = this == FAILED || this == CANCELLED
}
