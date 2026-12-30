package com.koy.videodownloader.engine

/**
 * Plain JVM-typed callback interface invoked from Python via Chaquopy proxy.
 * Avoid default arguments, inline classes, or Kotlin Result<T> here.
 */
interface PythonDownloadCallback {
    fun onProgress(
        taskId: String,
        percent: Double,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long,
        etaSeconds: Int,
    )

    fun onStreamsReady(
        taskId: String,
        videoPath: String,
        audioPath: String,
        outputExt: String,
        isAudioOnly: Boolean,
        requiresMerge: Boolean,
        durationSeconds: Int,
        title: String,
        subtitlePath: String,
    )

    fun onPaused(
        taskId: String,
        downloadedBytes: Long,
        totalBytes: Long,
        resumable: Boolean,
    )

    fun onCancelled(taskId: String)

    fun onError(
        taskId: String,
        errorMessage: String,
        resumable: Boolean,
    )
}
