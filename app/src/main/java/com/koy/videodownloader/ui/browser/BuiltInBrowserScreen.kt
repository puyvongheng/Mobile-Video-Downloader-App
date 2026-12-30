package com.koy.videodownloader.ui.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.koy.videodownloader.security.EncryptedCookieStore
import com.koy.videodownloader.utils.BrowserCookieSync
import com.koy.videodownloader.utils.DetectedUrlKind
import com.koy.videodownloader.utils.MediaUrlDetector
import com.koy.videodownloader.utils.UrlValidator

/**
 * Controlled in-app WebView browser with persistent cookies for user account login
 * (e.g., YouTube/Google Sign-In saved in Koy Browser), optional explicit session sync
 * into EncryptedCookieStore, and direct media URL detection inside Koy's own WebView.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BuiltInBrowserScreen(
    initialUrl: String = BrowserCookieSync.YOUTUBE_HOME_URL,
    cookieStore: EncryptedCookieStore? = null,
    onBack: () -> Unit,
    onAnalyzeMediaUrl: (String) -> Unit,
    onShowMessage: (String) -> Unit = {},
) {
    var addressText by remember { mutableStateOf(initialUrl) }
    var currentPageUrl by remember { mutableStateOf(initialUrl) }
    var isLoading by remember { mutableStateOf(false) }
    var isSignedIn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isSignedIn = withContext(Dispatchers.IO) {
            BrowserCookieSync.hasYouTubeBrowserSession()
        }
    }
    val detectedMediaUrls = remember { mutableStateListOf<String>() }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onBack()
        }
    }

    fun navigateTo(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return
        val normalized = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        if (UrlValidator.isValid(normalized)) {
            addressText = normalized
            webViewRef?.loadUrl(normalized)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = if (isSignedIn) "Koy Browser · Signed In" else "Koy Browser",
                    style = MaterialTheme.typography.titleMedium,
                )
            },
            navigationIcon = {
                IconButton(
                    onClick = {
                        val wv = webViewRef
                        if (wv != null && wv.canGoBack()) wv.goBack() else onBack()
                    },
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = { webViewRef?.reload() }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Reload")
                }
            },
        )

        // Quick account & platform shortcuts (cookies persist inside Koy Browser)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = currentPageUrl.contains("youtube.com", ignoreCase = true),
                onClick = { navigateTo(BrowserCookieSync.YOUTUBE_HOME_URL) },
                leadingIcon = { Icon(Icons.Rounded.PlayCircle, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("YouTube") },
            )
            FilterChip(
                selected = false,
                onClick = { navigateTo(BrowserCookieSync.YOUTUBE_SIGN_IN_URL) },
                leadingIcon = { Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(if (isSignedIn) "Account" else "Sign In") },
            )
            if (cookieStore != null) {
                FilterChip(
                    selected = false,
                    onClick = {
                        val res = BrowserCookieSync.syncCurrentDomainFromBrowser(currentPageUrl, cookieStore)
                        res.fold(
                            onSuccess = { info ->
                                isSignedIn = BrowserCookieSync.hasYouTubeBrowserSession()
                                onShowMessage("Synced ${info.cookieCount} cookie(s) for ${info.source.displayName}.")
                            },
                            onFailure = { err ->
                                onShowMessage(err.message ?: "Could not sync browser session.")
                            },
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Sync Session") },
                )
            }
            if (isSignedIn && cookieStore != null) {
                FilterChip(
                    selected = false,
                    onClick = {
                        BrowserCookieSync.signOutYouTube(cookieStore) {
                            isSignedIn = false
                            webViewRef?.loadUrl(BrowserCookieSync.YOUTUBE_HOME_URL)
                            onShowMessage("Signed out from Koy Browser.")
                        }
                    },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Sign Out") },
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = addressText,
                onValueChange = { addressText = it },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                placeholder = { Text("Enter HTTPS URL…") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { navigateTo(addressText) }),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { navigateTo(addressText) }) {
                Icon(Icons.Rounded.Search, contentDescription = "Go")
            }
        }

        if (isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (detectedMediaUrls.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(
                        text = "Detected in Koy Browser (${detectedMediaUrls.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(detectedMediaUrls.toList()) { mediaUrl ->
                            val kind = MediaUrlDetector.friendlyLabel(MediaUrlDetector.classifyUrl(mediaUrl))
                            FilterChip(
                                selected = false,
                                onClick = { onAnalyzeMediaUrl(mediaUrl) },
                                label = { Text("Download $kind") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                            )
                        }
                    }
                }
            }
        }

        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    @Suppress("DEPRECATION")
                    settings.databaseEnabled = true
                    settings.setSupportMultipleWindows(false)
                    settings.mediaPlaybackRequiresUserGesture = true
                    // Strip "; wv" token so Google/YouTube Sign-In works cleanly inside Koy Browser.
                    settings.userAgentString = settings.userAgentString
                        ?.replace("; wv", "")
                        ?.replace(Regex("""\bVersion/\d+\.\d+\s*"""), "")
                        ?: settings.userAgentString

                    val cookieManager = CookieManager.getInstance()
                    cookieManager.setAcceptCookie(true)
                    cookieManager.setAcceptThirdPartyCookies(this, true)

                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            isLoading = true
                            if (!url.isNullOrBlank()) {
                                currentPageUrl = url
                                addressText = url
                            }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            isLoading = false
                            if (!url.isNullOrBlank()) {
                                currentPageUrl = url
                                addressText = url
                            }
                            runCatching { CookieManager.getInstance().flush() }
                            isSignedIn = BrowserCookieSync.hasYouTubeBrowserSession()
                            // Inspect <video> / <source> elements inside Koy's own WebView (e.g. khdiamond.net).
                            view?.evaluateJavascript(
                                "(function(){var u=[];document.querySelectorAll('video,source').forEach(function(e){if(e.src&&e.src.startsWith('http'))u.push(e.src);if(e.currentSrc&&e.currentSrc.startsWith('http'))u.push(e.currentSrc);});return JSON.stringify(u);})()",
                            ) { raw ->
                                if (raw.isNullOrBlank() || raw == "null") return@evaluateJavascript
                                Regex("""https?://[^"\\]+""").findAll(raw).forEach { m ->
                                    val foundUrl = m.value.replace("\\/", "/")
                                    if (foundUrl !in detectedMediaUrls && detectedMediaUrls.size < 16) {
                                        detectedMediaUrls.add(0, foundUrl)
                                    }
                                }
                            }
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString()
                            if (!reqUrl.isNullOrBlank()) {
                                val kind = MediaUrlDetector.classifyUrl(reqUrl)
                                if (kind == DetectedUrlKind.DIRECT_MP4 ||
                                    kind == DetectedUrlKind.DIRECT_WEBM ||
                                    kind == DetectedUrlKind.HLS_M3U8 ||
                                    kind == DetectedUrlKind.DASH_MPD
                                ) {
                                    post {
                                        if (reqUrl !in detectedMediaUrls && detectedMediaUrls.size < 12) {
                                            detectedMediaUrls.add(0, reqUrl)
                                        }
                                    }
                                }
                            }
                            return super.shouldInterceptRequest(view, request)
                        }
                    }
                    loadUrl(initialUrl)
                    webViewRef = this
                }
            },
            onRelease = { view ->
                runCatching { CookieManager.getInstance().flush() }
                runCatching { view.stopLoading() }
                runCatching { view.destroy() }
                webViewRef = null
            },
        )

        Button(
            onClick = { onAnalyzeMediaUrl(currentPageUrl) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Analyze & Download Current Page")
        }
    }
}
