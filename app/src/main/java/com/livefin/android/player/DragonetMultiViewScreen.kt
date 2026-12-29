package com.livefin.android.player

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.livefin.android.data.model.LiveTvChannelDto
import com.livefin.android.data.sports.LiveGameScore
import com.livefin.android.data.sports.SportsEngine
import com.livefin.android.data.state.AppState
import com.livefin.android.ui.theme.LiveFinBlue
import com.livefin.android.ui.theme.LiveFinCyan
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Dragonet MultiView (ported from DragonetMultiView.swift & TVMultiViewPlayerView):
 * - Up to 6 simultaneous Media3 Live TV streams
 * - Adaptive 16:9 Grid plus TV layout presets (Grid, Side Rail, Cinema Dock, PiP Stack)
 * - Single active audio focus (blue/cyan border + speaker badge), Follow-Focus vs Audio Lock
 * - Live sports score pills on sports channels
 * - Add Channel picker with All / Favorites / Sports / News filters
 * - Exit Handoff dialog to continue watching a chosen channel full screen
 */
@OptIn(UnstableApi::class)
@Composable
fun DragonetMultiViewScreen(
    appState: AppState,
    initialChannel: LiveTvChannelDto,
    isTvMode: Boolean = false,
    onContinueSingleChannel: (LiveTvChannelDto) -> Unit,
    onExitAll: () -> Unit
) {
    val session by appState.uiState.collectAsState()
    val scope = rememberCoroutineScope()

    var channels by remember { mutableStateOf(listOf(initialChannel)) }
    var activeAudioIndex by remember { mutableIntStateOf(0) }
    var audioFollowsFocus by remember { mutableStateOf(isTvMode) }
    var layoutMode by remember { mutableStateOf(MultiViewLayout.GRID) }
    var showHud by remember { mutableStateOf(true) }
    var showChannelPicker by remember { mutableStateOf(true) } // immediately let user pick 2nd channel
    var showExitHandoff by remember { mutableStateOf(false) }
    var hudNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(showHud, hudNonce, showChannelPicker) {
        if (showHud && !showChannelPicker) {
            delay(5_000L)
            showHud = false
        }
    }

    // Clamp activeAudioIndex when channels change
    LaunchedEffect(channels.size) {
        if (channels.isEmpty()) {
            onExitAll()
        } else if (activeAudioIndex >= channels.size) {
            activeAudioIndex = 0
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable {
                showHud = !showHud
                hudNonce++
            }
    ) {
        // Render streams according to selected layout
        when {
            layoutMode == MultiViewLayout.SIDE_RAIL && channels.size >= 2 -> {
                Row(
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MultiViewStreamTile(
                        appState = appState,
                        channel = channels[0],
                        isAudioActive = activeAudioIndex == 0,
                        canRemove = channels.size > 1,
                        showHud = showHud,
                        onSelectAudio = {
                            activeAudioIndex = 0
                            showHud = true
                            hudNonce++
                        },
                        onFocus = { if (audioFollowsFocus) activeAudioIndex = 0 },
                        onRemove = { channels = channels.filterIndexed { i, _ -> i != 0 } },
                        modifier = Modifier.weight(2.3f).fillMaxHeight()
                    )
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        channels.drop(1).forEachIndexed { idx, ch ->
                            val actualIdx = idx + 1
                            MultiViewStreamTile(
                                appState = appState,
                                channel = ch,
                                isAudioActive = activeAudioIndex == actualIdx,
                                canRemove = channels.size > 1,
                                showHud = showHud,
                                onSelectAudio = {
                                    activeAudioIndex = actualIdx
                                    showHud = true
                                    hudNonce++
                                },
                                onFocus = { if (audioFollowsFocus) activeAudioIndex = actualIdx },
                                onRemove = { channels = channels.filterIndexed { i, _ -> i != actualIdx } },
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            )
                        }
                    }
                }
            }

            layoutMode == MultiViewLayout.CINEMA_DOCK && channels.size >= 2 -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MultiViewStreamTile(
                        appState = appState,
                        channel = channels[0],
                        isAudioActive = activeAudioIndex == 0,
                        canRemove = channels.size > 1,
                        showHud = showHud,
                        onSelectAudio = { activeAudioIndex = 0; showHud = true; hudNonce++ },
                        onFocus = { if (audioFollowsFocus) activeAudioIndex = 0 },
                        onRemove = { channels = channels.filterIndexed { i, _ -> i != 0 } },
                        modifier = Modifier.weight(2.4f).fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        channels.drop(1).forEachIndexed { idx, ch ->
                            val actualIdx = idx + 1
                            MultiViewStreamTile(
                                appState = appState,
                                channel = ch,
                                isAudioActive = activeAudioIndex == actualIdx,
                                canRemove = channels.size > 1,
                                showHud = showHud,
                                onSelectAudio = { activeAudioIndex = actualIdx; showHud = true; hudNonce++ },
                                onFocus = { if (audioFollowsFocus) activeAudioIndex = actualIdx },
                                onRemove = { channels = channels.filterIndexed { i, _ -> i != actualIdx } },
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }
                }
            }

            layoutMode == MultiViewLayout.PIP_STACK && channels.size >= 2 -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    MultiViewStreamTile(
                        appState = appState,
                        channel = channels[0],
                        isAudioActive = activeAudioIndex == 0,
                        canRemove = channels.size > 1,
                        showHud = showHud,
                        onSelectAudio = { activeAudioIndex = 0; showHud = true; hudNonce++ },
                        onFocus = { if (audioFollowsFocus) activeAudioIndex = 0 },
                        onRemove = { channels = channels.filterIndexed { i, _ -> i != 0 } },
                        modifier = Modifier.fillMaxSize()
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(16.dp)
                            .width(220.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        channels.drop(1).forEachIndexed { idx, ch ->
                            val actualIdx = idx + 1
                            MultiViewStreamTile(
                                appState = appState,
                                channel = ch,
                                isAudioActive = activeAudioIndex == actualIdx,
                                canRemove = channels.size > 1,
                                showHud = showHud,
                                onSelectAudio = { activeAudioIndex = actualIdx; showHud = true; hudNonce++ },
                                onFocus = { if (audioFollowsFocus) activeAudioIndex = actualIdx },
                                onRemove = { channels = channels.filterIndexed { i, _ -> i != actualIdx } },
                                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                            )
                        }
                    }
                }
            }

            else -> {
                // Adaptive Grid: 1, 1x2, 2+1, 2x2, 3+2, 3x2
                val rows: List<List<Pair<Int, LiveTvChannelDto>>> = remember(channels) {
                    val indexed = channels.mapIndexed { idx, ch -> idx to ch }
                    when (indexed.size) {
                        1 -> listOf(indexed)
                        2 -> listOf(indexed)
                        3 -> listOf(indexed.take(2), indexed.drop(2))
                        4 -> listOf(indexed.take(2), indexed.drop(2))
                        5 -> listOf(indexed.take(3), indexed.drop(3))
                        else -> listOf(indexed.take(3), indexed.drop(3).take(3))
                    }
                }
                Column(
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
                        ) {
                            rowItems.forEach { (idx, ch) ->
                                MultiViewStreamTile(
                                    appState = appState,
                                    channel = ch,
                                    isAudioActive = activeAudioIndex == idx,
                                    canRemove = channels.size > 1,
                                    showHud = showHud,
                                    onSelectAudio = {
                                        if (activeAudioIndex == idx) showHud = !showHud
                                        else {
                                            activeAudioIndex = idx
                                            showHud = true
                                        }
                                        hudNonce++
                                    },
                                    onFocus = { if (audioFollowsFocus) activeAudioIndex = idx },
                                    onRemove = { channels = channels.filterIndexed { i, _ -> i != idx } },
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top MultiView Glass HUD
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(14.dp)
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    GlassCircleButton(Icons.Default.Close, "Exit MultiView") {
                        if (channels.size > 1) showExitHandoff = true
                        else channels.firstOrNull()?.let(onContinueSingleChannel) ?: onExitAll()
                    }
                }
                if (channels.size < 6) {
                    item {
                        Surface(
                            shape = CircleShape,
                            color = LiveFinBlue,
                            modifier = Modifier.clickable {
                                showChannelPicker = true
                                hudNonce++
                            }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Default.Add, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Add Channel (${channels.size}/6)",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
                items(MultiViewLayout.entries) { preset ->
                    val selected = layoutMode == preset
                    Surface(
                        shape = CircleShape,
                        color = if (selected) Color.White else Color.Black.copy(alpha = 0.62f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        modifier = Modifier.clickable {
                            layoutMode = preset
                            hudNonce++
                        }
                    ) {
                        Text(
                            preset.label,
                            color = if (selected) Color.Black else Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
                if (isTvMode) {
                    item {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, LiveFinCyan.copy(alpha = 0.5f)),
                            modifier = Modifier.clickable { audioFollowsFocus = !audioFollowsFocus }
                        ) {
                            Text(
                                if (audioFollowsFocus) "Audio: Follow Focus" else "Audio: Locked",
                                color = LiveFinCyan,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }

        // Add Channel Picker Dialog
        if (showChannelPicker) {
            MultiViewChannelPickerDialog(
                appState = appState,
                channels = session.channels.filterNot { ch -> channels.any { it.id == ch.id } },
                onPick = { picked ->
                    if (channels.size < 6) {
                        channels = channels + picked
                    }
                    showChannelPicker = false
                    hudNonce++
                },
                onDismiss = { showChannelPicker = false }
            )
        }

        // Exit Handoff Dialog ("Continue Watching")
        if (showExitHandoff) {
            AlertDialog(
                onDismissRequest = { showExitHandoff = false },
                containerColor = Color(0xFF141B2D),
                titleContentColor = Color.White,
                textContentColor = Color.White,
                title = { Text("Continue Watching?", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Choose a channel to continue watching full screen, or exit all streams.", fontSize = 13.sp, color = Color.White.copy(alpha = 0.78f))
                        channels.forEach { ch ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.08f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showExitHandoff = false
                                        onContinueSingleChannel(ch)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.PlayArrow, null, tint = LiveFinCyan)
                                    Spacer(Modifier.width(10.dp))
                                    Text("${ch.displayNumber} ${ch.name}".trim(), color = Color.White, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showExitHandoff = false; onExitAll() }) {
                        Text("Exit All", color = Color(0xFFFF5A5A))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showExitHandoff = false }) {
                        Text("Stay in MultiView", color = Color.White)
                    }
                }
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MultiViewStreamTile(
    appState: AppState,
    channel: LiveTvChannelDto,
    isAudioActive: Boolean,
    canRemove: Boolean,
    showHud: Boolean,
    onSelectAudio: () -> Unit,
    onFocus: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val session by appState.uiState.collectAsState()
    var isLoading by remember { mutableStateOf(true) }
    var liveStreamId by remember { mutableStateOf<String?>(null) }
    var liveScore by remember { mutableStateOf<LiveGameScore?>(null) }

    val player = remember(channel.id) {
        LiveFinExoPlayerFactory.create(
            context = context,
            okHttpClient = appState.api.okHttpClient,
            handleAudioFocus = false,
            isLive = true
        )
    }

    LaunchedEffect(isAudioActive) {
        player.volume = if (isAudioActive) 1f else 0f
    }

    LaunchedEffect(channel.id) {
        isLoading = true
        val resolved = if (session.isDemoMode || !channel.demoStreamUrl.isNullOrBlank()) {
            Result.success(
                com.livefin.android.data.model.ResolvedStream(
                    url = channel.demoStreamUrl ?: "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
                    playSessionId = null,
                    liveStreamId = null,
                    mediaSourceId = channel.id,
                    playMethod = "DirectPlay"
                )
            )
        } else {
            appState.api.resolveLiveStream(channel.id, session.streamingQuality)
        }
        resolved.onSuccess { stream ->
            liveStreamId = stream.liveStreamId
            player.setMediaItem(LiveFinExoPlayerFactory.buildMediaItem(stream.url))
            player.prepare()
            player.volume = if (isAudioActive) 1f else 0f
            player.playWhenReady = true
            isLoading = false
        }.onFailure {
            isLoading = false
        }
    }

    // Sports overlay polling for each tile
    LaunchedEffect(channel.id, channel.currentProgram?.effectiveId) {
        val prog = channel.currentProgram ?: return@LaunchedEffect
        val q = SportsEngine.parseQuery(prog.displayTitle, prog.displaySubtitle, channel.name, prog.genres.orEmpty())
            ?: return@LaunchedEffect
        while (true) {
            liveScore = SportsEngine.resolveLiveScore(q)
            delay(20_000L)
        }
    }

    DisposableEffect(player) {
        onDispose {
            val ls = liveStreamId
            player.release()
            if (!ls.isNullOrBlank() && !session.isDemoMode) {
                appState.runCleanup { appState.api.closeLiveStream(ls) }
            }
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0C1220))
            .border(
                width = if (isAudioActive) 3.dp else 1.dp,
                color = if (isAudioActive) LiveFinCyan else Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp)
            )
            .onFocusChanged { if (it.isFocused) onFocus() }
            .focusable()
            .clickable(onClick = onSelectAudio)
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { it.player = player },
            modifier = Modifier.fillMaxSize()
        )

        if (isLoading) {
            CircularProgressIndicator(
                color = LiveFinCyan,
                strokeWidth = 2.5.dp,
                modifier = Modifier.align(Alignment.Center).size(28.dp)
            )
        }

        // Top-left live sports score pill
        liveScore?.let { score ->
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
            ) {
                Text(
                    "${score.away.abbreviation} ${score.away.score} - ${score.home.score} ${score.home.abbreviation} • ${score.statusDetail}",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Top-right Remove stream button
        if (showHud && canRemove) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.65f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(28.dp)
                    .clickable(onClick = onRemove)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Close, "Remove", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }

        // Bottom-left channel label + Bottom-right active speaker badge
        if (showHud || isAudioActive) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.65f),
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
            ) {
                Text(
                    channel.name,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        if (isAudioActive) {
            Surface(
                shape = CircleShape,
                color = LiveFinBlue,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(28.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, "Audio Active", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun MultiViewChannelPickerDialog(
    appState: AppState,
    channels: List<LiveTvChannelDto>,
    onPick: (LiveTvChannelDto) -> Unit,
    onDismiss: () -> Unit
) {
    val session by appState.uiState.collectAsState()
    var filter by remember { mutableStateOf("All") }
    val filters = listOf("All", "Favorites", "Sports", "News")

    val filtered = remember(channels, filter) {
        when (filter) {
            "Favorites" -> channels.filter { it.isFavorite }
            "Sports" -> channels.filter {
                it.currentProgram?.isSports == true ||
                    it.name.contains("sport", true) ||
                    it.name.contains("espn", true)
            }
            "News" -> channels.filter {
                it.currentProgram?.isNews == true ||
                    it.name.contains("news", true) ||
                    it.name.contains("cnn", true)
            }
            else -> channels
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141B2D),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = { Text("Add Channel to MultiView", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.heightIn(max = 420.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filters) { f ->
                        FilterChip(
                            selected = filter == f,
                            onClick = { filter = f },
                            label = { Text(f) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (filtered.isEmpty()) {
                    Text("No channels match this filter.", color = Color.White.copy(alpha = 0.7f))
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filtered, key = { it.id }) { ch ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.08f),
                                modifier = Modifier.fillMaxWidth().clickable { onPick(ch) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (!session.isDemoMode) {
                                        AsyncImage(
                                            model = appState.api.channelLogoUrl(ch.id, 120),
                                            imageLoader = appState.imageLoader,
                                            contentDescription = ch.name,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(6.dp))
                                        )
                                        Spacer(Modifier.width(10.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "${ch.displayNumber} ${ch.name}".trim(),
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        ch.currentProgram?.displayTitle?.let {
                                            Text(it, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1)
                                        }
                                    }
                                    Icon(Icons.Default.AddCircleOutline, null, tint = LiveFinCyan)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = LiveFinCyan) }
        }
    )
}
