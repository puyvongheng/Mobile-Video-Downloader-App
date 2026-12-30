package com.koy.videodownloader.data.preferences

import android.content.Context
import com.koy.videodownloader.domain.model.YouTubeFeedItem
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Lightweight SharedPreferences cache for Home feed categories (stale-while-revalidate).
 * Lets the app open directly into a populated feed in <50ms while refreshing fresh videos
 * silently in the background.
 */
class HomeFeedCache(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun get(category: String): List<YouTubeFeedItem> {
        val raw = prefs.getString(keyFor(category), null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<YouTubeFeedItem>>(raw)
        }.getOrDefault(emptyList())
    }

    fun put(category: String, items: List<YouTubeFeedItem>) {
        if (items.isEmpty()) return
        val capped = items.take(24)
        runCatching {
            val encoded = json.encodeToString(capped)
            prefs.edit()
                .putString(keyFor(category), encoded)
                .apply()
        }
    }

    private fun keyFor(category: String): String =
        "cat_${category.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_")}"

    private companion object {
        const val PREFS_NAME = "koy_home_feed_cache"
    }
}
