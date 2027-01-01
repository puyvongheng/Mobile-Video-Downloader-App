package com.koy.videodownloader

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.koy.videodownloader.ui.KoyApp
import com.koy.videodownloader.utils.ShareEvent
import com.koy.videodownloader.utils.ShareIntentParser
import com.koy.videodownloader.utils.ShareIntentResult
import java.util.concurrent.atomic.AtomicLong

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_OPEN_BROWSER_URL = "extra_open_browser_url"
        private const val ACTION_PIP_CONTROL = "com.koy.videodownloader.action.PIP_CONTROL"
        private const val EXTRA_PIP_CONTROL_TYPE = "pip_control_type"
        private const val PIP_CONTROL_PREV = 1
        private const val PIP_CONTROL_PLAY_PAUSE = 2
        private const val PIP_CONTROL_NEXT = 3
        private val eventCounter = AtomicLong(1L)
    }

    private val pipControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_PIP_CONTROL) return
            val controller = (application as KoyApplication).container.playerController
            when (intent.getIntExtra(EXTRA_PIP_CONTROL_TYPE, 0)) {
                PIP_CONTROL_PREV -> controller.skipPrevious()
                PIP_CONTROL_PLAY_PAUSE -> controller.togglePlayPause()
                PIP_CONTROL_NEXT -> controller.skipNext()
            }
        }
    }

    private val pendingShareEvent = mutableStateOf<ShareEvent?>(null)
    private val pendingOpenTab = mutableStateOf<String?>(null)
    private val pendingBrowserUrl = mutableStateOf<String?>(null)
    private val isInPipMode = mutableStateOf(false)
    private val canAutoEnterPip = mutableStateOf(false)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* User choice respected gracefully; downloads still run. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        ContextCompat.registerReceiver(
            this,
            pipControlReceiver,
            IntentFilter(ACTION_PIP_CONTROL),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        // Only parse launch intent on fresh start so rotation/recreation never replays analysis.
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        val container = (application as KoyApplication).container
        setContent {
            KoyApp(
                container = container,
                shareEvent = pendingShareEvent.value,
                onShareEventConsumed = { pendingShareEvent.value = null },
                openTab = pendingOpenTab.value,
                onOpenTabConsumed = { pendingOpenTab.value = null },
                openBrowserUrl = pendingBrowserUrl.value,
                onOpenBrowserUrlConsumed = { pendingBrowserUrl.value = null },
                isInPipMode = isInPipMode.value,
                onSetPipEligible = { eligible -> updatePipEligibility(eligible) },
                onEnterPip = { enterPipModeNow() },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        (application as KoyApplication).container.playerController.setAppBackgrounded(false)
    }

    override fun onStop() {
        super.onStop()
        // When leaving the app or turning off the screen (unless in PiP), drop quality to save data.
        if (!isInPipMode.value) {
            (application as KoyApplication).container.playerController.setAppBackgrounded(true)
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode.value = isInPictureInPictureMode
        (application as KoyApplication).container.playerController.setInPipMode(isInPictureInPictureMode)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (canAutoEnterPip.value && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            enterPipModeNow()
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(pipControlReceiver) }
        super.onDestroy()
    }

    private fun buildPipActions(): List<RemoteAction> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return emptyList()
        fun action(requestCode: Int, type: Int, iconRes: Int, title: String): RemoteAction {
            val intent = Intent(ACTION_PIP_CONTROL).apply {
                setPackage(packageName)
                putExtra(EXTRA_PIP_CONTROL_TYPE, type)
            }
            val pi = PendingIntent.getBroadcast(
                this,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return RemoteAction(Icon.createWithResource(this, iconRes), title, title, pi)
        }
        return listOf(
            action(901, PIP_CONTROL_PREV, android.R.drawable.ic_media_previous, "Previous"),
            action(902, PIP_CONTROL_PLAY_PAUSE, android.R.drawable.ic_media_play, "Play/Pause"),
            action(903, PIP_CONTROL_NEXT, android.R.drawable.ic_media_next, "Next"),
        )
    }

    private fun updatePipEligibility(eligible: Boolean) {
        canAutoEnterPip.value = eligible
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .setActions(buildPipActions())
                    .setAutoEnterEnabled(eligible)
                    .build()
                setPictureInPictureParams(params)
            }
        }
    }

    private fun enterPipModeNow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .setActions(buildPipActions())
                    .apply {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            setAutoEnterEnabled(canAutoEnterPip.value)
                        }
                    }
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val shareResult = ShareIntentParser.parse(intent)
        if (shareResult !is ShareIntentResult.None) {
            pendingShareEvent.value = ShareEvent(
                id = eventCounter.getAndIncrement(),
                result = shareResult,
            )
        }
        val tab = intent.getStringExtra(EXTRA_OPEN_TAB)
        if (!tab.isNullOrBlank()) {
            pendingOpenTab.value = tab
        }
        val browserUrl = intent.getStringExtra(EXTRA_OPEN_BROWSER_URL)
        if (!browserUrl.isNullOrBlank()) {
            pendingBrowserUrl.value = browserUrl
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
