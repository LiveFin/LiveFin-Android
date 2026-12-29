package com.livefin.android.ui.tv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.livefin.android.BuildConfig
import com.livefin.android.R
import com.livefin.android.data.demo.DemoData
import com.livefin.android.data.model.*
import com.livefin.android.data.state.AppState
import com.livefin.android.ui.theme.*
import java.time.Instant
import java.time.temporal.ChronoUnit

private enum class TvTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    CHANNELS("Channels", Icons.Default.Tv),
    GUIDE("Guide", Icons.Default.CalendarMonth),
    LIBRARY("Library", Icons.Default.VideoLibrary),
    SETTINGS("Profile", Icons.Default.Person)
}

/**
 * Dedicated 10-foot Android TV experience ported from LiveFin tvOS:
 * - Focusable Top 5-Tab Bar with white highlight pills & scale-on-focus
 * - Floating top-right In-App Mini-Player banner when live stream is minimized
 * - TV Home with focusable Category Pills & shelves
 * - TV Channels adaptive D-pad grid
 * - TV Guide with live-updating top Focused-Program Hero Banner
 * - TV Library & TV Settings (Streaming Quality, Connection Info cards, Logout)
 */
@Composable
fun TvRootScreen(
    appState: AppState,
    minimizedChannel: LiveTvChannelDto?,
    minimizedProgram: BaseItemDto?,
    onReturnToMiniPlayer: () -> Unit,
    onPlayChannel: (LiveTvChannelDto, BaseItemDto?, Boolean) -> Unit,
    onOpenProgram: (BaseItemDto) -> Unit,
    onPlayVod: (BaseItemDto, Boolean) -> Unit,
    onOpenMediaDetail: (BaseItemDto) -> Unit,
    onOpenLibraryCategory: (BaseItemDto) -> Unit
) {
    val session by appState.uiState.collectAsState()
    var selectedTab by remember { mutableStateOf(TvTab.HOME) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0E1A33), LiveFinBackground)))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top 10-foot Navigation Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 36.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Image(
                    painter = painterResource(R.drawable.livefin_wordmark_light),
                    contentDescription = "LiveFin",
                    modifier = Modifier.height(38.dp)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvTab.entries.forEach { tab ->
                        val label = if (tab == TvTab.SETTINGS) session.username.ifBlank { "Profile" } else tab.label
                        TvFocusPill(
                            label = label,
                            icon = tab.icon,
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab }
                        )
                    }
                }

                if (minimizedChannel != null) {
                    TvFocusPill(
                        label = "Live: ${minimizedChannel.name}",
                        icon = Icons.Default.PlayCircleFilled,
                        selected = false,
                        accentColor = LiveFinRed,
                        onClick = onReturnToMiniPlayer
                    )
                } else {
                    Spacer(Modifier.width(48.dp))
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (selectedTab) {
                    TvTab.HOME -> TvHomeTab(
                        appState = appState,
                        onPlayChannel = onPlayChannel,
                        onOpenProgram = onOpenProgram,
                        onPlayVod = onPlayVod,
                        onOpenMediaDetail = onOpenMediaDetail
                    )
                    TvTab.CHANNELS -> TvChannelsTab(
                        appState = appState,
                        onPlayChannel = { ch -> onPlayChannel(ch, ch.currentProgram, false) }
                    )
                    TvTab.GUIDE -> TvGuideTab(
                        appState = appState,
                        onPlayChannel = { ch -> onPlayChannel(ch, ch.currentProgram, false) },
                        onOpenProgram = onOpenProgram
                    )
                    TvTab.LIBRARY -> TvLibraryTab(
                        appState = appState,
                        onOpenLibraryCategory = onOpenLibraryCategory,
                        onPlayVod = onPlayVod,
                        onOpenMediaDetail = onOpenMediaDetail
                    )
                    TvTab.SETTINGS -> TvSettingsTab(appState = appState)
                }
            }
        }

        // Top-right floating Mini-Player Card (when user pressed Back from Live TV)
        if (minimizedChannel != null) {
            var cardFocused by remember { mutableStateOf(false) }
            val scale by animateFloatAsState(if (cardFocused) 1.06f else 1f, label = "pipScale")
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xEE121B30),
                border = BorderStroke(
                    width = if (cardFocused) 3.dp else 1.5.dp,
                    color = if (cardFocused) LiveFinCyan else LiveFinRed
                ),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(28.dp)
                    .width(260.dp)
                    .scale(scale)
                    .onFocusChanged { cardFocused = it.isFocused }
                    .focusable()
                    .clickable(onClick = onReturnToMiniPlayer)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(shape = CircleShape, color = LiveFinRed) {
                        Text("LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(minimizedChannel.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                        Text(
                            minimizedProgram?.displayTitle ?: "Click to resume full screen",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(Icons.Default.OpenInFull, null, tint = LiveFinCyan, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun TvHomeTab(
    appState: AppState,
    onPlayChannel: (LiveTvChannelDto, BaseItemDto?, Boolean) -> Unit,
    onOpenProgram: (BaseItemDto) -> Unit,
    onPlayVod: (BaseItemDto, Boolean) -> Unit,
    onOpenMediaDetail: (BaseItemDto) -> Unit
) {
    val session by appState.uiState.collectAsState()
    var selectedCategory by remember { mutableStateOf(HomeCategory.ALL) }
    val categories = remember(session.isDemoMode) {
        if (session.isDemoMode) HomeCategory.entries.filterNot { it == HomeCategory.DVR } else HomeCategory.entries
    }

    val onNow = remember(session.currentPrograms, session.channels) {
        session.currentPrograms.filter { it.isCurrentlyAiring }.ifEmpty { session.channels.mapNotNull { it.currentProgram } }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 36.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(customGreeting(session.username), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp)
                TvFocusPill("Refresh", Icons.Default.Refresh, selected = false) {
                    appState.refreshHomeData(force = true)
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(categories) { cat ->
                    TvFocusPill(
                        label = cat.label,
                        icon = null,
                        selected = selectedCategory == cat,
                        accentColor = cat.primaryColor,
                        onClick = { selectedCategory = cat }
                    )
                }
            }
        }

        if (selectedCategory == HomeCategory.DVR) {
            if (session.recordings.isNotEmpty()) {
                item {
                    TvShelf("Recorded") {
                        items(session.recordings, key = { "tv-rec-${it.effectiveId}" }) { rec ->
                            TvMediaCard(
                                appState = appState,
                                title = rec.displayTitle,
                                subtitle = rec.runtimeMinutes?.let { "${it}m" }.orEmpty(),
                                imageUrl = appState.api.itemImageUrl(rec.effectiveId, "Primary", maxWidth = 420),
                                onClick = { onPlayVod(rec, false) }
                            )
                        }
                    }
                }
            }
            if (session.timers.isNotEmpty()) {
                item {
                    TvShelf("Scheduled Timers") {
                        items(session.timers, key = { "tv-t-${it.id}" }) { timer ->
                            TvMediaCard(
                                appState = appState,
                                title = timer.name ?: "Scheduled",
                                subtitle = listOfNotNull(timer.channelName, DateTimeUtils.formatTimeRange(timer.parsedStart, timer.parsedEnd)).joinToString(" • "),
                                imageUrl = timer.effectiveImageItemId?.let { appState.api.itemImageUrl(it, "Primary", maxWidth = 420) },
                                badge = if (timer.isInProgress) "REC" else null,
                                onClick = {
                                    val ch = session.channels.firstOrNull { it.id == timer.channelId }
                                    if (ch != null && timer.isInProgress) onPlayChannel(ch, ch.currentProgram, true)
                                }
                            )
                        }
                    }
                }
            }
        } else {
            val filteredPrograms = when (selectedCategory) {
                HomeCategory.SHOWS -> session.currentPrograms.filter { it.isMovie != true && it.isSports != true && it.isNews != true && it.isKids != true }
                HomeCategory.MOVIES -> session.currentPrograms.filter { it.isMovie == true }
                HomeCategory.SPORTS -> session.currentPrograms.filter { it.isSports == true }
                HomeCategory.KIDS -> session.currentPrograms.filter { it.isKids == true }
                HomeCategory.NEWS -> session.currentPrograms.filter { it.isNews == true }
                else -> onNow
            }

            if (filteredPrograms.isNotEmpty()) {
                item {
                    TvShelf(if (selectedCategory == HomeCategory.ALL) "On Now" else "${selectedCategory.label} on Live TV") {
                        items(filteredPrograms.take(20), key = { "tv-p-${it.effectiveId}-${it.channelId}" }) { prog ->
                            TvMediaCard(
                                appState = appState,
                                title = prog.displayTitle,
                                subtitle = prog.channelName ?: DateTimeUtils.formatTimeRange(prog.startInstant, prog.endInstant),
                                imageUrl = if (!session.isDemoMode) appState.api.itemImageUrl(prog.effectiveId, "Primary", maxWidth = 460) else null,
                                badge = if (prog.isCurrentlyAiring) "LIVE" else null,
                                onClick = { onOpenProgram(prog) }
                            )
                        }
                    }
                }
            }

            if (selectedCategory == HomeCategory.ALL && session.channels.isNotEmpty()) {
                item {
                    TvShelf("Channels") {
                        items(session.channels.take(25), key = { "tv-ch-${it.id}" }) { ch ->
                            TvMediaCard(
                                appState = appState,
                                title = ch.name,
                                subtitle = ch.currentProgram?.displayTitle ?: "Ch ${ch.displayNumber}",
                                imageUrl = if (!session.isDemoMode) appState.api.channelLogoUrl(ch.id, 260) else null,
                                contentScale = ContentScale.Fit,
                                onClick = { onPlayChannel(ch, ch.currentProgram, false) }
                            )
                        }
                    }
                }
            }

            if (session.resumeItems.isNotEmpty()) {
                item {
                    TvShelf("Continue Watching") {
                        items(session.resumeItems, key = { "tv-res-${it.effectiveId}" }) { item ->
                            TvMediaCard(
                                appState = appState,
                                title = item.displayTitle,
                                subtitle = item.seriesName ?: item.formattedEpisodeCode.orEmpty(),
                                imageUrl = appState.api.itemImageUrl(item.effectiveId, "Primary", maxWidth = 460),
                                onClick = { onPlayVod(item, session.isDemoMode) }
                            )
                        }
                    }
                }
            }

            if (session.recentlyAdded.isNotEmpty()) {
                item {
                    TvShelf("Recently Added") {
                        items(session.recentlyAdded, key = { "tv-new-${it.effectiveId}" }) { item ->
                            TvMediaCard(
                                appState = appState,
                                title = item.displayTitle,
                                subtitle = item.productionYear?.toString().orEmpty(),
                                imageUrl = appState.api.itemImageUrl(item.effectiveId, "Primary", maxWidth = 420),
                                onClick = { onOpenMediaDetail(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvChannelsTab(
    appState: AppState,
    onPlayChannel: (LiveTvChannelDto) -> Unit
) {
    val session by appState.uiState.collectAsState()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 210.dp),
        contentPadding = PaddingValues(horizontal = 36.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(session.channels, key = { it.id }) { ch ->
            TvMediaCard(
                appState = appState,
                title = "${ch.displayNumber} ${ch.name}".trim(),
                subtitle = ch.currentProgram?.displayTitle ?: "Live TV",
                imageUrl = if (!session.isDemoMode) appState.api.channelLogoUrl(ch.id, 260) else null,
                contentScale = ContentScale.Fit,
                badge = if (ch.isFavorite) "FAV" else null,
                onClick = { onPlayChannel(ch) }
            )
        }
    }
}

@Composable
private fun TvGuideTab(
    appState: AppState,
    onPlayChannel: (LiveTvChannelDto) -> Unit,
    onOpenProgram: (BaseItemDto) -> Unit
) {
    val session by appState.uiState.collectAsState()
    var programsByChannel by remember { mutableStateOf<Map<String, List<BaseItemDto>>>(emptyMap()) }
    var focusedProgram by remember { mutableStateOf<BaseItemDto?>(null) }

    LaunchedEffect(session.channels.size, session.isDemoMode) {
        val now = Instant.now()
        val list = if (session.isDemoMode) {
            DemoData.buildDemoPrograms(0)
        } else {
            appState.api.getLiveTvPrograms(
                minEndDate = now,
                maxStartDate = now.plus(8, ChronoUnit.HOURS),
                limit = 2500
            ).getOrDefault(emptyList())
        }
        programsByChannel = list
            .filter { !it.channelId.isNullOrBlank() }
            .groupBy { it.channelId!! }
            .mapValues { (_, items) -> items.sortedBy { it.startInstant ?: Instant.MAX } }
        if (focusedProgram == null) focusedProgram = list.firstOrNull { it.isCurrentlyAiring } ?: list.firstOrNull()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp)
    ) {
        // Top 150dp Focused-Program Hero Banner (matches TVGuideView.swift!)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White.copy(alpha = 0.08f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(142.dp)
        ) {
            val hero = focusedProgram
            Row(
                modifier = Modifier.fillMaxSize().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(204.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(LiveFinSurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    if (hero != null && !session.isDemoMode) {
                        AsyncImage(
                            model = appState.api.itemImageUrl(hero.effectiveId, "Primary", maxWidth = 420),
                            imageLoader = appState.imageLoader,
                            contentDescription = hero.displayTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Default.LiveTv, null, tint = LiveFinCyan, modifier = Modifier.size(36.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        hero?.displayTitle ?: "Select a program on the guide",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (hero != null) {
                        Text(
                            listOfNotNull(
                                hero.channelName,
                                hero.displaySubtitle,
                                DateTimeUtils.formatTimeRange(hero.startInstant, hero.endInstant)
                            ).joinToString(" • "),
                            color = LiveFinCyan,
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                        hero.overview?.let {
                            Text(it, color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Focusable EPG Rows
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(session.channels, key = { "tvg-${it.id}" }) { ch ->
                val rowPrograms = programsByChannel[ch.id].orEmpty()
                Row(
                    modifier = Modifier.fillMaxWidth().height(72.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    var chFocused by remember { mutableStateOf(false) }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (chFocused) Color.White else LiveFinSurfaceElevated,
                        modifier = Modifier
                            .width(190.dp)
                            .fillMaxHeight()
                            .onFocusChanged { chFocused = it.isFocused }
                            .focusable()
                            .clickable { onPlayChannel(ch) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                ch.displayNumber,
                                color = if (chFocused) LiveFinBlue else LiveFinCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                ch.name,
                                color = if (chFocused) Color.Black else Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(rowPrograms, key = { "${it.effectiveId}-${it.startDate}" }) { prog ->
                            var pFocused by remember { mutableStateOf(false) }
                            val scale by animateFloatAsState(if (pFocused) 1.04f else 1f, label = "epgFocus")
                            val baseColor = epgBlockColor(prog)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (pFocused) Color.White else baseColor.copy(alpha = if (prog.isCurrentlyAiring) 0.9f else 0.55f),
                                border = BorderStroke(
                                    if (pFocused) 2.dp else 1.dp,
                                    if (pFocused) LiveFinCyan else Color.White.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier
                                    .width(220.dp)
                                    .fillMaxHeight()
                                    .scale(scale)
                                    .onFocusChanged {
                                        pFocused = it.isFocused
                                        if (it.isFocused) focusedProgram = prog
                                    }
                                    .focusable()
                                    .clickable { onOpenProgram(prog) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        prog.displayTitle,
                                        color = if (pFocused) Color.Black else Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        DateTimeUtils.formatTimeRange(prog.startInstant, prog.endInstant),
                                        color = if (pFocused) Color.DarkGray else Color.White.copy(alpha = 0.78f),
                                        fontSize = 11.sp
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

@Composable
private fun TvLibraryTab(
    appState: AppState,
    onOpenLibraryCategory: (BaseItemDto) -> Unit,
    onPlayVod: (BaseItemDto, Boolean) -> Unit,
    onOpenMediaDetail: (BaseItemDto) -> Unit
) {
    val session by appState.uiState.collectAsState()
    val demoBase = if (session.isDemoMode) DemoData.DEMO_SERVER_URL else null

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 36.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        if (session.userViews.isNotEmpty()) {
            item {
                TvShelf("My Media") {
                    items(session.userViews, key = { it.effectiveId }) { view ->
                        TvMediaCard(
                            appState = appState,
                            title = view.displayTitle,
                            subtitle = view.collectionType?.uppercase() ?: "Library",
                            imageUrl = appState.api.itemImageUrl(view.effectiveId, "Primary", maxWidth = 460, baseOverride = demoBase),
                            onClick = { onOpenLibraryCategory(view) }
                        )
                    }
                }
            }
        }
        if (session.resumeItems.isNotEmpty()) {
            item {
                TvShelf("Continue Watching") {
                    items(session.resumeItems, key = { "tvlib-res-${it.effectiveId}" }) { item ->
                        TvMediaCard(
                            appState = appState,
                            title = item.displayTitle,
                            subtitle = item.seriesName.orEmpty(),
                            imageUrl = appState.api.itemImageUrl(item.effectiveId, "Primary", maxWidth = 460),
                            onClick = { onPlayVod(item, session.isDemoMode) }
                        )
                    }
                }
            }
        }
        if (session.recentlyAdded.isNotEmpty()) {
            item {
                TvShelf("Recently Added") {
                    items(session.recentlyAdded, key = { "tvlib-rec-${it.effectiveId}" }) { item ->
                        TvMediaCard(
                            appState = appState,
                            title = item.displayTitle,
                            subtitle = item.productionYear?.toString().orEmpty(),
                            imageUrl = appState.api.itemImageUrl(item.effectiveId, "Primary", maxWidth = 420),
                            onClick = { onOpenMediaDetail(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvSettingsTab(appState: AppState) {
    val session by appState.uiState.collectAsState()
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 36.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(
                        modifier = Modifier.size(60.dp).clip(CircleShape).background(LiveFinBlue.copy(alpha = 0.4f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(session.username.take(1).uppercase().ifBlank { "U" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                    }
                    Column {
                        Text(session.username, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                        Text("LiveFin for Android TV v${BuildConfig.VERSION_NAME}", color = LiveFinCyan, fontSize = 13.sp)
                    }
                }
                TvFocusPill("Logout", Icons.AutoMirrored.Filled.Logout, selected = false, accentColor = LiveFinRed) {
                    appState.logout()
                }
            }
        }

        item {
            Text("Streaming Quality", color = LiveFinCyan, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StreamingQuality.entries.forEach { q ->
                    TvFocusPill(q.label, null, selected = session.streamingQuality == q) {
                        appState.setStreamingQuality(q)
                    }
                }
            }
        }

        item {
            Text("Connection Info", color = LiveFinCyan, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
                TvInfoCard("Device", appState.storage.deviceName, Modifier.weight(1f))
                TvInfoCard("Server Name", session.serverName.ifBlank { "—" }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
                TvInfoCard("Server Version", session.serverVersion.ifBlank { "—" }, Modifier.weight(1f))
                TvInfoCard("Server URL", session.serverUrl.ifBlank { "—" }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TvInfoCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(label, color = LiveFinCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TvShelf(title: String, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), content = content)
    }
}

@Composable
private fun TvFocusPill(
    label: String,
    icon: ImageVector?,
    selected: Boolean,
    accentColor: Color = LiveFinBlue,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, label = "pillScale")
    val bg = when {
        focused -> Color.White
        selected -> accentColor
        else -> Color.White.copy(alpha = 0.10f)
    }
    val fg = if (focused) Color.Black else Color.White

    Surface(
        shape = CircleShape,
        color = bg,
        border = BorderStroke(1.dp, if (focused) LiveFinCyan else Color.White.copy(alpha = 0.16f)),
        modifier = Modifier
            .scale(scale)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
        ) {
            if (icon != null) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(label, color = fg, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}

@Composable
private fun TvMediaCard(
    appState: AppState,
    title: String,
    subtitle: String,
    imageUrl: String?,
    contentScale: ContentScale = ContentScale.Crop,
    badge: String? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "cardScale")

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (focused) Color.White.copy(alpha = 0.18f) else LiveFinSurfaceElevated,
        border = BorderStroke(if (focused) 2.5.dp else 1.dp, if (focused) LiveFinCyan else Color.White.copy(alpha = 0.14f)),
        modifier = Modifier
            .width(236.dp)
            .scale(scale)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color(0xFF152038)),
                contentAlignment = Alignment.Center
            ) {
                if (imageUrl != null) {
                    AsyncImage(
                        model = imageUrl,
                        imageLoader = appState.imageLoader,
                        contentDescription = title,
                        contentScale = contentScale,
                        modifier = Modifier.fillMaxSize().padding(if (contentScale == ContentScale.Fit) 16.dp else 0.dp)
                    )
                } else {
                    Icon(Icons.Default.LiveTv, null, tint = LiveFinCyan, modifier = Modifier.size(36.dp))
                }
                if (!badge.isNullOrBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = LiveFinRed,
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                    ) {
                        Text(badge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                    }
                }
            }
            Column(modifier = Modifier.padding(12.dp)) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
