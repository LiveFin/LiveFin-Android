package com.livefin.android.data.demo

import com.livefin.android.data.api.JellyfinApiClient
import com.livefin.android.data.model.BaseItemDto
import com.livefin.android.data.model.DateTimeUtils
import com.livefin.android.data.model.LiveTvChannelDto
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Port of LiveFin's DemoChannel.swift:
 * provides 5 live public HLS test channels, synthetic EPG schedules,
 * and anonymous public library browsing against https://demo.jellyfin.org/stable.
 */
object DemoData {
    const val DEMO_SERVER_URL = "https://demo.jellyfin.org/stable"

    val demoChannels: List<LiveTvChannelDto> = listOf(
        LiveTvChannelDto(
            id = "demo-1",
            name = "Demo News",
            number = "101",
            demoStreamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"
        ),
        LiveTvChannelDto(
            id = "demo-2",
            name = "Demo Sports",
            number = "102",
            demoStreamUrl = "https://bitdash-a.akamaihd.net/content/sintel/hls/playlist.m3u8"
        ),
        LiveTvChannelDto(
            id = "demo-3",
            name = "Demo Kids",
            number = "103",
            demoStreamUrl = "https://mojenovosti.com/stream/test.m3u8"
        ),
        LiveTvChannelDto(
            id = "demo-4",
            name = "Demo Movies",
            number = "104",
            demoStreamUrl = "https://cph-p2p-msl.akamaized.net/hls/live/2000341/test/master.m3u8"
        ),
        LiveTvChannelDto(
            id = "demo-5",
            name = "Demo Music",
            number = "105",
            demoStreamUrl = "https://test-streams.mux.dev/pts_shift/master.m3u8"
        )
    )

    fun buildDemoPrograms(dayOffset: Int = 0): List<BaseItemDto> {
        val zone = ZoneId.systemDefault()
        val nowHour = Instant.now().atZone(zone)
            .truncatedTo(ChronoUnit.HOURS)
            .plusDays(dayOffset.toLong())
            .toInstant()

        val result = mutableListOf<BaseItemDto>()
        demoChannels.forEach { channel ->
            for (slot in 0 until 8) {
                val start = nowHour.plus((slot * 30).toLong(), ChronoUnit.MINUTES)
                val end = start.plus(30, ChronoUnit.MINUTES)
                val title = when (channel.id) {
                    "demo-1" -> listOf("World Desk Live", "Market Pulse", "Evening Briefing", "Tech Horizon")[slot % 4]
                    "demo-2" -> listOf("Championship Live", "Courtside Countdown", "Gridiron Final", "Matchday Replay")[slot % 4]
                    "demo-3" -> listOf("Cartoon Clubhouse", "Space Explorers", "Animal Friends", "Storybook Hour")[slot % 4]
                    "demo-4" -> listOf("Cinema Showcase", "Sintel Director's Cut", "Indie Spotlight", "Late Night Feature")[slot % 4]
                    else -> listOf("Top 40 Live", "Acoustic Sessions", "Indie Beats", "Midnight Synth")[slot % 4]
                }
                result.add(
                    BaseItemDto(
                        id = "${channel.id}-d${dayOffset}-s$slot",
                        name = title,
                        episodeTitle = "${channel.name} • Live Stream Demo",
                        overview = "Sample Live TV program on ${channel.name} showcasing LiveFin's EPG guide and HLS player.",
                        channelId = channel.id,
                        channelName = channel.name,
                        startDate = DateTimeUtils.formatIsoUtc(start),
                        endDate = DateTimeUtils.formatIsoUtc(end),
                        isNews = channel.id == "demo-1",
                        isSports = channel.id == "demo-2",
                        isKids = channel.id == "demo-3",
                        isMovie = channel.id == "demo-4",
                        isSeries = channel.id != "demo-4",
                        isNew = slot == 0,
                        genres = when (channel.id) {
                            "demo-1" -> listOf("News")
                            "demo-2" -> listOf("Sports")
                            "demo-3" -> listOf("Kids", "Animation")
                            "demo-4" -> listOf("Movie", "Adventure")
                            else -> listOf("Music")
                        }
                    )
                )
            }
        }
        return result
    }

    fun demoChannelsWithCurrentPrograms(): List<LiveTvChannelDto> {
        val programs = buildDemoPrograms(0)
        return demoChannels.map { ch ->
            val current = programs.firstOrNull { it.channelId == ch.id && it.isCurrentlyAiring }
                ?: programs.firstOrNull { it.channelId == ch.id }
            ch.copy(currentProgram = current)
        }
    }

    suspend fun createAuthenticatedDemoLibraryClient(): JellyfinApiClient? {
        val client = JellyfinApiClient(
            deviceId = "LiveFinAndroidDemoDevice",
            deviceName = "LiveFin Demo Android",
            clientVersion = "2.5.0"
        )
        val login = client.authenticateByName(DEMO_SERVER_URL, "demo", "").getOrNull() ?: return null
        client.configure(DEMO_SERVER_URL, login.accessToken, login.user.id)
        return client
    }
}
