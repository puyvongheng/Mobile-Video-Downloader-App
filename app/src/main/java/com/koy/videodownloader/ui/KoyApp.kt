package com.koy.videodownloader.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.koy.videodownloader.AppContainer
import com.koy.videodownloader.domain.model.AppSettings
import com.koy.videodownloader.ui.browser.BuiltInBrowserScreen
import com.koy.videodownloader.ui.channel.ChannelScreen
import com.koy.videodownloader.ui.channel.ChannelViewModel
import com.koy.videodownloader.ui.components.GlassAmbientBackdrop
import com.koy.videodownloader.ui.components.glassBorderBrush
import com.koy.videodownloader.ui.components.glassNavSurfaceColor
import com.koy.videodownloader.ui.home.HomeScreen
import com.koy.videodownloader.ui.home.HomeViewModel
import com.koy.videodownloader.ui.manager.DownloadManagerScreen
import com.koy.videodownloader.ui.manager.DownloadManagerViewModel
import com.koy.videodownloader.ui.settings.SettingsScreen
import com.koy.videodownloader.ui.settings.SettingsViewModel
import com.koy.videodownloader.ui.share.QuickDownloadScreen
import com.koy.videodownloader.ui.share.QuickDownloadViewModel
import com.koy.videodownloader.ui.theme.KoyVideoDownloaderTheme
import com.koy.videodownloader.ui.watch.WatchScreen
import com.koy.videodownloader.ui.watch.WatchViewModel
import com.koy.videodownloader.ui.you.YouScreen
import com.koy.videodownloader.utils.ShareEvent
import com.koy.videodownloader.utils.ShareIntentResult
import kotlinx.coroutines.launch

enum class KoyRoute(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Rounded.Home),
    DOWNLOADS("downloads", "Downloads", Icons.Rounded.Download),
    YOU("you", "You", Icons.Rounded.Person),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings),
}

private const val QUICK_SHARE_ROUTE = "share_download"
private const val BROWSER_ROUTE = "in_app_browser"
private const val WATCH_ROUTE = "watch"
private const val CHANNEL_ROUTE = "channel"

