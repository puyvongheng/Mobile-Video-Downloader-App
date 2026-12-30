package com.koy.videodownloader.data.preferences

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class WatchHistoryEntry(
    val url: String,
    val title: String,
    val thumbnailUrl: String = "",
    val channelName: String = "",
    val isLocal: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis(),
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Lightweight persistent watch-history & resume-position store (SharedPreferences JSON).
 * Remembers exactly where each online or offline video stopped without requiring a Room migration.
 */
class WatchHistoryStore(context: Context) {

    private companion object {
        const val PREFS_NAME = "koy_watch_history"
        const val KEY_ENTRIES = "entries_json"
        const val MAX_ENTRIES = 60
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _entriesFlow = MutableStateFlow(loadEntries())
    val entriesFlow: StateFlow<List<WatchHistoryEntry>> = _entriesFlow.asStateFlow()

    private fun loadEntries(): List<WatchHistoryEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<WatchHistoryEntry>>(raw)
                .sortedByDescending { it.updatedAtMs }
        }.getOrDefault(emptyList())
    }

    fun getResumePositionMs(url: String): Long {
        if (url.isBlank()) return 0L
        val entry = _entriesFlow.value.firstOrNull { it.url == url } ?: return 0L
        // Only resume if user watched > 5s and has > 10s remaining.
        if (entry.positionMs < 5_000L) return 0L
        if (entry.durationMs > 0L && entry.positionMs >= entry.durationMs - 10_000L) return 0L
        return entry.positionMs
    }

    fun saveProgress(
        url: String,
        title: String,
        thumbnailUrl: String = "",
        channelName: String = "",
        isLocal: Boolean = false,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (url.isBlank() || title.isBlank()) return
        val updated = WatchHistoryEntry(
            url = url,
            title = title,
            thumbnailUrl = thumbnailUrl,
            channelName = channelName,
            isLocal = isLocal,
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            updatedAtMs = System.currentTimeMillis(),
        )
        val next = (listOf(updated) + _entriesFlow.value.filterNot { it.url == url }).take(MAX_ENTRIES)
        _entriesFlow.value = next
        runCatching {
            prefs.edit().putString(KEY_ENTRIES, json.encodeToString(next)).apply()
        }
    }

    fun remove(url: String) {
        val next = _entriesFlow.value.filterNot { it.url == url }
        _entriesFlow.value = next
        runCatching {
            prefs.edit().putString(KEY_ENTRIES, json.encodeToString(next)).apply()
        }
    }

    fun clearAll() {
        _entriesFlow.value = emptyList()
        prefs.edit().remove(KEY_ENTRIES).apply()
    }
}
