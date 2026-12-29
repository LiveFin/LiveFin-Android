package com.livefin.android.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.livefin.android.BuildConfig
import com.livefin.android.R
import com.livefin.android.data.model.*
import com.livefin.android.data.state.AlternateAppIcon
import com.livefin.android.data.state.AppState
import com.livefin.android.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    tint: Color = Color.White.copy(alpha = 0.07f),
    borderColor: Color = Color.White.copy(alpha = 0.14f),
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = tint,
        border = BorderStroke(1.dp, borderColor),
        modifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier
    ) {
        content()
    }
}

@Composable
fun LandscapeProgramCard(
    appState: AppState,
    program: BaseItemDto,
    isRecordedOrVod: Boolean = false,
    width: Dp = 224.dp,
    onClick: () -> Unit
) {
    val session by appState.uiState.collectAsState()
    val imgUrl = remember(program.effectiveId, session.isDemoMode) {
        if (session.isDemoMode) null
        else appState.api.itemImageUrl(program.effectiveId, "Primary", maxWidth = 480)
    }

    GlassCard(
        modifier = Modifier.width(width),
        cornerRadius = 14.dp,
        onClick = onClick
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(epgBlockColor(program).copy(alpha = 0.55f))
            ) {
                if (imgUrl != null) {
                    AsyncImage(
                        model = imgUrl,
                        imageLoader = appState.imageLoader,
                        contentDescription = program.displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.LiveTv, null, tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(34.dp))
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))
                        )
                )
                if (program.isCurrentlyAiring && !isRecordedOrVod) {
                    Surface(
                        color = LiveFinRed,
                        shape = CircleShape,
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                    ) {
                        Text(
                            "LIVE",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                if (program.isNewEpisode && !isRecordedOrVod) {
                    Surface(
                        color = LiveFinBlue,
                        shape = CircleShape,
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                    ) {
                        Text(
                            "NEW",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                val prog = if (isRecordedOrVod) program.watchProgress else program.liveProgress
                if (prog > 0.01f) {
                    LinearProgressIndicator(
                        progress = { prog },
                        color = if (isRecordedOrVod) LiveFinCyan else LiveFinRed,
                        trackColor = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomCenter)
                    )
                }
            }
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = program.displayTitle,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = program.displaySubtitle
                    ?: program.channelName
                    ?: program.formattedEpisodeCode
                    ?: DateTimeUtils.formatTimeRange(program.startInstant, program.endInstant)
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        color = Color.White.copy(alpha = 0.68f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun PortraitMediaCard(
    appState: AppState,
    item: BaseItemDto,
    width: Dp = 128.dp,
    baseUrlOverride: String? = null,
    onClick: () -> Unit
) {
    val imgUrl = remember(item.effectiveId, baseUrlOverride) {
        val tag = item.imageTags?.get("Primary")
        appState.api.itemImageUrl(item.effectiveId, "Primary", tag = tag, maxWidth = 360, baseOverride = baseUrlOverride)
    }

    Column(
        modifier = Modifier
            .width(width)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(LiveFinSurfaceElevated)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
        ) {
            AsyncImage(
                model = imgUrl,
                imageLoader = appState.imageLoader,
                contentDescription = item.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (item.userData?.played == true) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF2ECC70),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(13.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.displayTitle,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val meta = listOfNotNull(
            item.productionYear?.toString(),
            item.officialRating
        ).joinToString(" • ")
        if (meta.isNotBlank()) {
            Text(meta, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
fun ChannelTileCard(
    appState: AppState,
    channel: LiveTvChannelDto,
    onClick: () -> Unit
) {
    val session by appState.uiState.collectAsState()
    GlassCard(
        modifier = Modifier.width(142.dp),
        cornerRadius = 14.dp,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                contentAlignment = Alignment.Center
            ) {
                if (!session.isDemoMode) {
                    AsyncImage(
                        model = appState.api.channelLogoUrl(channel.id, 180),
                        imageLoader = appState.imageLoader,
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Default.Tv, null, tint = LiveFinCyan, modifier = Modifier.size(32.dp))
                }
                if (channel.isFavorite) {
                    Icon(
                        Icons.Default.Favorite,
                        null,
                        tint = LiveFinRed,
                        modifier = Modifier.align(Alignment.TopEnd).size(14.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = channel.name,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (channel.displayNumber.isNotBlank()) {
                Text(
                    text = "Ch ${channel.displayNumber}",
                    color = LiveFinCyan,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
fun RecordingConfigurationDialog(
    program: BaseItemDto,
    onSchedule: (RecordingConfiguration) -> Unit,
    onDismiss: () -> Unit
) {
    var isSeries by remember { mutableStateOf(false) }
    var recordNewOnly by remember { mutableStateOf(true) }
    var recordAnyTime by remember { mutableStateOf(false) }
    var recordAnyChannel by remember { mutableStateOf(false) }
    var preMinutes by remember { mutableIntStateOf(0) }
    var postMinutes by remember { mutableIntStateOf(0) }
    var notifyOnFinish by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LiveFinSurface,
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = {
            Column {
                Text("Schedule Recording", fontWeight = FontWeight.Bold)
                Text(program.displayTitle, fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f))
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (program.isLikelySeries) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !isSeries,
                            onClick = { isSeries = false },
                            label = { Text("Single Episode") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = isSeries,
                            onClick = { isSeries = true },
                            label = { Text("Record Series") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (isSeries) {
                    ToggleRow("Record New Episodes Only", recordNewOnly) { recordNewOnly = it }
                    ToggleRow("Record at Any Time", recordAnyTime) { recordAnyTime = it }
                    ToggleRow("Record on Any Channel", recordAnyChannel) { recordAnyChannel = it }
                }
                StepperRow("Start Early (min)", preMinutes, 0..30) { preMinutes = it }
                StepperRow("End Late (min)", postMinutes, 0..60) { postMinutes = it }
                if (!isSeries) {
                    ToggleRow("Notify when recording finishes", notifyOnFinish) { notifyOnFinish = it }
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = LiveFinRed),
                onClick = {
                    onSchedule(
                        RecordingConfiguration(
                            prePaddingSeconds = preMinutes * 60,
                            postPaddingSeconds = postMinutes * 60,
                            isSeriesTimer = isSeries,
                            recordAnyTime = recordAnyTime,
                            recordAnyChannel = recordAnyChannel,
                            recordNewOnly = recordNewOnly,
                            notifyOnFinish = notifyOnFinish
                        )
                    )
                }
            ) {
                Text("Schedule", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Color.White) }
        }
    )
}

@Composable
fun NotificationConfigurationDialog(
    program: BaseItemDto,
    hasExistingReminder: Boolean,
    onConfirm: (NotificationConfiguration) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(
        0 to "At start time",
        300 to "5 min before",
        600 to "10 min before",
        900 to "15 min before",
        1800 to "30 min before",
        3600 to "1 hour before",
        7200 to "2 hours before",
        86400 to "1 day before"
    )
    var bufferSec by remember { mutableIntStateOf(300) }
    var notifySeries by remember { mutableStateOf(program.isCurrentlyAiring && program.isLikelySeries) }
    var newOnly by remember { mutableStateOf(true) }
    var repeatNotif by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LiveFinSurface,
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = { Text("Program Reminder", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Remind me:", color = LiveFinCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                options.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        pair.forEach { (sec, lbl) ->
                            FilterChip(
                                selected = bufferSec == sec,
                                onClick = { bufferSec = sec },
                                label = { Text(lbl, fontSize = 11.sp, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                if (program.isLikelySeries) {
                    ToggleRow("All upcoming episodes", notifySeries) { notifySeries = it }
                    if (notifySeries) {
                        ToggleRow("New episodes only", newOnly) { newOnly = it }
                    }
                }
                ToggleRow("Repeat reminders periodically", repeatNotif) { repeatNotif = it }
            }
        },
        confirmButton = {
            Button(onClick = {
                onConfirm(NotificationConfiguration(bufferSec, notifySeries, newOnly, repeatNotif))
            }) {
                Text("Set Reminder")
            }
        },
        dismissButton = {
            Row {
                if (hasExistingReminder) {
                    TextButton(onClick = onRemove) { Text("Remove", color = LiveFinRed) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel", color = Color.White) }
            }
        }
    )
}

@Composable
fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun StepperRow(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.White, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = { if (value > range.first) onChange(value - 1) }) {
                Icon(Icons.Default.RemoveCircleOutline, null, tint = LiveFinCyan)
            }
            Text("$value", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            IconButton(onClick = { if (value < range.last) onChange(value + 1) }) {
                Icon(Icons.Default.AddCircleOutline, null, tint = LiveFinCyan)
            }
        }
    }
}

/**
 * Full Settings / About / Alternate App Icon / On-The-Go Setup modal sheet matching LiveFin iOS AboutView.
 */
@Composable
fun AboutAndSettingsDialog(
    appState: AppState,
    onOpenDownloads: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val session by appState.uiState.collectAsState()
    var showIconPicker by remember { mutableStateOf(false) }
    var showOnTheGo by remember { mutableStateOf(false) }

    if (showIconPicker) {
        AlertDialog(
            onDismissRequest = { showIconPicker = false },
            containerColor = LiveFinSurface,
            titleContentColor = Color.White,
            title = { Text("Choose App Icon", fontWeight = FontWeight.Bold) },
            text = {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.height(340.dp)
                ) {
                    items(AlternateAppIcon.entries) { icon ->
                        val selected = session.activeAppIcon == icon
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) LiveFinCyan else Color.White.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    appState.switchAppIcon(icon)
                                    showIconPicker = false
                                }
                                .padding(8.dp)
                        ) {
                            Image(
                                painter = painterResource(icon.previewDrawableRes),
                                contentDescription = icon.title,
                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(icon.title, color = Color.White, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showIconPicker = false }) { Text("Close", color = LiveFinCyan) }
            }
        )
        return
    }

    if (showOnTheGo) {
        var altUrl by remember { mutableStateOf(session.alternativeServerUrl) }
        AlertDialog(
            onDismissRequest = { showOnTheGo = false },
            containerColor = LiveFinSurface,
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = { Text("On the Go Setup", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Configure a remote Jellyfin server URL (e.g., Tailscale or reverse proxy). LiveFin will automatically fail over when your home server is unreachable.",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                    OutlinedTextField(
                        value = altUrl,
                        onValueChange = { altUrl = it },
                        label = { Text("Alternative Server URL") },
                        placeholder = { Text("https://jellyfin.example.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (session.isOnTheGoMode) {
                        Button(
                            onClick = { appState.setOnTheGoMode(false); showOnTheGo = false },
                            colors = ButtonDefaults.buttonColors(containerColor = LiveFinRed),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Turn Off On the Go (Return to Home Server)") }
                    } else if (altUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                appState.setAlternativeServerUrl(altUrl)
                                appState.setOnTheGoMode(true)
                                showOnTheGo = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Switch to On the Go Now", color = LiveFinCyan) }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    appState.setAlternativeServerUrl(altUrl)
                    showOnTheGo = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showOnTheGo = false }) { Text("Cancel", color = Color.White) }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LiveFinSurface,
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(
                    painter = painterResource(R.drawable.livefin_logo),
                    contentDescription = "LiveFin",
                    modifier = Modifier.size(36.dp)
                )
                Column {
                    Text("LiveFin for Android", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("v${BuildConfig.VERSION_NAME}", color = LiveFinCyan, fontSize = 12.sp)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Streaming Quality", color = LiveFinCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    StreamingQuality.entries.forEach { q ->
                        FilterChip(
                            selected = session.streamingQuality == q,
                            onClick = { appState.setStreamingQuality(q) },
                            label = { Text(q.label, fontSize = 11.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Button(
                    onClick = { showIconPicker = true },
                    colors = ButtonDefaults.buttonColors(containerColor = LiveFinRed),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Apps, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Change App Icon (${session.activeAppIcon.title})", color = Color.White)
                }

                Button(
                    onClick = { showOnTheGo = true },
                    colors = ButtonDefaults.buttonColors(containerColor = LiveFinBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.TravelExplore, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (session.isOnTheGoMode) "On the Go Active" else "On the Go Setup",
                        color = Color.White
                    )
                }

                OutlinedButton(
                    onClick = { onDismiss(); onOpenDownloads() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.DownloadForOffline, null, tint = LiveFinCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Offline Downloads (${session.downloads.size})", color = Color.White)
                }

                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://discord.gg/xGdey3dxQN")))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Join LiveFin Discord", color = LiveFinCyan)
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                Text("Connection Info", color = LiveFinCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                DiagnosticRow("User", session.username)
                DiagnosticRow("Device", appState.storage.deviceName)
                DiagnosticRow("Server", session.serverName.ifBlank { "—" })
                DiagnosticRow("Version", session.serverVersion.ifBlank { "—" })
                DiagnosticRow("URL", session.serverUrl.ifBlank { "—" })
                Text(
                    "LiveFin is an independent Jellyfin client and is not affiliated with the Jellyfin Project.",
                    color = Color.White.copy(alpha = 0.5f),
                    fontSize = 11.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onDismiss(); appState.logout() }) {
                Text("Logout", color = LiveFinRed, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = Color.White) }
        }
    )
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            color = Color.White,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
