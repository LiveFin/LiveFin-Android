package com.livefin.android.data.state

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.work.*
import coil.ImageLoader
import com.livefin.android.BuildConfig
import com.livefin.android.R
import com.livefin.android.data.api.JellyfinApiClient
import com.livefin.android.data.api.JellyfinHttpException
import com.livefin.android.data.api.JellyfinUrlUtils
import com.livefin.android.data.demo.DemoData
import com.livefin.android.data.model.*
import com.livefin.android.data.storage.SecureStorage
import com.livefin.android.data.storage.StoredCredentials
import com.livefin.android.data.worker.EpgRefreshWorker
import com.livefin.android.data.worker.LiveFinNotifications
import com.livefin.android.data.worker.ProgramReminderWorker
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class AlternateAppIcon(
    val key: String,
    val title: String,
    val aliasClassName: String,
    val previewDrawableRes: Int
) {
    DEFAULT("default", "Default", "com.livefin.android.MainActivity", R.mipmap.ic_launcher_default),
    AURA("aura", "Aura", "com.livefin.android.LauncherAura", R.mipmap.ic_launcher_aura),
    BROKEN("broken", "Broken", "com.livefin.android.LauncherBroken", R.mipmap.ic_launcher_broken),
    BURPLE("burple", "Burple", "com.livefin.android.LauncherBurple", R.mipmap.ic_launcher_burple),
    JELLY("jelly", "Jelly", "com.livefin.android.LauncherJelly", R.mipmap.ic_launcher_jelly),
    NOIR("noir", "Noir", "com.livefin.android.LauncherNoir", R.mipmap.ic_launcher_noir),
    REAL("real", "Real", "com.livefin.android.LauncherReal", R.mipmap.ic_launcher_real),
    ROJO("rojo", "Rojo", "com.livefin.android.LauncherRojo", R.mipmap.ic_launcher_rojo),
    SLIME("slime", "Slime", "com.livefin.android.LauncherSlime", R.mipmap.ic_launcher_slime),
    YOLO("yolo", "Yolo", "com.livefin.android.LauncherYolo", R.mipmap.ic_launcher_yolo);

    companion object {
        fun fromKey(key: String): AlternateAppIcon = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

data class AppSessionUiState(
    val isInitialized: Boolean = false,
    val isLoggedIn: Boolean = false,
    val isDemoMode: Boolean = false,
    val isOffline: Boolean = false,
    val serverUrl: String = "",
    val serverName: String = "",
    val serverVersion: String = "",
    val userId: String = "",
    val username: String = "",
    val userPrimaryImageTag: String? = null,
    val canManageRecordings: Boolean = true,
    val hasDvrAccess: Boolean = true,
    val loginError: String? = null,
    val isAuthenticating: Boolean = false,
    val streamingQuality: StreamingQuality = StreamingQuality.P1080,
    val downloadQuality: DownloadQuality = DownloadQuality.P1080,
    val alternativeServerUrl: String = "",
    val isOnTheGoMode: Boolean = false,
    val activeAppIcon: AlternateAppIcon = AlternateAppIcon.DEFAULT,
    val recentServers: List<String> = emptyList(),
    val channels: List<LiveTvChannelDto> = emptyList(),
    val currentPrograms: List<BaseItemDto> = emptyList(),
    val resumeItems: List<BaseItemDto> = emptyList(),
    val nextUpItems: List<BaseItemDto> = emptyList(),
    val recentlyAdded: List<BaseItemDto> = emptyList(),
    val userViews: List<BaseItemDto> = emptyList(),
    val timers: List<JFTimer> = emptyList(),
    val seriesTimers: List<JFSeriesTimer> = emptyList(),
    val recordings: List<BaseItemDto> = emptyList(),
    val downloads: List<DownloadedMediaItem> = emptyList(),
    val activeDownloads: Map<String, ActiveDownload> = emptyMap(),
    val reminders: List<ScheduledReminderRecord> = emptyList(),
    val isRefreshingHome: Boolean = false,
    val isRefreshingDvr: Boolean = false
)

/**
 * Central application state mirroring LiveFin iOS AppState.swift:
 * handles Jellyfin auth, Demo Mode, On-The-Go automatic failover,
 * Live TV channels/EPG disk cache, DVR timers/recordings, offline downloads,
 * reminders, and Coil authenticated image loading.
 */
class AppState(val context: Context) {
    val storage = SecureStorage(context)
    val api = JellyfinApiClient(
        deviceId = storage.deviceId,
        deviceName = storage.deviceName,
        clientVersion = BuildConfig.VERSION_NAME
    )

    val imageLoader: ImageLoader = ImageLoader.Builder(context)
        .okHttpClient { api.okHttpClient }
        .crossfade(true)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var reachabilityJob: Job? = null
    private var lastHomeRefreshMs: Long = 0L

    private val _uiState = MutableStateFlow(
        AppSessionUiState(
            streamingQuality = storage.streamingQuality,
            downloadQuality = storage.downloadQuality,
            alternativeServerUrl = storage.alternativeServerUrl,
            activeAppIcon = AlternateAppIcon.fromKey(storage.activeAppIconKey),
            recentServers = storage.getRecentServers(),
            downloads = storage.loadDownloads(),
            reminders = storage.loadReminders()
        )
    )
    val uiState: StateFlow<AppSessionUiState> = _uiState.asStateFlow()

    @Volatile var demoLibraryClient: JellyfinApiClient? = null
        private set

    init {
        LiveFinNotifications.ensureChannels(context)
        restoreLogin()
        startServerReachabilityMonitor()
        scheduleBackgroundEpgRefresh()
    }

    fun runCleanup(block: suspend () -> Unit) {
        scope.launch(Dispatchers.IO) { block() }
    }

    private fun restoreLogin() {
        val creds = storage.loadCredentials()
        if (creds == null) {
            _uiState.update { it.copy(isInitialized = true, isLoggedIn = false) }
            return
        }
        api.configure(creds.serverUrl, creds.accessToken, creds.userId)
        _uiState.update {
            it.copy(
                isInitialized = true,
                isLoggedIn = true,
                isDemoMode = false,
                serverUrl = creds.serverUrl,
                username = creds.username,
                userId = creds.userId,
                channels = loadCachedChannels()
            )
        }
        scope.launch {
            bootstrapSessionData()
        }
    }

    suspend fun login(rawServer: String, username: String, password: String): Boolean {
        _uiState.update { it.copy(isAuthenticating = true, loginError = null) }

        if (rawServer.trim().equals("demo", ignoreCase = true) ||
            (username.equals("appledemo", ignoreCase = true) && password == "review")
        ) {
            activateDemoMode()
            return true
        }

        val normalized = JellyfinUrlUtils.normalizeServerUrl(rawServer)
        if (!JellyfinUrlUtils.isValidHttpUrl(normalized)) {
            _uiState.update { it.copy(isAuthenticating = false, loginError = "Invalid server URL.") }
            return false
        }

        val result = api.authenticateByName(normalized, username, password)
        return result.fold(
            onSuccess = { resp ->
                completeLogin(
                    server = normalized,
                    userId = resp.user.id,
                    username = resp.user.name.ifBlank { username },
                    accessToken = resp.accessToken
                )
                true
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        isAuthenticating = false,
                        loginError = err.message ?: "Authentication failed"
                    )
                }
                false
            }
        )
    }

    fun completeLogin(server: String, userId: String, username: String, accessToken: String) {
        val normalized = JellyfinUrlUtils.normalizeServerUrl(server)
        api.configure(normalized, accessToken, userId)
        storage.saveCredentials(StoredCredentials(normalized, username, accessToken, userId))
        storage.addRecentServer(normalized)
        _uiState.update {
            it.copy(
                isInitialized = true,
                isLoggedIn = true,
                isDemoMode = false,
                isAuthenticating = false,
                isOnTheGoMode = false,
                isOffline = false,
                loginError = null,
                serverUrl = normalized,
                userId = userId,
                username = username,
                recentServers = storage.getRecentServers()
            )
        }
        scope.launch { bootstrapSessionData() }
    }

    fun activateDemoMode() {
        api.clearSession()
        val demoChannels = DemoData.demoChannelsWithCurrentPrograms()
        val demoPrograms = DemoData.buildDemoPrograms(0)
        _uiState.update {
            it.copy(
                isInitialized = true,
                isLoggedIn = true,
                isDemoMode = true,
                isAuthenticating = false,
                isOffline = false,
                loginError = null,
                serverUrl = DemoData.DEMO_SERVER_URL,
                serverName = "LiveFin Demo",
                serverVersion = "Demo",
                userId = "demo",
                username = "Demo Reviewer",
                canManageRecordings = true,
                channels = demoChannels,
                currentPrograms = demoPrograms
            )
        }
        scope.launch {
            val client = DemoData.createAuthenticatedDemoLibraryClient()
            demoLibraryClient = client
            if (client != null) {
                val views = client.getUserViews().getOrDefault(emptyList())
                _uiState.update { it.copy(userViews = views) }
            }
        }
    }

    fun logout() {
        api.clearSession()
        storage.clearCredentials()
        demoLibraryClient = null
        lastHomeRefreshMs = 0L
        _uiState.update {
            it.copy(
                isLoggedIn = false,
                isDemoMode = false,
                isOffline = false,
                isOnTheGoMode = false,
                serverUrl = "",
                serverName = "",
                serverVersion = "",
                userId = "",
                username = "",
                userPrimaryImageTag = null,
                channels = emptyList(),
                currentPrograms = emptyList(),
                resumeItems = emptyList(),
                nextUpItems = emptyList(),
                recentlyAdded = emptyList(),
                userViews = emptyList(),
                timers = emptyList(),
                seriesTimers = emptyList(),
                recordings = emptyList()
            )
        }
    }

    fun clearLoginError() {
        _uiState.update { it.copy(loginError = null) }
    }

    fun addRecentServer(url: String) {
        storage.addRecentServer(url)
        _uiState.update { it.copy(recentServers = storage.getRecentServers()) }
    }

    fun removeRecentServer(url: String) {
        storage.removeRecentServer(url)
        _uiState.update { it.copy(recentServers = storage.getRecentServers()) }
    }

    fun setStreamingQuality(quality: StreamingQuality) {
        storage.streamingQuality = quality
        _uiState.update { it.copy(streamingQuality = quality) }
    }

    fun setDownloadQuality(quality: DownloadQuality) {
        storage.downloadQuality = quality
        _uiState.update { it.copy(downloadQuality = quality) }
    }

    fun setAlternativeServerUrl(url: String) {
        val normalized = if (url.isBlank()) "" else JellyfinUrlUtils.normalizeServerUrl(url)
        storage.alternativeServerUrl = normalized
        _uiState.update { it.copy(alternativeServerUrl = normalized) }
    }

    fun setOnTheGoMode(enabled: Boolean) {
        val target = if (enabled) {
            val alt = storage.alternativeServerUrl.trim()
            if (!JellyfinUrlUtils.isValidHttpUrl(alt)) return
            alt
        } else {
            val primary = storage.loadPrimaryServerUrl() ?: return
            if (!JellyfinUrlUtils.isValidHttpUrl(primary)) return
            primary
        }

        val current = _uiState.value
        if (!current.isLoggedIn || current.isDemoMode) return

        api.configure(target, api.accessToken, current.userId)
        _uiState.update { it.copy(serverUrl = target, isOnTheGoMode = enabled, isOffline = false) }
        scope.launch {
            bootstrapSessionData()
        }
    }

    private fun startServerReachabilityMonitor() {
        reachabilityJob?.cancel()
        reachabilityJob = scope.launch {
            while (isActive) {
                delay(10_000L)
                val state = _uiState.value
                if (!state.isLoggedIn || state.isDemoMode || state.isOnTheGoMode) continue
                val alt = state.alternativeServerUrl.trim()
                if (alt.isBlank() || !JellyfinUrlUtils.isValidHttpUrl(alt)) continue
                val online = api.pingServer(state.serverUrl)
                if (!online) {
                    setOnTheGoMode(true)
                }
            }
        }
    }

    private suspend fun bootstrapSessionData() = coroutineScope {
        val online = api.pingServer()
        if (!online) {
            val alt = storage.alternativeServerUrl.trim()
            if (!_uiState.value.isOnTheGoMode && JellyfinUrlUtils.isValidHttpUrl(alt)) {
                if (api.pingServer(alt)) {
                    setOnTheGoMode(true)
                    return@coroutineScope
                }
            }
            _uiState.update { it.copy(isOffline = true) }
            return@coroutineScope
        }
        _uiState.update { it.copy(isOffline = false) }
        launch { api.reportFullCapabilities() }
        launch {
            api.getSystemInfoPublic().onSuccess { info ->
                _uiState.update {
                    it.copy(
                        serverName = info.serverName.orEmpty(),
                        serverVersion = info.version.orEmpty()
                    )
                }
            }
        }
        launch {
            api.getCurrentUser().onSuccess { user ->
                _uiState.update {
                    it.copy(
                        userPrimaryImageTag = user.primaryImageTag,
                        canManageRecordings = user.policy?.enableLiveTvManagement ?: true
                    )
                }
            }
        }
        launch { syncOfflinePlaystates() }
        refreshHomeData(force = true)
        refreshDvrData(force = true)
    }

    fun refreshHomeData(force: Boolean = false) {
        val state = _uiState.value
        if (!state.isLoggedIn) return
        if (state.isDemoMode) {
            _uiState.update {
                it.copy(
                    channels = DemoData.demoChannelsWithCurrentPrograms(),
                    currentPrograms = DemoData.buildDemoPrograms(0)
                )
            }
            return
        }
        val now = System.currentTimeMillis()
        if (!force && (now - lastHomeRefreshMs) < 60_000L && state.channels.isNotEmpty()) return
        lastHomeRefreshMs = now

        scope.launch {
            _uiState.update { it.copy(isRefreshingHome = true) }
            coroutineScope {
                val channelsJob = async { api.getLiveTvChannels() }
                val nowInstant = Instant.now()
                val programsJob = async {
                    api.getLiveTvPrograms(
                        minEndDate = nowInstant,
                        maxStartDate = nowInstant.plus(6, ChronoUnit.HOURS),
                        limit = 1500
                    )
                }
                val viewsJob = async { api.getUserViews() }
                val resumeJob = async { api.getResumeItems() }
                val nextUpJob = async { api.getNextUpItems() }
                val recentJob = async { api.getRecentlyAdded() }

                val channelsResult = channelsJob.await()
                val programsResult = programsJob.await()
                val viewsResult = viewsJob.await()
                val resumeResult = resumeJob.await()
                val nextUpResult = nextUpJob.await()
                val recentResult = recentJob.await()

                val allFailed = channelsResult.isFailure && viewsResult.isFailure && programsResult.isFailure
                val channels = channelsResult.getOrNull()?.also { saveCachedChannels(it) }
                    ?: _uiState.value.channels
                val programs = programsResult.getOrNull() ?: _uiState.value.currentPrograms

                // Enrich channels with currently airing program if server didn't attach it
                val airingByChannel = programs
                    .filter { it.isCurrentlyAiring && !it.channelId.isNullOrBlank() }
                    .associateBy { it.channelId!! }
                val enrichedChannels = channels.map { ch ->
                    if (ch.currentProgram != null) ch
                    else ch.copy(currentProgram = airingByChannel[ch.id])
                }

                _uiState.update {
                    it.copy(
                        isRefreshingHome = false,
                        isOffline = allFailed,
                        channels = enrichedChannels,
                        currentPrograms = programs,
                        userViews = viewsResult.getOrDefault(it.userViews),
                        resumeItems = resumeResult.getOrDefault(it.resumeItems),
                        nextUpItems = nextUpResult.getOrDefault(it.nextUpItems),
                        recentlyAdded = recentResult.getOrDefault(it.recentlyAdded)
                    )
                }
            }
        }
    }

    fun refreshDvrData(force: Boolean = false) {
        val state = _uiState.value
        if (!state.isLoggedIn || state.isDemoMode) return
        scope.launch {
            _uiState.update { it.copy(isRefreshingDvr = true) }
            coroutineScope {
                val timersRes = async { api.getTimers(forceRefresh = force) }.await()
                val seriesRes = async { api.getSeriesTimers(forceRefresh = force) }.await()
                val recRes = async { api.getRecordings() }.await()

                val forbidden = listOf(timersRes, seriesRes, recRes).any { res ->
                    val ex = res.exceptionOrNull() as? JellyfinHttpException
                    ex?.statusCode == 401 || ex?.statusCode == 403
                }

                _uiState.update {
                    it.copy(
                        isRefreshingDvr = false,
                        hasDvrAccess = !forbidden,
                        timers = timersRes.getOrDefault(it.timers),
                        seriesTimers = seriesRes.getOrDefault(it.seriesTimers),
                        recordings = recRes.getOrDefault(it.recordings)
                    )
                }
            }
        }
    }

    suspend fun toggleFavoriteChannel(channel: LiveTvChannelDto): Boolean {
        val newFav = !channel.isFavorite
        if (_uiState.value.isDemoMode) {
            _uiState.update { s ->
                val updated = s.channels.map { ch ->
                    if (ch.id == channel.id) {
                        ch.copy(userData = (ch.userData ?: UserItemDataDto()).copy(isFavorite = newFav))
                    } else ch
                }.sortedWith(
                    compareByDescending<LiveTvChannelDto> { it.isFavorite }
                        .thenBy { it.naturalNumberKey }
                        .thenBy { it.name.lowercase() }
                )
                s.copy(channels = updated)
            }
            return true
        }
        return api.toggleChannelFavorite(channel.id, newFav).fold(
            onSuccess = {
                _uiState.update { s ->
                    val updated = s.channels.map { ch ->
                        if (ch.id == channel.id) {
                            ch.copy(userData = (ch.userData ?: UserItemDataDto()).copy(isFavorite = newFav))
                        } else ch
                    }.sortedWith(
                        compareByDescending<LiveTvChannelDto> { it.isFavorite }
                            .thenBy { it.naturalNumberKey }
                            .thenBy { it.name.lowercase() }
                    )
                    s.copy(channels = updated)
                }
                true
            },
            onFailure = { false }
        )
    }

    suspend fun scheduleRecording(program: BaseItemDto, config: RecordingConfiguration): Result<Unit> {
        if (_uiState.value.isDemoMode) return Result.success(Unit)
        return api.scheduleRecording(program.effectiveId, config).map { timerId ->
            if (config.notifyOnFinish && !config.isSeriesTimer) {
                val endEpoch = program.endInstant?.plusSeconds(config.postPaddingSeconds.toLong())
                    ?.toEpochMilli()
                if (endEpoch != null && endEpoch > System.currentTimeMillis()) {
                    scheduleRecordingFinishNotification(program, endEpoch)
                }
            }
            refreshDvrData(force = true)
            Unit
        }
    }

    suspend fun cancelTimer(timerId: String): Result<Unit> {
        _uiState.update { it.copy(timers = it.timers.filterNot { t -> t.id == timerId }) }
        return api.cancelTimer(timerId).also { refreshDvrData(force = true) }
    }

    suspend fun cancelSeriesTimer(seriesTimerId: String): Result<Unit> {
        _uiState.update { it.copy(seriesTimers = it.seriesTimers.filterNot { t -> t.id == seriesTimerId }) }
        return api.cancelSeriesTimer(seriesTimerId).also { refreshDvrData(force = true) }
    }

    suspend fun deleteRecording(recordingId: String): Result<Unit> {
        _uiState.update { it.copy(recordings = it.recordings.filterNot { r -> r.effectiveId == recordingId }) }
        return api.deleteRecording(recordingId)
    }

    // ==================== Program Reminders (WorkManager) ====================

    fun scheduleProgramReminder(program: BaseItemDto, config: NotificationConfiguration) {
        scope.launch {
            val targets = if (config.notifySeries && program.isLikelySeries) {
                val upcoming = api.searchUpcomingPrograms(
                    searchTerm = program.seriesName ?: program.displayTitle,
                    seriesId = program.seriesId,
                    daysAhead = 14
                ).filter { !config.notifyNewEpisodesOnly || it.isNewEpisode }
                    .take(15)
                if (upcoming.isEmpty()) listOf(program) else upcoming
            } else {
                listOf(program)
            }

            val workManager = WorkManager.getInstance(context)
            val createdIds = mutableListOf<String>()
            val nowMs = System.currentTimeMillis()
            val repeatSteps = listOf(3600, 1800, 900, 300, 0)

            targets.forEach { airing ->
                val startMs = airing.startInstant?.toEpochMilli() ?: return@forEach
                val offsets = if (config.repeatNotification && config.bufferSeconds > 0) {
                    listOf(config.bufferSeconds) + repeatSteps.filter { it < config.bufferSeconds }
                } else {
                    listOf(config.bufferSeconds)
                }
                offsets.distinct().forEach { offsetSec ->
                    val triggerMs = startMs - offsetSec * 1000L
                    val delayMs = triggerMs - nowMs
                    if (delayMs > 0L) {
                        val channelLabel = airing.channelName?.let { " on $it" }.orEmpty()
                        val body = if (offsetSec == 0) {
                            "${airing.displayTitle} is starting now$channelLabel!"
                        } else {
                            "${airing.displayTitle} starts in ${offsetSec / 60} min$channelLabel."
                        }
                        val req = OneTimeWorkRequestBuilder<ProgramReminderWorker>()
                            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                            .setInputData(
                                workDataOf(
                                    ProgramReminderWorker.KEY_TITLE to airing.displayTitle,
                                    ProgramReminderWorker.KEY_BODY to body,
                                    ProgramReminderWorker.KEY_PROGRAM_ID to airing.effectiveId,
                                    ProgramReminderWorker.KEY_CHANNEL_ID to airing.channelId,
                                    ProgramReminderWorker.KEY_AUTO_PLAY to (offsetSec == 0),
                                    ProgramReminderWorker.KEY_NOTIF_CHANNEL to LiveFinNotifications.CHANNEL_REMINDERS
                                )
                            )
                            .build()
                        workManager.enqueue(req)
                        createdIds.add(req.id.toString())
                    }
                }
            }

            if (createdIds.isNotEmpty()) {
                val record = ScheduledReminderRecord(
                    key = program.effectiveId,
                    programId = program.effectiveId,
                    programName = program.displayTitle,
                    channelName = program.channelName,
                    startEpochMillis = program.startInstant?.toEpochMilli() ?: nowMs,
                    bufferSeconds = config.bufferSeconds,
                    isSeries = config.notifySeries,
                    workIds = createdIds
                )
                val updated = _uiState.value.reminders.filterNot { it.key == record.key } + record
                storage.saveReminders(updated)
                _uiState.update { it.copy(reminders = updated) }
            }
        }
    }

    fun cancelProgramReminder(programId: String) {
        val existing = _uiState.value.reminders.firstOrNull { it.key == programId || it.programId == programId }
            ?: return
        val wm = WorkManager.getInstance(context)
        existing.workIds.forEach { id ->
            runCatching { wm.cancelWorkById(UUID.fromString(id)) }
        }
        val updated = _uiState.value.reminders.filterNot { it.key == existing.key }
        storage.saveReminders(updated)
        _uiState.update { it.copy(reminders = updated) }
    }

    private fun scheduleRecordingFinishNotification(program: BaseItemDto, finishEpochMs: Long) {
        val delayMs = finishEpochMs - System.currentTimeMillis()
        if (delayMs <= 0L) return
        val req = OneTimeWorkRequestBuilder<ProgramReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(
                workDataOf(
                    ProgramReminderWorker.KEY_TITLE to "Recording Finished",
                    ProgramReminderWorker.KEY_BODY to "${program.displayTitle} is ready in your DVR.",
                    ProgramReminderWorker.KEY_PROGRAM_ID to program.effectiveId,
                    ProgramReminderWorker.KEY_NOTIF_CHANNEL to LiveFinNotifications.CHANNEL_DVR
                )
            )
            .build()
        WorkManager.getInstance(context).enqueue(req)
    }

    // ==================== Offline Downloads ====================

    fun startDownload(item: BaseItemDto) {
        val itemId = item.effectiveId
        if (itemId.isBlank() || _uiState.value.activeDownloads.containsKey(itemId)) return
        if (_uiState.value.downloads.any { it.itemId == itemId }) return

        val quality = _uiState.value.downloadQuality
        val url = api.buildDownloadUrl(itemId, quality)
        val outFile = File(storage.downloadsDirectory(), "${itemId}.mp4")

        _uiState.update {
            it.copy(activeDownloads = it.activeDownloads + (itemId to ActiveDownload(itemId, item.displayTitle)))
        }

        scope.launch(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url(url).get().build()
                api.okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw JellyfinHttpException(resp.code, "Download failed")
                    val body = resp.body ?: error("Empty download body")
                    val total = body.contentLength()
                    var downloaded = 0L
                    var lastEmit = 0L
                    body.byteStream().use { input ->
                        FileOutputStream(outFile).use { output ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buf)
                                if (read == -1) break
                                output.write(buf, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmit > 250L) {
                                    lastEmit = now
                                    val prog = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                                    _uiState.update { s ->
                                        s.copy(
                                            activeDownloads = s.activeDownloads + (
                                                itemId to ActiveDownload(itemId, item.displayTitle, prog, downloaded, total)
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }
                    val record = DownloadedMediaItem(
                        itemId = itemId,
                        title = item.displayTitle,
                        subtitle = item.displaySubtitle,
                        seriesId = item.seriesId,
                        seriesName = item.seriesName,
                        seasonNumber = item.parentIndexNumber,
                        episodeNumber = item.indexNumber,
                        overview = item.overview,
                        filePath = outFile.absolutePath,
                        fileSizeBytes = outFile.length(),
                        runTimeTicks = item.runTimeTicks,
                        playbackPositionTicks = item.userData?.playbackPositionTicks ?: 0L
                    )
                    val updated = _uiState.value.downloads.filterNot { it.itemId == itemId } + record
                    storage.saveDownloads(updated)
                    _uiState.update { s ->
                        s.copy(
                            downloads = updated,
                            activeDownloads = s.activeDownloads - itemId
                        )
                    }
                }
            }.onFailure { err ->
                outFile.delete()
                _uiState.update { s ->
                    s.copy(activeDownloads = s.activeDownloads - itemId)
                }
            }
        }
    }

    fun deleteDownload(itemId: String) {
        val target = _uiState.value.downloads.firstOrNull { it.itemId == itemId } ?: return
        runCatching { File(target.filePath).delete() }
        val updated = _uiState.value.downloads.filterNot { it.itemId == itemId }
        storage.saveDownloads(updated)
        _uiState.update { it.copy(downloads = updated) }
    }

    fun updateOfflinePlaystate(itemId: String, positionTicks: Long, isPlayed: Boolean) {
        val updated = _uiState.value.downloads.map { item ->
            if (item.itemId == itemId) {
                item.copy(
                    playbackPositionTicks = positionTicks,
                    isPlayed = isPlayed,
                    needsServerSync = true
                )
            } else item
        }
        storage.saveDownloads(updated)
        _uiState.update { it.copy(downloads = updated) }
    }

    private suspend fun syncOfflinePlaystates() {
        val pending = _uiState.value.downloads.filter { it.needsServerSync }
        if (pending.isEmpty()) return
        for (item in pending) {
            if (item.isPlayed) {
                api.markItemPlayed(item.itemId)
            } else {
                api.reportPlaybackStopped(item.itemId, item.playbackPositionTicks, "DirectPlay")
            }
        }
        val cleared = _uiState.value.downloads.map { it.copy(needsServerSync = false) }
        storage.saveDownloads(cleared)
        _uiState.update { it.copy(downloads = cleared) }
    }

    // ==================== Alternate App Icons ====================

    fun switchAppIcon(icon: AlternateAppIcon) {
        val pm = context.packageManager
        AlternateAppIcon.entries.forEach { entry ->
            val state = if (entry == icon) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            // Keep MainActivity always enabled for TV Leanback + intents if choosing an alias,
            // only toggle aliases cleanly unless default.
            if (entry != AlternateAppIcon.DEFAULT) {
                runCatching {
                    pm.setComponentEnabledSetting(
                        ComponentName(context.packageName, entry.aliasClassName),
                        state,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
        }
        storage.activeAppIconKey = icon.key
        _uiState.update { it.copy(activeAppIcon = icon) }
    }

    // ==================== Disk Caching ====================

    private fun saveCachedChannels(channels: List<LiveTvChannelDto>) {
        runCatching {
            val file = File(storage.guideCacheDirectory(), "cachedChannels.json")
            file.writeText(api.json.encodeToString(channels))
        }
    }

    private fun loadCachedChannels(): List<LiveTvChannelDto> {
        val file = File(storage.guideCacheDirectory(), "cachedChannels.json")
        if (!file.exists()) return emptyList()
        return runCatching { api.json.decodeFromString<List<LiveTvChannelDto>>(file.readText()) }
            .getOrDefault(emptyList())
    }

    fun loadCachedEpgForDay(dayOffset: Int): List<BaseItemDto> {
        val date = LocalDate.now(ZoneId.systemDefault()).plusDays(dayOffset.toLong())
        val file = File(storage.guideCacheDirectory(), "epg_day_${DateTimeFormatter.ISO_LOCAL_DATE.format(date)}.json")
        if (!file.exists()) return emptyList()
        if (System.currentTimeMillis() - file.lastModified() > 30 * 60_000L) return emptyList()
        return runCatching { api.json.decodeFromString<List<BaseItemDto>>(file.readText()) }
            .getOrDefault(emptyList())
    }

    fun saveCachedEpgForDay(dayOffset: Int, programs: List<BaseItemDto>) {
        val date = LocalDate.now(ZoneId.systemDefault()).plusDays(dayOffset.toLong())
        val file = File(storage.guideCacheDirectory(), "epg_day_${DateTimeFormatter.ISO_LOCAL_DATE.format(date)}.json")
        runCatching { file.writeText(api.json.encodeToString(programs)) }
    }

    private fun scheduleBackgroundEpgRefresh() {
        val request = PeriodicWorkRequestBuilder<EpgRefreshWorker>(30, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "com.livefin.android.epgrefresh",
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}
