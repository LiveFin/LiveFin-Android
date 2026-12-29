package com.livefin.android.ui.channels

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.livefin.android.data.demo.DemoData
import com.livefin.android.data.model.BaseItemDto
import com.livefin.android.data.model.DateTimeUtils
import com.livefin.android.data.model.LiveTvChannelDto
import com.livefin.android.data.state.AppState
import com.livefin.android.ui.components.GlassCard
import com.livefin.android.ui.theme.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

@Composable
fun ChannelsScreen(
    appState: AppState,
    onOpenChannelDetail: (LiveTvChannelDto) -> Unit,
    onPlayChannel: (LiveTvChannelDto, BaseItemDto?) -> Unit
) {
    val session by appState.uiState.collectAsState()
    var searchQuery by remember { mutableStateOf("") }

    val filtered = remember(session.channels, searchQuery) {
        if (searchQuery.isBlank()) session.channels
        else session.channels.filter {
            it.name.contains(searchQuery, true) ||
                it.displayNumber.contains(searchQuery, true) ||
                it.currentProgram?.displayTitle?.contains(searchQuery, true) == true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LiveFinBackground)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Channels", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
            IconButton(onClick = { appState.refreshHomeData(force = true) }) {
                Icon(Icons.Default.Refresh, "Refresh", tint = LiveFinCyan)
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search channels or shows...") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        Spacer(Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No Live TV channels available.", color = Color.White.copy(alpha = 0.65f))
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { channel ->
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 14.dp,
                        onClick = { onOpenChannelDetail(channel) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.08f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!session.isDemoMode) {
                                    AsyncImage(
                                        model = appState.api.channelLogoUrl(channel.id, 180),
                                        imageLoader = appState.imageLoader,
                                        contentDescription = channel.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().padding(6.dp)
                                    )
                                } else {
                                    Icon(Icons.Default.Tv, null, tint = LiveFinCyan)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        channel.name,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (channel.isFavorite) {
                                        Spacer(Modifier.width(6.dp))
                                        Icon(Icons.Default.Favorite, null, tint = LiveFinRed, modifier = Modifier.size(14.dp))
                                    }
                                }
                                if (channel.displayNumber.isNotBlank()) {
                                    Text("Channel ${channel.displayNumber}", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                                }
                                channel.currentProgram?.displayTitle?.let { title ->
                                    Text(
                                        title,
                                        color = LiveFinRed,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(onClick = { onPlayChannel(channel, channel.currentProgram) }) {
                                Icon(Icons.Default.PlayCircleFilled, "Watch", tint = LiveFinCyan, modifier = Modifier.size(34.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChannelDetailScreen(
    appState: AppState,
    channel: LiveTvChannelDto,
    onBack: () -> Unit,
    onPlayLive: (LiveTvChannelDto, BaseItemDto?) -> Unit,
    onOpenProgram: (BaseItemDto) -> Unit
) {
    val session by appState.uiState.collectAsState()
    val scope = rememberCoroutineScope()
    val liveChannel = session.channels.firstOrNull { it.id == channel.id } ?: channel

    var schedule by remember { mutableStateOf<List<BaseItemDto>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(liveChannel.id, session.isDemoMode) {
        isLoading = true
        schedule = if (session.isDemoMode) {
            (0..1).flatMap { d -> DemoData.buildDemoPrograms(d).filter { it.channelId == liveChannel.id } }
        } else {
            val now = Instant.now()
            appState.api.getLiveTvPrograms(
                channelIds = listOf(liveChannel.id),
                minEndDate = now,
                maxStartDate = now.plus(14, ChronoUnit.DAYS),
                limit = 250
            ).getOrDefault(emptyList())
        }
        isLoading = false
    }

    val groupedByDay = remember(schedule) {
        val zone = ZoneId.systemDefault()
        schedule.groupBy { prog ->
            prog.startInstant?.atZone(zone)?.toLocalDate()
        }.toList().sortedBy { it.first }
    }

    val timerProgramIds = remember(session.timers) {
        session.timers.mapNotNull { it.programId }.toSet()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF142442), LiveFinBackground, LiveFinBackground))
            )
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Hero Header
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                ) {
                    val heroUrl = liveChannel.currentProgram?.let {
                        if (!session.isDemoMode) appState.api.itemImageUrl(it.effectiveId, "Primary", maxWidth = 900) else null
                    }
                    if (heroUrl != null) {
                        AsyncImage(
                            model = heroUrl,
                            imageLoader = appState.imageLoader,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().alpha(0.45f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.4f), LiveFinBackground))
                            )
                    )

                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.statusBarsPadding().padding(12.dp).align(Alignment.TopStart)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!session.isDemoMode) {
                                AsyncImage(
                                    model = appState.api.channelLogoUrl(liveChannel.id, 200),
                                    imageLoader = appState.imageLoader,
                                    contentDescription = liveChannel.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White.copy(alpha = 0.12f))
                                        .padding(6.dp)
                                )
                                Spacer(Modifier.width(14.dp))
                            }
                            Column {
                                Text(liveChannel.name, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                                if (liveChannel.displayNumber.isNotBlank()) {
                                    Text("Channel ${liveChannel.displayNumber}", color = LiveFinCyan, fontSize = 13.sp)
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = {
                                    onPlayLive(liveChannel, schedule.firstOrNull { it.isCurrentlyAiring } ?: liveChannel.currentProgram)
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = LiveFinBlue)
                            ) {
                                Icon(Icons.Default.PlayArrow, null, tint = Color.White)
                                Spacer(Modifier.width(6.dp))
                                Text("Watch Live", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { scope.launch { appState.toggleFavoriteChannel(liveChannel) } },
                                shape = CircleShape,
                                border = BorderStroke(1.dp, if (liveChannel.isFavorite) LiveFinRed else Color.White.copy(alpha = 0.35f))
                            ) {
                                Icon(
                                    if (liveChannel.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    null,
                                    tint = if (liveChannel.isFavorite) LiveFinRed else Color.White
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (liveChannel.isFavorite) "Favorited" else "Favorite", color = Color.White)
                            }
                        }
                    }
                }
            }

            if (isLoading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = LiveFinCyan)
                    }
                }
            } else if (groupedByDay.isEmpty()) {
                item {
                    Text(
                        "No upcoming guide listings for this channel.",
                        color = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.padding(20.dp)
                    )
                }
            } else {
                groupedByDay.forEach { (date, dayPrograms) ->
                    item(key = "header-$date") {
                        val heading = dayPrograms.firstOrNull()?.startInstant
                            ?.let { DateTimeUtils.formatFullDayHeading(it) } ?: "Schedule"
                        Text(
                            heading,
                            color = LiveFinCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 8.dp)
                        )
                    }
                    items(dayPrograms, key = { "${it.effectiveId}-${it.startDate}" }) { prog ->
                        val isRec = prog.effectiveId in timerProgramIds
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            cornerRadius = 12.dp,
                            onClick = { onOpenProgram(prog) }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (prog.isCurrentlyAiring) {
                                            Surface(shape = CircleShape, color = LiveFinRed) {
                                                Text("LIVE", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                            }
                                        }
                                        if (prog.isNewEpisode) {
                                            Surface(shape = CircleShape, color = LiveFinBlue) {
                                                Text("NEW", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                            }
                                        }
                                        Text(
                                            DateTimeUtils.formatTimeRange(prog.startInstant, prog.endInstant),
                                            color = Color.White.copy(alpha = 0.7f),
                                            fontSize = 12.sp
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(prog.displayTitle, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    prog.displaySubtitle?.let {
                                        Text(it, color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (isRec) {
                                    Icon(Icons.Default.FiberManualRecord, "Scheduled", tint = LiveFinRed, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
