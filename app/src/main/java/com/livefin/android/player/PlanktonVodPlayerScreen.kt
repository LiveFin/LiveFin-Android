package com.livefin.android.player

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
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
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.livefin.android.data.model.BaseItemDto
import com.livefin.android.data.model.DateTimeUtils
import com.livefin.android.data.state.AppState
import com.livefin.android.ui.theme.LiveFinBlue
import com.livefin.android.ui.theme.LiveFinCyan
import com.livefin.android.ui.theme.LiveFinRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Plankton VOD Player (ported from PlanktonPlayerView.swift & TVPlanktonPlayerView.swift):
 * - Supports Jellyfin Library Movies/Episodes, DVR Recordings, Offline Downloads, and Demo Library
 * - Auto-resume (<95%), mark-played (>=90%) + offline sync queue
 * - Skip Intro button (Jellyfin MediaSegments + legacy IntroSkipper + chapter markers)
 * - Auto-Play Next Episode countdown pill (5s countdown at credits or 30s remaining)
 * - Audio & Subtitle track pickers + Episode Switcher drawer + PiP
 */
@OptIn(UnstableApi::class)
@Composable
fun PlanktonVodPlayerScreen(
    appState: AppState,
    request: PlaybackRequest.VodItem,
    isInPipMode: Boolean = false,
    onRequestPip: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val session by appState.uiState.collectAsState()
    val scope = rememberCoroutineScope()

    var currentItem by remember { mutableStateOf(request.item) }
    var currentLocalPath by remember { mutableStateOf(request.localFilePath) }
    var episodeQueue by remember { mutableStateOf(request.episodeQueue) }
    var autoPlayNext by remember { mutableStateOf(true) }

    var isBuffering by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showControls by remember { mutableStateOf(true) }
    var showTrackSheet by remember { mutableStateOf(false) }
    var showEpisodeDrawer by remember { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }

    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var activePlaySessionId by remember { mutableStateOf<String?>(null) }
    var activePlayMethod by remember { mutableStateOf("DirectPlay") }
    var markedPlayed by remember { mutableStateOf(false) }

    // Skip Intro & Credits markers (in ms)
    var introStartMs by remember { mutableStateOf<Long?>(null) }
    var introEndMs by remember { mutableStateOf<Long?>(null) }
    var creditsStartMs by remember { mutableStateOf<Long?>(null) }
    var nextEpisodeCountdown by remember { mutableStateOf<Int?>(null) }
    var dismissedNextPrompt by remember { mutableStateOf(false) }

    val nextEpisode = remember(currentItem.effectiveId, episodeQueue) {
        val idx = episodeQueue.indexOfFirst { it.effectiveId == currentItem.effectiveId }
        if (idx >= 0 && idx + 1 < episodeQueue.size) episodeQueue[idx + 1] else null
    }

    val activeApi = remember(request.isDemoLibrary) {
        if (request.isDemoLibrary) appState.demoLibraryClient ?: appState.api else appState.api
    }

    val exoPlayer = remember {
        LiveFinExoPlayerFactory.create(
            context = context,
            okHttpClient = activeApi.okHttpClient,
            handleAudioFocus = true,
            isLive = false
        )
    }

    // Load media & intro/credits segments
    LaunchedEffect(currentItem.effectiveId, currentLocalPath) {
        isBuffering = true
        errorMessage = null
        markedPlayed = false
        dismissedNextPrompt = false
        nextEpisodeCountdown = null
        introStartMs = null
        introEndMs = null
        creditsStartMs = null

        val itemId = currentItem.effectiveId
        val resumeMs = ((currentItem.userData?.playbackPositionTicks ?: 0L) / 10_000L)
        val totalMs = ((currentItem.runTimeTicks ?: 0L) / 10_000L)
        val shouldResume = resumeMs > 10_000L && (totalMs <= 0L || resumeMs < (totalMs * 0.95).toLong())

        if (!currentLocalPath.isNullOrBlank()) {
            activePlayMethod = "DirectPlay"
            exoPlayer.setMediaItem(LiveFinExoPlayerFactory.buildMediaItem("", currentLocalPath))
            exoPlayer.prepare()
            if (shouldResume) exoPlayer.seekTo(resumeMs)
            exoPlayer.playWhenReady = true
        } else {
            val resolved = if (request.isDemoLibrary) {
                val url = "${activeApi.serverUrl}/Videos/$itemId/stream?static=true&api_key=${activeApi.accessToken}"
                Result.success(
                    com.livefin.android.data.model.ResolvedStream(
                        url = url,
                        playSessionId = null,
                        liveStreamId = null,
                        mediaSourceId = itemId,
                        playMethod = "DirectPlay"
                    )
                )
            } else {
                activeApi.resolveVodStream(itemId, session.streamingQuality)
            }

            resolved.fold(
                onSuccess = { stream ->
                    activePlaySessionId = stream.playSessionId
                    activePlayMethod = stream.playMethod
                    exoPlayer.setMediaItem(LiveFinExoPlayerFactory.buildMediaItem(stream.url))
                    exoPlayer.prepare()
                    if (shouldResume) exoPlayer.seekTo(resumeMs)
                    exoPlayer.playWhenReady = true

                    if (!request.isDemoLibrary && !session.isDemoMode) {
                        activeApi.reportPlaybackStart(itemId, true, stream.playMethod, stream.playSessionId)
                    }
                },
                onFailure = { err ->
                    isBuffering = false
                    errorMessage = err.message ?: "Unable to load media stream."
                }
            )

            // Fetch MediaSegments / Legacy IntroSkipper / Chapters in background
            if (!request.isDemoLibrary && !session.isDemoMode) {
                launch {
                    val segments = activeApi.getMediaSegments(itemId)
                    val introSeg = segments.firstOrNull { it.type.equals("Intro", true) }
                    val outroSeg = segments.firstOrNull {
                        it.type.equals("Outro", true) || it.type.equals("Credits", true)
                    }
                    if (introSeg?.startTicks != null && introSeg.endTicks != null) {
                        introStartMs = introSeg.startTicks / 10_000L
                        introEndMs = introSeg.endTicks / 10_000L
                    } else {
                        val legacy = activeApi.getLegacyIntroTimestamps(itemId)
                        if (legacy?.introStart != null && legacy.introEnd != null) {
                            introStartMs = (legacy.introStart * 1000).toLong()
                            introEndMs = (legacy.introEnd * 1000).toLong()
                        }
                    }
                    if (outroSeg?.startTicks != null) {
                        creditsStartMs = outroSeg.startTicks / 10_000L
                    }
                }
                // Load series episodes for drawer if not already populated
                if (episodeQueue.isEmpty() && !currentItem.seriesId.isNullOrBlank()) {
                    launch {
                        activeApi.getEpisodes(currentItem.seriesId!!, currentItem.seasonId)
                            .onSuccess { eps -> if (eps.isNotEmpty()) episodeQueue = eps }
                    }
                }
            }
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED && autoPlayNext && nextEpisode != null) {
                    currentItem = nextEpisode
                    currentLocalPath = null
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                errorMessage = error.localizedMessage ?: "Playback failed."
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val posTicks = exoPlayer.currentPosition.coerceAtLeast(0L) * 10_000L
            val durMs = exoPlayer.duration.coerceAtLeast(0L)
            val completed = durMs > 0L && exoPlayer.currentPosition >= (durMs * 0.90).toLong()
            val itemId = currentItem.effectiveId
            val localPath = currentLocalPath
            val method = activePlayMethod
            val sessId = activePlaySessionId
            exoPlayer.removeListener(listener)
            exoPlayer.release()

            if (!localPath.isNullOrBlank()) {
                appState.updateOfflinePlaystate(itemId, posTicks, completed)
            } else if (!request.isDemoLibrary && !session.isDemoMode) {
                appState.runCleanup {
                    activeApi.reportPlaybackStopped(itemId, posTicks, method, sessId)
                    if (completed) activeApi.markItemPlayed(itemId)
                }
            }
        }
    }

    // Position ticker, 10s heartbeat, mark-played @90%, Next Episode countdown
    LaunchedEffect(currentItem.effectiveId) {
        var tick = 0
        while (true) {
            delay(1_000L)
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            tick++

            if (durationMs > 0L && !markedPlayed && positionMs >= (durationMs * 0.90).toLong()) {
                markedPlayed = true
                if (!currentLocalPath.isNullOrBlank()) {
                    appState.updateOfflinePlaystate(currentItem.effectiveId, positionMs * 10_000L, true)
                } else if (!request.isDemoLibrary && !session.isDemoMode) {
                    launch { activeApi.markItemPlayed(currentItem.effectiveId) }
                }
            }

            if (tick % 10 == 0 && currentLocalPath.isNullOrBlank() && !request.isDemoLibrary && !session.isDemoMode) {
                launch {
                    activeApi.reportPlaybackProgress(
                        itemId = currentItem.effectiveId,
                        positionTicks = positionMs * 10_000L,
                        canSeek = true,
                        isPaused = !isPlaying,
                        playMethod = activePlayMethod,
                        playSessionId = activePlaySessionId
                    )
                }
            }

            // Next Episode Countdown trigger
            if (autoPlayNext && nextEpisode != null && !dismissedNextPrompt && durationMs > 45_000L) {
                val triggerAt = creditsStartMs ?: (durationMs - 30_000L)
                if (positionMs >= triggerAt) {
                    val cur = nextEpisodeCountdown
                    if (cur == null) {
                        nextEpisodeCountdown = 5
                    } else if (cur > 1) {
                        nextEpisodeCountdown = cur - 1
                    } else {
                        nextEpisodeCountdown = null
                        currentItem = nextEpisode
                        currentLocalPath = null
                    }
                }
            }
        }
    }

    // Auto-hide HUD
    LaunchedEffect(showControls, interactionNonce, showEpisodeDrawer, showTrackSheet) {
        if (showControls && !showEpisodeDrawer && !showTrackSheet) {
            delay(4_500L)
            showControls = false
        }
    }

    val showSkipIntro = remember(positionMs, introStartMs, introEndMs) {
        val s = introStartMs
        val e = introEndMs
        s != null && e != null && positionMs in s..e
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                interactionNonce++
                when (ev.key) {
                    Key.Back, Key.Escape -> {
                        when {
                            showTrackSheet -> { showTrackSheet = false; true }
                            showEpisodeDrawer -> { showEpisodeDrawer = false; true }
                            else -> { onClose(); true }
                        }
                    }
                    Key.MediaPlayPause, Key.Spacebar -> {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        showControls = true
                        true
                    }
                    Key.DirectionLeft -> {
                        exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                        showControls = true
                        true
                    }
                    Key.DirectionRight -> {
                        exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L)
                        showControls = true
                        true
                    }
                    else -> {
                        if (!showControls) showControls = true
                        false
                    }
                }
            }
            .clickable(enabled = !isInPipMode) {
                if (showEpisodeDrawer) showEpisodeDrawer = false
                else showControls = !showControls
                interactionNonce++
            }
    ) {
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

        if (isBuffering && errorMessage == null) {
            CircularProgressIndicator(
                color = LiveFinCyan,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        errorMessage?.let { err ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.85f), RoundedCornerShape(16.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.ErrorOutline, null, tint = LiveFinRed, modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(10.dp))
                Text(err, color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = {
                        errorMessage = null
                        exoPlayer.prepare()
                        exoPlayer.playWhenReady = true
                    }) { Text("Retry") }
                    OutlinedButton(onClick = onClose) { Text("Close", color = Color.White) }
                }
            }
        }

        // Skip Intro Pill
        AnimatedVisibility(
            visible = showSkipIntro && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 96.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, LiveFinCyan),
                modifier = Modifier.clickable {
                    introEndMs?.let { exoPlayer.seekTo(it) }
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.FastForward, null, tint = LiveFinCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Skip Intro", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }

        // Next Episode Countdown Pill
        AnimatedVisibility(
            visible = nextEpisodeCountdown != null && nextEpisode != null && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 96.dp)
        ) {
            nextEpisode?.let { next ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xEE101624),
                    border = BorderStroke(1.dp, LiveFinBlue),
                    modifier = Modifier.padding(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column {
                            Text(
                                "Up Next in ${nextEpisodeCountdown}s",
                                color = LiveFinCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "${next.formattedEpisodeCode?.let { "$it • " }.orEmpty()}${next.displayTitle}",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = {
                                nextEpisodeCountdown = null
                                currentItem = next
                                currentLocalPath = null
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) { Text("Play Now") }
                        IconButton(onClick = {
                            dismissedNextPrompt = true
                            nextEpisodeCountdown = null
                        }) {
                            Icon(Icons.Default.Close, "Dismiss", tint = Color.White)
                        }
                    }
                }
            }
        }

        // Full VOD Controls HUD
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
                            listOf(
                                Color.Black.copy(alpha = 0.78f),
                                Color.Black.copy(alpha = 0.2f),
                                Color.Black.copy(alpha = 0.2f),
                                Color.Black.copy(alpha = 0.85f)
                            )
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                // Top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassCircleButton(Icons.Default.KeyboardArrowDown, "Close", onClick = onClose)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = currentItem.seriesName ?: currentItem.displayTitle,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (request.isShuffled) {
                                Spacer(Modifier.width(8.dp))
                                Surface(shape = CircleShape, color = LiveFinBlue) {
                                    Text(
                                        "SHUFFLE",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        val sub = if (!currentItem.seriesName.isNullOrBlank()) {
                            listOfNotNull(currentItem.formattedEpisodeCode, currentItem.displayTitle).joinToString(" • ")
                        } else {
                            currentItem.displaySubtitle.orEmpty()
                        }
                        if (sub.isNotBlank()) {
                            Text(sub, color = Color.White.copy(alpha = 0.78f), fontSize = 13.sp, maxLines = 1)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (episodeQueue.isNotEmpty()) {
                            GlassCircleButton(
                                icon = Icons.Default.Subscriptions,
                                contentDescription = "Episodes",
                                onClick = { showEpisodeDrawer = true }
                            )
                            GlassCircleButton(
                                icon = Icons.Default.AutoMode,
                                contentDescription = "Auto-Play Next",
                                tint = if (autoPlayNext) LiveFinCyan else Color.White.copy(alpha = 0.55f),
                                onClick = { autoPlayNext = !autoPlayNext }
                            )
                        }
                        GlassCircleButton(
                            icon = Icons.Default.ClosedCaption,
                            contentDescription = "Audio & Subtitles",
                            onClick = { showTrackSheet = true }
                        )
                        GlassCircleButton(
                            icon = Icons.Default.PictureInPictureAlt,
                            contentDescription = "PiP",
                            onClick = onRequestPip
                        )
                    }
                }

                // Center Transport Controls
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    if (episodeQueue.isNotEmpty()) {
                        GlassCircleButton(Icons.Default.SkipPrevious, "Restart") {
                            exoPlayer.seekTo(0L)
                            interactionNonce++
                        }
                    }
                    GlassCircleButton(Icons.Default.Replay10, "Back 10s") {
                        exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                        interactionNonce++
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.22f),
                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .size(72.dp)
                            .clickable {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                interactionNonce++
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                "Play/Pause",
                                tint = Color.White,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }
                    GlassCircleButton(Icons.Default.Forward10, "Forward 10s") {
                        exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L)
                        interactionNonce++
                    }
                    if (nextEpisode != null) {
                        GlassCircleButton(Icons.Default.SkipNext, "Next Episode") {
                            currentItem = nextEpisode
                            currentLocalPath = null
                        }
                    }
                }

                // Bottom Scrubber Capsule
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.52f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Text(DateTimeUtils.formatDurationMs(positionMs), color = Color.White, fontSize = 12.sp)
                        Slider(
                            value = positionMs.toFloat(),
                            onValueChange = {
                                interactionNonce++
                                exoPlayer.seekTo(it.toLong())
                            },
                            valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = LiveFinCyan,
                                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp)
                        )
                        Text(
                            "-${DateTimeUtils.formatDurationMs((durationMs - positionMs).coerceAtLeast(0L))}",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // Episode Switcher Drawer
        AnimatedVisibility(
            visible = showEpisodeDrawer && episodeQueue.isNotEmpty() && !isInPipMode,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = Color(0xF0101624),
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
                        Text("Episodes", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        IconButton(onClick = { showEpisodeDrawer = false }) {
                            Icon(Icons.Default.KeyboardArrowDown, "Close", tint = Color.White)
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(episodeQueue, key = { it.effectiveId }) { ep ->
                            val isCurrent = ep.effectiveId == currentItem.effectiveId
                            Box(
                                modifier = Modifier
                                    .width(180.dp)
                                    .height(104.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF1A2236))
                                    .border(
                                        width = if (isCurrent) 2.5.dp else 1.dp,
                                        color = if (isCurrent) LiveFinCyan else Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        currentItem = ep
                                        currentLocalPath = null
                                        showEpisodeDrawer = false
                                    }
                            ) {
                                AsyncImage(
                                    model = activeApi.itemImageUrl(ep.effectiveId, "Primary", maxWidth = 360),
                                    imageLoader = appState.imageLoader,
                                    contentDescription = ep.displayTitle,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                                            )
                                        )
                                )
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(8.dp)
                                ) {
                                    ep.formattedEpisodeCode?.let {
                                        Text(it, color = LiveFinCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Text(
                                        ep.displayTitle,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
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

        if (showTrackSheet) {
            val audioTracks = remember(showTrackSheet, exoPlayer.currentTracks) {
                LiveFinExoPlayerFactory.extractTracks(exoPlayer, C.TRACK_TYPE_AUDIO)
            }
            val subTracks = remember(showTrackSheet, exoPlayer.currentTracks) {
                LiveFinExoPlayerFactory.extractTracks(exoPlayer, C.TRACK_TYPE_TEXT)
            }
            TrackSelectionDialog(
                audioTracks = audioTracks,
                subtitleTracks = subTracks,
                onSelectAudio = { opt ->
                    LiveFinExoPlayerFactory.selectTrack(exoPlayer, C.TRACK_TYPE_AUDIO, opt)
                    showTrackSheet = false
                },
                onSelectSubtitle = { opt ->
                    LiveFinExoPlayerFactory.selectTrack(exoPlayer, C.TRACK_TYPE_TEXT, opt)
                    showTrackSheet = false
                },
                onDismiss = { showTrackSheet = false }
            )
        }
    }
}
