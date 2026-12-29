package com.livefin.android.ui.library

import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import com.livefin.android.data.model.*
import com.livefin.android.data.state.AppState
import com.livefin.android.ui.components.GlassCard
import com.livefin.android.ui.components.LandscapeProgramCard
import com.livefin.android.ui.components.PortraitMediaCard
import com.livefin.android.ui.home.SectionHeader
import com.livefin.android.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun LibraryScreen(
    appState: AppState,
    onOpenDownloads: () -> Unit,
    onOpenLibraryCategory: (BaseItemDto) -> Unit,
    onOpenMediaDetail: (BaseItemDto) -> Unit,
    onPlayVod: (BaseItemDto, Boolean) -> Unit
) {
    val session by appState.uiState.collectAsState()
    val demoBase = if (session.isDemoMode) com.livefin.android.data.demo.DemoData.DEMO_SERVER_URL else null

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(LiveFinBackground)
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Library", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
                IconButton(onClick = onOpenDownloads) {
                    Icon(Icons.Default.DownloadForOffline, "Downloads", tint = LiveFinCyan)
                }
            }
        }

        if (session.userViews.isNotEmpty()) {
            item {
                SectionHeader("My Media")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(session.userViews, key = { it.effectiveId }) { view ->
                        GlassCard(
                            modifier = Modifier.width(190.dp).height(108.dp),
                            cornerRadius = 14.dp,
                            onClick = { onOpenLibraryCategory(view) }
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                AsyncImage(
                                    model = appState.api.itemImageUrl(
                                        view.effectiveId,
                                        "Primary",
                                        maxWidth = 420,
                                        baseOverride = demoBase
                                    ),
                                    imageLoader = appState.imageLoader,
                                    contentDescription = view.displayTitle,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().alpha(0.55f)
                                )
                                Box(
                                    modifier = Modifier.fillMaxSize().background(
                                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))
                                    )
                                )
                                Text(
                                    view.displayTitle,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)
                                )
                            }
                        }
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
                    items(session.resumeItems, key = { "lib-res-${it.effectiveId}" }) { item ->
                        LandscapeProgramCard(appState, item, isRecordedOrVod = true) {
                            onPlayVod(item, session.isDemoMode)
                        }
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
                    items(session.nextUpItems, key = { "lib-next-${it.effectiveId}" }) { item ->
                        LandscapeProgramCard(appState, item, isRecordedOrVod = true) {
                            onPlayVod(item, session.isDemoMode)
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
                    items(session.recentlyAdded, key = { "lib-rec-${it.effectiveId}" }) { item ->
                        PortraitMediaCard(appState, item, baseUrlOverride = demoBase) {
                            onOpenMediaDetail(item)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LibraryCategoryScreen(
    appState: AppState,
    libraryView: BaseItemDto,
    onBack: () -> Unit,
    onOpenMediaDetail: (BaseItemDto) -> Unit
) {
    val session by appState.uiState.collectAsState()
    val api = if (session.isDemoMode) appState.demoLibraryClient ?: appState.api else appState.api
    val baseOverride = if (session.isDemoMode) com.livefin.android.data.demo.DemoData.DEMO_SERVER_URL else null

    var items by remember { mutableStateOf<List<BaseItemDto>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var selectedGenre by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var startIndex by remember { mutableIntStateOf(0) }
    var totalCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(searchQuery) {
        delay(300L)
        debouncedQuery = searchQuery
    }

    LaunchedEffect(libraryView.effectiveId, debouncedQuery, selectedGenre) {
        isLoading = true
        startIndex = 0
        val res = api.getLibraryItems(
            parentId = libraryView.effectiveId,
            startIndex = 0,
            limit = 50,
            searchTerm = debouncedQuery.takeIf { it.isNotBlank() },
            genre = selectedGenre
        ).getOrNull()
        items = res?.items.orEmpty()
        totalCount = res?.totalRecordCount ?: items.size
        isLoading = false
    }

    val genres = remember(items) {
        items.flatMap { it.genres.orEmpty() }.distinct().sorted()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LiveFinBackground)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
            }
            Text(libraryView.displayTitle, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search ${libraryView.displayTitle}...") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )

        if (genres.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedGenre == null,
                        onClick = { selectedGenre = null },
                        label = { Text("All Genres", fontSize = 12.sp) }
                    )
                }
                items(genres) { g ->
                    FilterChip(
                        selected = selectedGenre == g,
                        onClick = { selectedGenre = if (selectedGenre == g) null else g },
                        label = { Text(g, fontSize = 12.sp) }
                    )
                }
            }
        }

        if (isLoading && items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = LiveFinCyan)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 116.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(items, key = { it.effectiveId }) { item ->
                    PortraitMediaCard(appState, item, width = 120.dp, baseUrlOverride = baseOverride) {
                        onOpenMediaDetail(item)
                    }
                }
            }
        }
    }
}

