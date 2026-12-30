package com.koy.videodownloader

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.koy.videodownloader.data.local.DownloadDatabase
import com.koy.videodownloader.data.preferences.HomeFeedCache
import com.koy.videodownloader.data.preferences.SettingsDataStore
import com.koy.videodownloader.data.preferences.SubscriptionStore
import com.koy.videodownloader.data.preferences.WatchHistoryStore
import com.koy.videodownloader.data.repository.DownloadRepository
import com.koy.videodownloader.engine.DownloadCoordinator
import com.koy.videodownloader.engine.ExtractorUpdater
import com.koy.videodownloader.engine.FFmpegProcessor
import com.koy.videodownloader.engine.FloatingAssistantController
import com.koy.videodownloader.engine.KoyPlayerController
import com.koy.videodownloader.engine.PythonEngine
import com.koy.videodownloader.engine.adapters.MediaDetectionRouter
import com.koy.videodownloader.notification.DownloadNotificationManager
import com.koy.videodownloader.security.EncryptedCookieStore
import com.koy.videodownloader.utils.ForegroundAppMonitor
import com.koy.videodownloader.utils.LocalMediaImporter
import com.koy.videodownloader.utils.MediaStoreSaver
import com.koy.videodownloader.utils.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database = DownloadDatabase.getInstance(appContext)
    val downloadRepository = DownloadRepository(database.downloadDao())
    val settingsDataStore = SettingsDataStore(appContext)
    val homeFeedCache = HomeFeedCache(appContext)
    val watchHistoryStore = WatchHistoryStore(appContext)
    val subscriptionStore = SubscriptionStore(appContext)
    val networkMonitor = NetworkMonitor(appContext)
    val mediaStoreSaver = MediaStoreSaver(appContext)
    val notificationManager = DownloadNotificationManager(appContext)
    val cookieStore = EncryptedCookieStore(appContext)
    val foregroundAppMonitor = ForegroundAppMonitor(appContext)
    val localMediaImporter = LocalMediaImporter(appContext)
    val pythonEngine = PythonEngine(appContext)
    val ffmpegProcessor = FFmpegProcessor()
    val extractorUpdater = ExtractorUpdater(pythonEngine)
    val playerController = KoyPlayerController(appContext)
    val mediaDetectionRouter = MediaDetectionRouter.createDefault(
        inspector = pythonEngine,
        cookieStore = cookieStore,
    )
    val downloadCoordinator = DownloadCoordinator(
        context = appContext,
        repository = downloadRepository,
        settingsDataStore = settingsDataStore,
        pythonEngine = pythonEngine,
        ffmpegProcessor = ffmpegProcessor,
        mediaStoreSaver = mediaStoreSaver,
        networkMonitor = networkMonitor,
        notificationManager = notificationManager,
        cookieStore = cookieStore,
        localMediaImporter = localMediaImporter,
    )
    val floatingAssistantController = FloatingAssistantController(
        pythonEngine = pythonEngine,
        repository = downloadRepository,
        coordinator = downloadCoordinator,
        detectionRouter = mediaDetectionRouter,
        foregroundAppMonitor = foregroundAppMonitor,
    )
}

class KoyApplication : Application(), ImageLoaderFactory {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.pythonEngine.warmUp()
        }
        appScope.launch {
            container.downloadCoordinator.recoverInterruptedDownloads()
            runCatching { container.downloadCoordinator.restoreExistingSavedDownloads() }
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(80L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .allowHardware(true)
            .allowRgb565(true)
            .crossfade(120)
            .build()
    }
}
