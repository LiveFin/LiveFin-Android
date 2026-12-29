package com.livefin.android.data.sports

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

enum class SupportedLeague(val espnSlug: String, val displayName: String, val groupsParam: String? = null) {
    NCAAF("football/college-football", "NCAAF", "80"),
    NFL("football/nfl", "NFL"),
    NBA("basketball/nba", "NBA"),
    NCAAM("basketball/mens-college-basketball", "NCAAM", "50"),
    MLB("baseball/mlb", "MLB"),
    NHL("hockey/nhl", "NHL"),
    MLS("soccer/usa.1", "MLS"),
    EPL("soccer/eng.1", "Premier League")
}

data class MatchQuery(
    val league: SupportedLeague,
    val homeTeamRaw: String,
    val awayTeamRaw: String,
    val isPregame: Boolean = false,
    val isPostgame: Boolean = false
)

data class TeamScoreInfo(
    val displayName: String,
    val shortDisplayName: String,
    val abbreviation: String,
    val score: String,
    val rank: Int? = null,
    val logoUrl: String? = null,
    val record: String? = null,
    val lineScores: List<String> = emptyList()
)

data class LiveGameScore(
    val league: SupportedLeague,
    val home: TeamScoreInfo,
    val away: TeamScoreInfo,
    val statusState: String, // "pre", "in", "post"
    val statusDetail: String,
    val venue: String? = null,
    val broadcast: String? = null,
    val oddsDetails: String? = null,
    val overUnder: Double? = null
) {
    val isLive: Boolean get() = statusState.equals("in", ignoreCase = true)
    val isFinal: Boolean get() = statusState.equals("post", ignoreCase = true)
}

/**
 * Direct Kotlin port of LiveFin's SportsEngine.swift:
 * detects live sports matchups from EPG metadata and fetches live scores,
 * period linescores, rankings, venue, and odds from ESPN's public scoreboard API.
 */
object SportsEngine {
    private val talkShowKeywords = listOf(
        "sportscenter", "first take", "pti", "pardon the interruption", "around the horn",
        "get up", "nfl live", "college gameday", "pat mcafee", "inside the nba",
        "undisputed", "the herd", "good morning football", "gmfb", "30 for 30",
        "highlights", "recap", "countdown", "nfl network now", "nba today", "mlb tonight",
        "nhl tonight", "first things first", "speak", "highly questionable", "outside the lines",
        "e:60", "real sports", "sc featured", "sportsnation", "the jump", "total access",
        "gameday final", "fantasy focus", "draft"
    )

    private val noisePatterns = listOf(
        Regex("\\b(nfl|nba|mlb|nhl|mls|epl|ncaaf|ncaam|ncaa|college)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(football|basketball|baseball|hockey|soccer|premier league)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(live|replay|encore|hd|4k|uhd|pregame|postgame|post-game|preview|presented by .*)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(sunday|monday|thursday)\\s+night\\b", RegexOption.IGNORE_CASE)
    )

    private val teamSeparatorRegex = Regex("\\s+(vs\\.?|v|at|@|-)\\s+", RegexOption.IGNORE_CASE)
    private val rankPrefixRegex = Regex("(#|No\\.?)\\s*\\d+\\s*", RegexOption.IGNORE_CASE)
    private val parenInfoRegex = Regex("\\([^)]*\\)|\\[[^\\]]*\\]")

    private val teamAliases = mapOf(
        "fla st" to "florida state",
        "ole miss" to "mississippi",
        "uconn" to "connecticut",
        "pitt" to "pittsburgh",
        "usc" to "southern california",
        "bama" to "alabama",
        "lsu" to "louisiana state",
        "ucf" to "central florida",
        "byu" to "brigham young",
        "smu" to "southern methodist",
        "tcu" to "texas christian"
    )

