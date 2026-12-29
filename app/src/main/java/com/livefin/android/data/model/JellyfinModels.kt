package com.livefin.android.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class StreamingQuality(val label: String, val maxBitrate: Int) {
    HIGHEST("Highest", 140_000_000),
    P1080("1080p", 8_000_000),
    P720("720p", 4_000_000),
    P480("480p", 1_500_000);

    companion object {
        fun fromLabel(label: String?): StreamingQuality =
            entries.firstOrNull { it.label == label || it.name == label } ?: P1080
    }
}

enum class DownloadQuality(val label: String, val maxBitrate: Int?) {
    ORIGINAL("Original", null),
    P1080("1080p (Fast)", 8_000_000),
    P720("720p", 4_000_000),
    P480("480p", 1_500_000);

    companion object {
        fun fromLabel(label: String?): DownloadQuality =
            entries.firstOrNull { it.label == label || it.name == label } ?: P1080
    }
}

@Serializable
data class PublicUser(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String,
    @SerialName("PrimaryImageTag") val primaryImageTag: String? = null,
    @SerialName("HasPassword") val hasPassword: Boolean = true
)

@Serializable
data class LoginRequest(
    @SerialName("Username") val username: String,
    @SerialName("Pw") val pw: String
)

@Serializable
data class QuickConnectAuthRequest(
    @SerialName("Secret") val secret: String
)

@Serializable
data class QuickConnectResult(
    @SerialName("Secret") val secret: String = "",
    @SerialName("Code") val code: String = "",
    @SerialName("Authenticated") val authenticated: Boolean? = null
)

@Serializable
data class UserPolicy(
    @SerialName("EnableLiveTvManagement") val enableLiveTvManagement: Boolean? = null,
    @SerialName("EnableLiveTvAccess") val enableLiveTvAccess: Boolean? = null,
    @SerialName("IsAdministrator") val isAdministrator: Boolean? = null
)

@Serializable
data class UserDto(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("PrimaryImageTag") val primaryImageTag: String? = null,
    @SerialName("Policy") val policy: UserPolicy? = null
)

@Serializable
data class LoginResponse(
    @SerialName("AccessToken") val accessToken: String = "",
    @SerialName("User") val user: UserDto = UserDto()
)

@Serializable
data class SystemInfoPublic(
    @SerialName("ServerName") val serverName: String? = null,
    @SerialName("Version") val version: String? = null,
    @SerialName("Id") val id: String? = null
)

@Serializable
data class UserItemDataDto(
    @SerialName("IsFavorite") val isFavorite: Boolean? = null,
    @SerialName("Played") val played: Boolean? = null,
    @SerialName("PlaybackPositionTicks") val playbackPositionTicks: Long? = null,
    @SerialName("PlayedPercentage") val playedPercentage: Double? = null,
    @SerialName("UnplayedItemCount") val unplayedItemCount: Int? = null
)

@Serializable
data class MediaStreamDto(
    @SerialName("Type") val type: String? = null,
    @SerialName("Codec") val codec: String? = null,
    @SerialName("Language") val language: String? = null,
    @SerialName("DisplayTitle") val displayTitle: String? = null,
    @SerialName("Title") val title: String? = null,
    @SerialName("Index") val index: Int? = null,
    @SerialName("IsDefault") val isDefault: Boolean? = null,
    @SerialName("IsForced") val isForced: Boolean? = null,
    @SerialName("IsExternal") val isExternal: Boolean? = null,
    @SerialName("IsTextSubtitleStream") val isTextSubtitleStream: Boolean? = null,
    @SerialName("DeliveryMethod") val deliveryMethod: String? = null,
    @SerialName("DeliveryUrl") val deliveryUrl: String? = null,
    @SerialName("IsInterlaced") val isInterlaced: Boolean? = null,
    @SerialName("BitDepth") val bitDepth: Int? = null,
    @SerialName("Channels") val channels: Int? = null,
    @SerialName("Height") val height: Int? = null,
    @SerialName("Width") val width: Int? = null,
    @SerialName("Profile") val profile: String? = null,
    @SerialName("VideoRangeType") val videoRangeType: String? = null
)

