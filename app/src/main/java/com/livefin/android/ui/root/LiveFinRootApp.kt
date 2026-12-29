package com.livefin.android.ui.root

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.livefin.android.data.model.BaseItemDto
import com.livefin.android.data.model.LiveTvChannelDto
import com.livefin.android.data.state.AppState
import com.livefin.android.player.DragonetLivePlayerScreen
import com.livefin.android.player.DragonetMultiViewScreen
import com.livefin.android.player.PlanktonVodPlayerScreen
import com.livefin.android.player.PlaybackRequest
import com.livefin.android.ui.channels.ChannelDetailScreen
import com.livefin.android.ui.channels.ChannelsScreen
import com.livefin.android.ui.components.AboutAndSettingsDialog
import com.livefin.android.ui.components.RecordingConfigurationDialog
import com.livefin.android.ui.dvr.RecordingsScreen
import com.livefin.android.ui.guide.GuideScreen
import com.livefin.android.ui.home.HomeScreen
import com.livefin.android.ui.library.DownloadsScreen
import com.livefin.android.ui.library.LibraryCategoryScreen
import com.livefin.android.ui.library.LibraryScreen
import com.livefin.android.ui.library.MediaDetailScreen
import com.livefin.android.ui.login.LoginScreen
import com.livefin.android.ui.program.ProgramDetailScreen
import com.livefin.android.ui.theme.*
import com.livefin.android.ui.tv.TvRootScreen
import kotlinx.coroutines.launch

private enum class MobileTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    CHANNELS("Channels", Icons.Default.Tv),
    GUIDE("Guide", Icons.Default.GridOn),
    DVR("DVR", Icons.Default.FiberManualRecord),
    LIBRARY("Library", Icons.Default.VideoLibrary)
}

private sealed interface DetailOverlay {
    data class Channel(val channel: LiveTvChannelDto) : DetailOverlay
    data class Program(val program: BaseItemDto) : DetailOverlay
    data class LibraryCategory(val view: BaseItemDto) : DetailOverlay
    data class MediaDetail(val item: BaseItemDto) : DetailOverlay
    data object Downloads : DetailOverlay
}