    private val stopWords = setOf(
        "state", "tech", "city", "new", "san", "los", "fc", "sc", "united", "university",
        "college", "the", "of", "and", "at", "in", "north", "south", "east", "west",
        "central", "southern", "northern", "eastern", "western", "saint", "st"
    )

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }
    private val cacheMutex = Mutex()
    private val cache = mutableMapOf<MatchQuery, Pair<Long, LiveGameScore?>>()
    private val easternDateFmt = DateTimeFormatter.ofPattern("yyyyMMdd")

    fun parseQuery(
        title: String,
        subtitle: String? = null,
        channelName: String? = null,
        genres: List<String> = emptyList()
    ): MatchQuery? {
        val combined = listOfNotNull(title, subtitle, channelName, genres.joinToString(" "))
            .joinToString(" ")
            .lowercase()

        val hasMatchSep = teamSeparatorRegex.containsMatchIn(subtitle.orEmpty()) ||
            teamSeparatorRegex.containsMatchIn(title)
        val isPregame = combined.contains("pregame") || combined.contains("preview")
        val isPostgame = combined.contains("postgame") || combined.contains("post-game")

        if (talkShowKeywords.any { combined.contains(it) }) {
            if (!((isPregame || isPostgame) && hasMatchSep)) return null
        }

        val league = detectLeague(combined) ?: return null

        val sourceText = when {
            !subtitle.isNullOrBlank() && subtitle.length < 90 && teamSeparatorRegex.containsMatchIn(subtitle) -> subtitle
            teamSeparatorRegex.containsMatchIn(title) -> title
            else -> return null
        }

        val sanitized = sanitizeNoise(sourceText)
        val match = teamSeparatorRegex.find(sanitized) ?: return null
        val sep = match.groupValues[1].lowercase()
        val sideA = cleanTeamName(sanitized.substring(0, match.range.first))
        val sideB = cleanTeamName(sanitized.substring(match.range.last + 1))

        if (sideA.isBlank() || sideB.isBlank() || sideA.length >= 50 || sideB.length >= 50) return null

        return if (sep == "at" || sep == "@") {
            MatchQuery(league, homeTeamRaw = sideB, awayTeamRaw = sideA, isPregame, isPostgame)
        } else {
            MatchQuery(league, homeTeamRaw = sideA, awayTeamRaw = sideB, isPregame, isPostgame)
        }
    }

    private fun detectLeague(text: String): SupportedLeague? = when {
        text.contains("college football") || text.contains("ncaaf") || text.contains("cfp") ||
            (text.contains("football") && (text.contains("sec network") || text.contains("big ten") ||
                text.contains("btn") || text.contains("acc network") || text.contains("big 12") || text.contains("bowl"))) ->
            SupportedLeague.NCAAF
        text.contains("college basketball") || text.contains("ncaam") || text.contains("march madness") || text.contains("cbb") ->
            SupportedLeague.NCAAM
        text.contains("nfl") || text.contains("redzone") || text.contains("sunday night football") ||
            text.contains("monday night football") || text.contains("thursday night football") ->
            SupportedLeague.NFL
        text.contains("nba") || text.contains("wnba") -> SupportedLeague.NBA
        text.contains("mlb") || text.contains("major league baseball") -> SupportedLeague.MLB
        text.contains("nhl") || text.contains("hockey") -> SupportedLeague.NHL
        text.contains("mls") || text.contains("major league soccer") -> SupportedLeague.MLS
        text.contains("premier league") || text.contains("epl") -> SupportedLeague.EPL
        else -> null
    }

    private fun sanitizeNoise(input: String): String {
        var out = input
        for (pattern in noisePatterns) {
            out = pattern.replace(out, " ")
        }
        return out.replace(Regex("[:|]"), " ").replace(Regex("\\s+"), " ").trim()
    }

    fun cleanTeamName(raw: String): String {
        var cleaned = parenInfoRegex.replace(raw, " ")
        cleaned = rankPrefixRegex.replace(cleaned, " ")
        return cleaned.replace(Regex("\\s+"), " ").trim(' ', '-', ':')
    }

    fun normalizeTeam(raw: String): String {
        var s = raw.lowercase()
            .replace("&", "and")
            .replace("st.", "state")
            .replace("st ", "state ")
        teamAliases.forEach { (alias, full) ->
            if (s.contains(alias)) s = s.replace(alias, full)
        }
        return s.replace(Regex("[^a-z0-9 ]"), "").replace(Regex("\\s+"), " ").trim()
    }

    fun matchesTeam(queryRaw: String, candidates: List<String>): Boolean {
        val normQ = normalizeTeam(queryRaw)
        if (normQ.isBlank()) return false
        val qTokens = normQ.split(" ").filter { it.length > 2 && it !in stopWords }.toSet()

        for (cand in candidates) {
            val normC = normalizeTeam(cand)
            if (normC.isBlank()) continue
            if (normQ == normC || normQ.contains(normC) || normC.contains(normQ)) return true
            val cTokens = normC.split(" ").filter { it.length > 2 && it !in stopWords }.toSet()
            if (qTokens.isNotEmpty() && qTokens.intersect(cTokens).isNotEmpty()) return true
        }
        return false
    }

    suspend fun resolveLiveScore(query: MatchQuery): LiveGameScore? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cacheMutex.withLock {
            cache[query]?.let { (ts, cached) ->
                if (now - ts < 10_000L) return@withContext cached
            }
        }

        val dateStr = easternDateFmt.format(ZonedDateTime.now(ZoneId.of("America/New_York")))
        val base = "https://site.api.espn.com/apis/site/v2/sports/${query.league.espnSlug}/scoreboard"
        val groupsSuffix = query.league.groupsParam?.let { "&groups=$it" }.orEmpty()

        val urls = buildList {
            add("$base?dates=$dateStr&limit=250$groupsSuffix")
            add("$base?limit=250$groupsSuffix")
            if (query.league == SupportedLeague.NCAAF) {
                add("$base?dates=$dateStr&limit=250")
            }
        }

        var found: LiveGameScore? = null
        for (url in urls) {
            found = fetchAndMatchScoreboard(url, query)
            if (found != null) break
        }

        cacheMutex.withLock {
            cache[query] = System.currentTimeMillis() to found
        }
        found
    }

    private fun fetchAndMatchScoreboard(url: String, query: MatchQuery): LiveGameScore? {
        val body = runCatching {
            httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()
            }
        }.getOrNull() ?: return null

        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val events = root["events"]?.jsonArray ?: return null

        for (eventEl in events) {
            val event = eventEl.jsonObject
            val comp = event["competitions"]?.jsonArray?.firstOrNull()?.jsonObject ?: continue
            val competitors = comp["competitors"]?.jsonArray ?: continue
            if (competitors.size < 2) continue

            val homeObj = competitors.firstOrNull { it.jsonObject["homeAway"]?.jsonPrimitive?.contentOrNull == "home" }?.jsonObject
                ?: competitors[0].jsonObject
            val awayObj = competitors.firstOrNull { it.jsonObject["homeAway"]?.jsonPrimitive?.contentOrNull == "away" }?.jsonObject
                ?: competitors[1].jsonObject

            val homeNames = extractTeamNames(homeObj)
            val awayNames = extractTeamNames(awayObj)

            val directMatch = matchesTeam(query.homeTeamRaw, homeNames) && matchesTeam(query.awayTeamRaw, awayNames)
            val swappedMatch = matchesTeam(query.homeTeamRaw, awayNames) && matchesTeam(query.awayTeamRaw, homeNames)

            if (directMatch || swappedMatch) {
                val statusType = comp["status"]?.jsonObject?.get("type")?.jsonObject
                val state = statusType?.get("state")?.jsonPrimitive?.contentOrNull ?: "pre"
                val detail = statusType?.get("shortDetail")?.jsonPrimitive?.contentOrNull
                    ?: statusType?.get("description")?.jsonPrimitive?.contentOrNull.orEmpty()
                val venue = comp["venue"]?.jsonObject?.get("fullName")?.jsonPrimitive?.contentOrNull
                val broadcast = comp["broadcasts"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("names")?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull
                val oddsObj = comp["odds"]?.jsonArray?.firstOrNull()?.jsonObject
                val oddsDetails = oddsObj?.get("details")?.jsonPrimitive?.contentOrNull
                val overUnder = oddsObj?.get("overUnder")?.jsonPrimitive?.doubleOrNull

                return LiveGameScore(
                    league = query.league,
                    home = parseTeamInfo(homeObj),
                    away = parseTeamInfo(awayObj),
                    statusState = state,
                    statusDetail = detail,
                    venue = venue,
                    broadcast = broadcast,
                    oddsDetails = oddsDetails,
                    overUnder = overUnder
                )
            }
        }
        return null
    }

    private fun extractTeamNames(compObj: JsonObject): List<String> {
        val team = compObj["team"]?.jsonObject ?: return emptyList()
        return listOfNotNull(
            team["displayName"]?.jsonPrimitive?.contentOrNull,
            team["shortDisplayName"]?.jsonPrimitive?.contentOrNull,
            team["abbreviation"]?.jsonPrimitive?.contentOrNull,
            team["location"]?.jsonPrimitive?.contentOrNull,
            team["name"]?.jsonPrimitive?.contentOrNull
        )
    }

    private fun parseTeamInfo(compObj: JsonObject): TeamScoreInfo {
        val team = compObj["team"]?.jsonObject
        val rank = compObj["curatedRank"]?.jsonObject?.get("current")?.jsonPrimitive?.intOrNull
            ?.takeIf { it in 1..25 }
            ?: compObj["rank"]?.jsonPrimitive?.intOrNull?.takeIf { it in 1..25 }
        val logo = team?.get("logo")?.jsonPrimitive?.contentOrNull
            ?: team?.get("logos")?.jsonArray?.firstOrNull()?.jsonObject?.get("href")?.jsonPrimitive?.contentOrNull
        val record = compObj["records"]?.jsonArray
            ?.firstOrNull { it.jsonObject["type"]?.jsonPrimitive?.contentOrNull == "total" }
            ?.jsonObject?.get("summary")?.jsonPrimitive?.contentOrNull
            ?: compObj["records"]?.jsonArray?.firstOrNull()?.jsonObject?.get("summary")?.jsonPrimitive?.contentOrNull
        val lineScores = compObj["linescores"]?.jsonArray?.mapNotNull {
            it.jsonObject["displayValue"]?.jsonPrimitive?.contentOrNull
                ?: it.jsonObject["value"]?.jsonPrimitive?.intOrNull?.toString()
        }.orEmpty()

        return TeamScoreInfo(
            displayName = team?.get("displayName")?.jsonPrimitive?.contentOrNull ?: "",
            shortDisplayName = team?.get("shortDisplayName")?.jsonPrimitive?.contentOrNull ?: "",
            abbreviation = team?.get("abbreviation")?.jsonPrimitive?.contentOrNull ?: "",
            score = compObj["score"]?.jsonPrimitive?.contentOrNull ?: "0",
            rank = rank,
            logoUrl = logo,
            record = record,
            lineScores = lineScores
        )
    }
}
