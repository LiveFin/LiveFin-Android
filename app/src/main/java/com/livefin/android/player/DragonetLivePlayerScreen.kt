package com.livefin.android.player

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.livefin.android.data.model.BaseItemDto
import com.livefin.android.data.model.DateTimeUtils
import com.livefin.android.data.model.LiveTvChannelDto
import com.livefin.android.data.sports.LiveGameScore
import com.livefin.android.data.sports.SportsEngine
import com.livefin.android.data.state.AppState
import com.livefin.android.ui.theme.LiveFinBlue
import com.livefin.android.ui.theme.LiveFinCyan
import com.livefin.android.ui.theme.LiveFinRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Dragonet Live TV Player (ported from DragonetPlayerView.swift & TVDragonetPlayerView.swift):
 * - Full-screen Media3 ExoPlayer with Jellyfin v12 3-stage stream resolution & session heartbeats
 * - Top HUD (channel logo, live program info, Record, CC/Tracks, MultiView, PiP, Close/Minimize)
 * - Bottom HUD (Play/Pause, LIVE/Jump-to-LIVE, recording scrubber, Live Sports Scoreboard pill)
 * - Slide-out 340dp Live Gamecast Sidebar (ESPN live scores, line scores, odds, venue)
 * - Swipe-up / D-pad Down Mini-EPG Quick Switch Channel Drawer
 */
