package com.livefin.android.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.livefin.android.R
import com.livefin.android.data.model.BaseItemDto
import com.livefin.android.data.model.LiveTvChannelDto
import com.livefin.android.data.state.AppState
import com.livefin.android.ui.components.ChannelTileCard
import com.livefin.android.ui.components.LandscapeProgramCard
import com.livefin.android.ui.components.PortraitMediaCard
import com.livefin.android.ui.dvr.RecordingsContent
import com.livefin.android.ui.theme.*

@Composable
fun HomeScreen(
    appState: AppState,
    onOpenSettings: () -> Unit,
    onOpenDownloads: () -> Unit,
    onPlayChannel: (LiveTvChannelDto, BaseItemDto?, Boolean) -> Unit,
    onOpenChannelDetail: (LiveTvChannelDto) -> Unit,
    onOpenProgramDetail: (BaseItemDto) -> Unit,
    onPlayVod: (BaseItemDto) -> Unit,
    onOpenMediaDetail: (BaseItemDto) -> Unit
) {
    val session by appState.uiState.collectAsState()
    var selectedCategory by remember { mutableStateOf(HomeCategory.ALL) }
    var subFilter by remember { mutableStateOf("All") }

    val availableCategories = remember(session.isDemoMode) {
        if (session.isDemoMode) HomeCategory.entries.filterNot { it == HomeCategory.DVR }
        else HomeCategory.entries
    }

    val onNowPrograms = remember(session.currentPrograms, session.channels) {
        val airing = session.currentPrograms.filter { it.isCurrentlyAiring }
        if (airing.isNotEmpty()) airing else session.channels.mapNotNull { it.currentProgram }
    }

    val showsPrograms = remember(session.currentPrograms) {
        session.currentPrograms.filter { it.isMovie != true && it.isSports != true && it.isNews != true && it.isKids != true }
    }
    val moviesPrograms = remember(session.currentPrograms) {
        session.currentPrograms.filter { it.isMovie == true }
    }
    val sportsPrograms = remember(session.currentPrograms) {
        session.currentPrograms.filter { it.isSports == true }
    }
    val kidsPrograms = remember(session.currentPrograms) {
        session.currentPrograms.filter { it.isKids == true }
    }
    val newsPrograms = remember(session.currentPrograms) {
        session.currentPrograms.filter { prog ->
            prog.isNews == true && prog.genres.orEmpty().none { it.contains("doc", true) }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (selectedCategory == HomeCategory.ALL) Brush.verticalGradient(listOf(Color(0xFF0E182E), LiveFinBackground))
                else selectedCategory.ambientGradient()
            )
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Top Brand Bar + Profile Avatar
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Image(
                        painter = painterResource(R.drawable.livefin_wordmark_light),
                        contentDescription = "LiveFin",
                        modifier = Modifier.height(34.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (session.isOnTheGoMode) {
                            Surface(shape = CircleShape, color = LiveFinBlue.copy(alpha = 0.25f), border = BorderStroke(1.dp, LiveFinCyan)) {
                                Text("ON THE GO", color = LiveFinCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                        }
                        IconButton(onClick = { appState.refreshHomeData(force = true) }) {
                            Icon(Icons.Default.Refresh, "Refresh", tint = Color.White.copy(alpha = 0.85f))
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(LiveFinBlue.copy(alpha = 0.35f))
                                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                                .clickable(onClick = onOpenSettings),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!session.isDemoMode && !session.userPrimaryImageTag.isNullOrBlank()) {
                                AsyncImage(
                                    model = appState.api.userAvatarUrl(session.userId, session.userPrimaryImageTag),
                                    imageLoader = appState.imageLoader,
                                    contentDescription = "Profile",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    session.username.take(1).uppercase().ifBlank { "U" },
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Personalized Greeting
            item {
                Text(
                    text = customGreeting(session.username),
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 26.sp,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            // Category Pills Bar
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(availableCategories) { cat ->
                        val selected = selectedCategory == cat
                        Surface(
                            shape = CircleShape,
                            color = if (selected) cat.primaryColor else Color.White.copy(alpha = 0.09f),
                            border = BorderStroke(
                                1.dp,
                                if (selected) Color.White.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.14f)
                            ),
                            modifier = Modifier.clickable {
                                selectedCategory = cat
                                subFilter = "All"
                            }
                        ) {
                            Text(
                                text = cat.label,
                                color = Color.White,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Offline banner with direct Offline Downloads CTA
            if (session.isOffline) {
                item {
                    Surface(
                        color = LiveFinSurfaceElevated,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, LiveFinRed.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Server Unreachable", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text(
                                "Cannot reach ${session.serverUrl}. You can retry or watch your offline downloads.",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 13.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { appState.refreshHomeData(force = true) }) { Text("Retry") }
                                OutlinedButton(onClick = onOpenDownloads) {
                                    Text("View Offline Downloads", color = LiveFinCyan)
                                }
                            }
                        }
                    }
                }
            }

            when (selectedCategory) {
                HomeCategory.ALL -> {
                    if (onNowPrograms.isNotEmpty()) {
                        item {
                            SectionHeader("On Now")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(onNowPrograms.take(20), key = { "onnow-${it.effectiveId}-${it.channelId}" }) { prog ->
                                    LandscapeProgramCard(
                                        appState = appState,
                                        program = prog,
                                        width = 250.dp,
                                        onClick = { onOpenProgramDetail(prog) }
                                    )
                                }
                            }
                        }
                    }

                    if (session.channels.isNotEmpty()) {
                        item {
                            SectionHeader("Channels")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(session.channels.take(25), key = { it.id }) { ch ->
                                    ChannelTileCard(
                                        appState = appState,
                                        channel = ch,
                                        onClick = { onOpenChannelDetail(ch) }
                                    )
                                }
                            }
                        }
                    }

                    if (session.resumeItems.isNotEmpty()) {
                        item {
                            SectionHeader("Continue Watching")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(session.resumeItems, key = { "resume-${it.effectiveId}" }) { item ->
                                    LandscapeProgramCard(
                                        appState = appState,
                                        program = item,
                                        isRecordedOrVod = true,
                                        onClick = { onPlayVod(item) }
                                    )
                                }
                            }
                        }
                    }

                    if (session.nextUpItems.isNotEmpty()) {
                        item {
                            SectionHeader("Up Next")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(session.nextUpItems, key = { "nextup-${it.effectiveId}" }) { item ->
                                    LandscapeProgramCard(
                                        appState = appState,
                                        program = item,
                                        isRecordedOrVod = true,
                                        onClick = { onPlayVod(item) }
                                    )
                                }
                            }
                        }
                    }

                    if (showsPrograms.isNotEmpty()) {
                        item {
                            CategorySectionContainer(
                                category = HomeCategory.SHOWS,
                                onSeeAll = { selectedCategory = HomeCategory.SHOWS }
                            ) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(showsPrograms.take(15), key = { "show-${it.effectiveId}" }) { prog ->
                                        LandscapeProgramCard(appState, prog) { onOpenProgramDetail(prog) }
                                    }
                                }
                            }
                        }
                    }

                    if (moviesPrograms.isNotEmpty()) {
                        item {
                            CategorySectionContainer(
                                category = HomeCategory.MOVIES,
                                onSeeAll = { selectedCategory = HomeCategory.MOVIES }
                            ) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(moviesPrograms.take(15), key = { "mov-${it.effectiveId}" }) { prog ->
                                        PortraitMediaCard(appState, prog) { onOpenProgramDetail(prog) }
                                    }
                                }
                            }
                        }
                    }

                    if (sportsPrograms.isNotEmpty()) {
                        item {
                            CategorySectionContainer(
                                category = HomeCategory.SPORTS,
                                onSeeAll = { selectedCategory = HomeCategory.SPORTS }
                            ) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(sportsPrograms.take(15), key = { "sport-${it.effectiveId}" }) { prog ->
                                        LandscapeProgramCard(appState, prog) { onOpenProgramDetail(prog) }
                                    }
                                }
                            }
                        }
                    }

                    if (kidsPrograms.isNotEmpty()) {
                        item {
                            CategorySectionContainer(
                                category = HomeCategory.KIDS,
                                onSeeAll = { selectedCategory = HomeCategory.KIDS }
                            ) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(kidsPrograms.take(15), key = { "kids-${it.effectiveId}" }) { prog ->
                                        LandscapeProgramCard(appState, prog) { onOpenProgramDetail(prog) }
                                    }
                                }
                            }
                        }
                    }

                    if (newsPrograms.isNotEmpty()) {
                        item {
                            CategorySectionContainer(
                                category = HomeCategory.NEWS,
                                onSeeAll = { selectedCategory = HomeCategory.NEWS }
                            ) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(newsPrograms.take(15), key = { "news-${it.effectiveId}" }) { prog ->
                                        LandscapeProgramCard(appState, prog) { onOpenProgramDetail(prog) }
                                    }
                                }
                            }
                        }
                    }

                    if (session.recentlyAdded.isNotEmpty()) {
                        item {
                            SectionHeader("Recently Added")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(session.recentlyAdded, key = { "recent-${it.effectiveId}" }) { item ->
                                    PortraitMediaCard(appState, item) { onOpenMediaDetail(item) }
                                }
                            }
                        }
                    }
                }

                HomeCategory.DVR -> {
                    item {
                        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            RecordingsContent(
                                appState = appState,
                                onWatchLiveChannel = { ch, prog -> onPlayChannel(ch, prog, true) },
                                onPlayRecording = onPlayVod
                            )
                        }
                    }
                }

                else -> {
                    val baseList = when (selectedCategory) {
                        HomeCategory.SHOWS -> showsPrograms
                        HomeCategory.MOVIES -> moviesPrograms
                        HomeCategory.SPORTS -> sportsPrograms
                        HomeCategory.KIDS -> kidsPrograms
                        HomeCategory.NEWS -> newsPrograms
                        else -> emptyList()
                    }
                    val subFilters = when (selectedCategory) {
                        HomeCategory.SHOWS -> listOf("All", "Drama", "Comedy", "Crime", "Action", "Animation", "Reality", "Sci-Fi", "Documentary")
                        HomeCategory.MOVIES -> listOf("All", "Action", "Comedy", "Drama", "Thriller", "Horror", "Sci-Fi", "Romance", "Family")
                        HomeCategory.SPORTS -> listOf("All", "Football", "Basketball", "Baseball", "Hockey", "Soccer", "Golf", "Tennis")
                        HomeCategory.NEWS -> listOf("All", "CNN", "Fox News", "NBC", "ABC", "CBS", "BBC", "Bloomberg", "PBS")
                        else -> listOf("All")
                    }

                    if (subFilters.size > 1) {
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(subFilters) { pill ->
                                    FilterChip(
                                        selected = subFilter == pill,
                                        onClick = { subFilter = pill },
                                        label = { Text(pill, fontSize = 12.sp) }
                                    )
                                }
                            }
                        }
                    }

                    val filtered = if (subFilter == "All") baseList else baseList.filter { p ->
                        val hay = listOfNotNull(p.displayTitle, p.overview, p.channelName, p.genres?.joinToString(" "))
                            .joinToString(" ")
                        hay.contains(subFilter, ignoreCase = true)
                    }

                    val airingNow = filtered.filter { it.isCurrentlyAiring }
                    val upcoming = filtered.filterNot { it.isCurrentlyAiring }

                    if (airingNow.isNotEmpty()) {
                        item {
                            SectionHeader("Airing Now")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(airingNow, key = { "cat-now-${it.effectiveId}-${it.channelId}" }) { prog ->
                                    if (selectedCategory == HomeCategory.MOVIES) {
                                        PortraitMediaCard(appState, prog) { onOpenProgramDetail(prog) }
                                    } else {
                                        LandscapeProgramCard(appState, prog) { onOpenProgramDetail(prog) }
                                    }
                                }
                            }
                        }
                    }

                    if (upcoming.isNotEmpty()) {
                        item {
                            SectionHeader("Coming Up")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(upcoming.take(30), key = { "cat-up-${it.effectiveId}-${it.channelId}" }) { prog ->
                                    if (selectedCategory == HomeCategory.MOVIES) {
                                        PortraitMediaCard(appState, prog) { onOpenProgramDetail(prog) }
                                    } else {
                                        LandscapeProgramCard(appState, prog) { onOpenProgramDetail(prog) }
                                    }
                                }
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        item {
                            Text(
                                "No ${selectedCategory.label.lowercase()} programs found in the current guide window.",
                                color = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SectionHeader(title: String, trailingAction: String? = null, onTrailingClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        if (trailingAction != null && onTrailingClick != null) {
            Text(
                trailingAction,
                color = LiveFinCyan,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onTrailingClick)
            )
        }
    }
}

@Composable
private fun CategorySectionContainer(
    category: HomeCategory,
    onSeeAll: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = category.primaryColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, category.primaryColor.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(category.label, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                Text(
                    "See All",
                    color = category.primaryColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable(onClick = onSeeAll)
                )
            }
            content()
        }
    }
}