@Serializable
data class MediaSourceDto(
    @SerialName("Id") val id: String? = null,
    @SerialName("Container") val container: String? = null,
    @SerialName("Path") val path: String? = null,
    @SerialName("TranscodingUrl") val transcodingUrl: String? = null,
    @SerialName("SupportsDirectPlay") val supportsDirectPlay: Boolean? = null,
    @SerialName("SupportsDirectStream") val supportsDirectStream: Boolean? = null,
    @SerialName("SupportsTranscoding") val supportsTranscoding: Boolean? = null,
    @SerialName("LiveStreamId") val liveStreamId: String? = null,
    @SerialName("MediaStreams") val mediaStreams: List<MediaStreamDto>? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null
)

@Serializable
data class PlaybackInfoResponse(
    @SerialName("MediaSources") val mediaSources: List<MediaSourceDto>? = null,
    @SerialName("PlaySessionId") val playSessionId: String? = null,
    @SerialName("TranscodingUrl") val transcodingUrl: String? = null
)

@Serializable
data class OpenLiveStreamResponse(
    @SerialName("MediaSource") val mediaSource: MediaSourceDto? = null,
    @SerialName("LiveStreamId") val liveStreamId: String? = null
)

@Serializable
data class PersonDto(
    @SerialName("Id") val id: String? = null,
    @SerialName("Name") val name: String = "",
    @SerialName("Role") val role: String? = null,
    @SerialName("Type") val type: String? = null,
    @SerialName("PrimaryImageTag") val primaryImageTag: String? = null
)

@Serializable
data class ChapterInfoDto(
    @SerialName("StartPositionTicks") val startPositionTicks: Long? = null,
    @SerialName("Name") val name: String? = null
)

@Serializable
data class MediaSegmentDto(
    @SerialName("Id") val id: String? = null,
    @SerialName("Type") val type: String? = null,
    @SerialName("StartTicks") val startTicks: Long? = null,
    @SerialName("EndTicks") val endTicks: Long? = null
)

@Serializable
data class MediaSegmentsResponse(
    @SerialName("Items") val items: List<MediaSegmentDto>? = null
)

@Serializable
data class IntroTimestampsDto(
    @SerialName("IntroStart") val introStart: Double? = null,
    @SerialName("IntroEnd") val introEnd: Double? = null,
    @SerialName("ShowSkipPromptAt") val showSkipPromptAt: Double? = null,
    @SerialName("HideSkipPromptAt") val hideSkipPromptAt: Double? = null
)

