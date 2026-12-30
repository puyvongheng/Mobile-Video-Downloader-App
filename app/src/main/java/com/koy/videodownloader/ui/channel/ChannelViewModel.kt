package com.koy.videodownloader.ui.channel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.koy.videodownloader.data.preferences.SubscriptionStore
import com.koy.videodownloader.domain.model.ChannelPageResponse
import com.koy.videodownloader.domain.model.ChannelPlaylistItem
import com.koy.videodownloader.engine.PythonEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChannelUiState(
    val channelUrl: String = "",
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = true,
    val nextOffset: Int = 0,
    val errorMessage: String? = null,
    val data: ChannelPageResponse? = null,
    val isSubscribed: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val playlists: List<ChannelPlaylistItem> = emptyList(),
    val isLoadingPlaylists: Boolean = false,
    val playlistsLoaded: Boolean = false,
    val playlistsError: String? = null,
)

class ChannelViewModel(
    private val pythonEngine: PythonEngine,
    private val subscriptionStore: SubscriptionStore? = null,
) : ViewModel() {

    private val _baseState = MutableStateFlow(ChannelUiState())
    val uiState: StateFlow<ChannelUiState> = combine(
        _baseState,
        subscriptionStore?.subscriptionsFlow ?: flowOf(emptyList()),
    ) { base, subs ->
        val url = base.data?.channelUrl?.ifBlank { base.channelUrl } ?: base.channelUrl
        val name = base.data?.channelName.orEmpty()
        val key = SubscriptionStore.normalizeKey(url, name)
        val matched = if (key != "name:") subs.firstOrNull { it.key == key } else null
        base.copy(
            isSubscribed = matched != null,
            notificationsEnabled = matched?.notificationsEnabled == true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChannelUiState(),
    )

    private var loadJob: Job? = null
    private var playlistsJob: Job? = null

    fun loadChannel(url: String) {
        if (url.isBlank()) return
        loadJob?.cancel()
        playlistsJob?.cancel()
        _baseState.value = ChannelUiState(channelUrl = url, isLoading = true)
        loadJob = viewModelScope.launch {
            pythonEngine.fetchChannelVideos(url, maxResults = 24, offset = 0).fold(
                onSuccess = { resp ->
                    subscriptionStore?.updateMetadata(
                        channelUrl = resp.channelUrl.ifBlank { url },
                        channelName = resp.channelName,
                        avatarUrl = resp.avatarUrl,
                        bannerUrl = resp.bannerUrl,
                        subscriberCount = resp.subscriberCount,
                    )
                    _baseState.update {
                        it.copy(
                            isLoading = false,
                            data = resp,
                            hasMore = resp.hasMore,
                            nextOffset = resp.nextOffset,
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { exc ->
                    _baseState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = exc.message ?: "Unable to load channel videos.",
                        )
                    }
                },
            )
        }
    }

    fun toggleSubscribe(): Boolean {
        val current = _baseState.value
        val ch = current.data ?: return false
        val store = subscriptionStore ?: return false
        val created = store.toggleSubscribe(
            channelUrl = ch.channelUrl.ifBlank { current.channelUrl },
            channelName = ch.channelName,
            avatarUrl = ch.avatarUrl,
            bannerUrl = ch.bannerUrl,
            subscriberCount = ch.subscriberCount,
        )
        return created != null
    }

    fun toggleNotifications(): Boolean {
        val current = _baseState.value
        val ch = current.data ?: return false
        val store = subscriptionStore ?: return false
        return store.toggleNotifications(
            channelUrl = ch.channelUrl.ifBlank { current.channelUrl },
            channelName = ch.channelName,
        )
    }

    fun loadPlaylistsIfNeeded(force: Boolean = false) {
        val current = _baseState.value
        val targetUrl = current.data?.channelUrl?.ifBlank { current.channelUrl } ?: current.channelUrl
        if (targetUrl.isBlank()) return
        if (!force && (current.playlistsLoaded || current.isLoadingPlaylists)) return
        playlistsJob?.cancel()
        _baseState.update { it.copy(isLoadingPlaylists = true, playlistsError = null) }
        playlistsJob = viewModelScope.launch {
            pythonEngine.fetchChannelPlaylists(targetUrl, maxResults = 30, offset = 0).fold(
                onSuccess = { resp ->
                    _baseState.update {
                        it.copy(
                            isLoadingPlaylists = false,
                            playlistsLoaded = true,
                            playlists = resp.playlists,
                            playlistsError = null,
                        )
                    }
                },
                onFailure = { exc ->
                    _baseState.update {
                        it.copy(
                            isLoadingPlaylists = false,
                            playlistsLoaded = true,
                            playlistsError = exc.message ?: "Unable to load channel playlists.",
                        )
                    }
                },
            )
        }
    }

    fun loadMore() {
        val current = _baseState.value
        val existingData = current.data ?: return
        if (current.isLoading || current.isLoadingMore || !current.hasMore || existingData.items.size >= 120) return
        _baseState.update { it.copy(isLoadingMore = true) }
        loadJob = viewModelScope.launch {
            pythonEngine.fetchChannelVideos(current.channelUrl, maxResults = 24, offset = current.nextOffset).fold(
                onSuccess = { resp ->
                    val existingUrls = existingData.items.map { it.url }.toSet()
                    val fresh = resp.items.filterNot { it.url in existingUrls }
                    _baseState.update {
                        it.copy(
                            isLoadingMore = false,
                            data = existingData.copy(items = existingData.items + fresh),
                            hasMore = resp.hasMore && fresh.isNotEmpty(),
                            nextOffset = resp.nextOffset,
                        )
                    }
                },
                onFailure = {
                    _baseState.update { it.copy(isLoadingMore = false, hasMore = false) }
                },
            )
        }
    }

    class Factory(
        private val pythonEngine: PythonEngine,
        private val subscriptionStore: SubscriptionStore? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ChannelViewModel(pythonEngine, subscriptionStore) as T
        }
    }
}