@Composable
fun MediaDetailScreen(
    appState: AppState,
    initialItem: BaseItemDto,
    onBack: () -> Unit,
    onPlayVod: (BaseItemDto, List<BaseItemDto>, Boolean, Boolean) -> Unit,
    onOpenMediaDetail: (BaseItemDto) -> Unit,
    onOpenProgram: (BaseItemDto) -> Unit
) {
    val session by appState.uiState.collectAsState()
    val api = if (session.isDemoMode) appState.demoLibraryClient ?: appState.api else appState.api
    val baseOverride = if (session.isDemoMode) com.livefin.android.data.demo.DemoData.DEMO_SERVER_URL else null

    var item by remember { mutableStateOf(initialItem) }
    var seasons by remember { mutableStateOf<List<BaseItemDto>>(emptyList()) }
    var selectedSeason by remember { mutableStateOf<BaseItemDto?>(null) }
    var episodes by remember { mutableStateOf<List<BaseItemDto>>(emptyList()) }
    var similar by remember { mutableStateOf<List<BaseItemDto>>(emptyList()) }
    var liveTvMatches by remember { mutableStateOf<List<BaseItemDto>>(emptyList()) }

    val isSeries = item.type.equals("Series", true) || item.isSeries == true

    LaunchedEffect(initialItem.effectiveId) {
        api.getItemDetails(initialItem.effectiveId).onSuccess { item = it }
        api.getSimilarItems(initialItem.effectiveId).onSuccess { similar = it }
        if (!session.isDemoMode) {
            liveTvMatches = appState.api.searchUpcomingPrograms(item.displayTitle, daysAhead = 14).take(8)
        }
        if (initialItem.type.equals("Series", true) || initialItem.isSeries == true) {
            val s = api.getSeasons(initialItem.effectiveId).getOrDefault(emptyList())
            seasons = s
            selectedSeason = s.firstOrNull()
        }
    }

    LaunchedEffect(selectedSeason?.effectiveId) {
        val season = selectedSeason ?: return@LaunchedEffect
        episodes = api.getEpisodes(item.effectiveId, season.effectiveId).getOrDefault(emptyList())
    }

    val isDownloaded = remember(session.downloads, item.effectiveId) {
        session.downloads.any { it.itemId == item.effectiveId }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(LiveFinBackground),
        contentPadding = PaddingValues(bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Backdrop Hero
        item {
            Box(modifier = Modifier.fillMaxWidth().height(280.dp)) {
                AsyncImage(
                    model = api.itemImageUrl(item.effectiveId, "Backdrop", maxWidth = 1080, baseOverride = baseOverride),
                    imageLoader = appState.imageLoader,
                    contentDescription = item.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), LiveFinBackground))
                    )
                )
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.statusBarsPadding().padding(10.dp).align(Alignment.TopStart)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                }
                Column(
                    modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(item.displayTitle, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
                    val meta = listOfNotNull(
                        item.productionYear?.toString(),
                        item.officialRating,
                        item.runtimeMinutes?.let { "${it} min" },
                        item.genres?.take(3)?.joinToString(", ")
                    ).joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Text(meta, color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp)
                    }
                }
            }
        }

        // Action Buttons (Play/Resume, Shuffle, Download)
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (isSeries) {
                            val target = episodes.firstOrNull { it.userData?.played != true } ?: episodes.firstOrNull()
                            if (target != null) onPlayVod(target, episodes, false, session.isDemoMode)
                        } else {
                            onPlayVod(item, emptyList(), false, session.isDemoMode)
                        }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = LiveFinBlue),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PlayArrow, null, tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if ((item.userData?.playbackPositionTicks ?: 0L) > 0L) "Resume" else "Play",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (isSeries && episodes.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            val shuffled = episodes.shuffled()
                            onPlayVod(shuffled.first(), shuffled, true, session.isDemoMode)
                        },
                        shape = CircleShape
                    ) {
                        Icon(Icons.Default.Shuffle, null, tint = LiveFinCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Shuffle", color = Color.White)
                    }
                } else if (!isSeries && !session.isDemoMode) {
                    OutlinedButton(
                        onClick = { if (!isDownloaded) appState.startDownload(item) },
                        shape = CircleShape
                    ) {
                        Icon(
                            if (isDownloaded) Icons.Default.DownloadDone else Icons.Default.Download,
                            null,
                            tint = LiveFinCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (isDownloaded) "Saved" else "Download", color = Color.White)
                    }
                }
            }
        }

        // Overview
        item.overview?.takeIf { it.isNotBlank() }?.let { ov ->
            item {
                Text(
                    ov,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        // Seasons & Episodes
        if (isSeries && seasons.isNotEmpty()) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(seasons, key = { it.effectiveId }) { s ->
                        FilterChip(
                            selected = selectedSeason?.effectiveId == s.effectiveId,
                            onClick = { selectedSeason = s },
                            label = { Text(s.displayTitle) }
                        )
                    }
                }
            }
            items(episodes, key = { it.effectiveId }) { ep ->
                GlassCard(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    cornerRadius = 12.dp,
                    onClick = { onPlayVod(ep, episodes, false, session.isDemoMode) }
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = api.itemImageUrl(ep.effectiveId, "Primary", maxWidth = 300, baseOverride = baseOverride),
                            imageLoader = appState.imageLoader,
                            contentDescription = ep.displayTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(104.dp, 62.dp).clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${ep.formattedEpisodeCode?.let { "$it • " }.orEmpty()}${ep.displayTitle}",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            ep.overview?.let {
                                Text(it, color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (!session.isDemoMode) {
                            IconButton(onClick = { appState.startDownload(ep) }) {
                                Icon(Icons.Default.Download, "Download Episode", tint = LiveFinCyan, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }

        // Cast & Crew
        val people = item.people.orEmpty()
        if (people.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader("Cast & Crew")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(people.take(15), key = { "${it.id}-${it.name}" }) { person ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.width(82.dp)
                            ) {
                                Box(
                                    modifier = Modifier.size(64.dp).clip(CircleShape).background(LiveFinSurfaceElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!person.id.isNullOrBlank()) {
                                        AsyncImage(
                                            model = api.itemImageUrl(person.id, "Primary", person.primaryImageTag, 200, baseOverride),
                                            imageLoader = appState.imageLoader,
                                            contentDescription = person.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(Icons.Default.Person, null, tint = Color.White.copy(alpha = 0.5f))
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(person.name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                person.role?.let {
                                    Text(it, color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Upcoming on Live TV Cross-Reference
        if (liveTvMatches.isNotEmpty()) {
            item {
                SectionHeader("Upcoming on Live TV")
            }
            items(liveTvMatches, key = { "livetv-${it.effectiveId}-${it.startDate}" }) { prog ->
                GlassCard(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    cornerRadius = 12.dp,
                    onClick = { onOpenProgram(prog) }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(prog.displayTitle, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            listOfNotNull(
                                prog.channelName,
                                prog.startInstant?.let { DateTimeUtils.formatFullDayHeading(it) },
                                DateTimeUtils.formatTimeRange(prog.startInstant, prog.endInstant)
                            ).joinToString(" • "),
                            color = LiveFinCyan,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // More Like This
        if (similar.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader("More Like This")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(similar, key = { "sim-${it.effectiveId}" }) { sim ->
                            PortraitMediaCard(appState, sim, baseUrlOverride = baseOverride) {
                                onOpenMediaDetail(sim)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DownloadsScreen(
    appState: AppState,
    onBack: () -> Unit,
    onPlayOffline: (DownloadedMediaItem) -> Unit
) {
    val session by appState.uiState.collectAsState()
    val stat = remember { runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull() }
    val totalBytes = stat?.totalBytes ?: 1L
    val freeBytes = stat?.availableBytes ?: 0L
    val liveFinBytes = remember(session.downloads) { session.downloads.sumOf { it.fileSizeBytes } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LiveFinBackground)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
            }
            Text("Offline Downloads", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Storage Bar Card
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Device Storage", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        val usedFraction = ((totalBytes - freeBytes).toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { usedFraction },
                            color = LiveFinBlue,
                            trackColor = Color.White.copy(alpha = 0.15f),
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
                        )
                        Text(
                            "LiveFin: ${formatMb(liveFinBytes)} • Free: ${formatGb(freeBytes)}",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Download Quality Picker
            item {
                Text("Download Quality", color = LiveFinCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DownloadQuality.entries) { q ->
                        FilterChip(
                            selected = session.downloadQuality == q,
                            onClick = { appState.setDownloadQuality(q) },
                            label = { Text(q.label, fontSize = 12.sp) }
                        )
                    }
                }
            }

            // Active Downloads
            if (session.activeDownloads.isNotEmpty()) {
                item { Text("Downloading", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                items(session.activeDownloads.values.toList(), key = { it.itemId }) { dl ->
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(dl.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            LinearProgressIndicator(
                                progress = { dl.progress },
                                color = LiveFinCyan,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text("${(dl.progress * 100).toInt()}%", color = LiveFinCyan, fontSize = 11.sp)
                        }
                    }
                }
            }

            // Downloaded Files
            item { Text("Downloaded Items", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
            if (session.downloads.isEmpty()) {
                item {
                    Text(
                        "No offline downloads yet. Download movies or episodes from your Library to watch offline.",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 13.sp
                    )
                }
            } else {
                items(session.downloads, key = { it.itemId }) { dl ->
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onPlayOffline(dl) }
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PlayCircleFilled, null, tint = LiveFinCyan, modifier = Modifier.size(36.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dl.seriesName ?: dl.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                val sub = listOfNotNull(
                                    if (dl.seasonNumber != null && dl.episodeNumber != null) "S%02dE%02d".format(dl.seasonNumber, dl.episodeNumber) else null,
                                    if (dl.seriesName != null) dl.title else dl.subtitle,
                                    formatMb(dl.fileSizeBytes)
                                ).joinToString(" • ")
                                Text(sub, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                            }
                            IconButton(onClick = { appState.deleteDownload(dl.itemId) }) {
                                Icon(Icons.Default.DeleteOutline, "Remove", tint = LiveFinRed)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatMb(bytes: Long): String = "%.1f MB".format(bytes / (1024.0 * 1024.0))
private fun formatGb(bytes: Long): String = "%.1f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
