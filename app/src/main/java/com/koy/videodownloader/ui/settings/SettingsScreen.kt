package com.koy.videodownloader.ui.settings

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.koy.videodownloader.domain.model.AppSettings
import com.koy.videodownloader.domain.model.FeedAutoplayMode
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.domain.model.PrebufferMode
import com.koy.videodownloader.domain.model.StreamQualityPreference
import com.koy.videodownloader.domain.model.ThemeMode
import com.koy.videodownloader.ui.theme.KoyPrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.koy.videodownloader.security.EncryptedCookieStore
import com.koy.videodownloader.service.FloatingAssistantService
import com.koy.videodownloader.utils.BrowserCookieSync
import com.koy.videodownloader.utils.ForegroundAppMonitor
import com.koy.videodownloader.utils.Formatters
import com.koy.videodownloader.utils.OverlayPermissionHelper
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    isFloatingAssistantRunning: Boolean,
    cookieStore: EncryptedCookieStore,
    foregroundAppMonitor: ForegroundAppMonitor,
    onBack: () -> Unit = {},
    onOpenYouTubeBrowser: () -> Unit = {},
    onShowMessage: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val context = LocalContext.current
    var showFolderDialog by remember { mutableStateOf(false) }
    var cookieDialogSource by remember { mutableStateOf<MediaSourceType?>(null) }
    var cookieVersion by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        viewModel.refreshDiagnostics()
    }

    if (showFolderDialog) {
        var draft by remember(settings.downloadSubfolder) { mutableStateOf(settings.downloadSubfolder) }
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            title = { Text("Download Folder Name") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Saved under Movies/$draft and Music/$draft via MediaStore.")
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        label = { Text("Subfolder") },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setDownloadSubfolder(draft)
                        showFolderDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showFolderDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (cookieDialogSource != null) {
        val targetSource = cookieDialogSource!!
        var cookieDraft by remember(targetSource) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { cookieDialogSource = null },
            title = { Text("${targetSource.displayName} Cookies") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paste Netscape-format cookies exported from your own authorized session. Encrypted at rest with AES-256-GCM and sent ONLY to ${targetSource.displayName} domains. Never logged.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = cookieDraft,
                        onValueChange = { cookieDraft = it },
                        minLines = 3,
                        maxLines = 6,
                        label = { Text("Netscape cookies text") },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val res = cookieStore.saveCookies(targetSource, cookieDraft)
                        res.fold(
                            onSuccess = { info ->
                                cookieVersion++
                                onShowMessage("Saved ${info.cookieCount} encrypted cookie(s) for ${targetSource.displayName}.")
                            },
                            onFailure = { err ->
                                onShowMessage(err.message ?: "Invalid cookie format.")
                            },
                        )
                        cookieDialogSource = null
                    },
                ) { Text("Save Encrypted") }
            },
            dismissButton = {
                TextButton(onClick = { cookieDialogSource = null }) { Text("Cancel") }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // Storage & Defaults
        SectionCard(title = "Downloads & Storage") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showFolderDialog = true }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Download Directory", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Movies/${settings.downloadSubfolder} · Music/${settings.downloadSubfolder}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            DropdownSettingRow(
                title = "Default Video Quality",
                selected = settings.defaultQuality,
                options = AppSettings.QUALITY_OPTIONS,
                onSelected = viewModel::setDefaultQuality,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            DropdownSettingRow(
                title = "Default Format",
                selected = settings.defaultFormat.uppercase(),
                options = AppSettings.FORMAT_OPTIONS.map { it.uppercase() },
                onSelected = { viewModel.setDefaultFormat(it.lowercase()) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Max Concurrent Downloads", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${settings.maxConcurrentDownloads}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Slider(
                    value = settings.maxConcurrentDownloads.toFloat(),
                    onValueChange = { viewModel.setMaxConcurrentDownloads(it.roundToInt()) },
                    valueRange = 1f..5f,
                    steps = 3,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            DropdownSettingRow(
                title = "Download Speed Limit",
                selected = Formatters.formatSpeedLimitKbps(settings.downloadSpeedLimitKbps),
                options = AppSettings.SPEED_LIMIT_OPTIONS.map { it.second },
                onSelected = { label ->
                    val kbps = AppSettings.SPEED_LIMIT_OPTIONS.firstOrNull { it.second == label }?.first ?: 0
                    viewModel.setDownloadSpeedLimitKbps(kbps)
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Download Threads (per file)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${settings.downloadThreads} threads",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = "Parallel connections for HLS/DASH & segmented streams (applies to next download)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = settings.downloadThreads.toFloat(),
                    onValueChange = { viewModel.setDownloadThreads(it.roundToInt()) },
                    valueRange = 1f..16f,
                    steps = 14,
                )
            }
        }

        // Playback & Data Saver
        SectionCard(title = "Playback & Data Saver") {
            val qualityOptions = StreamQualityPreference.entries.map { "${it.label} · ${it.approxMbPerMin}" }
            DropdownSettingRow(
                title = "Mobile Data Quality",
                selected = settings.mobileStreamQuality.label,
                options = qualityOptions,
                onSelected = { label ->
                    val chosen = StreamQualityPreference.entries.firstOrNull { label.startsWith(it.label) }
                        ?: StreamQualityPreference.DATA_SAVER_360P
                    viewModel.setMobileStreamQuality(chosen)
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            DropdownSettingRow(
                title = "Wi-Fi Streaming Quality",
                selected = settings.wifiStreamQuality.label,
                options = qualityOptions,
                onSelected = { label ->
                    val chosen = StreamQualityPreference.entries.firstOrNull { label.startsWith(it.label) }
                        ?: StreamQualityPreference.HD_720P
                    viewModel.setWifiStreamQuality(chosen)
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            DropdownSettingRow(
                title = "Home Autoplay Previews",
                selected = settings.feedAutoplayMode.label,
                options = FeedAutoplayMode.entries.map { it.label },
                onSelected = { label ->
                    val mode = FeedAutoplayMode.entries.firstOrNull { it.label == label }
                        ?: FeedAutoplayMode.WIFI_ONLY
                    viewModel.setFeedAutoplayMode(mode)
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            DropdownSettingRow(
                title = "Smart Pre-buffer (Ahead)",
                selected = settings.prebufferMode.label,
                options = PrebufferMode.entries.map { it.label },
                onSelected = { label ->
                    val mode = PrebufferMode.entries.firstOrNull { it.label == label }
                        ?: PrebufferMode.MIN_1
                    viewModel.setPrebufferMode(mode)
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            DropdownSettingRow(
                title = "Default Playback Speed",
                selected = "${settings.defaultPlaybackSpeed}x",
                options = AppSettings.PLAYBACK_SPEED_OPTIONS.map { "${it}x" },
                onSelected = { label ->
                    val spd = label.removeSuffix("x").toFloatOrNull() ?: 1.0f
                    viewModel.setDefaultPlaybackSpeed(spd)
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            SwitchSettingRow(
                title = "Keep Screen On While Playing",
                subtitle = "Prevents auto-lock while watching video",
                checked = settings.keepScreenOnWhilePlaying,
                onCheckedChange = viewModel::setKeepScreenOnWhilePlaying,
            )
            SwitchSettingRow(
                title = "Auto Data Saver (Background / Screen Off)",
                subtitle = "Automatically drops to lowest quality / audio-only when you leave the app, minimize, or turn off the screen to save internet",
                checked = settings.autoDropQualityInBackground,
                onCheckedChange = viewModel::setAutoDropQualityInBackground,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            SwitchSettingRow(
                title = "Start Videos in Audio-Only Mode",
                subtitle = "Saves mobile data for music & podcasts",
                checked = settings.defaultAudioOnlyStreaming,
                onCheckedChange = viewModel::setDefaultAudioOnlyStreaming,
            )
        }

        // Interface Customization & Focus Mode (NewPipe / ReVanced-style toggles)
        SectionCard(title = "Interface & Hide Controls") {
            SwitchSettingRow(
                title = "Hide Video Description",
                subtitle = "Clean player view without description text",
                checked = settings.hideDescription,
                onCheckedChange = viewModel::setHideDescription,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            SwitchSettingRow(
                title = "Hide Like / Dislike Buttons",
                subtitle = "Remove Like and Dislike chips on Watch screen",
                checked = settings.hideLikeDislike,
                onCheckedChange = viewModel::setHideLikeDislike,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            SwitchSettingRow(
                title = "Hide Comments Section",
                subtitle = "Disable comments card while watching",
                checked = settings.hideComments,
                onCheckedChange = viewModel::setHideComments,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            SwitchSettingRow(
                title = "Hide Related / Up Next Videos",
                subtitle = "Focus mode — hide recommended videos below player",
                checked = settings.hideRelatedVideos,
                onCheckedChange = viewModel::setHideRelatedVideos,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            SwitchSettingRow(
                title = "Clean Home Feed",
                subtitle = "Hide Like & Comment icons on Home video cards",
                checked = settings.hideFeedActionIcons,
                onCheckedChange = viewModel::setHideFeedActionIcons,
            )
        }

        // Floating Detector & Permissions
        SectionCard(title = "Floating Detector & Permissions") {
            val hasOverlayPermission = OverlayPermissionHelper.canDrawOverlays(context)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Floating Bubble & Panel", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Shows a draggable detector over other apps. Uses explicit links only — never intercepts HTTPS traffic or uses AccessibilityService.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            if (!hasOverlayPermission) {
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(OverlayPermissionHelper.createOverlayPermissionIntent(context))
                        }.onFailure {
                            onShowMessage("Open system Settings → Apps → Display over other apps to grant permission.")
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Grant Overlay Permission")
                }
            } else if (isFloatingAssistantRunning) {
                OutlinedButton(
                    onClick = {
                        FloatingAssistantService.stop(context)
                        onShowMessage("Floating Assistant closed. Active downloads continue.")
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Stop Floating Assistant")
                }
            } else {
                Button(
                    onClick = {
                        val started = FloatingAssistantService.start(context)
                        onShowMessage(
                            if (started) "Floating Assistant started."
                            else "Grant overlay permission first.",
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Launch Floating Assistant")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            Spacer(modifier = Modifier.height(8.dp))
            val hasUsageAccess = foregroundAppMonitor.hasUsageStatsPermission()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("App Identification (Usage Access)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (hasUsageAccess) "Granted · Identifies foreground app in detector" else "Optional · Only used to display source icon",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!hasUsageAccess) {
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(ForegroundAppMonitor.createUsageAccessSettingsIntent())
                            }.onFailure {
                                onShowMessage("Open system Settings → Usage access to grant permission.")
                            }
                        },
                    ) { Text("Grant") }
                }
            }
        }

        // Authorized Sessions & Encrypted Cookies
        SectionCard(title = "Authorized Sessions (Encrypted Cookies)") {
            val configured = remember(cookieVersion) { cookieStore.listConfiguredSources() }
            Text(
                text = "Optional user-imported Netscape cookies stored with Android Keystore AES-256-GCM. Never extracted from other apps or logged.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            var browserSignedIn by remember { mutableStateOf(false) }
            LaunchedEffect(cookieVersion) {
                browserSignedIn = withContext(Dispatchers.IO) {
                    BrowserCookieSync.hasYouTubeBrowserSession()
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("YouTube Browser Account", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (browserSignedIn) "Signed in · Saved inside Koy Browser" else "Sign in inside Koy Browser to keep your account",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (browserSignedIn) {
                    TextButton(
                        onClick = {
                            BrowserCookieSync.signOutYouTube(cookieStore) {
                                cookieVersion++
                                onShowMessage("Signed out from Koy Browser.")
                            }
                        },
                    ) { Text("Sign Out") }
                } else {
                    TextButton(onClick = onOpenYouTubeBrowser) { Text("Sign In") }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            SwitchSettingRow(
                title = "Sync YouTube Watch History",
                subtitle = "When signed in, plays YouTube videos using the official embedded player so YouTube records Watch History to your Google account across all devices.",
                checked = settings.syncWatchHistoryWithYouTubePlayer,
                onCheckedChange = viewModel::setSyncWatchHistoryWithYouTubePlayer,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            listOf(
                MediaSourceType.YOUTUBE,
                MediaSourceType.FACEBOOK,
                MediaSourceType.TIKTOK,
                MediaSourceType.TELEGRAM,
                MediaSourceType.HONGGUO,
            ).forEach { source ->
                val info = configured.firstOrNull { it.source == source }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(source.displayName, style = MaterialTheme.typography.titleMedium)
                        val statusText = when {
                            info == null -> "Not configured"
                            info.hasExpiredEntries -> "${info.cookieCount} cookies · Session expired"
                            else -> "${info.cookieCount} cookies · Active"
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (info?.hasExpiredEntries == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (info != null) {
                        TextButton(
                            onClick = {
                                cookieStore.deleteCookies(source)
                                cookieVersion++
                                onShowMessage("Cleared ${source.displayName} cookies.")
                            },
                        ) { Text("Clear") }
                    }
                    TextButton(onClick = { cookieDialogSource = source }) {
                        Text(if (info == null) "Import" else "Update")
                    }
                }
            }
        }

        // Network & Behavior
        SectionCard(title = "Network & Behavior") {
            SwitchSettingRow(
                title = "Wi-Fi Only Mode",
                subtitle = "Pause queue when on metered mobile data",
                checked = settings.wifiOnly,
                onCheckedChange = viewModel::setWifiOnly,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            SwitchSettingRow(
                title = "Notifications",
                subtitle = "Show completion and failure alerts",
                checked = settings.notificationsEnabled,
                onCheckedChange = viewModel::setNotificationsEnabled,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            SwitchSettingRow(
                title = "Automatic Media Scanning",
                subtitle = "Index completed files immediately in Gallery",
                checked = settings.autoMediaScan,
                onCheckedChange = viewModel::setAutoMediaScan,
            )
        }

        // Appearance
        SectionCard(title = "Appearance") {
            Text(
                text = "Theme Mode",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 10.dp),
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = settings.themeMode == mode,
                        onClick = { viewModel.setThemeMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = ThemeMode.entries.size),
                    ) {
                        Text(mode.label)
                    }
                }
            }
        }

        // Maintenance & Engine Diagnostics
        SectionCard(title = "Engine & Maintenance") {
            InfoRow("yt-dlp Version", state.engineInfo.ytDlpVersion + if (state.engineInfo.overlayActive) " (Updated)" else "")
            InfoRow("yt-dlp-ejs Version", state.engineInfo.ytDlpEjsVersion)
            InfoRow("Python Runtime", state.engineInfo.pythonVersion)
            InfoRow("FFmpeg Engine", state.ffmpegVersion)
            InfoRow("JS Runtime (YouTube EJS)", state.engineInfo.jsRuntimeStatus)
            InfoRow("Temporary Files", Formatters.formatBytes(state.tempFilesBytes))

            if (!state.statusBanner.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = state.statusBanner!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { viewModel.clearTempFiles(onShowMessage) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Clear Temp")
                }
                Button(
                    onClick = { viewModel.updateExtractor(onShowMessage) },
                    enabled = !state.isUpdatingExtractor,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (state.isUpdatingExtractor) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Updating…")
                    } else {
                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Update yt-dlp")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp),
        )
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = KoyPrimary,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = MaterialTheme.colorScheme.outline,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun DropdownSettingRow(
    title: String,
    selected: String,
    options: List<String>,
    onSelected: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true }
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(selected, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelected(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.45f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.55f),
        )
    }
}
