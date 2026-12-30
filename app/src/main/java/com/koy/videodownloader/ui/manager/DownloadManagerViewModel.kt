package com.koy.videodownloader.ui.manager

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.koy.videodownloader.data.local.DownloadEntity
import com.koy.videodownloader.data.preferences.SettingsDataStore
import com.koy.videodownloader.data.repository.DownloadRepository
import com.koy.videodownloader.domain.model.DownloadStatus
import com.koy.videodownloader.engine.DownloadCoordinator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DownloadFilter(val label: String) {
    ALL("All"),
    VIDEOS("Video"),
    AUDIO("Audio"),
    ACTIVE("Active"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
}

enum class DownloadSort(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    NAME_ASC("Title A–Z"),
    SIZE_DESC("Largest"),
}

data class DownloadManagerUiState(
    val tasks: List<DownloadEntity> = emptyList(),
    val query: String = "",
    val filter: DownloadFilter = DownloadFilter.ALL,
    val sort: DownloadSort = DownloadSort.NEWEST,
    val maxConcurrent: Int = 2,
    val downloadThreads: Int = 4,
    val speedLimitKbps: Int = 0,
    val wifiOnly: Boolean = false,
) {
    val activeCount: Int get() = tasks.count { it.status.isActive }
}

class DownloadManagerViewModel(
    repository: DownloadRepository,
    settingsDataStore: SettingsDataStore,
    private val coordinator: DownloadCoordinator,
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val filterFlow = MutableStateFlow(DownloadFilter.ALL)
    private val sortFlow = MutableStateFlow(DownloadSort.NEWEST)

    companion object {
        fun filterAndSort(
            items: List<DownloadEntity>,
            query: String,
            filter: DownloadFilter,
            sort: DownloadSort,
        ): List<DownloadEntity> {
            val filtered = items
                .filter { item ->
                    when (filter) {
                        DownloadFilter.ALL -> true
                        DownloadFilter.VIDEOS -> !item.isAudioOnly
                        DownloadFilter.AUDIO -> item.isAudioOnly
                        DownloadFilter.ACTIVE -> item.status.isActive || item.status == DownloadStatus.PAUSED
                        DownloadFilter.COMPLETED -> item.status == DownloadStatus.COMPLETED
                        DownloadFilter.FAILED -> item.status == DownloadStatus.FAILED
                        DownloadFilter.CANCELLED -> item.status == DownloadStatus.CANCELLED
                    }
                }
                .filter { item ->
                    if (query.isBlank()) true
                    else item.title.contains(query, ignoreCase = true) ||
                        item.websiteName.contains(query, ignoreCase = true) ||
                        item.selectedFormat.contains(query, ignoreCase = true) ||
                        item.subtitleLang.contains(query, ignoreCase = true)
                }
            return when (sort) {
                DownloadSort.NEWEST -> filtered.sortedWith(
                    compareBy<DownloadEntity> { if (it.status.isActive) 0 else if (it.status == DownloadStatus.PAUSED) 1 else 2 }
                        .thenByDescending { it.createdAt },
                )
                DownloadSort.OLDEST -> filtered.sortedBy { it.createdAt }
                DownloadSort.NAME_ASC -> filtered.sortedBy { it.title.lowercase() }
                DownloadSort.SIZE_DESC -> filtered.sortedByDescending { it.totalBytes }
            }
        }
    }

    val uiState: StateFlow<DownloadManagerUiState> = combine(
        repository.observeAll(),
        settingsDataStore.settingsFlow,
        queryFlow,
        filterFlow,
        sortFlow,
    ) { all, settings, query, filter, sort ->
        DownloadManagerUiState(
            tasks = filterAndSort(all, query, filter, sort),
            query = query,
            filter = filter,
            sort = sort,
            maxConcurrent = settings.maxConcurrentDownloads,
            downloadThreads = settings.downloadThreads,
            speedLimitKbps = settings.downloadSpeedLimitKbps,
            wifiOnly = settings.wifiOnly,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DownloadManagerUiState(),
    )

    fun onQueryChanged(value: String) { queryFlow.value = value }
    fun onFilterSelected(filter: DownloadFilter) { filterFlow.value = filter }
    fun onSortSelected(sort: DownloadSort) { sortFlow.value = sort }

    fun pause(taskId: String) = viewModelScope.launch { coordinator.pauseTask(taskId) }
    fun resume(taskId: String) = viewModelScope.launch { coordinator.resumeTask(taskId) }
    fun cancel(taskId: String) = viewModelScope.launch { coordinator.cancelTask(taskId) }
    fun retry(taskId: String) = viewModelScope.launch { coordinator.retryTask(taskId) }
    fun delete(taskId: String) = viewModelScope.launch { coordinator.deleteTask(taskId) }
    fun clearHistory() = viewModelScope.launch { coordinator.clearHistory() }
    fun restoreSavedDownloads(onResult: (Int) -> Unit = {}) = viewModelScope.launch {
        val count = runCatching { coordinator.restoreExistingSavedDownloads() }.getOrDefault(0)
        onResult(count)
    }

    class Factory(
        private val repository: DownloadRepository,
        private val settingsDataStore: SettingsDataStore,
        private val coordinator: DownloadCoordinator,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DownloadManagerViewModel(repository, settingsDataStore, coordinator) as T
        }
    }
}