@Composable
fun KoyApp(
    container: AppContainer,
    shareEvent: ShareEvent?,
    onShareEventConsumed: () -> Unit,
    openTab: String?,
    onOpenTabConsumed: () -> Unit,
    openBrowserUrl: String? = null,
    onOpenBrowserUrlConsumed: () -> Unit = {},
    isInPipMode: Boolean = false,
    onSetPipEligible: (Boolean) -> Unit = {},
    onEnterPip: () -> Unit = {},
) {
    val settings by container.settingsDataStore.settingsFlow.collectAsStateWithLifecycle(
        initialValue = AppSettings(),
    )
    val activeCount by container.downloadRepository.observeActiveCount().collectAsStateWithLifecycle(
        initialValue = 0,
    )
    val allDownloads by container.downloadRepository.observeAll().collectAsStateWithLifecycle(
        initialValue = emptyList(),
    )
    val watchHistory by container.watchHistoryStore.entriesFlow.collectAsStateWithLifecycle()
    val floatingState by container.floatingAssistantController.state.collectAsStateWithLifecycle()
    val playerSession by container.playerController.sessionState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val browserStartUrl = remember { mutableStateOf("https://vimeo.com") }
    val showAppMediaBrowser = remember { mutableStateOf(false) }
    val homeRetapNonce = remember { androidx.compose.runtime.mutableIntStateOf(0) }

    LaunchedEffect(settings.prebufferMode) {
        container.playerController.configurePrebufferMode(settings.prebufferMode)
    }

    val showMessage: (String) -> Unit = remember {
        { message ->
            scope.launch {
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val imported = container.localMediaImporter.inspectUris(uris)
                val count = container.downloadCoordinator.importLocalMediaFiles(
                    files = imported,
                    extractMp3 = false,
                    sourceLabel = "Imported File",
                )
                showMessage("Imported $count file${if (count == 1) "" else "s"} to Gallery.")
            }
        }
    }

    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModel.Factory(
            pythonEngine = container.pythonEngine,
            repository = container.downloadRepository,
            coordinator = container.downloadCoordinator,
            settingsDataStore = container.settingsDataStore,
            playerController = container.playerController,
            networkMonitor = container.networkMonitor,
            cookieStore = container.cookieStore,
            homeFeedCache = container.homeFeedCache,
        ),
    )
    val quickDownloadViewModel: QuickDownloadViewModel = viewModel(
        factory = QuickDownloadViewModel.Factory(
            pythonEngine = container.pythonEngine,
            repository = container.downloadRepository,
            coordinator = container.downloadCoordinator,
            settingsDataStore = container.settingsDataStore,
        ),
    )
    val managerViewModel: DownloadManagerViewModel = viewModel(
        factory = DownloadManagerViewModel.Factory(
            repository = container.downloadRepository,
            settingsDataStore = container.settingsDataStore,
            coordinator = container.downloadCoordinator,
        ),
    )
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(
            settingsDataStore = container.settingsDataStore,
            coordinator = container.downloadCoordinator,
            extractorUpdater = container.extractorUpdater,
            ffmpegProcessor = container.ffmpegProcessor,
        ),
    )
    val watchViewModel: WatchViewModel = viewModel(
        factory = WatchViewModel.Factory(
            pythonEngine = container.pythonEngine,
            repository = container.downloadRepository,
            coordinator = container.downloadCoordinator,
            playerController = container.playerController,
            settingsDataStore = container.settingsDataStore,
            networkMonitor = container.networkMonitor,
            cookieStore = container.cookieStore,
            watchHistoryStore = container.watchHistoryStore,
        ),
    )
    val channelViewModel: ChannelViewModel = viewModel(
        factory = ChannelViewModel.Factory(
            pythonEngine = container.pythonEngine,
        ),
    )

    val navigateToDownloads: () -> Unit = {
        navController.navigate(KoyRoute.DOWNLOADS.route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val openRemoteVideo: (String, Boolean) -> Unit = { url, expandDownload ->
        watchViewModel.openRemoteVideo(url, autoExpandDownload = expandDownload)
        navController.navigate(WATCH_ROUTE) { launchSingleTop = true }
    }

    val openChannel: (String) -> Unit = { channelUrl ->
        channelViewModel.loadChannel(channelUrl)
        navController.navigate(CHANNEL_ROUTE) { launchSingleTop = true }
    }

    LaunchedEffect(Unit) {
        container.downloadCoordinator.events.collect { eventMessage ->
            snackbarHostState.showSnackbar(eventMessage)
        }
    }

    LaunchedEffect(shareEvent?.id) {
        val current = shareEvent ?: return@LaunchedEffect
        when (val result = current.result) {
            is ShareIntentResult.ValidUrl -> {
                quickDownloadViewModel.onValidSharedUrl(result.normalizedUrl)
                navController.navigate(QUICK_SHARE_ROUTE) { launchSingleTop = true }
            }
            is ShareIntentResult.SharedMediaFiles -> {
                scope.launch {
                    val imported = container.localMediaImporter.inspectUris(result.uris)
                    val count = container.downloadCoordinator.importLocalMediaFiles(
                        files = imported,
                        extractMp3 = false,
                        sourceLabel = "Shared Media",
                    )
                    showMessage("Saved $count shared media file${if (count == 1) "" else "s"}.")
                    navigateToDownloads()
                }
            }
            is ShareIntentResult.InvalidUrl -> {
                quickDownloadViewModel.onInvalidSharedUrl(result.reason, result.rawInput)
                navController.navigate(QUICK_SHARE_ROUTE) { launchSingleTop = true }
            }
            ShareIntentResult.None -> Unit
        }
        onShareEventConsumed()
    }

    LaunchedEffect(openBrowserUrl) {
        if (!openBrowserUrl.isNullOrBlank()) {
            browserStartUrl.value = openBrowserUrl
            navController.navigate(BROWSER_ROUTE) { launchSingleTop = true }
            onOpenBrowserUrlConsumed()
        }
    }

    LaunchedEffect(openTab) {
        if (openTab == KoyRoute.DOWNLOADS.route) {
            navigateToDownloads()
            onOpenTabConsumed()
        }
    }

    KoyVideoDownloaderTheme(themeMode = settings.themeMode) {
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route
        val showBottomBar = !isInPipMode && currentRoute in KoyRoute.entries.map { it.route }

        GlassAmbientBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (showBottomBar) {
                    Column {
                        // Floating YouTube-style bottom-right Mini-Player card when minimized
                        if (playerSession.sourceUrl.isNotBlank() && playerSession.title.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 10.dp, bottom = 8.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.Black,
                                    shadowElevation = 10.dp,
                                    modifier = Modifier
                                        .width(196.dp)
                                        .height(110.dp)
                                        .clickable {
                                            navController.navigate(WATCH_ROUTE) { launchSingleTop = true }
                                        },
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        if (playerSession.thumbnailUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = playerSession.thumbnailUrl,
                                                contentDescription = playerSession.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.align(Alignment.Center).size(32.dp),
                                            )
                                        }
                                        // Top-left Play / Pause circle
                                        IconButton(
                                            onClick = {
                                                val p = container.playerController.exoPlayer
                                                if (p.isPlaying) p.pause() else p.play()
                                            },
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(6.dp)
                                                .size(30.dp)
                                                .background(Color.Black.copy(alpha = 0.6f), androidx.compose.foundation.shape.CircleShape),
                                        ) {
                                            Icon(
                                                imageVector = if (playerSession.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = "Play or pause",
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        // Top-right Close X circle
                                        IconButton(
                                            onClick = { container.playerController.stopAndClear() },
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(6.dp)
                                                .size(30.dp)
                                                .background(Color.Black.copy(alpha = 0.6f), androidx.compose.foundation.shape.CircleShape),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Close mini player",
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        // Subtle bottom title strip
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .background(Color.Black.copy(alpha = 0.62f))
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        ) {
                                            Text(
                                                text = playerSession.title,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Floating Glass Pill Bottom Navigation Bar
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = glassNavSurfaceColor(),
                            shadowElevation = 12.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .border(
                                    BorderStroke(1.dp, glassBorderBrush()),
                                    RoundedCornerShape(28.dp),
                                ),
                        ) {
                        NavigationBar(
                            containerColor = Color.Transparent,
                            tonalElevation = 0.dp,
                            modifier = Modifier.height(66.dp),
                        ) {
                        KoyRoute.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (dest == KoyRoute.HOME && selected) {
                                        homeRetapNonce.intValue++
                                    } else {
                                        navController.navigate(dest.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                ),
                                icon = {
                                    if (dest == KoyRoute.DOWNLOADS && activeCount > 0) {
                                        BadgedBox(
                                            badge = { Badge { Text(activeCount.toString()) } },
                                        ) {
                                            Icon(dest.icon, contentDescription = dest.label)
                                        }
                                    } else {
                                        Icon(dest.icon, contentDescription = dest.label)
                                    }
                                },
                                label = { Text(dest.label) },
                            )
                        }
                        }
                        }
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = KoyRoute.HOME.route,
                modifier = Modifier.padding(innerPadding),
            ) {
                composable(KoyRoute.HOME.route) {
                    HomeScreen(
                        viewModel = homeViewModel,
                        onNavigateToDownloads = navigateToDownloads,
                        onOpenVideo = openRemoteVideo,
                        onOpenChannel = openChannel,
                        onOpenBrowser = {
                            navController.navigate(BROWSER_ROUTE) { launchSingleTop = true }
                        },
                        onOpenYouTubeAccount = {
                            browserStartUrl.value = com.koy.videodownloader.utils.BrowserCookieSync.YOUTUBE_HOME_URL
                            navController.navigate(BROWSER_ROUTE) { launchSingleTop = true }
                        },
                        onOpenUrlInBrowser = { url ->
                            browserStartUrl.value = url
                            navController.navigate(BROWSER_ROUTE) { launchSingleTop = true }
                        },
                        onImportMediaClick = {
                            showAppMediaBrowser.value = true
                        },
                        onDeleteDownload = { taskId ->
                            scope.launch {
                                container.downloadCoordinator.deleteTask(taskId)
                                showMessage("Removed from downloads.")
                            }
                        },
                        homeRetapNonce = homeRetapNonce.intValue,
                        hideFeedActionIcons = settings.hideFeedActionIcons,
                        onShowMessage = showMessage,
                    )
                }
                composable(WATCH_ROUTE) {
                    WatchScreen(
                        viewModel = watchViewModel,
                        onBack = {
                            if (!navController.popBackStack()) {
                                navController.navigate(KoyRoute.HOME.route) { launchSingleTop = true }
                            }
                        },
                        onOpenChannel = openChannel,
                        onOpenRelatedVideo = { url -> openRemoteVideo(url, false) },
                        onOpenDownloads = navigateToDownloads,
                        onOpenInBrowser = { url ->
                            browserStartUrl.value = url
                            navController.navigate(BROWSER_ROUTE) { launchSingleTop = true }
                        },
                        onShowMessage = showMessage,
                        isInPipMode = isInPipMode,
                        onSetPipEligible = onSetPipEligible,
                        onEnterPip = onEnterPip,
                        settings = settings,
                    )
                }
                composable(CHANNEL_ROUTE) {
                    ChannelScreen(
                        viewModel = channelViewModel,
                        onBack = {
                            if (!navController.popBackStack()) {
                                navController.navigate(KoyRoute.HOME.route) { launchSingleTop = true }
                            }
                        },
                        onOpenVideo = { url -> openRemoteVideo(url, false) },
                        onQuickDownload = { url -> openRemoteVideo(url, true) },
                        onOpenInBrowser = { url ->
                            browserStartUrl.value = url
                            navController.navigate(BROWSER_ROUTE) { launchSingleTop = true }
                        },
                    )
                }
                composable(BROWSER_ROUTE) {
                    BuiltInBrowserScreen(
                        initialUrl = browserStartUrl.value,
                        cookieStore = container.cookieStore,
                        onBack = { navController.popBackStack() },
                        onAnalyzeMediaUrl = { url ->
                            quickDownloadViewModel.onValidSharedUrl(url)
                            navController.navigate(QUICK_SHARE_ROUTE) { launchSingleTop = true }
                        },
                        onShowMessage = showMessage,
                    )
                }
                composable(QUICK_SHARE_ROUTE) {
                    QuickDownloadScreen(
                        viewModel = quickDownloadViewModel,
                        onBack = {
                            if (!navController.popBackStack()) {
                                navController.navigate(KoyRoute.HOME.route) { launchSingleTop = true }
                            }
                        },
                        onOpenHome = {
                            navController.navigate(KoyRoute.HOME.route) {
                                popUpTo(navController.graph.findStartDestination().id) { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        onOpenDownloads = navigateToDownloads,
                        onOpenInBrowser = { url ->
                            browserStartUrl.value = url
                            navController.navigate(BROWSER_ROUTE) { launchSingleTop = true }
                        },
                        onShowMessage = showMessage,
                    )
                }
                composable(KoyRoute.DOWNLOADS.route) {
                    DownloadManagerScreen(
                        viewModel = managerViewModel,
                        onPlayLocal = { entity ->
                            watchViewModel.openLocalDownload(entity)
                            navController.navigate(WATCH_ROUTE) { launchSingleTop = true }
                        },
                        onShowMessage = showMessage,
                    )
                }
                composable(KoyRoute.YOU.route) {
                    YouScreen(
                        watchHistory = watchHistory,
                        downloads = allDownloads,
                        onOpenSettings = {
                            navController.navigate(KoyRoute.SETTINGS.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenYouTubeSignIn = {
                            browserStartUrl.value = com.koy.videodownloader.utils.BrowserCookieSync.YOUTUBE_SIGN_IN_URL
                            navController.navigate(BROWSER_ROUTE) { launchSingleTop = true }
                        },
                        onOpenYouTubeUrl = { ytUrl ->
                            browserStartUrl.value = ytUrl
                            navController.navigate(BROWSER_ROUTE) { launchSingleTop = true }
                        },
                        onOpenDownloads = navigateToDownloads,
                        onPlayHistoryItem = { entry ->
                            if (entry.isLocal) {
                                val matched = allDownloads.firstOrNull { it.url == entry.url }
                                if (matched != null) {
                                    watchViewModel.openLocalDownload(matched)
                                    navController.navigate(WATCH_ROUTE) { launchSingleTop = true }
                                } else {
                                    showMessage("Local file no longer exists in Downloads.")
                                }
                            } else {
                                openRemoteVideo(entry.url, false)
                            }
                        },
                        onPlayLocalDownload = { entity ->
                            watchViewModel.openLocalDownload(entity)
                            navController.navigate(WATCH_ROUTE) { launchSingleTop = true }
                        },
                        onRestoreOldDownloads = {
                            scope.launch {
                                val count = runCatching { container.downloadCoordinator.restoreExistingSavedDownloads() }.getOrDefault(0)
                                showMessage(
                                    if (count > 0) "Restored $count saved file(s) from storage."
                                    else "No new saved files found.",
                                )
                            }
                        },
                        onClearHistory = {
                            container.watchHistoryStore.clearAll()
                            showMessage("Watch history cleared.")
                        },
                        onLoadAccountHistory = {
                            val tempCookie = container.cookieStore.exportDomainScopedTempFile(
                                com.koy.videodownloader.domain.model.MediaSourceType.YOUTUBE,
                                "https://www.youtube.com/",
                            )
                            try {
                                container.pythonEngine.fetchYouTubeFeed(
                                    category = "History",
                                    maxResults = 16,
                                    offset = 0,
                                    cookieFilePath = tempCookie?.absolutePath,
                                ).map { it.items }
                            } finally {
                                tempCookie?.delete()
                            }
                        },
                        onPlayRemoteUrl = { url -> openRemoteVideo(url, false) },
                    )
                }
                composable(KoyRoute.SETTINGS.route) {
                    SettingsScreen(
                        viewModel = settingsViewModel,
                        isFloatingAssistantRunning = floatingState.isServiceRunning,
                        cookieStore = container.cookieStore,
                        foregroundAppMonitor = container.foregroundAppMonitor,
                        onOpenYouTubeBrowser = {
                            browserStartUrl.value = com.koy.videodownloader.utils.BrowserCookieSync.YOUTUBE_SIGN_IN_URL
                            navController.navigate(BROWSER_ROUTE) { launchSingleTop = true }
                        },
                        onShowMessage = showMessage,
                    )
                }
            }
            if (showAppMediaBrowser.value) {
                com.koy.videodownloader.ui.components.AppMediaBrowserDialog(
                    onDismiss = { showAppMediaBrowser.value = false },
                    onPickCustomFiles = {
                        mediaPickerLauncher.launch(arrayOf("video/*", "audio/*", "image/*"))
                    },
                    onShowMessage = showMessage,
                )
            }
        }
        }
    }
}
