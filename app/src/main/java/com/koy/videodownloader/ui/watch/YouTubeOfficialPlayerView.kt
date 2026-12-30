package com.koy.videodownloader.ui.watch

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.koy.videodownloader.utils.YouTubeUrlHelper

/**
 * Plays a YouTube video inside the official YouTube embedded WebView player using
 * loadDataWithBaseURL with the app package ID origin ("https://<packageName>") and
 * strict-origin-when-cross-origin referrer policy to satisfy YouTube Error 153 requirements
 * while recording Watch History directly to the signed-in Google account.
 *
 * Fullscreen requests (onShowCustomView / onHideCustomView) notify the host so the container
 * expands in-place to true landscape fullscreen WITHOUT recreating or reloading the WebView.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeOfficialPlayerView(
    videoId: String,
    startSeconds: Int = 0,
    isFullscreen: Boolean = false,
    isInPipMode: Boolean = false,
    onCustomFullscreenChanged: (Boolean) -> Unit = {},
    onBack: () -> Unit,
    onSwitchToExoPlayer: () -> Unit,
    onDragDelta: (Float) -> Unit = {},
    onDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appOrigin = remember(context) { "https://${context.packageName}" }
    // Keep embedHtml stable for the same videoId so startSeconds / layout changes never reload the WebView!
    val embedHtml = remember(videoId, appOrigin) {
        YouTubeUrlHelper.buildEmbedHtml(
            videoId = videoId,
            startSeconds = startSeconds,
            origin = appOrigin,
        )
    }
    val cacheKey = remember(videoId, appOrigin) {
        "$videoId|$appOrigin"
    }
    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    // If user backs out of fullscreen externally (e.g. Back button), close custom view cleanly.
    androidx.compose.runtime.LaunchedEffect(isFullscreen) {
        if (!isFullscreen && customFullscreenView != null) {
            runCatching { customViewCallback?.onCustomViewHidden() }
            customFullscreenView = null
            customViewCallback = null
        }
    }

    Column(modifier = modifier.background(Color.Black)) {
        // Slim top chrome strip placed OUTSIDE the iframe; hidden in fullscreen / PiP.
        // Includes V chevron minimize button and supports dragging downward smoothly.
        if (!isFullscreen && !isInPipMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .background(Color(0xFF0A0A0C))
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() },
                            onVerticalDrag = { _, dragAmount ->
                                onDragDelta(dragAmount)
                            },
                        )
                    }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Minimize player",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp),
                    )
                }

                Surface(
                    color = Color(0xFF1E1E22),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.clickable(onClick = onSwitchToExoPlayer),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(Color(0xFF22C55E), CircleShape),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "YT Sync · Switch Player",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.Black),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        setBackgroundColor(AndroidColor.BLACK)

                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        @Suppress("DEPRECATION")
                        settings.databaseEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        // Match BuiltInBrowserScreen so Google/YouTube sessions stay consistent.
                        settings.userAgentString = settings.userAgentString
                            ?.replace("; wv", "")
                            ?.replace(Regex("""\bVersion/\d+\.\d+\s*"""), "")
                            ?: settings.userAgentString

                        val cookieManager = CookieManager.getInstance()
                        cookieManager.setAcceptCookie(true)
                        cookieManager.setAcceptThirdPartyCookies(this, true)

                        webViewClient = WebViewClient()
                        webChromeClient = object : WebChromeClient() {
                            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                if (view == null) return
                                customFullscreenView = view
                                customViewCallback = callback
                                onCustomFullscreenChanged(true)
                            }

                            override fun onHideCustomView() {
                                customFullscreenView = null
                                customViewCallback?.onCustomViewHidden()
                                customViewCallback = null
                                onCustomFullscreenChanged(false)
                            }
                        }

                        tag = cacheKey
                        loadDataWithBaseURL(appOrigin, embedHtml, "text/html", "UTF-8", null)
                        webViewRef = this
                    }
                },
                update = { view ->
                    if (view.tag != cacheKey) {
                        view.tag = cacheKey
                        view.loadDataWithBaseURL(appOrigin, embedHtml, "text/html", "UTF-8", null)
                    }
                    webViewRef = view
                },
                onRelease = { view ->
                    runCatching {
                        customViewCallback?.onCustomViewHidden()
                        customFullscreenView = null
                        customViewCallback = null
                        view.stopLoading()
                        view.loadUrl("about:blank")
                        view.onPause()
                        view.destroy()
                    }
                    if (webViewRef === view) webViewRef = null
                },
            )

            // Fullscreen custom view rendered in the same expanded playerBox (no WebView reload!).
            customFullscreenView?.let { fsView ->
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                    factory = {
                        (fsView.parent as? ViewGroup)?.removeView(fsView)
                        fsView
                    },
                )
            }
        }
    }
}
