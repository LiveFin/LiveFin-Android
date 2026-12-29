package com.livefin.android.ui.dvr

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.livefin.android.data.model.*
import com.livefin.android.data.state.AppState
import com.livefin.android.ui.components.GlassCard
import com.livefin.android.ui.components.StepperRow
import com.livefin.android.ui.components.ToggleRow
import com.livefin.android.ui.theme.*
import kotlinx.coroutines.launch
import java.time.Instant

@Composable
fun RecordingsScreen(
    appState: AppState,
    onWatchLiveChannel: (LiveTvChannelDto, BaseItemDto?) -> Unit,
    onPlayRecording: (BaseItemDto) -> Unit
) {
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
            Text("DVR", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
            IconButton(onClick = { appState.refreshDvrData(force = true) }) {
                Icon(Icons.Default.Refresh, "Refresh DVR", tint = LiveFinCyan)
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
        ) {
            item {
                RecordingsContent(
                    appState = appState,
                    onWatchLiveChannel = onWatchLiveChannel,
                    onPlayRecording = onPlayRecording
                )
            }
        }
    }
}

@Composable
fun RecordingsContent(
    appState: AppState,
    onWatchLiveChannel: (LiveTvChannelDto, BaseItemDto?) -> Unit,
    onPlayRecording: (BaseItemDto) -> Unit
) {
    val session by appState.uiState.collectAsState()
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Scheduled, 1 = Recorded
    var editingTimer by remember { mutableStateOf<JFTimer?>(null) }
    var editingSeriesTimer by remember { mutableStateOf<JFSeriesTimer?>(null) }

    LaunchedEffect(Unit) {
        appState.refreshDvrData()
    }

    if (!session.hasDvrAccess) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Lock, null, tint = LiveFinRed, modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(8.dp))
                Text("DVR Management Disabled", color = Color.White, fontWeight = FontWeight.Bold)
                Text(
                    "Your Jellyfin account does not have permission to manage Live TV recordings.",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 13.sp
                )
            }
        }
        return
    }

    val now = Instant.now()
    val inProgress = remember(session.timers) { session.timers.filter { it.isInProgress } }
    val upcoming = remember(session.timers) {
        session.timers.filter { t ->
            !t.isDead && !t.isInProgress && (t.parsedEnd?.plusSeconds(900)?.isAfter(now) ?: true)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        // Segmented Scheduled / Recorded selector
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FilterChip(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                label = { Text("Scheduled (${inProgress.size + upcoming.size})") },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                label = { Text("Recorded (${session.recordings.size})") },
                modifier = Modifier.weight(1f)
            )
        }

        if (selectedTab == 0) {
            // Series Rules
            if (session.seriesTimers.isNotEmpty()) {
                Text("Series Rules", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(session.seriesTimers, key = { it.id }) { st ->
                        GlassCard(
                            modifier = Modifier.width(156.dp),
                            cornerRadius = 14.dp,
                            onClick = { editingSeriesTimer = st }
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(88.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(LiveFinSurfaceElevated)
                                ) {
                                    AsyncImage(
                                        model = appState.api.itemImageUrl(
                                            st.effectiveImageItemId,
                                            "Primary",
                                            tag = st.effectiveImageTag,
                                            maxWidth = 320
                                        ),
                                        imageLoader = appState.imageLoader,
                                        contentDescription = st.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = if (st.recordNewOnly) LiveFinBlue else Color.Black.copy(alpha = 0.7f),
                                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                                    ) {
                                        Text(
                                            if (st.recordNewOnly) "NEW" else "ALL",
                                            color = Color.White,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    st.name ?: "Series",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    st.channelName ?: if (st.recordAnyChannel) "Any Channel" else "Scheduled",
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Recording Now
            if (inProgress.isNotEmpty()) {
                Text("Recording Now", color = LiveFinRed, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                inProgress.forEach { timer ->
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = LiveFinRed.copy(alpha = 0.6f),
                        onClick = {
                            val ch = session.channels.firstOrNull { it.id == timer.channelId }
                            if (ch != null) onWatchLiveChannel(ch, ch.currentProgram)
                        }
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(shape = CircleShape, color = LiveFinRed) {
                                Text("REC", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(timer.name ?: "Recording", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(
                                    listOfNotNull(timer.channelName, DateTimeUtils.formatTimeRange(timer.parsedStart, timer.parsedEnd))
                                        .joinToString(" • "),
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 12.sp
                                )
                            }
                            IconButton(onClick = { scope.launch { appState.cancelTimer(timer.id) } }) {
                                Icon(Icons.Default.StopCircle, "Stop", tint = LiveFinRed)
                            }
                        }
                    }
                }
            }

            // Upcoming Timers
            Text("Upcoming Recordings", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            if (upcoming.isEmpty()) {
                Text("No upcoming scheduled recordings.", color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
            } else {
                upcoming.forEach { timer ->
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { editingTimer = timer }
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(timer.name ?: "Scheduled", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    listOfNotNull(
                                        timer.channelName,
                                        timer.parsedStart?.let { DateTimeUtils.formatFullDayHeading(it) },
                                        DateTimeUtils.formatTimeRange(timer.parsedStart, timer.parsedEnd)
                                    ).joinToString(" • "),
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 12.sp
                                )
                            }
                            IconButton(onClick = { editingTimer = timer }) {
                                Icon(Icons.Default.Edit, "Edit", tint = LiveFinCyan)
                            }
                            IconButton(onClick = { scope.launch { appState.cancelTimer(timer.id) } }) {
                                Icon(Icons.Default.DeleteOutline, "Cancel", tint = LiveFinRed)
                            }
                        }
                    }
                }
            }
        } else {
            // Recorded Library
            if (session.recordings.isEmpty()) {
                Text("No completed DVR recordings yet.", color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
            } else {
                session.recordings.forEach { rec ->
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onPlayRecording(rec) }
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = appState.api.itemImageUrl(rec.effectiveId, "Primary", maxWidth = 240),
                                imageLoader = appState.imageLoader,
                                contentDescription = rec.displayTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(86.dp, 54.dp).clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rec.displayTitle, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val meta = listOfNotNull(
                                    rec.productionYear?.toString(),
                                    rec.runtimeMinutes?.let { "${it}m" },
                                    rec.officialRating
                                ).joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    Text(meta, color = LiveFinCyan, fontSize = 11.sp)
                                }
                                rec.overview?.let {
                                    Text(it, color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            IconButton(onClick = { scope.launch { appState.deleteRecording(rec.effectiveId) } }) {
                                Icon(Icons.Default.DeleteOutline, "Delete", tint = LiveFinRed)
                            }
                        }
                    }
                }
            }
        }
    }

    // Edit Individual Timer Dialog
    editingTimer?.let { timer ->
        var preMin by remember(timer.id) { mutableIntStateOf(timer.prePaddingSeconds / 60) }
        var postMin by remember(timer.id) { mutableIntStateOf(timer.postPaddingSeconds / 60) }
        AlertDialog(
            onDismissRequest = { editingTimer = null },
            containerColor = LiveFinSurface,
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = { Text("Edit Recording", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(timer.name ?: "", color = LiveFinCyan, fontSize = 13.sp)
                    StepperRow("Start Early (min)", preMin, 0..60) { preMin = it }
                    StepperRow("End Late (min)", postMin, 0..180) { postMin = it }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val t = timer
                    editingTimer = null
                    scope.launch {
                        appState.api.updateTimer(t, preMin * 60, postMin * 60)
                        appState.refreshDvrData(force = true)
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val id = timer.id
                        editingTimer = null
                        scope.launch { appState.cancelTimer(id) }
                    }) { Text("Cancel Recording", color = LiveFinRed) }
                    TextButton(onClick = { editingTimer = null }) { Text("Close", color = Color.White) }
                }
            }
        )
    }

    // Edit Series Timer Dialog
    editingSeriesTimer?.let { st ->
        var preMin by remember(st.id) { mutableIntStateOf(st.prePaddingSeconds / 60) }
        var postMin by remember(st.id) { mutableIntStateOf(st.postPaddingSeconds / 60) }
        var newOnly by remember(st.id) { mutableStateOf(st.recordNewOnly) }
        var anyTime by remember(st.id) { mutableStateOf(st.recordAnyTime) }
        var anyChannel by remember(st.id) { mutableStateOf(st.recordAnyChannel) }

        AlertDialog(
            onDismissRequest = { editingSeriesTimer = null },
            containerColor = LiveFinSurface,
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = { Text("Edit Series Rule", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(st.name ?: "", color = LiveFinCyan, fontSize = 13.sp)
                    ToggleRow("Record New Episodes Only", newOnly) { newOnly = it }
                    ToggleRow("Record at Any Time", anyTime) { anyTime = it }
                    ToggleRow("Record on Any Channel", anyChannel) { anyChannel = it }
                    StepperRow("Start Early (min)", preMin, 0..60) { preMin = it }
                    StepperRow("End Late (min)", postMin, 0..180) { postMin = it }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val target = st
                    editingSeriesTimer = null
                    scope.launch {
                        appState.api.updateSeriesTimer(target, preMin * 60, postMin * 60, newOnly, anyTime, anyChannel)
                        appState.refreshDvrData(force = true)
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val id = st.id
                        editingSeriesTimer = null
                        scope.launch { appState.cancelSeriesTimer(id) }
                    }) { Text("Delete Rule", color = LiveFinRed) }
                    TextButton(onClick = { editingSeriesTimer = null }) { Text("Close", color = Color.White) }
                }
            }
        )
    }
}
