package com.livefin.android.ui.program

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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.livefin.android.data.model.BaseItemDto
import com.livefin.android.data.model.DateTimeUtils
import com.livefin.android.data.model.LiveTvChannelDto
import com.livefin.android.data.sports.LiveGameScore
import com.livefin.android.data.sports.SportsEngine
import com.livefin.android.data.state.AppState
import com.livefin.android.ui.components.GlassCard
import com.livefin.android.ui.components.LandscapeProgramCard
import com.livefin.android.ui.components.NotificationConfigurationDialog
import com.livefin.android.ui.components.RecordingConfigurationDialog
import com.livefin.android.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ProgramDetailScreen(
    appState: AppState,
    program: BaseItemDto,
    onBack: () -> Unit,
    onPlayChannel: (LiveTvChannelDto, BaseItemDto) -> Unit,
    onOpenProgram: (BaseItemDto) -> Unit
) {
    val session by appState.uiState.collectAsState()
    val scope = rememberCoroutineScope()

    val channel = remember(session.channels, program.channelId) {
        session.channels.firstOrNull { it.id == program.channelId }
    }

    var showRecordSheet by remember { mutableStateOf(false) }
    var showNotifySheet by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var liveScore by remember { mutableStateOf<LiveGameScore?>(null) }
    var upcomingAirings by remember { mutableStateOf<List<BaseItemDto>>(emptyList()) }
    var visibleUpcomingCount by remember { mutableIntStateOf(10) }

    val matchingTimer = remember(session.timers, program.effectiveId) {
        session.timers.firstOrNull { it.programId == program.effectiveId }
    }
    val matchingSeriesTimer = remember(session.seriesTimers, program) {
        session.seriesTimers.firstOrNull { st ->
            (!program.seriesId.isNullOrBlank() && st.seriesId == program.seriesId) ||
                st.name.equals(program.displayTitle, true) ||
                st.name.equals(program.seriesName, true)
        }
    }
    val hasReminder = remember(session.reminders, program.effectiveId) {
        session.reminders.any { it.programId == program.effectiveId }
    }

    // SportsEngine scoreboard polling
    LaunchedEffect(program.effectiveId) {
        val q = SportsEngine.parseQuery(
            title = program.displayTitle,
            subtitle = program.displaySubtitle,
            channelName = channel?.name ?: program.channelName,
            genres = program.genres.orEmpty()
        ) ?: return@LaunchedEffect
        while (true) {
            val s = SportsEngine.resolveLiveScore(q)
            liveScore = s
            delay(if (s?.isLive == true) 15_000L else 45_000L)
        }
    }

    // Upcoming airings lookup
    LaunchedEffect(program.effectiveId, session.isDemoMode) {
        if (!session.isDemoMode) {
            upcomingAirings = appState.api.searchUpcomingPrograms(
                searchTerm = program.seriesName ?: program.displayTitle,
                seriesId = program.seriesId
            ).filterNot { it.effectiveId == program.effectiveId }
        }
    }

    val relatedPrograms = remember(session.currentPrograms, program) {
        val genreSet = program.genres.orEmpty().map { it.lowercase() }.toSet()
        session.currentPrograms.filter { p ->
            p.effectiveId != program.effectiveId &&
                (genreSet.isEmpty() || p.genres.orEmpty().any { it.lowercase() in genreSet })
        }.take(12)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(epgBlockColor(program).copy(alpha = 0.4f), LiveFinBackground, LiveFinBackground))
            )
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Back bar + Hero Artwork
            item {
                Column(modifier = Modifier.statusBarsPadding()) {
                    IconButton(onClick = onBack, modifier = Modifier.padding(8.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .aspectRatio(if (program.isMovie == true) 16f / 10f else 16f / 9f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(LiveFinSurfaceElevated)
                    ) {
                        if (!session.isDemoMode) {
                            AsyncImage(
                                model = appState.api.itemImageUrl(program.effectiveId, "Primary", maxWidth = 900),
                                imageLoader = appState.imageLoader,
                                contentDescription = program.displayTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.LiveTv, null, tint = LiveFinCyan, modifier = Modifier.size(56.dp))
                            }
                        }
                        if (program.isCurrentlyAiring) {
                            LinearProgressIndicator(
                                progress = { program.liveProgress },
                                color = LiveFinRed,
                                trackColor = Color.White.copy(alpha = 0.25f),
                                modifier = Modifier.fillMaxWidth().height(4.dp).align(Alignment.BottomCenter)
                            )
                        }
                    }
                }
            }

            // Title, Metadata, Action Pills
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (program.isCurrentlyAiring) {
                            Surface(shape = CircleShape, color = LiveFinRed) {
                                Text("LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                            }
                        }
                        if (program.isNewEpisode) {
                            Surface(shape = CircleShape, color = LiveFinBlue) {
                                Text("NEW", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                            }
                        }
                        program.officialRating?.let {
                            Surface(shape = RoundedCornerShape(6.dp), color = Color.White.copy(alpha = 0.14f)) {
                                Text(it, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp))
                            }
                        }
                    }

                    Text(program.displayTitle, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                    program.displaySubtitle?.let {
                        Text(it, color = LiveFinCyan, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    }

                    val channelLabel = channel?.let { "${it.name} (${it.displayNumber})" } ?: program.channelName.orEmpty()
                    val scheduleLabel = DateTimeUtils.formatTimeRange(program.startInstant, program.endInstant)
                    Text(
                        listOf(channelLabel, scheduleLabel).filter { it.isNotBlank() }.joinToString(" • "),
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 13.sp
                    )

                    Spacer(Modifier.height(4.dp))

                    // Action Pills: Play, Notify Me, Record
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        if (channel != null && program.isCurrentlyAiring) {
                            Button(
                                onClick = { onPlayChannel(channel, program) },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = LiveFinBlue),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PlayArrow, null, tint = Color.White)
                                Spacer(Modifier.width(4.dp))
                                Text("Play", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedButton(
                            onClick = { showNotifySheet = true },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, if (hasReminder) LiveFinCyan else Color.White.copy(alpha = 0.3f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                if (hasReminder) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                                null,
                                tint = if (hasReminder) LiveFinCyan else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (hasReminder) "Reminder Set" else "Notify Me", color = Color.White, fontSize = 12.sp)
                        }
                        if (session.canManageRecordings && !session.isDemoMode) {
                            val isScheduled = matchingTimer != null || matchingSeriesTimer != null
                            Button(
                                onClick = {
                                    if (matchingTimer != null) {
                                        scope.launch {
                                            appState.cancelTimer(matchingTimer.id)
                                            statusMessage = "Recording cancelled."
                                        }
                                    } else {
                                        showRecordSheet = true
                                    }
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isScheduled) LiveFinRed else Color.White.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.FiberManualRecord, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isScheduled) "Scheduled" else "Record", color = Color.White, fontSize = 12.sp)
                            }
                        }
                    }

                    statusMessage?.let {
                        Text(it, color = LiveFinCyan, fontSize = 12.sp)
                    }
                }
            }

            // Live Sports Scoreboard Card
            liveScore?.let { score ->
                item {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        borderColor = LiveFinCyan.copy(alpha = 0.45f)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(score.league.displayName, color = LiveFinCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text(score.statusDetail, color = if (score.isLive) LiveFinRed else Color.White.copy(alpha = 0.75f), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${score.away.rank?.let { "#$it " }.orEmpty()}${score.away.shortDisplayName}",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Text(score.away.score, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${score.home.rank?.let { "#$it " }.orEmpty()}${score.home.shortDisplayName}",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Text(score.home.score, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                            }
                            if (score.oddsDetails != null || score.overUnder != null) {
                                Text(
                                    listOfNotNull(score.oddsDetails, score.overUnder?.let { "O/U $it" }).joinToString(" • "),
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }

            // Overview & Genre Chips
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!program.genres.isNullOrEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(program.genres) { g ->
                                Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.1f)) {
                                    Text(g, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                }
                            }
                        }
                    }
                    program.overview?.takeIf { it.isNotBlank() }?.let { ov ->
                        Text(ov, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, lineHeight = 20.sp)
                    }
                }
            }

            // Upcoming Airings
            if (upcomingAirings.isNotEmpty()) {
                item {
                    Text(
                        "Upcoming Airings",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                items(upcomingAirings.take(visibleUpcomingCount), key = { "up-${it.effectiveId}-${it.startDate}" }) { airing ->
                    GlassCard(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        cornerRadius = 12.dp,
                        onClick = { onOpenProgram(airing) }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                airing.startInstant?.let { DateTimeUtils.formatFullDayHeading(it) }.orEmpty(),
                                color = LiveFinCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(airing.displaySubtitle ?: airing.displayTitle, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                listOfNotNull(
                                    airing.channelName,
                                    DateTimeUtils.formatTimeRange(airing.startInstant, airing.endInstant)
                                ).joinToString(" • "),
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                if (upcomingAirings.size > visibleUpcomingCount) {
                    item {
                        TextButton(
                            onClick = { visibleUpcomingCount += 10 },
                            modifier = Modifier.padding(horizontal = 16.dp)
                        ) { Text("Load More Airings", color = LiveFinCyan) }
                    }
                }
            }

            // Related Programs
            if (relatedPrograms.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Related Programs",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(relatedPrograms, key = { "rel-${it.effectiveId}" }) { rel ->
                                LandscapeProgramCard(appState, rel) { onOpenProgram(rel) }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRecordSheet) {
        RecordingConfigurationDialog(
            program = program,
            onSchedule = { cfg ->
                showRecordSheet = false
                scope.launch {
                    appState.scheduleRecording(program, cfg).fold(
                        onSuccess = { statusMessage = "Recording scheduled." },
                        onFailure = { statusMessage = "Failed: ${it.message}" }
                    )
                }
            },
            onDismiss = { showRecordSheet = false }
        )
    }

    if (showNotifySheet) {
        NotificationConfigurationDialog(
            program = program,
            hasExistingReminder = hasReminder,
            onConfirm = { cfg ->
                showNotifySheet = false
                appState.scheduleProgramReminder(program, cfg)
                statusMessage = "Reminder scheduled."
            },
            onRemove = {
                showNotifySheet = false
                appState.cancelProgramReminder(program.effectiveId)
                statusMessage = "Reminder removed."
            },
            onDismiss = { showNotifySheet = false }
        )
    }
}
