package com.koy.videodownloader.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.koy.videodownloader.KoyApplication
import com.koy.videodownloader.MainActivity
import com.koy.videodownloader.domain.model.AppSettings
import com.koy.videodownloader.notification.DownloadNotificationManager
import com.koy.videodownloader.ui.floating.FloatingAssistantOverlay
import com.koy.videodownloader.utils.OverlayPermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class FloatingAssistantService : Service() {

    companion object {
        const val ACTION_START = "com.koy.videodownloader.overlay.START"
        const val ACTION_STOP = "com.koy.videodownloader.overlay.STOP"

        fun start(context: Context): Boolean {
            if (!OverlayPermissionHelper.canDrawOverlays(context)) return false
            val intent = Intent(context, FloatingAssistantService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
            return true
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingAssistantService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var expandObserverJob: Job? = null
    private var isForeground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        promoteToForeground()

        if (!OverlayPermissionHelper.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        val app = application as KoyApplication
        val controller = app.container.floatingAssistantController
        controller.setServiceRunning(true)

        attachOverlayView(app)
        observeExpandMode(app)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        promoteToForeground()
        if (!OverlayPermissionHelper.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (overlayView == null) {
            val app = application as KoyApplication
            app.container.floatingAssistantController.setServiceRunning(true)
            attachOverlayView(app)
            observeExpandMode(app)
        }
        return START_NOT_STICKY
    }

    private fun promoteToForeground() {
        if (isForeground) return
        val app = application as KoyApplication
        val stopIntent = Intent(this, FloatingAssistantService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            901,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = app.container.notificationManager.buildFloatingAssistantNotification(stopPending)
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            DownloadNotificationManager.OVERLAY_NOTIFICATION_ID,
            notification,
            serviceType,
        )
        isForeground = true
    }

    private fun attachOverlayView(app: KoyApplication) {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val owner = OverlayLifecycleOwner().also { it.onCreate() }
        lifecycleOwner = owner

        val displayMetrics = resources.displayMetrics
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (displayMetrics.widthPixels - (72 * displayMetrics.density).toInt()).coerceAtLeast(16)
            y = (displayMetrics.heightPixels * 0.28f).toInt()
        }
        layoutParams = params

        val controller = app.container.floatingAssistantController
        val settingsDataStore = app.container.settingsDataStore

        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setContent {
                val assistantState by controller.state.collectAsState()
                val managerDownloads by controller.managerDownloads.collectAsState(initial = emptyList())
                val settings by settingsDataStore.settingsFlow.collectAsState(initial = AppSettings())

                FloatingAssistantOverlay(
                    state = assistantState,
                    downloads = managerDownloads,
                    themeMode = settings.themeMode,
                    onDragBy = { dx, dy -> moveOverlayBy(dx, dy) },
                    onExpand = { controller.expand() },
                    onMinimize = { controller.minimize() },
                    onCloseOverlay = { stopSelf() },
                    onOpenFullApp = { openFullApp() },
                    onOpenInBrowser = { url -> openUrlInBrowser(url) },
                    onUrlChanged = controller::onUrlChanged,
                    onImportUrl = { text -> controller.importAndAnalyze(text, autoExpand = true) },
                    onAnalyze = controller::analyzeCurrentUrl,
                    onRefreshApp = controller::refreshForegroundApp,
                    onSelectDetectedItem = controller::selectDetectedItem,
                    onSelectMode = controller::selectMode,
                    onSelectSubtitle = controller::selectSubtitle,
                    onFormatTap = controller::downloadFormatOneTap,
                    onTogglePlaylistEntry = controller::togglePlaylistEntry,
                    onSelectAllPlaylist = controller::selectAllPlaylistEntries,
                    onDeselectAllPlaylist = controller::deselectAllPlaylistEntries,
                    onPlaylistQualityChanged = controller::setPlaylistQuality,
                    onDownloadSelectedPlaylist = controller::downloadSelectedPlaylistEntries,
                    onClearError = controller::clearError,
                )
            }
        }

        overlayView = composeView
        runCatching { wm.addView(composeView, params) }
            .onFailure { stopSelf() }
    }

    private fun observeExpandMode(app: KoyApplication) {
        expandObserverJob?.cancel()
        expandObserverJob = serviceScope.launch {
            app.container.floatingAssistantController.state.collectLatest { st ->
                updateWindowMode(st.isExpanded)
            }
        }
    }

    private fun updateWindowMode(expanded: Boolean) {
        val wm = windowManager ?: return
        val view = overlayView ?: return
        val params = layoutParams ?: return
        val dm = resources.displayMetrics

        if (expanded) {
            val targetWidth = (dm.widthPixels * 0.92f).toInt().coerceAtMost((420 * dm.density).toInt())
            params.width = targetWidth
            params.height = WindowManager.LayoutParams.WRAP_CONTENT
            params.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            params.x = ((dm.widthPixels - targetWidth) / 2).coerceAtLeast(8)
            params.y = params.y.coerceIn((48 * dm.density).toInt(), (dm.heightPixels * 0.25f).toInt())
        } else {
            params.width = WindowManager.LayoutParams.WRAP_CONTENT
            params.height = WindowManager.LayoutParams.WRAP_CONTENT
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            params.x = params.x.coerceIn(8, (dm.widthPixels - (68 * dm.density).toInt()).coerceAtLeast(8))
            params.y = params.y.coerceIn((48 * dm.density).toInt(), (dm.heightPixels - (120 * dm.density).toInt()).coerceAtLeast(48))
        }
        runCatching { wm.updateViewLayout(view, params) }
    }

    private fun moveOverlayBy(dx: Float, dy: Float) {
        val wm = windowManager ?: return
        val view = overlayView ?: return
        val params = layoutParams ?: return
        val dm = resources.displayMetrics

        val maxX = (dm.widthPixels - (64 * dm.density).toInt()).coerceAtLeast(0)
        val maxY = (dm.heightPixels - (84 * dm.density).toInt()).coerceAtLeast(0)
        params.x = (params.x + dx.toInt()).coerceIn(0, maxX)
        params.y = (params.y + dy.toInt()).coerceIn((24 * dm.density).toInt(), maxY)
        runCatching { wm.updateViewLayout(view, params) }
    }

    private fun openUrlInBrowser(url: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_BROWSER_URL, url)
        }
        startActivity(intent)
        val app = application as KoyApplication
        app.container.floatingAssistantController.minimize()
    }

    private fun openFullApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, "downloads")
        }
        startActivity(intent)
        val app = application as KoyApplication
        app.container.floatingAssistantController.minimize()
    }

    override fun onDestroy() {
        val app = application as? KoyApplication
        app?.container?.floatingAssistantController?.setServiceRunning(false)

        expandObserverJob?.cancel()
        serviceScope.cancel()

        overlayView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        overlayView = null
        lifecycleOwner?.onDestroy()
        lifecycleOwner = null

        if (isForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isForeground = false
        }
        // NOTE: DownloadForegroundService and active Room downloads remain untouched.
        super.onDestroy()
    }
}
