package com.livefin.android

import com.livefin.android.data.api.JellyfinUrlUtils
import com.livefin.android.data.demo.DemoData
import com.livefin.android.data.model.BaseItemDto
import com.livefin.android.data.model.LiveTvChannelDto
import com.livefin.android.data.model.StreamingQuality
import com.livefin.android.data.sports.SportsEngine
import com.livefin.android.data.sports.SupportedLeague
import org.junit.Assert.*
import org.junit.Test

class LiveFinCoreTest {

    @Test
    fun normalizeServerUrl_handlesLocalIpsAndDomains() {
        assertEquals("http://192.168.1.50:8096", JellyfinUrlUtils.normalizeServerUrl("192.168.1.50:8096/"))
        assertEquals("http://localhost:8096", JellyfinUrlUtils.normalizeServerUrl("  localhost:8096/// "))
        assertEquals("http://jellyfin.local:8096", JellyfinUrlUtils.normalizeServerUrl("jellyfin.local:8096"))
        assertEquals("https://tv.example.com", JellyfinUrlUtils.normalizeServerUrl("tv.example.com/"))
        assertEquals("https://tv.example.com/jellyfin", JellyfinUrlUtils.normalizeServerUrl("https://tv.example.com/jellyfin/"))
    }

    @Test
    fun buildAuthorizationHeader_formatsModernJellyfinV12Header() {
        val withoutToken = JellyfinUrlUtils.buildAuthorizationHeader(
            device = "Pixel 9",
            deviceId = "abc-123",
            version = "2.5.0",
            token = null
        )
        assertEquals(
            "MediaBrowser Client=\"LiveFin\", Device=\"Pixel 9\", DeviceId=\"abc-123\", Version=\"2.5.0\"",
            withoutToken
        )

        val withToken = JellyfinUrlUtils.buildAuthorizationHeader(
            device = "Pixel 9",
            deviceId = "abc-123",
            version = "2.5.0",
            token = "secret-tok"
        )
        assertTrue(withToken.contains("Token=\"secret-tok\""))
        assertTrue(withToken.startsWith("MediaBrowser "))
    }

    @Test
    fun streamUrlUtilities_preserveBasePathAndRewriteLocalhost() {
        assertEquals(
            "https://tv.example.com/jf/Videos/1/master.m3u8",
            JellyfinUrlUtils.buildAbsoluteUrl("https://tv.example.com/jf", "/jf/Videos/1/master.m3u8")
        )
        assertEquals(
            "http://192.168.1.10:8096/live/stream.m3u8",
            JellyfinUrlUtils.replaceLocalhostWithServerHost(
                "http://127.0.0.1:8096/live/stream.m3u8",
                "http://192.168.1.10:8096"
            )
        )
        val withKey = JellyfinUrlUtils.ensureApiKeyParam("https://tv.example.com/live.m3u8?LiveStreamId=ls123", "tok99")
        assertTrue(withKey.contains("ApiKey=tok99"))
        assertEquals("ls123", JellyfinUrlUtils.extractQueryParamIgnoreCase(withKey, "livestreamid"))
    }

    @Test
    fun sportsEngine_parsesLeaguesMatchupsAndFiltersTalkShows() {
        // Talk show should be blocked
        assertNull(SportsEngine.parseQuery("SportsCenter", "NFL Highlights", "ESPN"))
        assertNull(SportsEngine.parseQuery("First Take", "NBA Debate", "ESPN"))

        // NFL matchup with @ separator (away @ home)
        val nfl = SportsEngine.parseQuery("NFL Football", "Buffalo Bills at Kansas City Chiefs", "CBS")
        assertNotNull(nfl)
        assertEquals(SupportedLeague.NFL, nfl!!.league)
        assertEquals("Buffalo Bills", nfl.awayTeamRaw)
        assertEquals("Kansas City Chiefs", nfl.homeTeamRaw)

        // NCAAF matchup with rankings & records stripped
        val cfb = SportsEngine.parseQuery(
            "College Football",
            "#5 Ole Miss (9-1) vs. No. 12 Fla St (8-2)",
            "SEC Network"
        )
        assertNotNull(cfb)
        assertEquals(SupportedLeague.NCAAF, cfb!!.league)
        assertTrue(SportsEngine.matchesTeam(cfb.homeTeamRaw, listOf("Mississippi Rebels", "MISS")))
        assertTrue(SportsEngine.matchesTeam(cfb.awayTeamRaw, listOf("Florida State Seminoles", "FSU")))
    }

    @Test
    fun demoData_andModelsWorkAsExpected() {
        assertEquals(5, DemoData.demoChannels.size)
        val programs = DemoData.buildDemoPrograms(0)
        assertTrue(programs.size >= 20)

        assertEquals(140_000_000, StreamingQuality.HIGHEST.maxBitrate)
        assertEquals(8_000_000, StreamingQuality.P1080.maxBitrate)

        val ep = BaseItemDto(
            id = "ep1",
            name = "Pilot",
            seriesName = "Test Show",
            parentIndexNumber = 1,
            indexNumber = 2,
            isNew = true,
            isRepeat = false
        )
        assertEquals("S01E02", ep.formattedEpisodeCode)
        assertTrue(ep.isNewEpisode)
        assertTrue(ep.isLikelySeries)

        val chA = LiveTvChannelDto(id = "a", name = "CBS", number = "2.1")
        val chB = LiveTvChannelDto(id = "b", name = "NBC", number = "11.1")
        assertTrue(chA.naturalNumberKey < chB.naturalNumberKey)
    }
}