@Composable
fun LiveFinRootApp(
    appState: AppState,
    isTvMode: Boolean,
    isInPipMode: Boolean,
    onPlaybackActiveChanged: (Boolean) -> Unit,
    onRequestPip: () -> Unit
) {
    val session by appState.uiState.collectAsState()
    val scope = rememberCoroutineScope()

    var activePlayback by remember { mutableStateOf<PlaybackRequest?>(null) }
    var multiViewInitialChannel by remember { mutableStateOf<LiveTvChannelDto?>(null) }
    var tvMinimizedChannel by remember { mutableStateOf<LiveTvChannelDto?>(null) }
    var tvMinimizedProgram by remember { mutableStateOf<BaseItemDto?>(null) }
    var didAutoLaunchTvChannel by remember { mutableStateOf(false) }

    var detailStack by remember { mutableStateOf<List<DetailOverlay>>(emptyList()) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var recordPromptProgram by remember { mutableStateOf<BaseItemDto?>(null) }

    val isPlayerOpen = activePlayback != null || multiViewInitialChannel != null
    LaunchedEffect(isPlayerOpen) {
        onPlaybackActiveChanged(isPlayerOpen)
    }

    // Android TV cold-start auto-launch of last watched channel (matching TVRootView.swift)
    LaunchedEffect(isTvMode, session.isLoggedIn, session.channels.size) {
        if (isTvMode && session.isLoggedIn && !didAutoLaunchTvChannel && session.channels.isNotEmpty() && activePlayback == null) {
            didAutoLaunchTvChannel = true
            val lastId = appState.storage.lastWatchedChannelId
            val target = session.channels.firstOrNull { it.id == lastId }
                ?: session.channels.firstOrNull { it.isFavorite }
                ?: session.channels.first()
            activePlayback = PlaybackRequest.LiveChannel(target, target.currentProgram)
        }
    }

    fun pushDetail(overlay: DetailOverlay) {
        detailStack = detailStack + overlay
    }

    fun popDetail() {
        detailStack = detailStack.dropLast(1)
    }

    LiveFinTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = LiveFinBackground) {
            if (!session.isInitialized) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = LiveFinCyan)
                }
            } else if (!session.isLoggedIn) {
                LoginScreen(appState = appState, isTvMode = isTvMode)
            } else if (multiViewInitialChannel != null) {
                DragonetMultiViewScreen(
                    appState = appState,
                    initialChannel = multiViewInitialChannel!!,
                    isTvMode = isTvMode,
                    onContinueSingleChannel = { ch ->
                        multiViewInitialChannel = null
                        activePlayback = PlaybackRequest.LiveChannel(ch, ch.currentProgram)
                    },
                    onExitAll = {
                        multiViewInitialChannel = null
                    }
                )
            } else if (activePlayback != null) {
                when (val req = activePlayback!!) {
                    is PlaybackRequest.LiveChannel -> {
                        DragonetLivePlayerScreen(
                            appState = appState,
                            initialChannel = req.channel,
                            initialProgram = req.initialProgram,
                            isRecording = req.isRecording,
                            isTvMode = isTvMode,
                            isInPipMode = isInPipMode,
                            onRequestPip = onRequestPip,
                            onOpenMultiView = { ch ->
                                activePlayback = null
                                multiViewInitialChannel = ch
                            },
                            onRecordProgram = { prog -> recordPromptProgram = prog },
                            onMinimizeToMiniPlayer = if (isTvMode) { ch, prog ->
                                tvMinimizedChannel = ch
                                tvMinimizedProgram = prog
                                activePlayback = null
                            } else null,
                            onClose = {
                                activePlayback = null
                                tvMinimizedChannel = null
                            }
                        )
                    }
                    is PlaybackRequest.VodItem -> {
                        PlanktonVodPlayerScreen(
                            appState = appState,
                            request = req,
                            isInPipMode = isInPipMode,
                            onRequestPip = onRequestPip,
                            onClose = { activePlayback = null }
                        )
                    }
                }
            } else if (detailStack.isNotEmpty()) {
                when (val top = detailStack.last()) {
                    is DetailOverlay.Channel -> ChannelDetailScreen(
                        appState = appState,
                        channel = top.channel,
                        onBack = { popDetail() },
                        onPlayLive = { ch, prog ->
                            activePlayback = PlaybackRequest.LiveChannel(ch, prog)
                        },
                        onOpenProgram = { prog -> pushDetail(DetailOverlay.Program(prog)) }
                    )
                    is DetailOverlay.Program -> ProgramDetailScreen(
                        appState = appState,
                        program = top.program,
                        onBack = { popDetail() },
                        onPlayChannel = { ch, prog ->
                            activePlayback = PlaybackRequest.LiveChannel(ch, prog)
                        },
                        onOpenProgram = { prog -> pushDetail(DetailOverlay.Program(prog)) }
                    )
                    is DetailOverlay.LibraryCategory -> LibraryCategoryScreen(
                        appState = appState,
                        libraryView = top.view,
                        onBack = { popDetail() },
                        onOpenMediaDetail = { item -> pushDetail(DetailOverlay.MediaDetail(item)) }
                    )
                    is DetailOverlay.MediaDetail -> MediaDetailScreen(
                        appState = appState,
                        initialItem = top.item,
                        onBack = { popDetail() },
                        onPlayVod = { item, queue, shuffled, isDemoLib ->
                            activePlayback = PlaybackRequest.VodItem(
                                item = item,
                                episodeQueue = queue,
                                isShuffled = shuffled,
                                isDemoLibrary = isDemoLib
                            )
                        },
                        onOpenMediaDetail = { item -> pushDetail(DetailOverlay.MediaDetail(item)) },
                        onOpenProgram = { prog -> pushDetail(DetailOverlay.Program(prog)) }
                    )
                    DetailOverlay.Downloads -> DownloadsScreen(
                        appState = appState,
                        onBack = { popDetail() },
                        onPlayOffline = { dl ->
                            activePlayback = PlaybackRequest.VodItem(
                                item = BaseItemDto(
                                    id = dl.itemId,
                                    name = dl.title,
                                    seriesName = dl.seriesName,
                                    parentIndexNumber = dl.seasonNumber,
                                    indexNumber = dl.episodeNumber,
                                    runTimeTicks = dl.runTimeTicks,
                                    userData = com.livefin.android.data.model.UserItemDataDto(
                                        playbackPositionTicks = dl.playbackPositionTicks
                                    )
                                ),
                                localFilePath = dl.filePath
                            )
                        }
                    )
                }
            } else if (isTvMode) {
                TvRootScreen(
                    appState = appState,
                    minimizedChannel = tvMinimizedChannel,
                    minimizedProgram = tvMinimizedProgram,
                    onReturnToMiniPlayer = {
                        tvMinimizedChannel?.let { ch ->
                            activePlayback = PlaybackRequest.LiveChannel(ch, tvMinimizedProgram)
                            tvMinimizedChannel = null
                        }
                    },
                    onPlayChannel = { ch, prog, isRec ->
                        activePlayback = PlaybackRequest.LiveChannel(ch, prog, isRec)
                    },
                    onOpenProgram = { prog -> pushDetail(DetailOverlay.Program(prog)) },
                    onPlayVod = { item, isDemoLib ->
                        activePlayback = PlaybackRequest.VodItem(item = item, isDemoLibrary = isDemoLib)
                    },
                    onOpenMediaDetail = { item -> pushDetail(DetailOverlay.MediaDetail(item)) },
                    onOpenLibraryCategory = { view -> pushDetail(DetailOverlay.LibraryCategory(view)) }
                )
            } else {
                // Mobile & Tablet Adaptive Shell (BottomBar on Phone, NavigationRail on Tablet >= 600dp)
                val tabs = remember(session.isDemoMode) {
                    if (session.isDemoMode) MobileTab.entries.filterNot { it == MobileTab.DVR }
                    else MobileTab.entries
                }
                var selectedTab by remember { mutableStateOf(MobileTab.HOME) }
                val isTablet = LocalConfiguration.current.screenWidthDp >= 600

                val tabContent: @Composable (Modifier) -> Unit = { mod ->
                    Box(modifier = mod) {
                        when (selectedTab) {
                            MobileTab.HOME -> HomeScreen(
                                appState = appState,
                                onOpenSettings = { showSettingsDialog = true },
                                onOpenDownloads = { pushDetail(DetailOverlay.Downloads) },
                                onPlayChannel = { ch, prog, isRec ->
                                    activePlayback = PlaybackRequest.LiveChannel(ch, prog, isRec)
                                },
                                onOpenChannelDetail = { ch -> pushDetail(DetailOverlay.Channel(ch)) },
                                onOpenProgramDetail = { prog -> pushDetail(DetailOverlay.Program(prog)) },
                                onPlayVod = { item ->
                                    activePlayback = PlaybackRequest.VodItem(item, isDemoLibrary = session.isDemoMode)
                                },
                                onOpenMediaDetail = { item -> pushDetail(DetailOverlay.MediaDetail(item)) }
                            )
                            MobileTab.CHANNELS -> ChannelsScreen(
                                appState = appState,
                                onOpenChannelDetail = { ch -> pushDetail(DetailOverlay.Channel(ch)) },
                                onPlayChannel = { ch, prog ->
                                    activePlayback = PlaybackRequest.LiveChannel(ch, prog)
                                }
                            )
                            MobileTab.GUIDE -> GuideScreen(
                                appState = appState,
                                onOpenChannel = { ch -> pushDetail(DetailOverlay.Channel(ch)) },
                                onOpenProgram = { prog -> pushDetail(DetailOverlay.Program(prog)) }
                            )
                            MobileTab.DVR -> RecordingsScreen(
                                appState = appState,
                                onWatchLiveChannel = { ch, prog ->
                                    activePlayback = PlaybackRequest.LiveChannel(ch, prog, isRecording = true)
                                },
                                onPlayRecording = { rec ->
                                    activePlayback = PlaybackRequest.VodItem(rec)
                                }
                            )
                            MobileTab.LIBRARY -> LibraryScreen(
                                appState = appState,
                                onOpenDownloads = { pushDetail(DetailOverlay.Downloads) },
                                onOpenLibraryCategory = { view -> pushDetail(DetailOverlay.LibraryCategory(view)) },
                                onOpenMediaDetail = { item -> pushDetail(DetailOverlay.MediaDetail(item)) },
                                onPlayVod = { item, isDemoLib ->
                                    activePlayback = PlaybackRequest.VodItem(item, isDemoLibrary = isDemoLib)
                                }
                            )
                        }
                    }
                }

                if (isTablet) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        NavigationRail(
                            containerColor = LiveFinSurface,
                            contentColor = Color.White,
                            modifier = Modifier.statusBarsPadding()
                        ) {
                            Spacer(Modifier.height(12.dp))
                            tabs.forEach { tab ->
                                val selected = selectedTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { selectedTab = tab },
                                    icon = {
                                        Icon(
                                            tab.icon,
                                            contentDescription = tab.label,
                                            tint = when {
                                                tab == MobileTab.DVR && selected -> LiveFinRed
                                                selected -> LiveFinCyan
                                                else -> Color.White.copy(alpha = 0.6f)
                                            }
                                        )
                                    },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                        tabContent(Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    Scaffold(
                        containerColor = LiveFinBackground,
                        bottomBar = {
                            NavigationBar(
                                containerColor = LiveFinSurface,
                                tonalElevation = 0.dp
                            ) {
                                tabs.forEach { tab ->
                                    val selected = selectedTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { selectedTab = tab },
                                        icon = {
                                            Icon(
                                                tab.icon,
                                                contentDescription = tab.label,
                                                tint = when {
                                                    tab == MobileTab.DVR && selected -> LiveFinRed
                                                    selected -> LiveFinCyan
                                                    else -> Color.White.copy(alpha = 0.6f)
                                                }
                                            )
                                        },
                                        label = {
                                            Text(
                                                tab.label,
                                                color = if (selected) Color.White else Color.White.copy(alpha = 0.6f)
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            indicatorColor = Color.White.copy(alpha = 0.12f)
                                        )
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        tabContent(Modifier.fillMaxSize().padding(bottom = innerPadding.calculateBottomPadding()))
                    }
                }
            }

            if (showSettingsDialog) {
                AboutAndSettingsDialog(
                    appState = appState,
                    onOpenDownloads = { pushDetail(DetailOverlay.Downloads) },
                    onDismiss = { showSettingsDialog = false }
                )
            }

            recordPromptProgram?.let { prog ->
                RecordingConfigurationDialog(
                    program = prog,
                    onSchedule = { cfg ->
                        recordPromptProgram = null
                        scope.launch { appState.scheduleRecording(prog, cfg) }
                    },
                    onDismiss = { recordPromptProgram = null }
                )
            }
        }
    }
}
