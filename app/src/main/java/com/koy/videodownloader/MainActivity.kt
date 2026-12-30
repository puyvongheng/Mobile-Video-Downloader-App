package com.koy.videodownloader

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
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
        private val eventCounter = AtomicLong(1L)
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

    private fun updatePipEligibility(eligible: Boolean) {
        canAutoEnterPip.value = eligible
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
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
