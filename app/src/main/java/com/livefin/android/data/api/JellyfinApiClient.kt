package com.livefin.android.data.api

import android.os.Build
import com.livefin.android.BuildConfig
import com.livefin.android.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.TimeUnit

class JellyfinHttpException(val statusCode: Int, val body: String) :
    IOException("HTTP $statusCode: ${body.take(200)}")

/**
 * Complete Jellyfin v12 HTTP API client implementing LiveFin's authentication,
 * Live TV 3-stage stream resolution, VOD playback info, EPG, DVR timers/recordings,
 * Library browsing, MediaSegments/IntroSkipper, and Playback reporting.
 */
class JellyfinApiClient(
    private val deviceId: String,
    private val deviceName: String,
    private val clientVersion: String = BuildConfig.VERSION_NAME
) {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        coerceInputValues = true
    }

    private val mediaTypeJson = "application/json; charset=utf-8".toMediaType()

    @Volatile var serverUrl: String = ""
    @Volatile var accessToken: String = ""
    @Volatile var userId: String = ""

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val orig = chain.request()
            val builder = orig.newBuilder()
                .header("User-Agent", userAgent())
            // Strip legacy Emby headers and inject Jellyfin v12 Authorization header
            builder.removeHeader("X-Emby-Token")
            builder.removeHeader("X-Emby-Authorization")
            if (orig.header("Authorization") == null && accessToken.isNotBlank()) {
                val urlStr = orig.url.toString()
                if (serverUrl.isNotBlank() && urlStr.startsWith(serverUrl, ignoreCase = true)) {
                    builder.header("Authorization", authorizationHeader(includeToken = true))
                }
            }
            chain.proceed(builder.build())
        }
        .build()

    // 30-second timer cache matching JellyfinTimerCache actor in iOS
    private val timerCacheMutex = Mutex()
    private var cachedTimers: List<JFTimer>? = null
    private var timersFetchedAtMs: Long = 0L
    private var cachedSeriesTimers: List<JFSeriesTimer>? = null
    private var seriesTimersFetchedAtMs: Long = 0L

    fun userAgent(): String =
        "LiveFin/$clientVersion (Android ${Build.VERSION.RELEASE}; ${Build.MODEL})"

    fun authorizationHeader(includeToken: Boolean = true): String =
        JellyfinUrlUtils.buildAuthorizationHeader(
            client = "LiveFin",
            device = deviceName,
            deviceId = deviceId,
            version = clientVersion,
            token = if (includeToken) accessToken else null
        )

    fun configure(server: String, token: String, uid: String) {
        serverUrl = server.trimEnd('/')
        accessToken = token
        userId = uid
    }

    fun clearSession() {
        serverUrl = ""
        accessToken = ""
        userId = ""
        invalidateTimerCache()
    }

    fun invalidateTimerCache() {
        cachedTimers = null
        cachedSeriesTimers = null
        timersFetchedAtMs = 0L
        seriesTimersFetchedAtMs = 0L
    }

    // ==================== Image URL Helpers ====================

    fun channelLogoUrl(channelId: String, maxWidth: Int = 240, baseOverride: String? = null): String {
        val base = (baseOverride ?: serverUrl).trimEnd('/')
        return "$base/Items/$channelId/Images/Primary?maxWidth=$maxWidth&quality=90"
    }

    fun itemImageUrl(
        itemId: String,
        imageType: String = "Primary",
        tag: String? = null,
        maxWidth: Int = 600,
        baseOverride: String? = null
    ): String {
        val base = (baseOverride ?: serverUrl).trimEnd('/')
        val tagParam = if (!tag.isNullOrBlank()) "&tag=${urlEncode(tag)}" else ""
        return "$base/Items/$itemId/Images/$imageType?maxWidth=$maxWidth&quality=85$tagParam"
    }

    fun userAvatarUrl(uid: String, tag: String? = null, baseOverride: String? = null): String {
        val base = (baseOverride ?: serverUrl).trimEnd('/')
        val tagParam = if (!tag.isNullOrBlank()) "&tag=${urlEncode(tag)}" else ""
        return "$base/Users/$uid/Images/Primary?quality=80$tagParam"
    }

    // ==================== Auth & System ====================

    suspend fun getPublicUsers(targetServer: String): Result<List<PublicUser>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = targetServer.trimEnd('/')
            val req = Request.Builder()
                .url("$base/Users/Public")
                .get()
                .build()
            val body = executeWithTimeout(req, 10)
            json.decodeFromString<List<PublicUser>>(body)
        }
    }

    suspend fun authenticateByName(
        targetServer: String,
        username: String,
        password: String
    ): Result<LoginResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val base = targetServer.trimEnd('/')
            val payload = json.encodeToString(LoginRequest(username, password))
            val req = Request.Builder()
                .url("$base/Users/AuthenticateByName")
                .header("Authorization", authorizationHeader(includeToken = false))
                .post(payload.toRequestBody(mediaTypeJson))
                .build()
            val body = execute(req)
            json.decodeFromString<LoginResponse>(body)
        }
    }

    suspend fun initiateQuickConnect(targetServer: String): Result<QuickConnectResult> = withContext(Dispatchers.IO) {
        runCatching {
            val base = targetServer.trimEnd('/')
            val req = Request.Builder()
                .url("$base/QuickConnect/Initiate")
                .header("Authorization", authorizationHeader(includeToken = false))
                .post(ByteArray(0).toRequestBody(null))
                .build()
            val body = execute(req)
            json.decodeFromString<QuickConnectResult>(body)
        }
    }

    suspend fun pollQuickConnect(targetServer: String, secret: String): Result<QuickConnectResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = targetServer.trimEnd('/')
                val req = Request.Builder()
                    .url("$base/QuickConnect/Connect?secret=${urlEncode(secret)}")
                    .get()
                    .build()
                val body = execute(req)
                json.decodeFromString<QuickConnectResult>(body)
            }
        }

    suspend fun authenticateWithQuickConnect(
        targetServer: String,
        secret: String
    ): Result<LoginResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val base = targetServer.trimEnd('/')
            val payload = json.encodeToString(QuickConnectAuthRequest(secret))
            val req = Request.Builder()
                .url("$base/Users/AuthenticateWithQuickConnect")
                .header("Authorization", authorizationHeader(includeToken = false))
                .post(payload.toRequestBody(mediaTypeJson))
                .build()
            val body = execute(req)
            json.decodeFromString<LoginResponse>(body)
        }
    }

    suspend fun getSystemInfoPublic(targetServer: String = serverUrl): Result<SystemInfoPublic> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = targetServer.trimEnd('/')
                val req = Request.Builder().url("$base/System/Info/Public").get().build()
                json.decodeFromString<SystemInfoPublic>(executeWithTimeout(req, 5))
            }
        }

    suspend fun pingServer(targetServer: String = serverUrl): Boolean = withContext(Dispatchers.IO) {
        if (targetServer.isBlank()) return@withContext false
        val base = targetServer.trimEnd('/')
        val req = Request.Builder()
            .url("$base/System/Ping")
            .apply {
                if (accessToken.isNotBlank()) header("Authorization", authorizationHeader(true))
            }
            .get()
            .build()
        runCatching {
            val shortClient = okHttpClient.newBuilder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.SECONDS)
                .build()
            shortClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun getCurrentUser(): Result<UserDto> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$serverUrl/Users/$userId").get().build()
            json.decodeFromString<UserDto>(execute(req))
        }
    }

    suspend fun reportFullCapabilities() = withContext(Dispatchers.IO) {
        if (serverUrl.isBlank() || accessToken.isBlank()) return@withContext
        runCatching {
            val payload = buildJsonObject {
                putJsonArray("PlayableMediaTypes") { add("Video") }
                putJsonArray("SupportedCommands") {
                    listOf(
                        "PlayState", "Play", "Pause", "Unpause", "Stop",
                        "Seek", "Mute", "Unmute", "SetVolume"
                    ).forEach { add(it) }
                }
                put("SupportsMediaControl", true)
                put("SupportsPersistentIdentifier", true)
            }.toString()
            val req = Request.Builder()
                .url("$serverUrl/Sessions/Capabilities/Full")
                .post(payload.toRequestBody(mediaTypeJson))
                .build()
            execute(req)
        }
    }

    suspend fun toggleChannelFavorite(channelId: String, favorite: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "$serverUrl/Users/$userId/FavoriteItems/$channelId"
                val req = Request.Builder().url(url).apply {
                    if (favorite) post(ByteArray(0).toRequestBody(null)) else delete()
                }.build()
                execute(req)
                Unit
            }
        }

    suspend fun markItemPlayed(itemId: String) = withContext(Dispatchers.IO) {
        if (serverUrl.isBlank() || userId.isBlank()) return@withContext
        runCatching {
            val req = Request.Builder()
                .url("$serverUrl/Users/$userId/PlayedItems/$itemId")
                .post(ByteArray(0).toRequestBody(null))
                .build()
            executeWithTimeout(req, 5)
        }
    }

    // ==================== Live TV & EPG ====================

    suspend fun getLiveTvChannels(): Result<List<LiveTvChannelDto>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$serverUrl/LiveTv/Channels?userId=${urlEncode(userId)}&EnableTotalRecordCount=false&AddCurrentProgram=true&EnableUserData=true"
            val body = execute(Request.Builder().url(url).get().build())
            val parsed = parseChannelsBody(body)
            parsed.sortedWith(
                compareByDescending<LiveTvChannelDto> { it.isFavorite }
                    .thenBy { it.naturalNumberKey }
                    .thenBy { it.name.lowercase() }
            )
        }
    }

    suspend fun getChannel(channelId: String): Result<LiveTvChannelDto> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$serverUrl/LiveTv/Channels/$channelId?userId=${urlEncode(userId)}"
            json.decodeFromString<LiveTvChannelDto>(execute(Request.Builder().url(url).get().build()))
        }
    }

    suspend fun getLiveTvPrograms(
        channelIds: List<String>? = null,
        minEndDate: Instant? = null,
        maxStartDate: Instant? = null,
        minStartDate: Instant? = null,
        maxEndDate: Instant? = null,
        seriesId: String? = null,
        limit: Int = 5000,
        enableImages: Boolean = true,
        fields: String = "Overview,OfficialRating,EpisodeTitle,SeriesName,ParentIndexNumber,IndexNumber,IsRepeat,IsMovie,IsSports,IsNews,IsKids,IsNew,IsPremiere,ImageTags,ChannelId,Genres,TimerId,SeriesTimerId,SeriesId"
    ): Result<List<BaseItemDto>> = withContext(Dispatchers.IO) {
        runCatching {
            val urlBuilder = "$serverUrl/LiveTv/Programs".toHttpUrlOrNull()!!.newBuilder()
            if (userId.isNotBlank()) urlBuilder.addQueryParameter("userId", userId)
            if (!channelIds.isNullOrEmpty()) {
                urlBuilder.addQueryParameter("channelIds", channelIds.joinToString(","))
            }
            minEndDate?.let { urlBuilder.addQueryParameter("minEndDate", DateTimeUtils.formatIsoUtc(it)) }
            maxStartDate?.let { urlBuilder.addQueryParameter("maxStartDate", DateTimeUtils.formatIsoUtc(it)) }
            minStartDate?.let { urlBuilder.addQueryParameter("minStartDate", DateTimeUtils.formatIsoUtc(it)) }
            maxEndDate?.let { urlBuilder.addQueryParameter("maxEndDate", DateTimeUtils.formatIsoUtc(it)) }
            seriesId?.let { urlBuilder.addQueryParameter("SeriesId", it) }
            urlBuilder.addQueryParameter("Limit", limit.toString())
            urlBuilder.addQueryParameter("EnableImages", enableImages.toString())
            urlBuilder.addQueryParameter("EnableUserData", "false")
            urlBuilder.addQueryParameter("Fields", fields)

            val body = execute(Request.Builder().url(urlBuilder.build()).get().build())
            parseItemsBody(body)
        }
    }

    suspend fun fetchCurrentProgram(channelId: String): BaseItemDto? {
        val now = Instant.now()
        val programs = getLiveTvPrograms(
            channelIds = listOf(channelId),
            minEndDate = now,
            maxStartDate = now.plus(1, ChronoUnit.HOURS),
            limit = 20
        ).getOrNull().orEmpty()
        return programs.firstOrNull { it.isCurrentlyAiring }
            ?: programs.filter { (it.startInstant ?: Instant.EPOCH).isAfter(now) }
                .minByOrNull { it.startInstant ?: Instant.MAX }
            ?: programs.firstOrNull()
    }

    suspend fun searchUpcomingPrograms(
        searchTerm: String,
        seriesId: String? = null,
        daysAhead: Long = 14
    ): List<BaseItemDto> = withContext(Dispatchers.IO) {
        val now = Instant.now()
        val max = now.plus(daysAhead, ChronoUnit.DAYS)
        val combined = linkedMapOf<String, BaseItemDto>()

        if (searchTerm.isNotBlank()) {
            runCatching {
                val url = "$serverUrl/Items".toHttpUrlOrNull()!!.newBuilder()
                    .addQueryParameter("userId", userId)
                    .addQueryParameter("IncludeItemTypes", "Program")
                    .addQueryParameter("Recursive", "true")
                    .addQueryParameter("MinStartDate", DateTimeUtils.formatIsoUtc(now))
                    .addQueryParameter("MaxStartDate", DateTimeUtils.formatIsoUtc(max))
                    .addQueryParameter("SearchTerm", searchTerm)
                    .addQueryParameter("Limit", "100")
                    .addQueryParameter(
                        "Fields",
                        "SeriesId,IsNew,IsRepeat,IsPremiere,ChannelId,ChannelName,EpisodeTitle,ParentIndexNumber,IndexNumber,Overview,ImageTags,TimerId,SeriesTimerId"
                    )
                    .build()
                parseItemsBody(execute(Request.Builder().url(url).get().build()))
                    .forEach { combined[it.effectiveId] = it }
            }
        }

        if (!seriesId.isNullOrBlank()) {
            getLiveTvPrograms(
                seriesId = seriesId,
                minStartDate = now,
                maxStartDate = max,
                limit = 100
            ).getOrNull()?.forEach { combined[it.effectiveId] = it }
        }

        combined.values
            .filter { (it.endInstant ?: Instant.MAX).isAfter(now) }
            .sortedBy { it.startInstant ?: Instant.MAX }
    }

    // ==================== Streaming & PlaybackInfo (3-Stage Live TV + VOD) ====================

    fun buildAndroidDeviceProfile(maxBitrate: Int, isLiveTv: Boolean): JsonObject = buildJsonObject {
        put("Name", "LiveFin Android")
        put("MaxStreamingBitrate", maxBitrate)
        put("MaxStaticBitrate", maxBitrate)
        put("MusicStreamingTranscodingBitrate", 384000)

        putJsonArray("DirectPlayProfiles") {
            addJsonObject {
                put("Container", "mp4,m4v,mov,mkv,webm")
                put("Type", "Video")
                put("VideoCodec", "h264,hevc,h265,vp9,av1")
                put("AudioCodec", "aac,ac3,eac3,mp3,opus,flac,vorbis")
            }
            addJsonObject {
                put("Container", "m3u8,ts")
                put("Type", "Video")
                put("VideoCodec", "h264,hevc,h265")
                put("AudioCodec", "aac,ac3,eac3,mp3")
            }
            addJsonObject {
                put("Container", "aac,mp3,flac,m4a,wav,ogg")
                put("Type", "Audio")
            }
        }

        putJsonArray("TranscodingProfiles") {
            val tsProfile = buildJsonObject {
                put("Container", "ts")
                put("Type", "Video")
                put("VideoCodec", "h264")
                put("AudioCodec", "aac,ac3,eac3")
                put("Protocol", "hls")
                put("Context", "Streaming")
                put("MinSegments", 2)
                put("SegmentLength", 3)
                put("BreakOnNonKeyFrames", false)
            }
            val fmp4Profile = buildJsonObject {
                put("Container", "mp4")
                put("Type", "Video")
                put("VideoCodec", "hevc,h265,h264")
                put("AudioCodec", "aac,ac3,eac3,mp3")
                put("Protocol", "hls")
                put("Context", "Streaming")
                put("MinSegments", 2)
                put("SegmentLength", 3)
            }
            if (isLiveTv) {
                add(tsProfile)
                add(fmp4Profile)
            } else {
                add(fmp4Profile)
                add(tsProfile)
            }
            addJsonObject {
                put("Container", "aac")
                put("Type", "Audio")
                put("AudioCodec", "aac")
                put("Protocol", "http")
                put("Context", "Streaming")
                put("MaxAudioChannels", "2")
            }
        }

        putJsonArray("SubtitleProfiles") {
            listOf("vtt", "srt", "subrip").forEach { fmt ->
                addJsonObject { put("Format", fmt); put("Method", "External") }
                addJsonObject { put("Format", fmt); put("Method", "Hls") }
                addJsonObject { put("Format", fmt); put("Method", "Embed") }
            }
            listOf("ass", "ssa").forEach { fmt ->
                addJsonObject { put("Format", fmt); put("Method", "External") }
                addJsonObject { put("Format", fmt); put("Method", "Encode") }
            }
            addJsonObject { put("Format", "pgssub"); put("Method", "Encode") }
            addJsonObject { put("Format", "dvdsub"); put("Method", "Encode") }
        }

        putJsonArray("CodecProfiles") {
            addJsonObject {
                put("Type", "Video")
                put("Codec", "h264")
                putJsonArray("Conditions") {
                    addJsonObject {
                        put("Condition", "Equals")
                        put("Property", "IsInterlaced")
                        put("Value", "false")
                        put("IsRequired", false)
                    }
                    addJsonObject {
                        put("Condition", "LessThanEqual")
                        put("Property", "VideoLevel")
                        put("Value", "52")
                        put("IsRequired", false)
                    }
                }
            }
            addJsonObject {
                put("Type", "Video")
                put("Codec", "hevc,h265")
                putJsonArray("Conditions") {
                    addJsonObject {
                        put("Condition", "LessThanEqual")
                        put("Property", "VideoBitDepth")
                        put("Value", "10")
                        put("IsRequired", false)
                    }
                }
            }
        }
    }

    suspend fun openLiveStream(
        itemId: String,
        maxBitrate: Int,
        playSessionId: String = UUID.randomUUID().toString()
    ): Result<OpenLiveStreamResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("ItemId", itemId)
                put("UserId", userId)
                put("PlaySessionId", playSessionId)
                put("MaxStreamingBitrate", maxBitrate)
                put("DeviceProfile", buildAndroidDeviceProfile(maxBitrate, isLiveTv = true))
            }.toString()
            val req = Request.Builder()
                .url("$serverUrl/LiveStreams/Open")
                .post(payload.toRequestBody(mediaTypeJson))
                .build()
            json.decodeFromString<OpenLiveStreamResponse>(execute(req))
        }
    }

    suspend fun closeLiveStream(liveStreamId: String) = withContext(Dispatchers.IO) {
        if (liveStreamId.isBlank() || serverUrl.isBlank()) return@withContext
        runCatching {
            val req = Request.Builder()
                .url("$serverUrl/LiveStreams/Close?liveStreamId=${urlEncode(liveStreamId)}")
                .post(ByteArray(0).toRequestBody(null))
                .build()
            executeWithTimeout(req, 5)
        }
    }

    suspend fun fetchPlaybackInfo(
        itemId: String,
        maxBitrate: Int,
        isLiveTv: Boolean,
        enableDirectPlay: Boolean = !isLiveTv,
        enableDirectStream: Boolean = !isLiveTv,
        enableTranscoding: Boolean = true,
        allowVideoStreamCopy: Boolean = true,
        allowAudioStreamCopy: Boolean = true,
        requireAvc: Boolean = false,
        audioStreamIndex: Int? = null,
        subtitleStreamIndex: Int? = null,
        mediaSourceId: String? = null
    ): Result<PlaybackInfoResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("UserId", userId)
                put("MaxStreamingBitrate", maxBitrate)
                put("AutoOpenLiveStream", true)
                put("EnableDirectPlay", enableDirectPlay)
                put("EnableDirectStream", enableDirectStream)
                put("EnableTranscoding", enableTranscoding)
                put("EnableAdaptiveBitrateStreaming", false)
                put("AllowVideoStreamCopy", allowVideoStreamCopy)
                put("AllowAudioStreamCopy", allowAudioStreamCopy)
                if (requireAvc) {
                    put("RequireAvc", true)
                    put("VideoCodec", "h264")
                    put("AudioCodec", "aac,ac3")
                    put("TranscodingProtocol", "hls")
                    put("TranscodingContainer", "ts")
                }
                audioStreamIndex?.let { put("AudioStreamIndex", it) }
                subtitleStreamIndex?.let { put("SubtitleStreamIndex", it) }
                mediaSourceId?.let { put("MediaSourceId", it) }
                put("DeviceProfile", buildAndroidDeviceProfile(maxBitrate, isLiveTv = isLiveTv))
            }.toString()

            val req = Request.Builder()
                .url("$serverUrl/Items/$itemId/PlaybackInfo")
                .post(payload.toRequestBody(mediaTypeJson))
                .build()
            json.decodeFromString<PlaybackInfoResponse>(execute(req))
        }
    }

    /**
     * Port of LiveFin's 3-stage Live TV resolution cascade (OpenLiveStreamService.swift):
     * 1. Concurrent LiveStreams/Open warmup + PlaybackInfo
     * 2. Stage 1 DirectPlay (when Media3-compatible container & progressive streams)
     * 3. Stage 2 HLS TranscodingUrl from PlaybackInfo
     * 4. Stage 3 Forced H.264/HLS TS Transcoding fallback
     * 5. Stage 4 Last-resort /Videos/{channelId}/live.m3u8 fallback
     */
    suspend fun resolveLiveStream(
        channelId: String,
        quality: StreamingQuality
    ): Result<ResolvedStream> = coroutineScope {
        runCatching {
            val bitrate = quality.maxBitrate
            val openDeferred = async { openLiveStream(channelId, bitrate).getOrNull() }
            val infoDeferred = async {
                fetchPlaybackInfo(
                    itemId = channelId,
                    maxBitrate = bitrate,
                    isLiveTv = true,
                    enableDirectPlay = false,
                    enableDirectStream = false,
                    enableTranscoding = true,
                    allowVideoStreamCopy = true
                ).getOrNull()
            }

            val openResp = openDeferred.await()
            val infoResp = infoDeferred.await()
            val primarySource = infoResp?.mediaSources?.firstOrNull() ?: openResp?.mediaSource
            val liveStreamId = primarySource?.liveStreamId ?: openResp?.liveStreamId
            val playSessionId = infoResp?.playSessionId ?: UUID.randomUUID().toString().replace("-", "")

            // Stage 1: Check safe DirectPlay
            val directPath = primarySource?.path
            if (primarySource?.supportsDirectPlay == true && isSafeDirectPlay(primarySource)) {
                val url = JellyfinUrlUtils.ensureApiKeyParam(
                    JellyfinUrlUtils.buildAbsoluteUrl(serverUrl, directPath!!),
                    accessToken
                )
                return@runCatching ResolvedStream(
                    url = url,
                    playSessionId = playSessionId,
                    liveStreamId = liveStreamId ?: JellyfinUrlUtils.extractQueryParamIgnoreCase(url, "LiveStreamId"),
                    mediaSourceId = primarySource.id,
                    playMethod = "DirectPlay",
                    mediaStreams = primarySource.mediaStreams.orEmpty()
                )
            }

            // Stage 2: TranscodingUrl from PlaybackInfo
            val bestTranscoding = selectBestTranscodingUrl(infoResp)
            if (!bestTranscoding.isNullOrBlank()) {
                val url = JellyfinUrlUtils.ensureApiKeyParam(
                    JellyfinUrlUtils.buildAbsoluteUrl(serverUrl, bestTranscoding),
                    accessToken
                )
                return@runCatching ResolvedStream(
                    url = url,
                    playSessionId = playSessionId,
                    liveStreamId = liveStreamId ?: JellyfinUrlUtils.extractQueryParamIgnoreCase(url, "LiveStreamId"),
                    mediaSourceId = primarySource?.id,
                    playMethod = "Transcode",
                    mediaStreams = primarySource?.mediaStreams.orEmpty()
                )
            }

            // Stage 3: Forced H.264 HLS TS transcoding
            val videoStream = primarySource?.mediaStreams?.firstOrNull { it.type.equals("Video", true) }
            val canCopyVideo = videoStream != null &&
                videoStream.isInterlaced != true &&
                (videoStream.bitDepth ?: 8) <= 8 &&
                videoStream.codec?.lowercase() in setOf("h264", "avc", "avc1")

            val forcedInfo = fetchPlaybackInfo(
                itemId = channelId,
                maxBitrate = bitrate,
                isLiveTv = true,
                enableDirectPlay = false,
                enableDirectStream = false,
                enableTranscoding = true,
                allowVideoStreamCopy = canCopyVideo,
                allowAudioStreamCopy = true,
                requireAvc = true,
                mediaSourceId = primarySource?.id
            ).getOrNull()

            val forcedUrl = selectBestTranscodingUrl(forcedInfo)
            if (!forcedUrl.isNullOrBlank()) {
                val url = JellyfinUrlUtils.ensureApiKeyParam(
                    JellyfinUrlUtils.buildAbsoluteUrl(serverUrl, forcedUrl),
                    accessToken
                )
                return@runCatching ResolvedStream(
                    url = url,
                    playSessionId = forcedInfo?.playSessionId ?: playSessionId,
                    liveStreamId = liveStreamId ?: JellyfinUrlUtils.extractQueryParamIgnoreCase(url, "LiveStreamId"),
                    mediaSourceId = forcedInfo?.mediaSources?.firstOrNull()?.id ?: primarySource?.id,
                    playMethod = "Transcode",
                    mediaStreams = forcedInfo?.mediaSources?.firstOrNull()?.mediaStreams.orEmpty()
                )
            }

            // Stage 4: Last-resort HLS live.m3u8 fallback
            val fallbackSession = UUID.randomUUID().toString().replace("-", "")
            val fallbackUrl = "$serverUrl/Videos/$channelId/live.m3u8" +
                "?DeviceId=${urlEncode(deviceId)}" +
                "&MediaSourceId=${urlEncode(primarySource?.id ?: channelId)}" +
                "&PlaySessionId=$fallbackSession" +
                "&api_key=${urlEncode(accessToken)}"
            ResolvedStream(
                url = fallbackUrl,
                playSessionId = fallbackSession,
                liveStreamId = liveStreamId,
                mediaSourceId = primarySource?.id ?: channelId,
                playMethod = "Transcode",
                mediaStreams = primarySource?.mediaStreams.orEmpty()
            )
        }
    }

    suspend fun resolveVodStream(
        itemId: String,
        quality: StreamingQuality,
        audioStreamIndex: Int? = null,
        subtitleStreamIndex: Int? = null,
        forceBurnSubtitles: Boolean = false
    ): Result<ResolvedStream> = runCatching {
        val allowDirect = !forceBurnSubtitles && quality == StreamingQuality.HIGHEST
        val info = fetchPlaybackInfo(
            itemId = itemId,
            maxBitrate = quality.maxBitrate,
            isLiveTv = false,
            enableDirectPlay = allowDirect,
            enableDirectStream = allowDirect,
            enableTranscoding = true,
            allowVideoStreamCopy = !forceBurnSubtitles,
            allowAudioStreamCopy = true,
            audioStreamIndex = audioStreamIndex,
            subtitleStreamIndex = subtitleStreamIndex
        ).getOrThrow()

        val source = info.mediaSources?.firstOrNull()
        val transcodeUrl = selectBestTranscodingUrl(info)
        if (!forceBurnSubtitles && allowDirect && source?.supportsDirectPlay == true && source.id != null) {
            val ext = source.container?.split(",")?.firstOrNull()?.takeIf { it.isNotBlank() } ?: "mp4"
            val urlBuilder = "$serverUrl/Videos/$itemId/stream.$ext".toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("Static", "true")
                .addQueryParameter("MediaSourceId", source.id)
                .addQueryParameter("api_key", accessToken)
            audioStreamIndex?.let { urlBuilder.addQueryParameter("AudioStreamIndex", it.toString()) }
            subtitleStreamIndex?.let { urlBuilder.addQueryParameter("SubtitleStreamIndex", it.toString()) }
            return@runCatching ResolvedStream(
                url = urlBuilder.build().toString(),
                playSessionId = info.playSessionId,
                liveStreamId = null,
                mediaSourceId = source.id,
                playMethod = "DirectPlay",
                mediaStreams = source.mediaStreams.orEmpty()
            )
        }

        if (!transcodeUrl.isNullOrBlank()) {
            val abs = JellyfinUrlUtils.ensureApiKeyParam(
                JellyfinUrlUtils.buildAbsoluteUrl(serverUrl, transcodeUrl),
                accessToken
            )
            return@runCatching ResolvedStream(
                url = abs,
                playSessionId = info.playSessionId,
                liveStreamId = null,
                mediaSourceId = source?.id,
                playMethod = "Transcode",
                mediaStreams = source?.mediaStreams.orEmpty()
            )
        }

        val fallbackUrl = "$serverUrl/Videos/$itemId/stream?static=true&api_key=${urlEncode(accessToken)}"
        ResolvedStream(
            url = fallbackUrl,
            playSessionId = info.playSessionId,
            liveStreamId = null,
            mediaSourceId = source?.id,
            playMethod = "DirectPlay",
            mediaStreams = source?.mediaStreams.orEmpty()
        )
    }

    fun buildDownloadUrl(itemId: String, quality: DownloadQuality): String {
        val bitrate = quality.maxBitrate
        return if (bitrate == null) {
            "$serverUrl/Items/$itemId/Download?api_key=${urlEncode(accessToken)}"
        } else {
            "$serverUrl/Videos/$itemId/stream.mp4?Static=false&VideoCodec=h264&AudioCodec=aac" +
                "&VideoBitrate=$bitrate&AudioBitrate=192000&api_key=${urlEncode(accessToken)}"
        }
    }

    private fun isSafeDirectPlay(source: MediaSourceDto): Boolean {
        val path = source.path ?: return false
        val lowerPath = path.lowercase()
        if (lowerPath.contains("/livetv/") || lowerPath.contains("livestreamfiles")) return false
        val badExts = listOf(".ts", "/stream.ts", ".avi", ".wmv", ".flv", ".mpg", ".mpeg", ".m2ts", ".vob")
        if (badExts.any { lowerPath.endsWith(it) }) return false
        val container = source.container?.lowercase() ?: ""
        if (container !in setOf("mp4", "m4v", "mov", "m3u8")) return false
        val streams = source.mediaStreams.orEmpty()
        val videoOk = streams.filter { it.type.equals("Video", true) }.all { v ->
            v.isInterlaced != true && v.codec?.lowercase() in setOf("h264", "avc", "avc1", "hevc", "h265", "hvc1", "hev1", "av1", "av01")
        }
        return videoOk
    }

    private fun selectBestTranscodingUrl(info: PlaybackInfoResponse?): String? {
        if (info == null) return null
        val sources = info.mediaSources.orEmpty()
        sources.firstOrNull { it.transcodingUrl?.contains(".m3u8", true) == true }?.transcodingUrl?.let { return it }
        sources.firstOrNull { it.container.equals("ts", true) && !it.transcodingUrl.isNullOrBlank() }?.transcodingUrl?.let { return it }
        info.transcodingUrl?.takeIf { it.contains(".m3u8", true) }?.let { return it }
        sources.firstOrNull { !it.transcodingUrl.isNullOrBlank() }?.transcodingUrl?.let { return it }
        return info.transcodingUrl?.takeIf { it.isNotBlank() }
    }

    // ==================== Session Playback Reporting ====================

    suspend fun reportPlaybackStart(
        itemId: String,
        canSeek: Boolean,
        playMethod: String = "DirectPlay",
        playSessionId: String? = null
    ) = withContext(Dispatchers.IO) {
        if (serverUrl.isBlank() || accessToken.isBlank()) return@withContext
        runCatching {
            val payload = buildJsonObject {
                put("ItemId", itemId)
                put("CanSeek", canSeek)
                put("PlayMethod", playMethod)
                put("RepeatMode", "RepeatNone")
                playSessionId?.let { put("PlaySessionId", it) }
            }.toString()
            executeWithTimeout(
                Request.Builder().url("$serverUrl/Sessions/Playing")
                    .post(payload.toRequestBody(mediaTypeJson)).build(),
                5
            )
        }
    }

    suspend fun reportPlaybackProgress(
        itemId: String,
        positionTicks: Long,
        canSeek: Boolean,
        isPaused: Boolean,
        playMethod: String = "DirectPlay",
        playSessionId: String? = null
    ) = withContext(Dispatchers.IO) {
        if (serverUrl.isBlank() || accessToken.isBlank()) return@withContext
        runCatching {
            val payload = buildJsonObject {
                put("ItemId", itemId)
                put("PositionTicks", positionTicks)
                put("CanSeek", canSeek)
                put("IsPaused", isPaused)
                put("PlayMethod", playMethod)
                put("RepeatMode", "RepeatNone")
                playSessionId?.let { put("PlaySessionId", it) }
            }.toString()
            executeWithTimeout(
                Request.Builder().url("$serverUrl/Sessions/Playing/Progress")
                    .post(payload.toRequestBody(mediaTypeJson)).build(),
                5
            )
        }
    }

    suspend fun reportPlaybackStopped(
        itemId: String,
        positionTicks: Long,
        playMethod: String = "DirectPlay",
        playSessionId: String? = null
    ) = withContext(Dispatchers.IO) {
        if (serverUrl.isBlank() || accessToken.isBlank()) return@withContext
        runCatching {
            val payload = buildJsonObject {
                put("ItemId", itemId)
                put("PositionTicks", positionTicks)
                put("PlayMethod", playMethod)
                playSessionId?.let { put("PlaySessionId", it) }
            }.toString()
            executeWithTimeout(
                Request.Builder().url("$serverUrl/Sessions/Playing/Stopped")
                    .post(payload.toRequestBody(mediaTypeJson)).build(),
                5
            )
        }
    }

    // ==================== DVR / Timers / Series Timers / Recordings ====================

    suspend fun getTimers(forceRefresh: Boolean = false): Result<List<JFTimer>> = withContext(Dispatchers.IO) {
        timerCacheMutex.withLock {
            val now = System.currentTimeMillis()
            val cached = cachedTimers
            if (!forceRefresh && cached != null && (now - timersFetchedAtMs) < 30_000L) {
                return@withContext Result.success(cached)
            }
            runCatching {
                val body = execute(Request.Builder().url("$serverUrl/LiveTv/Timers").get().build())
                val items = parseTimersBody(body).sortedBy { it.parsedStart ?: Instant.MAX }
                cachedTimers = items
                timersFetchedAtMs = System.currentTimeMillis()
                items
            }
        }
    }

    suspend fun getTimer(timerId: String): Result<JFTimer> = withContext(Dispatchers.IO) {
        runCatching {
            json.decodeFromString<JFTimer>(
                execute(Request.Builder().url("$serverUrl/LiveTv/Timers/$timerId").get().build())
            )
        }
    }

    suspend fun getSeriesTimers(forceRefresh: Boolean = false): Result<List<JFSeriesTimer>> =
        withContext(Dispatchers.IO) {
            timerCacheMutex.withLock {
                val now = System.currentTimeMillis()
                val cached = cachedSeriesTimers
                if (!forceRefresh && cached != null && (now - seriesTimersFetchedAtMs) < 30_000L) {
                    return@withContext Result.success(cached)
                }
                runCatching {
                    val url = "$serverUrl/LiveTv/SeriesTimers?Fields=SeriesId,ProgramId,Overview,ImageTags"
                    val body = execute(Request.Builder().url(url).get().build())
                    val items = parseSeriesTimersBody(body)
                    cachedSeriesTimers = items
                    seriesTimersFetchedAtMs = System.currentTimeMillis()
                    items
                }
            }
        }

    suspend fun getTimerDefaultsRaw(programId: String): Result<JsonObject> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$serverUrl/LiveTv/Timers/Defaults?programId=${urlEncode(programId)}"
            val body = execute(Request.Builder().url(url).get().build())
            json.parseToJsonElement(body).jsonObject
        }
    }

    suspend fun scheduleRecording(
        programId: String,
        config: RecordingConfiguration
    ): Result<String?> = withContext(Dispatchers.IO) {
        runCatching {
            val defaults = getTimerDefaultsRaw(programId).getOrThrow()
            val merged = buildJsonObject {
                defaults.forEach { (k, v) -> put(k, v) }
                put("PrePaddingSeconds", config.prePaddingSeconds)
                put("PostPaddingSeconds", config.postPaddingSeconds)
                if (config.isSeriesTimer) {
                    put("ProgramId", programId)
                    put("RecordAnyTime", config.recordAnyTime)
                    put("RecordAnyChannel", config.recordAnyChannel)
                    put("RecordNewOnly", config.recordNewOnly)
                }
            }
            val endpoint = if (config.isSeriesTimer) "$serverUrl/LiveTv/SeriesTimers" else "$serverUrl/LiveTv/Timers"
            val body = execute(
                Request.Builder().url(endpoint).post(merged.toString().toRequestBody(mediaTypeJson)).build()
            )
            invalidateTimerCache()
            if (body.isBlank()) null else runCatching { json.decodeFromString<TimerIdResponse>(body).id }.getOrNull()
        }
    }

    suspend fun updateTimer(timer: JFTimer, prePaddingSeconds: Int, postPaddingSeconds: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = buildJsonObject {
                    put("Id", timer.id)
                    put("PrePaddingSeconds", prePaddingSeconds)
                    put("PostPaddingSeconds", postPaddingSeconds)
                    timer.channelId?.let { put("ChannelId", it) }
                    timer.programId?.let { put("ProgramId", it) }
                    timer.startDate?.let { put("StartDate", it) }
                    timer.endDate?.let { put("EndDate", it) }
                    timer.seriesTimerId?.let { put("SeriesTimerId", it) }
                }.toString()
                execute(
                    Request.Builder().url("$serverUrl/LiveTv/Timers/${timer.id}")
                        .post(payload.toRequestBody(mediaTypeJson)).build()
                )
                invalidateTimerCache()
                Unit
            }
        }

    suspend fun updateSeriesTimer(
        timer: JFSeriesTimer,
        prePaddingSeconds: Int,
        postPaddingSeconds: Int,
        recordNewOnly: Boolean,
        recordAnyTime: Boolean,
        recordAnyChannel: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("Id", timer.id)
                put("PrePaddingSeconds", prePaddingSeconds)
                put("PostPaddingSeconds", postPaddingSeconds)
                put("RecordNewOnly", recordNewOnly)
                put("RecordAnyTime", recordAnyTime)
                put("RecordAnyChannel", recordAnyChannel)
                timer.channelId?.let { put("ChannelId", it) }
                timer.programId?.let { put("ProgramId", it) }
                timer.name?.let { put("Name", it) }
            }.toString()
            execute(
                Request.Builder().url("$serverUrl/LiveTv/SeriesTimers/${timer.id}")
                    .post(payload.toRequestBody(mediaTypeJson)).build()
            )
            invalidateTimerCache()
            Unit
        }
    }

    suspend fun cancelTimer(timerId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            execute(Request.Builder().url("$serverUrl/LiveTv/Timers/$timerId").delete().build())
            invalidateTimerCache()
            Unit
        }
    }

    suspend fun cancelSeriesTimer(seriesTimerId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            execute(Request.Builder().url("$serverUrl/LiveTv/SeriesTimers/$seriesTimerId").delete().build())
            invalidateTimerCache()
            Unit
        }
    }

    suspend fun getRecordings(): Result<List<BaseItemDto>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$serverUrl/LiveTv/Recordings?userId=${urlEncode(userId)}&Fields=SeriesId,Overview,ImageTags,UserData,RunTimeTicks,ProductionYear,OfficialRating"
            parseItemsBody(execute(Request.Builder().url(url).get().build()))
        }
    }

    suspend fun deleteRecording(recordingId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            execute(Request.Builder().url("$serverUrl/LiveTv/Recordings/$recordingId").delete().build())
            Unit
        }
    }

    // ==================== Library, VOD, MediaSegments & IntroSkipper ====================

    suspend fun getUserViews(): Result<List<BaseItemDto>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = execute(Request.Builder().url("$serverUrl/Users/$userId/Views").get().build())
            parseItemsBody(body).filterNot { it.collectionType.equals("livetv", true) }
        }
    }

    suspend fun getResumeItems(limit: Int = 20): Result<List<BaseItemDto>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$serverUrl/Users/$userId/Items/Resume?Limit=$limit&Recursive=true&MediaTypes=Video&Fields=Overview,ImageTags,BackdropImageTags,UserData,RunTimeTicks,SeriesName,SeriesId,ParentIndexNumber,IndexNumber,Genres"
            parseItemsBody(execute(Request.Builder().url(url).get().build()))
        }
    }

    suspend fun getNextUpItems(limit: Int = 20): Result<List<BaseItemDto>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$serverUrl/Shows/NextUp?userId=${urlEncode(userId)}&Limit=$limit&Fields=Overview,ImageTags,BackdropImageTags,UserData,RunTimeTicks,SeriesName,SeriesId,ParentIndexNumber,IndexNumber"
            parseItemsBody(execute(Request.Builder().url(url).get().build()))
        }
    }

    suspend fun getRecentlyAdded(limit: Int = 25): Result<List<BaseItemDto>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$serverUrl/Users/$userId/Items/Latest?Limit=$limit&IncludeItemTypes=Movie,Series&Fields=Overview,ImageTags,BackdropImageTags,ProductionYear,OfficialRating,Genres,RunTimeTicks,UserData"
            parseItemsBody(execute(Request.Builder().url(url).get().build()))
        }
    }

    suspend fun getLibraryItems(
        parentId: String,
        startIndex: Int = 0,
        limit: Int = 50,
        searchTerm: String? = null,
        genre: String? = null,
        includeItemTypes: String? = null
    ): Result<ItemsResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val builder = "$serverUrl/Users/$userId/Items".toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("ParentId", parentId)
                .addQueryParameter("Recursive", "true")
                .addQueryParameter("SortBy", "SortName")
                .addQueryParameter("SortOrder", "Ascending")
                .addQueryParameter("StartIndex", startIndex.toString())
                .addQueryParameter("Limit", limit.toString())
                .addQueryParameter("Fields", "Overview,ImageTags,BackdropImageTags,Genres,ProductionYear,OfficialRating,RunTimeTicks,UserData")
            if (!searchTerm.isNullOrBlank()) builder.addQueryParameter("SearchTerm", searchTerm)
            if (!genre.isNullOrBlank()) builder.addQueryParameter("Genres", genre)
            if (!includeItemTypes.isNullOrBlank()) builder.addQueryParameter("IncludeItemTypes", includeItemTypes)
            json.decodeFromString<ItemsResponse>(execute(Request.Builder().url(builder.build()).get().build()))
        }
    }

    suspend fun getItemDetails(itemId: String): Result<BaseItemDto> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$serverUrl/Users/$userId/Items/$itemId?Fields=Overview,ImageTags,BackdropImageTags,Genres,People,Chapters,MediaSources,UserData,RunTimeTicks,ProductionYear,OfficialRating,CommunityRating"
            json.decodeFromString<BaseItemDto>(execute(Request.Builder().url(url).get().build()))
        }
    }

    suspend fun getSeasons(seriesId: String): Result<List<BaseItemDto>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$serverUrl/Shows/$seriesId/Seasons?userId=${urlEncode(userId)}&Fields=ImageTags,Overview,UserData"
            parseItemsBody(execute(Request.Builder().url(url).get().build()))
        }
    }

    suspend fun getEpisodes(seriesId: String, seasonId: String? = null): Result<List<BaseItemDto>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val builder = "$serverUrl/Shows/$seriesId/Episodes".toHttpUrlOrNull()!!.newBuilder()
                    .addQueryParameter("userId", userId)
                    .addQueryParameter("Fields", "Overview,ImageTags,UserData,RunTimeTicks,Chapters,MediaSources")
                if (!seasonId.isNullOrBlank()) builder.addQueryParameter("SeasonId", seasonId)
                parseItemsBody(execute(Request.Builder().url(builder.build()).get().build()))
            }
        }

    suspend fun getSimilarItems(itemId: String, limit: Int = 12): Result<List<BaseItemDto>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "$serverUrl/Items/$itemId/Similar?userId=${urlEncode(userId)}&Limit=$limit&Fields=ImageTags,ProductionYear,OfficialRating"
                parseItemsBody(execute(Request.Builder().url(url).get().build()))
            }
        }

    suspend fun getPersonItems(personId: String): Result<List<BaseItemDto>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$serverUrl/Users/$userId/Items?PersonIds=${urlEncode(personId)}&Recursive=true&IncludeItemTypes=Movie,Series&Fields=ImageTags,ProductionYear,OfficialRating&Limit=40"
            parseItemsBody(execute(Request.Builder().url(url).get().build()))
        }
    }

    suspend fun getMediaSegments(itemId: String): List<MediaSegmentDto> = withContext(Dispatchers.IO) {
        runCatching {
            val body = executeWithTimeout(
                Request.Builder().url("$serverUrl/MediaSegments/$itemId").get().build(),
                5
            )
            json.decodeFromString<MediaSegmentsResponse>(body).items.orEmpty()
        }.getOrDefault(emptyList())
    }

    suspend fun getLegacyIntroTimestamps(itemId: String): IntroTimestampsDto? = withContext(Dispatchers.IO) {
        runCatching {
            val body = executeWithTimeout(
                Request.Builder().url("$serverUrl/Episode/$itemId/IntroTimestamps").get().build(),
                4
            )
            json.decodeFromString<IntroTimestampsDto>(body)
        }.getOrNull()
    }

    // ==================== Internal Helpers ====================

    private fun execute(request: Request): String {
        okHttpClient.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw JellyfinHttpException(resp.code, body)
            return body
        }
    }

    private fun executeWithTimeout(request: Request, timeoutSeconds: Long): String {
        val client = okHttpClient.newBuilder()
            .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .build()
        client.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw JellyfinHttpException(resp.code, body)
            return body
        }
    }

    private fun parseItemsBody(body: String): List<BaseItemDto> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return emptyList()
        return if (trimmed.startsWith("[")) {
            json.decodeFromString<List<BaseItemDto>>(trimmed)
        } else {
            json.decodeFromString<ItemsResponse>(trimmed).items
        }
    }

    private fun parseChannelsBody(body: String): List<LiveTvChannelDto> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return emptyList()
        return if (trimmed.startsWith("[")) {
            json.decodeFromString<List<LiveTvChannelDto>>(trimmed)
        } else {
            json.decodeFromString<ChannelsResponse>(trimmed).items
        }
    }

    private fun parseTimersBody(body: String): List<JFTimer> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return emptyList()
        return if (trimmed.startsWith("[")) {
            json.decodeFromString<List<JFTimer>>(trimmed)
        } else {
            json.decodeFromString<TimersResponse>(trimmed).items
        }
    }

    private fun parseSeriesTimersBody(body: String): List<JFSeriesTimer> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return emptyList()
        return if (trimmed.startsWith("[")) {
            json.decodeFromString<List<JFSeriesTimer>>(trimmed)
        } else {
            json.decodeFromString<SeriesTimersResponse>(trimmed).items
        }
    }

    private fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
