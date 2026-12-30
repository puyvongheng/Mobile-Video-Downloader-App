package com.koy.videodownloader.data.preferences

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ChannelSubscription(
    val key: String,
    val channelUrl: String,
    val channelName: String,
    val avatarUrl: String = "",
    val bannerUrl: String = "",
    val subscriberCount: Long = 0L,
    val notificationsEnabled: Boolean = false,
    val subscribedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Persistent local channel subscription & notification bell preferences (SharedPreferences JSON).
 * Mirrors WatchHistoryStore so no Room schema migration is required.
 */
class SubscriptionStore(context: Context) {

    companion object {
        private const val PREFS_NAME = "koy_channel_subscriptions"
        private const val KEY_SUBS = "subscriptions_json"
        private const val MAX_SUBS = 200

        fun normalizeKey(channelUrl: String, channelName: String): String {
            val cleanedUrl = channelUrl
                .trim()
                .lowercase()
                .substringBefore('?')
                .substringBefore('#')
                .trimEnd('/')
                .removeSuffix("/videos")
                .removeSuffix("/shorts")
                .removeSuffix("/streams")
                .removeSuffix("/playlists")
                .removeSuffix("/featured")
                .removeSuffix("/community")
                .replace("https://m.youtube.com/", "https://www.youtube.com/")
                .replace("https://youtube.com/", "https://www.youtube.com/")
            if (cleanedUrl.startsWith("http")) return cleanedUrl
            return "name:${channelName.trim().lowercase()}"
        }
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _subscriptionsFlow = MutableStateFlow(loadSubscriptions())
    val subscriptionsFlow: StateFlow<List<ChannelSubscription>> = _subscriptionsFlow.asStateFlow()

    private fun loadSubscriptions(): List<ChannelSubscription> {
        val raw = prefs.getString(KEY_SUBS, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<ChannelSubscription>>(raw)
                .sortedByDescending { it.subscribedAtMs }
        }.getOrDefault(emptyList())
    }

    private fun persist(next: List<ChannelSubscription>) {
        val trimmed = next.take(MAX_SUBS)
        _subscriptionsFlow.value = trimmed
        runCatching {
            prefs.edit().putString(KEY_SUBS, json.encodeToString(trimmed)).apply()
        }
    }

    fun find(channelUrl: String, channelName: String): ChannelSubscription? {
        val k = normalizeKey(channelUrl, channelName)
        if (k == "name:") return null
        return _subscriptionsFlow.value.firstOrNull { it.key == k }
    }

    fun isSubscribed(channelUrl: String, channelName: String): Boolean =
        find(channelUrl, channelName) != null

    fun hasNotifications(channelUrl: String, channelName: String): Boolean =
        find(channelUrl, channelName)?.notificationsEnabled == true

    /**
     * Toggles subscription state. Returns the new [ChannelSubscription] when subscribed,
     * or null when unsubscribed.
     */
    fun toggleSubscribe(
        channelUrl: String,
        channelName: String,
        avatarUrl: String = "",
        bannerUrl: String = "",
        subscriberCount: Long = 0L,
    ): ChannelSubscription? {
        val k = normalizeKey(channelUrl, channelName)
        if (k == "name:") return null
        val existing = _subscriptionsFlow.value.firstOrNull { it.key == k }
        return if (existing != null) {
            persist(_subscriptionsFlow.value.filterNot { it.key == k })
            null
        } else {
            val created = ChannelSubscription(
                key = k,
                channelUrl = channelUrl,
                channelName = channelName.ifBlank { "Channel" },
                avatarUrl = avatarUrl,
                bannerUrl = bannerUrl,
                subscriberCount = subscriberCount.coerceAtLeast(0L),
                notificationsEnabled = true,
                subscribedAtMs = System.currentTimeMillis(),
            )
            persist(listOf(created) + _subscriptionsFlow.value.filterNot { it.key == k })
            created
        }
    }

    /**
     * Toggles notification bell for an already-subscribed channel.
     * Returns true if notifications are now ON, false otherwise.
     */
    fun toggleNotifications(channelUrl: String, channelName: String): Boolean {
        val k = normalizeKey(channelUrl, channelName)
        val existing = _subscriptionsFlow.value.firstOrNull { it.key == k } ?: return false
        val nextEnabled = !existing.notificationsEnabled
        val updated = existing.copy(notificationsEnabled = nextEnabled)
        persist(_subscriptionsFlow.value.map { if (it.key == k) updated else it })
        return nextEnabled
    }

    fun updateMetadata(
        channelUrl: String,
        channelName: String,
        avatarUrl: String = "",
        bannerUrl: String = "",
        subscriberCount: Long = 0L,
    ) {
        val k = normalizeKey(channelUrl, channelName)
        val existing = _subscriptionsFlow.value.firstOrNull { it.key == k } ?: return
        val nextAvatar = avatarUrl.ifBlank { existing.avatarUrl }
        val nextBanner = bannerUrl.ifBlank { existing.bannerUrl }
        val nextSubs = if (subscriberCount > 0L) subscriberCount else existing.subscriberCount
        if (nextAvatar == existing.avatarUrl && nextBanner == existing.bannerUrl && nextSubs == existing.subscriberCount) {
            return
        }
        val updated = existing.copy(
            avatarUrl = nextAvatar,
            bannerUrl = nextBanner,
            subscriberCount = nextSubs,
        )
        persist(_subscriptionsFlow.value.map { if (it.key == k) updated else it })
    }
}