@OptIn(UnstableApi::class)
@Composable
fun DragonetLivePlayerScreen(
    appState: AppState,
    initialChannel: LiveTvChannelDto,
    initialProgram: BaseItemDto?,
    isRecording: Boolean = false,
    isTvMode: Boolean = false,
    isInPipMode: Boolean = false,
    onRequestPip: () -> Unit,
    onOpenMultiView: (LiveTvChannelDto) -> Unit,
    onRecordProgram: (BaseItemDto) -> Unit,
    onMinimizeToMiniPlayer: ((LiveTvChannelDto, BaseItemDto?) -> Unit)? = null,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val session by appState.uiState.collectAsState()
    val scope = rememberCoroutineScope()

    var currentChannel by remember { mutableStateOf(initialChannel) }
    var currentProgram by remember { mutableStateOf(initialProgram ?: initialChannel.currentProgram) }
    var isBuffering by remember { mutableStateOf(true) }
    var hasRenderedFirstFrame by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var showControls by remember { mutableStateOf(true) }
    var showChannelDrawer by remember { mutableStateOf(false) }
    var showTrackSheet by remember { mutableStateOf(false) }
    var showSportsSidebar by remember { mutableStateOf(false) }
    var captionsEnabled by remember { mutableStateOf(false) }

    var activePlaySessionId by remember { mutableStateOf<String?>(null) }
    var activeLiveStreamId by remember { mutableStateOf<String?>(null) }
    var activePlayMethod by remember { mutableStateOf("Transcode") }

    var currentPositionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var isAtLiveEdge by remember { mutableStateOf(true) }

    var liveScore by remember { mutableStateOf<LiveGameScore?>(null) }
    var interactionNonce by remember { mutableIntStateOf(0) }

    val exoPlayer = remember {
        LiveFinExoPlayerFactory.create(
            context = context,
            okHttpClient = appState.api.okHttpClient,
            handleAudioFocus = true,
            isLive = true
        )
    }

    // Load or switch channel stream
    LaunchedEffect(currentChannel.id) {
        appState.storage.lastWatchedChannelId = currentChannel.id
        isBuffering = true
        hasRenderedFirstFrame = false
        errorMessage = null

        // Cleanup previous live stream session
        activeLiveStreamId?.let { prevLs ->
            scope.launch { appState.api.closeLiveStream(prevLs) }
        }

        val resolved = if (session.isDemoMode || !currentChannel.demoStreamUrl.isNullOrBlank()) {
            Result.success(
                com.livefin.android.data.model.ResolvedStream(
                    url = currentChannel.demoStreamUrl ?: "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
                    playSessionId = null,
                    liveStreamId = null,
                    mediaSourceId = currentChannel.id,
                    playMethod = "DirectPlay"
                )
            )
        } else {
            appState.api.resolveLiveStream(currentChannel.id, session.streamingQuality)
        }

        resolved.fold(
            onSuccess = { stream ->
                activePlaySessionId = stream.playSessionId
                activeLiveStreamId = stream.liveStreamId
                activePlayMethod = stream.playMethod

                exoPlayer.setMediaItem(LiveFinExoPlayerFactory.buildMediaItem(stream.url))
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true

                if (!session.isDemoMode) {
                    appState.api.reportPlaybackStart(
                        itemId = currentChannel.id,
                        canSeek = isRecording,
                        playMethod = stream.playMethod,
                        playSessionId = stream.playSessionId
                    )
                }
            },
            onFailure = { err ->
                isBuffering = false
                errorMessage = err.message ?: "Unable to tune channel."
            }
        )
    }

    // ExoPlayer listener + stall recovery
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED && !isRecording) {
                    // Auto-recover live stream edge
                    exoPlayer.seekToDefaultPosition()
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                }
            }

            override fun onRenderedFirstFrame() {
                hasRenderedFirstFrame = true
                isBuffering = false
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                errorMessage = error.localizedMessage ?: "Playback interrupted"
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val posTicks = (exoPlayer.currentPosition.coerceAtLeast(0L)) * 10_000L
            val chanId = currentChannel.id
            val method = activePlayMethod
            val sessId = activePlaySessionId
            val lsId = activeLiveStreamId
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            if (!session.isDemoMode) {
                appState.runCleanup {
                    appState.api.reportPlaybackStopped(chanId, posTicks, method, sessId)
                    if (!lsId.isNullOrBlank()) appState.api.closeLiveStream(lsId)
                }
            }
        }
    }

    // 10s Jellyfin progress heartbeat + UI position polling
    LaunchedEffect(currentChannel.id) {
        var tick = 0
        while (true) {
            delay(1_000L)
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            val liveOffset = exoPlayer.currentLiveOffset
            isAtLiveEdge = liveOffset == C.TIME_UNSET || liveOffset < 12_000L
            tick++
            if (tick % 10 == 0 && !session.isDemoMode) {
                appState.api.reportPlaybackProgress(
                    itemId = currentChannel.id,
                    positionTicks = currentPositionMs * 10_000L,
                    canSeek = isRecording,
                    isPaused = !isPlaying,
                    playMethod = activePlayMethod,
                    playSessionId = activePlaySessionId
                )
            }
        }
    }

    // 30s live EPG refresh for current channel
    LaunchedEffect(currentChannel.id, session.isDemoMode) {
        if (!session.isDemoMode) {
            while (true) {
                val fresh = appState.api.fetchCurrentProgram(currentChannel.id)
                if (fresh != null) currentProgram = fresh
                delay(30_000L)
            }
        }
    }

    // SportsEngine live score polling (12s live, 45s otherwise)
    LaunchedEffect(currentProgram?.effectiveId, currentChannel.name) {
        val prog = currentProgram
        val query = if (prog != null) {
            SportsEngine.parseQuery(
                title = prog.displayTitle,
                subtitle = prog.displaySubtitle,
                channelName = currentChannel.name,
                genres = prog.genres.orEmpty()
            )
        } else null

        if (query == null) {
            liveScore = null
            return@LaunchedEffect
        }
        while (true) {
            val score = SportsEngine.resolveLiveScore(query)
            liveScore = score
            delay(if (score?.isLive == true) 12_000L else 45_000L)
        }
    }

    // Controls auto-hide timer
    LaunchedEffect(showControls, interactionNonce, showChannelDrawer, showTrackSheet) {
        if (showControls && !showChannelDrawer && !showTrackSheet) {
            delay(if (isTvMode) 8_000L else 4_000L)
            showControls = false
        }
    }

    // Drawer auto-dismiss after 15s
    LaunchedEffect(showChannelDrawer, interactionNonce) {
        if (showChannelDrawer) {
            delay(15_000L)
            showChannelDrawer = false
        }
    }

    val isScheduled = remember(session.timers, currentProgram) {
        val pid = currentProgram?.effectiveId
        pid != null && session.timers.any { it.programId == pid }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                interactionNonce++
                when (keyEvent.key) {
                    Key.Back, Key.Escape -> {
                        when {
                            showSportsSidebar -> { showSportsSidebar = false; true }
                            showTrackSheet -> { showTrackSheet = false; true }
                            showChannelDrawer -> { showChannelDrawer = false; true }
                            isTvMode && onMinimizeToMiniPlayer != null -> {
                                onMinimizeToMiniPlayer(currentChannel, currentProgram)
                                true
                            }
                            else -> { onClose(); true }
                        }
                    }
                    Key.DirectionDown -> {
                        if (!showChannelDrawer && !showTrackSheet) {
                            showChannelDrawer = true
                            showControls = true
                            true
                        } else false
                    }
                    Key.MediaPlayPause, Key.Spacebar -> {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        showControls = true
                        true
                    }
                    Key.ChannelUp -> {
                        val idx = session.channels.indexOfFirst { it.id == currentChannel.id }
                        if (idx >= 0 && session.channels.size > 1) {
                            val next = session.channels[(idx + 1) % session.channels.size]
                            currentChannel = next
                            currentProgram = next.currentProgram
                        }
                        true
                    }
                    Key.ChannelDown -> {
                        val idx = session.channels.indexOfFirst { it.id == currentChannel.id }
                        if (idx >= 0 && session.channels.size > 1) {
                            val prev = session.channels[(idx - 1 + session.channels.size) % session.channels.size]
                            currentChannel = prev
                            currentProgram = prev.currentProgram
                        }
                        true
                    }
                    else -> {
                        if (!showControls) showControls = true
                        false
                    }
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, dragAmount ->
                    if (dragAmount < -35f) {
                        showChannelDrawer = true
                        showControls = true
                        interactionNonce++
                    } else if (dragAmount > 35f && showChannelDrawer) {
                        showChannelDrawer = false
                    }
                }
            }
            .clickable(enabled = !isInPipMode) {
                if (showChannelDrawer) showChannelDrawer = false
                else showControls = !showControls
                interactionNonce++
            }
    ) {
        // Video Surface
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    keepScreenOn = true
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { it.player = exoPlayer },
            modifier = Modifier.fillMaxSize()
        )

        // Loading / Buffering Artwork Overlay until first video frame
        if (!hasRenderedFirstFrame && errorMessage == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0A0F1A)),
                contentAlignment = Alignment.Center
            ) {
                val artUrl = currentProgram?.let { prog ->
                    if (!session.isDemoMode) appState.api.itemImageUrl(prog.effectiveId, "Primary", maxWidth = 900) else null
                } ?: if (!session.isDemoMode) appState.api.channelLogoUrl(currentChannel.id, 400) else null

                if (artUrl != null) {
                    AsyncImage(
                        model = artUrl,
                        imageLoader = appState.imageLoader,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(0.28f)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = LiveFinCyan, strokeWidth = 3.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = currentChannel.name,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    currentProgram?.displayTitle?.let {
                        Text(text = it, color = Color.White.copy(alpha = 0.78f), fontSize = 14.sp)
                    }
                }
            }
        }

        // Error overlay with Retry
        errorMessage?.let { err ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = LiveFinRed, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Stream Error", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(err, color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp)
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = {
                            errorMessage = null
                            isBuffering = true
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = true
                        }) {
                            Text("Retry")
                        }
                        OutlinedButton(onClick = onClose) {
                            Text("Close", color = Color.White)
                        }
                    }
                }
            }
        }

        // HUD Overlay (hidden in PiP)
        AnimatedVisibility(
            visible = showControls && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.78f),
                                Color.Transparent,
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.85f)
                            )
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                // TOP HUD BAR
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!session.isDemoMode) {
                        AsyncImage(
                            model = appState.api.channelLogoUrl(currentChannel.id, 180),
                            imageLoader = appState.imageLoader,
                            contentDescription = currentChannel.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.1f))
                                .padding(4.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentProgram?.displayTitle ?: currentChannel.name,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = listOfNotNull(
                            currentChannel.displayNumber.takeIf { it.isNotBlank() }?.let { "Ch $it" },
                            currentChannel.name,
                            currentProgram?.displaySubtitle
                        ).joinToString(" • ")
                        Text(
                            text = sub,
                            color = Color.White.copy(alpha = 0.75f),
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (session.canManageRecordings && currentProgram != null && !session.isDemoMode) {
                            GlassCircleButton(
                                icon = Icons.Default.FiberManualRecord,
                                contentDescription = "Record",
                                tint = if (isScheduled) LiveFinRed else Color.White,
                                onClick = { currentProgram?.let(onRecordProgram) }
                            )
                        }
                        GlassCircleButton(
                            icon = Icons.Default.ClosedCaption,
                            contentDescription = "Audio & Captions",
                            tint = if (captionsEnabled) LiveFinCyan else Color.White,
                            onClick = { showTrackSheet = true }
                        )
                        GlassCircleButton(
                            icon = Icons.Default.GridView,
                            contentDescription = "MultiView",
                            onClick = { onOpenMultiView(currentChannel) }
                        )
                        GlassCircleButton(
                            icon = Icons.Default.PictureInPictureAlt,
                            contentDescription = "Picture in Picture",
                            onClick = onRequestPip
                        )
                        GlassCircleButton(
                            icon = if (isTvMode && onMinimizeToMiniPlayer != null) Icons.Default.KeyboardArrowDown else Icons.Default.Close,
                            contentDescription = "Close",
                            onClick = {
                                if (isTvMode && onMinimizeToMiniPlayer != null) {
                                    onMinimizeToMiniPlayer(currentChannel, currentProgram)
                                } else {
                                    onClose()
                                }
                            }
                        )
                    }
                }

                // BOTTOM HUD BAR
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                ) {
                    // Program timeline / Recording scrubber
                    if (isRecording && durationMs > 0L) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                DateTimeUtils.formatDurationMs(currentPositionMs),
                                color = Color.White,
                                fontSize = 12.sp
                            )
                            Slider(
                                value = currentPositionMs.toFloat(),
                                onValueChange = { exoPlayer.seekTo(it.toLong()) },
                                valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                                colors = SliderDefaults.colors(
                                    thumbColor = LiveFinRed,
                                    activeTrackColor = LiveFinRed
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 8.dp)
                            )
                            Text(
                                "-${DateTimeUtils.formatDurationMs((durationMs - currentPositionMs).coerceAtLeast(0L))}",
                                color = Color.White.copy(alpha = 0.8f),
                                fontSize = 12.sp
                            )
                        }
                    } else if (currentProgram != null) {
                        val prog = currentProgram!!
                        LinearProgressIndicator(
                            progress = { prog.liveProgress },
                            color = LiveFinCyan,
                            trackColor = Color.White.copy(alpha = 0.22f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .size(52.dp)
                                    .clickable {
                                        interactionNonce++
                                        if (exoPlayer.isPlaying) {
                                            exoPlayer.pause()
                                        } else {
                                            if (!isRecording && !isAtLiveEdge) {
                                                exoPlayer.seekToDefaultPosition()
                                            }
                                            exoPlayer.play()
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "Play/Pause",
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }

                            // LIVE / Jump to LIVE capsule
                            Surface(
                                shape = CircleShape,
                                color = if (isAtLiveEdge) LiveFinRed.copy(alpha = 0.85f) else LiveFinBlue,
                                modifier = Modifier.clickable {
                                    exoPlayer.seekToDefaultPosition()
                                    exoPlayer.play()
                                }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(Color.White)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (isAtLiveEdge) "LIVE" else "Jump to LIVE",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // Quick Switch Channels button
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                                modifier = Modifier.clickable {
                                    showChannelDrawer = !showChannelDrawer
                                    interactionNonce++
                                }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.LiveTv, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Channels", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        // Live Sports Scoreboard trigger pill
                        liveScore?.let { score ->
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, LiveFinCyan.copy(alpha = 0.55f)),
                                modifier = Modifier.clickable { showSportsSidebar = !showSportsSidebar }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        "${score.away.abbreviation} ${score.away.score} - ${score.home.score} ${score.home.abbreviation}",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                    Text(
                                        score.statusDetail,
                                        color = if (score.isLive) LiveFinCyan else Color.White.copy(alpha = 0.7f),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Mini-EPG Quick Switch Channel Drawer
        AnimatedVisibility(
            visible = showChannelDrawer && !isInPipMode,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = Color(0xEE101624),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Quick Switch Channels",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        IconButton(onClick = { showChannelDrawer = false }) {
                            Icon(Icons.Default.KeyboardArrowDown, "Dismiss", tint = Color.White)
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(session.channels, key = { it.id }) { ch ->
                            val isCurrent = ch.id == currentChannel.id
                            Box(
                                modifier = Modifier
                                    .width(172.dp)
                                    .height(98.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF1A2236))
                                    .border(
                                        width = if (isCurrent) 2.5.dp else 1.dp,
                                        color = if (isCurrent) LiveFinCyan else Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        currentChannel = ch
                                        currentProgram = ch.currentProgram
                                        showChannelDrawer = false
                                        interactionNonce++
                                    }
                            ) {
                                if (!session.isDemoMode) {
                                    AsyncImage(
                                        model = ch.currentProgram?.let {
                                            appState.api.itemImageUrl(it.effectiveId, "Primary", maxWidth = 360)
                                        } ?: appState.api.channelLogoUrl(ch.id, 240),
                                        imageLoader = appState.imageLoader,
                                        contentDescription = ch.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().alpha(0.55f)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                            )
                                        )
                                )
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = "${ch.displayNumber} ${ch.name}".trim(),
                                        color = if (isCurrent) LiveFinCyan else Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    ch.currentProgram?.displayTitle?.let { progTitle ->
                                        Text(
                                            text = progTitle,
                                            color = Color.White.copy(alpha = 0.8f),
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Slide-out Live Sports Gamecast Sidebar
        AnimatedVisibility(
            visible = showSportsSidebar && liveScore != null && !isInPipMode,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            liveScore?.let { score ->
                LiveSportsSidebar(
                    score = score,
                    appState = appState,
                    onClose = { showSportsSidebar = false }
                )
            }
        }

        // Audio & Captions Track Picker Dialog
        if (showTrackSheet) {
            val audioTracks = remember(showTrackSheet, exoPlayer.currentTracks) {
                LiveFinExoPlayerFactory.extractTracks(exoPlayer, C.TRACK_TYPE_AUDIO)
            }
            val textTracks = remember(showTrackSheet, exoPlayer.currentTracks) {
                LiveFinExoPlayerFactory.extractTracks(exoPlayer, C.TRACK_TYPE_TEXT)
            }
            TrackSelectionDialog(
                audioTracks = audioTracks,
                subtitleTracks = textTracks,
                onSelectAudio = { opt ->
                    LiveFinExoPlayerFactory.selectTrack(exoPlayer, C.TRACK_TYPE_AUDIO, opt)
                    showTrackSheet = false
                },
                onSelectSubtitle = { opt ->
                    captionsEnabled = opt != null
                    LiveFinExoPlayerFactory.selectTrack(exoPlayer, C.TRACK_TYPE_TEXT, opt)
                    showTrackSheet = false
                },
                onDismiss = { showTrackSheet = false }
            )
        }
    }
}

@Composable
fun GlassCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.52f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        modifier = Modifier
            .size(40.dp)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun LiveSportsSidebar(
    score: LiveGameScore,
    appState: AppState,
    onClose: () -> Unit
) {
    Surface(
        color = Color(0xF0101624),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = Modifier
            .fillMaxHeight()
            .width(340.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(score.league.displayName, color = LiveFinCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("Live Gamecast", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, "Close", tint = Color.White)
                }
            }

            Surface(
                color = Color.White.copy(alpha = 0.06f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        score.statusDetail,
                        color = if (score.isLive) LiveFinRed else Color.White.copy(alpha = 0.75f),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    TeamScoreRow(score.away, appState)
                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                    TeamScoreRow(score.home, appState)
                }
            }

            if (score.away.lineScores.isNotEmpty() || score.home.lineScores.isNotEmpty()) {
                val periods = maxOf(score.away.lineScores.size, score.home.lineScores.size)
                Surface(
                    color = Color.White.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Box Score", color = Color.White.copy(alpha = 0.8f), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text("TEAM", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp, modifier = Modifier.weight(1.4f))
                            for (i in 1..periods) {
                                Text("$i", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp, modifier = Modifier.weight(1f))
                            }
                            Text("T", color = LiveFinCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(score.away.abbreviation, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.weight(1.4f))
                            for (i in 0 until periods) {
                                Text(score.away.lineScores.getOrElse(i) { "-" }, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, modifier = Modifier.weight(1f))
                            }
                            Text(score.away.score, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(score.home.abbreviation, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.weight(1.4f))
                            for (i in 0 until periods) {
                                Text(score.home.lineScores.getOrElse(i) { "-" }, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, modifier = Modifier.weight(1f))
                            }
                            Text(score.home.score, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            if (score.oddsDetails != null || score.overUnder != null || score.venue != null || score.broadcast != null) {
                Surface(
                    color = Color.White.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Game Info", color = Color.White.copy(alpha = 0.8f), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        score.oddsDetails?.let { Text("Line: $it", color = Color.White, fontSize = 12.sp) }
                        score.overUnder?.let { Text("Over/Under: $it", color = Color.White, fontSize = 12.sp) }
                        score.venue?.let { Text("Venue: $it", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp) }
                        score.broadcast?.let { Text("Broadcast: $it", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamScoreRow(team: com.livefin.android.data.sports.TeamScoreInfo, appState: AppState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!team.logoUrl.isNullOrBlank()) {
            AsyncImage(
                model = team.logoUrl,
                imageLoader = appState.imageLoader,
                contentDescription = team.displayName,
                modifier = Modifier.size(30.dp)
            )
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                team.rank?.let {
                    Text("#$it ", color = LiveFinCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Text(
                    team.shortDisplayName.ifBlank { team.displayName },
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            team.record?.let {
                Text(it, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
            }
        }
        Text(
            team.score,
            color = Color.White,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 24.sp
        )
    }
}

@Composable
fun TrackSelectionDialog(
    audioTracks: List<PlayerTrackOption>,
    subtitleTracks: List<PlayerTrackOption>,
    onSelectAudio: (PlayerTrackOption) -> Unit,
    onSelectSubtitle: (PlayerTrackOption?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141B2D),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = { Text("Audio & Captions", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Captions / Subtitles", color = LiveFinCyan, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelectSubtitle(null) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Off", color = Color.White, modifier = Modifier.weight(1f))
                    if (subtitleTracks.none { it.isSelected }) {
                        Icon(Icons.Default.Check, null, tint = LiveFinCyan)
                    }
                }
                subtitleTracks.forEach { track ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectSubtitle(track) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(track.label, color = Color.White, modifier = Modifier.weight(1f))
                        if (track.isSelected) Icon(Icons.Default.Check, null, tint = LiveFinCyan)
                    }
                }

                if (audioTracks.isNotEmpty()) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                    Text("Audio", color = LiveFinCyan, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    audioTracks.forEach { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSelectAudio(track) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(track.label, color = Color.White, modifier = Modifier.weight(1f))
                            if (track.isSelected) Icon(Icons.Default.Check, null, tint = LiveFinCyan)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = LiveFinCyan) }
        }
    )
}
