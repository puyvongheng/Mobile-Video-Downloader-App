package com.koy.videodownloader.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.sp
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
import com.koy.videodownloader.ui.components.glassNavSurfaceColor
import com.koy.videodownloader.ui.home.HomeScreen
import com.koy.videodownloader.ui.home.HomeViewModel
import com.koy.videodownloader.ui.manager.DownloadManagerScreen
import com.koy.videodownloader.ui.manager.DownloadManagerViewModel
import com.koy.videodownloader.ui.settings.SettingsScreen
import com.koy.videodownloader.ui.settings.SettingsViewModel
import com.koy.videodownloader.ui.share.QuickDownloadScreen
import com.koy.videodownloader.ui.share.QuickDownloadViewModel
import com.koy.videodownloader.ui.theme.KoyPrimary
import com.koy.videodownloader.ui.theme.KoyVideoDownloaderTheme
import com.koy.videodownloader.ui.watch.WatchScreen
import com.koy.videodownloader.ui.watch.WatchViewModel
import com.koy.videodownloader.ui.you.YouScreen
import com.koy.videodownloader.utils.ShareEvent
import com.koy.videodownloader.utils.ShareIntentResult
import kotlinx.coroutines.launch

enum class KoyRoute(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME("home", "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    BROWSER("browser", "Browser", Icons.Rounded.Language, Icons.Outlined.Language),
    DOWNLOADS("downloads", "Download", Icons.Rounded.DownloadForOffline, Icons.Outlined.DownloadForOffline),
    YOU("you", "About us", Icons.Rounded.Info, Icons.Outlined.Info),
}

private const val SETTINGS_ROUTE = "settings"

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
    LaunchedEffect(settings.autoDropQualityInBackground) {
        container.playerController.configureAutoBackgroundDataSaver(settings.autoDropQualityInBackground)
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
            subscriptionStore = container.subscriptionStore,
        ),
    )
    LaunchedEffect(allDownloads) {
        val completed = allDownloads.filter { it.status == com.koy.videodownloader.domain.model.DownloadStatus.COMPLETED }
        container.playerController.onSkipNext = {
            if (completed.isNotEmpty()) {
                val currentUrl = container.playerController.sessionState.value.sourceUrl
                val currentIdx = completed.indexOfFirst { it.url == currentUrl }
                val nextIdx = if (currentIdx >= 0) (currentIdx + 1) % completed.size else 0
                watchViewModel.openLocalDownload(completed[nextIdx])
            }
        }
        container.playerController.onSkipPrevious = {
            if (completed.isNotEmpty()) {
                val currentUrl = container.playerController.sessionState.value.sourceUrl
                val currentIdx = completed.indexOfFirst { it.url == currentUrl }
                val prevIdx = if (currentIdx >= 0) (currentIdx - 1 + completed.size) % completed.size else 0
                watchViewModel.openLocalDownload(completed[prevIdx])
            }
        }
    }
    val channelViewModel: ChannelViewModel = viewModel(
        factory = ChannelViewModel.Factory(
            pythonEngine = container.pythonEngine,
            subscriptionStore = container.subscriptionStore,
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
                    Column(modifier = Modifier.background(glassNavSurfaceColor())) {
                        // PlayTube full-width horizontal Mini-Player right above the bottom nav bar
                        if (playerSession.sourceUrl.isNotBlank() && playerSession.title.isNotBlank()) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(58.dp)
                                    .background(MaterialTheme.colorScheme.surface)
                                    .clickable {
                                        navController.navigate(WATCH_ROUTE) { launchSingleTop = true }
                                    }
                                    .padding(end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(96.dp)
                                        .height(58.dp)
                                        .background(Color.Black),
                                    contentAlignment = Alignment.Center,
                                ) {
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
                                            tint = KoyPrimary,
                                            modifier = Modifier.size(26.dp),
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        text = playerSession.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (playerSession.isPlaying) "Playing · Tap to open" else "Paused · Tap to open",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = androidx.compose.foundation.shape.CircleShape,
                                    color = KoyPrimary.copy(alpha = 0.14f),
                                    border = BorderStroke(1.5.dp, KoyPrimary),
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clickable {
                                            val p = container.playerController.exoPlayer
                                            if (p.isPlaying) p.pause() else p.play()
                                        },
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (playerSession.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = "Play or pause",
                                            tint = MaterialTheme.colorScheme.onBackground,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { container.playerController.stopAndClear() },
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close mini player",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        )

                        // Clean flat full-width PlayTube 4-tab Bottom Navigation Bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(60.dp)
                                .background(glassNavSurfaceColor()),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            KoyRoute.entries.forEach { dest ->
                                val selected = currentRoute == dest.route
                                val tint = if (selected) KoyPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(60.dp)
                                        .clickable {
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
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    val iconVec = if (selected) dest.selectedIcon else dest.unselectedIcon
                                    if (dest == KoyRoute.DOWNLOADS && activeCount > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge(containerColor = KoyPrimary, contentColor = Color.White) {
                                                    Text(activeCount.toString())
                                                }
                                            },
                                        ) {
                                            Icon(
                                                imageVector = iconVec,
                                                contentDescription = dest.label,
                                                tint = tint,
                                                modifier = Modifier.size(24.dp),
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = iconVec,
                                            contentDescription = dest.label,
                                            tint = tint,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = dest.label,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = tint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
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
                composable(KoyRoute.BROWSER.route) {
                    BuiltInBrowserScreen(
                        initialUrl = browserStartUrl.value,
                        cookieStore = container.cookieStore,
                        onBack = {
                            navController.navigate(KoyRoute.HOME.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onAnalyzeMediaUrl = { url ->
                            quickDownloadViewModel.onValidSharedUrl(url)
                            navController.navigate(QUICK_SHARE_ROUTE) { launchSingleTop = true }
                        },
                        onShowMessage = showMessage,
                    )
                }
                composable(
                    route = WATCH_ROUTE,
                    enterTransition = {
                        slideInVertically(animationSpec = tween(260)) { it / 3 } + fadeIn(tween(220))
                    },
                    exitTransition = {
                        slideOutVertically(animationSpec = tween(240)) { it / 2 } + fadeOut(tween(180))
                    },
                    popEnterTransition = {
                        fadeIn(tween(180))
                    },
                    popExitTransition = {
                        slideOutVertically(animationSpec = tween(240)) { it / 2 } + fadeOut(tween(180))
                    },
                ) {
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
                        onShowMessage = showMessage,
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
                            navController.navigate(SETTINGS_ROUTE) {
                                launchSingleTop = true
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
                composable(SETTINGS_ROUTE) {
                    SettingsScreen(
                        viewModel = settingsViewModel,
                        isFloatingAssistantRunning = floatingState.isServiceRunning,
                        cookieStore = container.cookieStore,
                        foregroundAppMonitor = container.foregroundAppMonitor,
                        onBack = { navController.popBackStack() },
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
