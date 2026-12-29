package com.livefin.android.ui.guide

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.livefin.android.ui.theme.*
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * 4-Quadrant Synchronized 2D EPG Guide (ported from GuideView.swift & GuideViewModel.swift):
 * - 7-day horizontal capsule selector + manual refresh
 * - Fixed top-left "Channel" header + horizontally synced 30-min timeline
 * - Sticky channel column + 2D color-coded program grid with red live NowLine & recording badges
 */
@Composable
fun GuideScreen(
    appState: AppState,
    onOpenChannel: (LiveTvChannelDto) -> Unit,
    onOpenProgram: (BaseItemDto) -> Unit
) {
    val session by appState.uiState.collectAsState()
    var selectedDayOffset by remember { mutableIntStateOf(0) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var programsByChannel by remember { mutableStateOf<Map<String, List<BaseItemDto>>>(emptyMap()) }
    var isLoading by remember { mutableStateOf(true) }
    var nowInstant by remember { mutableStateOf(Instant.now()) }

    val pxPerMinuteDp = 5.5f // 30 mins = 165dp
    val channelColWidth = 96.dp
    val rowHeight = 72.dp
    val hoursToShow = 18

    val zone = remember { ZoneId.systemDefault() }
    val gridStartInstant = remember(selectedDayOffset, refreshNonce) {
        if (selectedDayOffset == 0) {
            val zdt = Instant.now().atZone(zone)
            val roundedMin = (zdt.minute / 30) * 30
            zdt.withMinute(roundedMin).withSecond(0).withNano(0).minusMinutes(30).toInstant()
        } else {
            LocalDate.now(zone).plusDays(selectedDayOffset.toLong()).atStartOfDay(zone).toInstant()
        }
    }
    val gridEndInstant = remember(gridStartInstant) {
        gridStartInstant.plus(hoursToShow.toLong(), ChronoUnit.HOURS)
    }

    // Update NowLine every 30s
    LaunchedEffect(Unit) {
        while (true) {
            nowInstant = Instant.now()
            delay(30_000L)
        }
    }

    // Fetch EPG for selected day with disk cache
    LaunchedEffect(selectedDayOffset, refreshNonce, session.channels.size, session.isDemoMode) {
        isLoading = true
        val programs = if (session.isDemoMode) {
            DemoData.buildDemoPrograms(selectedDayOffset)
        } else {
            val cached = if (refreshNonce == 0) appState.loadCachedEpgForDay(selectedDayOffset) else emptyList()
            if (cached.isNotEmpty()) {
                cached
            } else {
                val fetched = appState.api.getLiveTvPrograms(
                    minEndDate = gridStartInstant,
                    maxStartDate = gridEndInstant,
                    limit = 5000,
                    enableImages = false
                ).getOrDefault(emptyList())
                if (fetched.isNotEmpty()) appState.saveCachedEpgForDay(selectedDayOffset, fetched)
                fetched
            }
        }
        programsByChannel = programs
            .filter { !it.channelId.isNullOrBlank() }
            .groupBy { it.channelId!! }
            .mapValues { (_, list) -> list.sortedBy { it.startInstant ?: Instant.MAX } }
        isLoading = false
    }

    val horizontalScrollState = rememberScrollState()
    val verticalListState = rememberLazyListState()
    val timerProgramIds = remember(session.timers) { session.timers.mapNotNull { it.programId }.toSet() }
    val totalGridWidthDp = (hoursToShow * 60 * pxPerMinuteDp).dp

    val nowLineOffsetDp = remember(nowInstant, gridStartInstant, gridEndInstant) {
        if (nowInstant.isBefore(gridStartInstant) || nowInstant.isAfter(gridEndInstant)) null
        else {
            val mins = Duration.between(gridStartInstant, nowInstant).toMinutes().toFloat()
            (mins * pxPerMinuteDp).dp
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LiveFinBackground)
            .statusBarsPadding()
    ) {
        // Header + 7-Day Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Guide", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
            IconButton(onClick = { refreshNonce++ }) {
                Icon(Icons.Default.Refresh, "Refresh Guide", tint = LiveFinCyan)
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items((0..6).toList()) { dayOffset ->
                val instant = LocalDate.now(zone).plusDays(dayOffset.toLong()).atStartOfDay(zone).toInstant()
                val selected = selectedDayOffset == dayOffset
                Surface(
                    shape = CircleShape,
                    color = if (selected) LiveFinBlue else Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, if (selected) LiveFinCyan else Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.clickable { selectedDayOffset = dayOffset }
                ) {
                    Text(
                        DateTimeUtils.formatDayLabel(dayOffset, instant),
                        color = Color.White,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Top-Left Corner + Synced 30-min Timeline Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(LiveFinSurface)
        ) {
            Box(
                modifier = Modifier
                    .width(channelColWidth)
                    .fillMaxHeight()
                    .border(0.5.dp, Color.White.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Text("Channel", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(horizontalScrollState)
            ) {
                for (slot in 0 until (hoursToShow * 2)) {
                    val slotTime = gridStartInstant.plus((slot * 30).toLong(), ChronoUnit.MINUTES)
                    Box(
                        modifier = Modifier
                            .width((30 * pxPerMinuteDp).dp)
                            .fillMaxHeight()
                            .border(0.5.dp, Color.White.copy(alpha = 0.08f))
                            .padding(start = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            DateTimeUtils.formatTime(slotTime),
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (isLoading && programsByChannel.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = LiveFinCyan)
            }
        } else if (session.channels.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No channels configured on server.", color = Color.White.copy(alpha = 0.65f))
            }
        } else {
            // Synchronized Channel Rows + 2D EPG Grid
            LazyColumn(
                state = verticalListState,
                modifier = Modifier.fillMaxSize()
            ) {
                items(session.channels, key = { it.id }) { channel ->
                    val rowPrograms = programsByChannel[channel.id].orEmpty()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeight)
                            .border(0.5.dp, Color.White.copy(alpha = 0.08f))
                    ) {
                        // Sticky Channel Cell
                        Column(
                            modifier = Modifier
                                .width(channelColWidth)
                                .fillMaxHeight()
                                .background(LiveFinSurface)
                                .clickable { onOpenChannel(channel) }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (channel.isFavorite) {
                                    Icon(Icons.Default.Favorite, null, tint = LiveFinRed, modifier = Modifier.size(11.dp))
                                    Spacer(Modifier.width(3.dp))
                                }
                                if (channel.displayNumber.isNotBlank()) {
                                    Text(channel.displayNumber, color = LiveFinCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            if (!session.isDemoMode) {
                                AsyncImage(
                                    model = appState.api.channelLogoUrl(channel.id, 140),
                                    imageLoader = appState.imageLoader,
                                    contentDescription = channel.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.height(28.dp).fillMaxWidth()
                                )
                            }
                            Text(
                                channel.name,
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Horizontally synced Program Timeline Strip
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .horizontalScroll(horizontalScrollState)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(totalGridWidthDp)
                                    .fillMaxHeight()
                            ) {
                                rowPrograms.forEach { prog ->
                                    val s = prog.startInstant ?: return@forEach
                                    val e = prog.endInstant ?: return@forEach
                                    if (!e.isAfter(gridStartInstant) || !s.isBefore(gridEndInstant)) return@forEach

                                    val clampedStart = if (s.isBefore(gridStartInstant)) gridStartInstant else s
                                    val clampedEnd = if (e.isAfter(gridEndInstant)) gridEndInstant else e
                                    val startMin = Duration.between(gridStartInstant, clampedStart).toMinutes().toFloat()
                                    val durMin = Duration.between(clampedStart, clampedEnd).toMinutes().coerceAtLeast(10L).toFloat()

                                    val blockColor = epgBlockColor(prog)
                                    val isRec = prog.effectiveId in timerProgramIds

                                    Box(
                                        modifier = Modifier
                                            .offset(x = (startMin * pxPerMinuteDp).dp)
                                            .width((durMin * pxPerMinuteDp).dp)
                                            .fillMaxHeight()
                                            .padding(2.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(blockColor.copy(alpha = if (prog.isCurrentlyAiring) 0.92f else 0.52f))
                                            .border(
                                                1.dp,
                                                if (prog.isCurrentlyAiring) Color.White.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.12f),
                                                RoundedCornerShape(8.dp)
                                            )
                                            .clickable { onOpenProgram(prog) }
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    prog.displayTitle,
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (isRec) {
                                                    Icon(Icons.Default.FiberManualRecord, null, tint = LiveFinRed, modifier = Modifier.size(12.dp))
                                                }
                                            }
                                            Text(
                                                prog.displaySubtitle ?: DateTimeUtils.formatTimeRange(s, e),
                                                color = Color.White.copy(alpha = 0.78f),
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                // Live Red NowLine Overlay
                                nowLineOffsetDp?.let { offset ->
                                    Box(
                                        modifier = Modifier
                                            .offset(x = offset)
                                            .width(2.dp)
                                            .fillMaxHeight()
                                            .background(LiveFinRed)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