@Serializable
data class BaseItemDto(
    @SerialName("Id") val id: String = "",
    @SerialName("ProgramId") val programId: String? = null,
    @SerialName("Name") val name: String? = null,
    @SerialName("Type") val type: String? = null,
    @SerialName("CollectionType") val collectionType: String? = null,
    @SerialName("StartDate") val startDate: String? = null,
    @SerialName("EndDate") val endDate: String? = null,
    @SerialName("Overview") val overview: String? = null,
    @SerialName("ChannelId") val channelId: String? = null,
    @SerialName("ChannelName") val channelName: String? = null,
    @SerialName("MediaSources") val mediaSources: List<MediaSourceDto>? = null,
    @SerialName("OfficialRating") val officialRating: String? = null,
    @SerialName("CommunityRating") val communityRating: Double? = null,
    @SerialName("ProductionYear") val productionYear: Int? = null,
    @SerialName("EpisodeTitle") val episodeTitle: String? = null,
    @SerialName("Subtitle") val subtitle: String? = null,
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("SeasonId") val seasonId: String? = null,
    @SerialName("SeasonName") val seasonName: String? = null,
    @SerialName("ParentIndexNumber") val parentIndexNumber: Int? = null,
    @SerialName("IndexNumber") val indexNumber: Int? = null,
    @SerialName("Genres") val genres: List<String>? = null,
    @SerialName("Tags") val tags: List<String>? = null,
    @SerialName("IsRepeat") val isRepeat: Boolean? = null,
    @SerialName("IsPremiere") val isPremiere: Boolean? = null,
    @SerialName("IsNew") val isNew: Boolean? = null,
    @SerialName("IsMovie") val isMovie: Boolean? = null,
    @SerialName("IsSports") val isSports: Boolean? = null,
    @SerialName("IsNews") val isNews: Boolean? = null,
    @SerialName("IsKids") val isKids: Boolean? = null,
    @SerialName("IsSeries") val isSeries: Boolean? = null,
    @SerialName("IsLive") val isLive: Boolean? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("PrimaryImageAspectRatio") val primaryImageAspectRatio: Double? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String>? = null,
    @SerialName("BackdropImageTags") val backdropImageTags: List<String>? = null,
    @SerialName("ParentThumbImageTag") val parentThumbImageTag: String? = null,
    @SerialName("ParentThumbItemId") val parentThumbItemId: String? = null,
    @SerialName("ParentBackdropImageTags") val parentBackdropImageTags: List<String>? = null,
    @SerialName("ParentBackdropItemId") val parentBackdropItemId: String? = null,
    @SerialName("ParentLogoImageTag") val parentLogoImageTag: String? = null,
    @SerialName("ParentLogoItemId") val parentLogoItemId: String? = null,
    @SerialName("TimerId") val timerId: String? = null,
    @SerialName("SeriesTimerId") val seriesTimerId: String? = null,
    @SerialName("UserData") val userData: UserItemDataDto? = null,
    @SerialName("People") val people: List<PersonDto>? = null,
    @SerialName("Chapters") val chapters: List<ChapterInfoDto>? = null,
    @SerialName("CurrentProgram") val currentProgram: BaseItemDto? = null
) {
    val effectiveId: String get() = id.ifBlank { programId.orEmpty() }
    val displayTitle: String get() = name?.takeIf { it.isNotBlank() } ?: seriesName ?: "Untitled"
    val displaySubtitle: String?
        get() = episodeTitle?.takeIf { it.isNotBlank() } ?: subtitle?.takeIf { it.isNotBlank() }
    val startInstant: Instant? get() = DateTimeUtils.parseIsoInstant(startDate)
    val endInstant: Instant? get() = DateTimeUtils.parseIsoInstant(endDate)

    val isCurrentlyAiring: Boolean
        get() {
            val s = startInstant ?: return false
            val e = endInstant ?: return false
            val now = Instant.now()
            return !now.isBefore(s) && now.isBefore(e)
        }

    val liveProgress: Float
        get() {
            val s = startInstant?.toEpochMilli() ?: return 0f
            val e = endInstant?.toEpochMilli() ?: return 0f
            if (e <= s) return 0f
            val now = System.currentTimeMillis()
            return ((now - s).toFloat() / (e - s).toFloat()).coerceIn(0f, 1f)
        }

    val isNewEpisode: Boolean
        get() = (isNew == true || isPremiere == true) && isRepeat != true

    val isLikelySeries: Boolean
        get() = isMovie != true && (
            isSeries == true ||
                !seriesId.isNullOrBlank() ||
                !seriesName.isNullOrBlank() ||
                !displaySubtitle.isNullOrBlank() ||
                parentIndexNumber != null ||
                indexNumber != null
            )

    val formattedEpisodeCode: String?
        get() {
            val s = parentIndexNumber
            val e = indexNumber
            return when {
                s != null && e != null -> "S%02dE%02d".format(s, e)
                e != null -> "E%02d".format(e)
                else -> null
            }
        }

    val runtimeMinutes: Int?
        get() = runTimeTicks?.let { (it / 600_000_000L).toInt() }?.takeIf { it > 0 }
            ?: run {
                val s = startInstant?.epochSecond
                val e = endInstant?.epochSecond
                if (s != null && e != null && e > s) ((e - s) / 60).toInt() else null
            }

    val watchProgress: Float
        get() {
            userData?.playedPercentage?.let { return (it / 100.0).toFloat().coerceIn(0f, 1f) }
            val pos = userData?.playbackPositionTicks ?: return 0f
            val total = runTimeTicks ?: return 0f
            if (total <= 0L) return 0f
            return (pos.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
}

@Serializable
data class LiveTvChannelDto(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("Number") val number: String? = null,
    @SerialName("ChannelNumber") val channelNumber: String? = null,
    @SerialName("StartDate") val startDate: String? = null,
    @SerialName("EndDate") val endDate: String? = null,
    @SerialName("UserData") val userData: UserItemDataDto? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String>? = null,
    @SerialName("CurrentProgram") val currentProgram: BaseItemDto? = null,
    val demoStreamUrl: String? = null
) {
    val displayNumber: String get() = number?.takeIf { it.isNotBlank() } ?: channelNumber.orEmpty()
    val isFavorite: Boolean get() = userData?.isFavorite == true
    val naturalNumberKey: Double
        get() = displayNumber.replace(Regex("[^0-9.]"), "").toDoubleOrNull() ?: Double.MAX_VALUE
}

@Serializable
data class ItemsResponse(
    @SerialName("Items") val items: List<BaseItemDto> = emptyList(),
    @SerialName("TotalRecordCount") val totalRecordCount: Int? = null
)

@Serializable
data class ChannelsResponse(
    @SerialName("Items") val items: List<LiveTvChannelDto> = emptyList(),
    @SerialName("TotalRecordCount") val totalRecordCount: Int? = null
)

@Serializable
data class TimerProgramInfo(
    @SerialName("Id") val id: String? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String>? = null
)

@Serializable
data class JFTimer(
    @SerialName("Id") val id: String = "",
    @SerialName("ProgramId") val programId: String? = null,
    @SerialName("ChannelId") val channelId: String? = null,
    @SerialName("Name") val name: String? = null,
    @SerialName("Overview") val overview: String? = null,
    @SerialName("StartDate") val startDate: String? = null,
    @SerialName("EndDate") val endDate: String? = null,
    @SerialName("ChannelName") val channelName: String? = null,
    @SerialName("Status") val status: String? = null,
    @SerialName("PrePaddingSeconds") val prePaddingSeconds: Int = 0,
    @SerialName("PostPaddingSeconds") val postPaddingSeconds: Int = 0,
    @SerialName("SeriesTimerId") val seriesTimerId: String? = null,
    @SerialName("ProgramInfo") val programInfo: TimerProgramInfo? = null
) {
    val parsedStart: Instant? get() = DateTimeUtils.parseIsoInstant(startDate)
    val parsedEnd: Instant? get() = DateTimeUtils.parseIsoInstant(endDate)
    val isInProgress: Boolean get() = status.equals("InProgress", ignoreCase = true)
    val isDead: Boolean
        get() = status?.lowercase() in setOf("completed", "cancelled", "canceled", "error", "conflictednotok")
    val effectiveImageItemId: String? get() = programInfo?.id ?: programId ?: channelId
}

@Serializable
data class TimersResponse(
    @SerialName("Items") val items: List<JFTimer> = emptyList()
)

@Serializable
data class JFSeriesTimer(
    @SerialName("Id") val id: String = "",
    @SerialName("ChannelId") val channelId: String? = null,
    @SerialName("ChannelName") val channelName: String? = null,
    @SerialName("Name") val name: String? = null,
    @SerialName("Overview") val overview: String? = null,
    @SerialName("RecordAnyTime") val recordAnyTime: Boolean = false,
    @SerialName("RecordNewOnly") val recordNewOnly: Boolean = false,
    @SerialName("RecordAnyChannel") val recordAnyChannel: Boolean = false,
    @SerialName("PrePaddingSeconds") val prePaddingSeconds: Int = 0,
    @SerialName("PostPaddingSeconds") val postPaddingSeconds: Int = 0,
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("ProgramId") val programId: String? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String>? = null,
    @SerialName("ParentPrimaryImageItemId") val parentPrimaryImageItemId: String? = null,
    @SerialName("ParentPrimaryImageTag") val parentPrimaryImageTag: String? = null,
    @SerialName("ParentThumbItemId") val parentThumbItemId: String? = null,
    @SerialName("ParentThumbImageTag") val parentThumbImageTag: String? = null,
    @SerialName("ProgramInfo") val programInfo: TimerProgramInfo? = null
) {
    val effectiveImageItemId: String
        get() = parentPrimaryImageItemId
            ?: programInfo?.id
            ?: programId
            ?: seriesId
            ?: id

    val effectiveImageTag: String?
        get() = parentPrimaryImageTag
            ?: imageTags?.get("Primary")
            ?: programInfo?.imageTags?.get("Primary")
            ?: parentThumbImageTag
}

@Serializable
data class SeriesTimersResponse(
    @SerialName("Items") val items: List<JFSeriesTimer> = emptyList()
)

@Serializable
data class TimerIdResponse(
    @SerialName("Id") val id: String? = null
)

data class RecordingConfiguration(
    val prePaddingSeconds: Int = 0,
    val postPaddingSeconds: Int = 0,
    val isSeriesTimer: Boolean = false,
    val recordAnyTime: Boolean = false,
    val recordAnyChannel: Boolean = false,
    val recordNewOnly: Boolean = false,
    val notifyOnFinish: Boolean = false
)

data class NotificationConfiguration(
    val bufferSeconds: Int = 300,
    val notifySeries: Boolean = false,
    val notifyNewEpisodesOnly: Boolean = false,
    val repeatNotification: Boolean = false
)

data class ResolvedStream(
    val url: String,
    val playSessionId: String?,
    val liveStreamId: String?,
    val mediaSourceId: String?,
    val playMethod: String,
    val mediaStreams: List<MediaStreamDto> = emptyList()
)

@Serializable
data class DownloadedMediaItem(
    val itemId: String,
    val title: String,
    val subtitle: String? = null,
    val seriesId: String? = null,
    val seriesName: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val overview: String? = null,
    val filePath: String,
    val fileSizeBytes: Long = 0L,
    val runTimeTicks: Long? = null,
    val playbackPositionTicks: Long = 0L,
    val isPlayed: Boolean = false,
    val needsServerSync: Boolean = false,
    val downloadedAtMillis: Long = System.currentTimeMillis()
)

data class ActiveDownload(
    val itemId: String,
    val title: String,
    val progress: Float = 0f,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val error: String? = null
)

@Serializable
data class ScheduledReminderRecord(
    val key: String,
    val programId: String,
    val programName: String,
    val channelName: String?,
    val startEpochMillis: Long,
    val bufferSeconds: Int,
    val isSeries: Boolean,
    val workIds: List<String>
)

@Serializable
data class RawTimerDefaults(
    val rawJson: Map<String, JsonElement>
)

object DateTimeUtils {
    private val timeFormatter = DateTimeFormatter.ofPattern("h:mm a")
    private val dayHeaderFormatter = DateTimeFormatter.ofPattern("EEEE, MMM d")
    private val shortDayFormatter = DateTimeFormatter.ofPattern("EEE, MMM d")
    private val isoUtcFormatter = DateTimeFormatter.ISO_INSTANT

    fun parseIsoInstant(value: String?): Instant? {
        if (value.isNullOrBlank()) return null
        return runCatching { Instant.parse(value) }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(value).toInstant() }.getOrNull()
    }

    fun formatIsoUtc(instant: Instant): String = isoUtcFormatter.format(instant)

    fun formatTime(instant: Instant?): String {
        if (instant == null) return ""
        return timeFormatter.format(instant.atZone(ZoneId.systemDefault()))
    }

    fun formatTimeRange(start: Instant?, end: Instant?): String {
        val s = formatTime(start)
        val e = formatTime(end)
        return when {
            s.isNotEmpty() && e.isNotEmpty() -> "$s – $e"
            s.isNotEmpty() -> s
            else -> ""
        }
    }

    fun formatDayLabel(dayOffset: Int, instant: Instant): String {
        val zdt = instant.atZone(ZoneId.systemDefault())
        return when (dayOffset) {
            0 -> "Today"
            1 -> "Tomorrow"
            else -> shortDayFormatter.format(zdt)
        }
    }

    fun formatFullDayHeading(instant: Instant): String {
        val zone = ZoneId.systemDefault()
        val date = instant.atZone(zone).toLocalDate()
        val today = java.time.LocalDate.now(zone)
        return when (date) {
            today -> "Today • ${shortDayFormatter.format(date)}"
            today.plusDays(1) -> "Tomorrow • ${shortDayFormatter.format(date)}"
            else -> dayHeaderFormatter.format(date)
        }
    }

    fun formatDurationMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600
        val minutes = (totalSec % 3600) / 60
        val seconds = totalSec % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }
}
