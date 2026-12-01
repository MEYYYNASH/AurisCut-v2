package com.auriscut.app.data.repository

import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

enum class MusicSourcePlatform(val label: String) {
    YOUTUBE("YouTube"),
    TIKTOK("TikTok"),
    DIRECT_LINK("Audio Link")
}

data class OnlineAudioTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkUrl: String,
    val previewAudioUrl: String,
    val youtubeSearchQuery: String,
    val sourcePlatform: MusicSourcePlatform = MusicSourcePlatform.YOUTUBE,
    val popularityScore: Long = 100L,
    val popularityBadge: String = "Popular",
    val viewsLabel: String = "2.4M views",
    val sourceLink: String? = null,
    val youtubeVideoId: String? = null,
    val backupVideoStreamUrl: String? = null,
    val streamUserAgent: String? = null,
    val streamReferer: String? = null,
    val streamCookie: String? = null,
    val needsAudioDemux: Boolean = false
)

data class ResolvedMusicLinkResult(
    val platform: MusicSourcePlatform,
    val originalUrl: String,
    val resolvedTitle: String,
    val resolvedAuthor: String,
    val thumbnailUrl: String,
    val primaryTrack: OnlineAudioTrack,
    val relatedTracks: List<OnlineAudioTrack>
)

/**
 * Real YouTube & TikTok audio stream resolver, downloader, and popular-first song search engine.
 * - Extracts the EXACT real audio stream from pasted YouTube links (`youtube.com/watch`, `youtu.be`, `shorts`, `music.youtube.com`)
 *   using YouTube InnerTube Player API (`ANDROID_VR`, `IOS`, `ANDROID_TESTSUITE`, `ANDROID`) + Piped/Invidious fallback.
 * - Extracts the EXACT real audio/sound stream from pasted TikTok links (`tiktok.com`, `vt.tiktok.com`, `vm.tiktok.com`)
 *   using TikWM API, Tiklydown API, and direct TikTok web rehydration JSON, plus hardware `.mp4 -> .m4a` audio demuxing via
 *   `MediaExtractor` + `MediaMuxer` when a TikTok sound is muxed inside the video stream.
 * - Searches real YouTube songs ranked by popularity/views first via YouTube InnerTube Search, with iTunes Search backup.
 */
object AudioSearchRepository {

    private const val DEFAULT_MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    private const val ANDROID_VR_UA =
        "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    private const val IOS_YOUTUBE_UA =
        "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)"
    private const val ANDROID_TESTSUITE_UA =
        "com.google.android.youtube/1.9 (Linux; U; Android 11) gzip"
    private const val ANDROID_YOUTUBE_UA =
        "com.google.android.youtube/19.44.38 (Linux; U; Android 14) gzip"

    private val LOW_PRIORITY_KEYWORDS = listOf(
        "karaoke",
        "tribute",
        "made famous by",
        "in the style of",
        "ringtone",
        "8-bit",
        "lullaby version",
        "silent track"
    )

    // In-memory cache of downloaded preview/project files by track ID so Preview -> Add is instant
    private val downloadedFileCache = mutableMapOf<String, String>()

    /**
     * Extracts a URL from pasted text (supports full https:// links as well as scheme-less
     * youtu.be/..., youtube.com/..., tiktok.com/..., vt.tiktok.com/..., vm.tiktok.com/...).
     */
    fun extractUrlFromText(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        val fullUrlRegex = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
        fullUrlRegex.find(trimmed)?.value?.let { return it.trimEnd('.', ',', ';', ')') }

        val domainUrlRegex = Regex(
            """(?:www\.|m\.|music\.|vt\.|vm\.)?(?:youtube\.com|youtu\.be|tiktok\.com)/[^\s"'<>]+""",
            RegexOption.IGNORE_CASE
        )
        domainUrlRegex.find(trimmed)?.value?.let { matched ->
            return "https://${matched.trimEnd('.', ',', ';', ')')}"
        }
        return null
    }

    /**
     * Detects whether user input contains a YouTube, TikTok, or direct audio link.
     */
    fun detectPlatformFromInput(input: String): MusicSourcePlatform? {
        val url = extractUrlFromText(input)?.lowercase(Locale.US) ?: return null
        return when {
            url.contains("tiktok.com") -> MusicSourcePlatform.TIKTOK
            url.contains("youtube.com") || url.contains("youtu.be") -> MusicSourcePlatform.YOUTUBE
            url.endsWith(".mp3") || url.endsWith(".m4a") || url.endsWith(".wav") ||
                url.endsWith(".aac") || url.endsWith(".ogg") -> MusicSourcePlatform.DIRECT_LINK
            url.startsWith("http://") || url.startsWith("https://") -> MusicSourcePlatform.DIRECT_LINK
            else -> null
        }
    }

    /**
     * Extracts the 11-character YouTube video ID from any YouTube URL format.
     */
    fun extractYouTubeVideoId(url: String): String? {
        val cleaned = extractUrlFromText(url) ?: url.trim()
        val patterns = listOf(
            Regex("""(?:youtu\.be/|youtube\.com/(?:shorts|embed|live|v)/)([a-zA-Z0-9_-]{11})"""),
            Regex("""[?&]v=([a-zA-Z0-9_-]{11})""")
        )
        for (p in patterns) {
            val match = p.find(cleaned)
            if (match != null) return match.groupValues[1]
        }
        if (cleaned.matches(Regex("""^[a-zA-Z0-9_-]{11}$"""))) {
            return cleaned
        }
        return null
    }

    /**
     * Searches songs on YouTube (and iTunes catalog fallback) and orders the most popular results first.
     */
    suspend fun searchSongs(
        query: String,
        popularFirst: Boolean = true,
        platformTag: MusicSourcePlatform = MusicSourcePlatform.YOUTUBE
    ): Result<List<OnlineAudioTrack>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

        // If the query itself is a pasted TikTok or YouTube link, resolve the link directly!
        if (detectPlatformFromInput(trimmed) != null) {
            return@withContext resolveMusicFromLink(trimmed).map { resolved ->
                listOf(resolved.primaryTrack) + resolved.relatedTracks
            }
        }

        runCatching {
            // 1. Primary: Real YouTube InnerTube song search
            val ytResults = runCatching {
                searchYouTubeInnerTube(trimmed)
            }.getOrDefault(emptyList())

            // 2. Secondary backup / enrichment if YouTube search returned empty
            val combined = if (ytResults.isNotEmpty()) {
                ytResults
            } else {
                fetchRawItunesTracks(trimmed, limit = 30, platformTag = platformTag)
            }

            if (combined.isEmpty()) return@runCatching emptyList()

            val ranked = if (popularFirst) {
                combined.sortedByDescending { it.popularityScore }
            } else {
                combined
            }

            ranked.mapIndexed { index, track ->
                val rankBadge = when (index) {
                    0 -> "#1 Popular"
                    1 -> "#2 Popular"
                    2 -> "#3 Popular"
                    in 3..7 -> "Popular Hit"
                    else -> "YouTube Audio"
                }
                track.copy(popularityBadge = rankBadge)
            }
        }
    }

    /**
     * Searches real YouTube videos/music via YouTube InnerTube `/youtubei/v1/search` and ranks popular songs first.
     */
    private fun searchYouTubeInnerTube(query: String): List<OnlineAudioTrack> {
        val endpoint = URL("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
        val payload = JSONObject().apply {
            put("query", query)
            put(
                "context",
                JSONObject().apply {
                    put(
                        "client",
                        JSONObject().apply {
                            put("clientName", "WEB")
                            put("clientVersion", "2.20241126.01.00")
                            put("hl", "en")
                            put("gl", "US")
                        }
                    )
                }
            )
        }

        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", DEFAULT_MOBILE_UA)
        }

        return try {
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            val renderers = mutableListOf<JSONObject>()
            collectVideoRenderers(root, renderers)

            val queryLower = query.lowercase(Locale.US)
            val queryWords = queryLower.split(Regex("\\s+")).filter { it.length >= 2 }

            buildList {
                renderers.forEachIndexed { index, vr ->
                    val videoId = vr.optString("videoId", "")
                    if (videoId.length != 11) return@forEachIndexed

                    val title = extractRunsText(vr.optJSONObject("title")).ifBlank { "YouTube Song" }
                    val author = extractRunsText(vr.optJSONObject("ownerText"))
                        .ifBlank { extractRunsText(vr.optJSONObject("longBylineText")) }
                        .ifBlank { extractRunsText(vr.optJSONObject("shortBylineText")) }
                        .ifBlank { "YouTube Music" }

                    val lengthStr = vr.optJSONObject("lengthText")?.optString("simpleText", "")
                        .orEmpty()
                        .ifBlank { extractRunsText(vr.optJSONObject("lengthText")) }
                    if (lengthStr.isBlank()) return@forEachIndexed // skip live streams with no duration
                    val durationMs = parseDurationTextToMs(lengthStr)
                    // Skip very long compilations (> 18 minutes) so real songs show first
                    if (durationMs > 18 * 60 * 1000L) return@forEachIndexed

                    val viewText = vr.optJSONObject("viewCountText")?.optString("simpleText", "")
                        .orEmpty()
                        .ifBlank { extractRunsText(vr.optJSONObject("viewCountText")) }
                        .ifBlank {
                            vr.optJSONObject("shortViewCountText")?.optString("simpleText", "").orEmpty()
                        }
                    val viewCount = parseViewCountText(viewText)
                    val viewsLabel = formatViewsCount(viewCount).ifBlank { viewText.ifBlank { "Popular" } }

                    val titleLower = title.lowercase(Locale.US)
                    val authorLower = author.lowercase(Locale.US)

                    // Compute popularity score combining real view count + query relevance
                    var score = (viewCount / 25_000L).coerceAtMost(5_000L) + ((30 - index).coerceAtLeast(0) * 40L)
                    if (titleLower.contains(queryLower)) score += 600L
                    val matchedWords = queryWords.count { w -> titleLower.contains(w) || authorLower.contains(w) }
                    score += matchedWords * 180L
                    if (titleLower.contains("official") || authorLower.contains("topic") || authorLower.contains("vevo")) {
                        score += 250L
                    }
                    val hasLowPriority = LOW_PRIORITY_KEYWORDS.any { kw ->
                        titleLower.contains(kw) && !queryLower.contains(kw)
                    }
                    if (hasLowPriority) score -= 2500L

                    add(
                        OnlineAudioTrack(
                            id = "yt_$videoId",
                            title = title,
                            artist = author,
                            album = "YouTube",
                            durationMs = durationMs,
                            artworkUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                            previewAudioUrl = "", // Resolved directly from YouTube videoId on preview/download
                            youtubeSearchQuery = "$title $author",
                            sourcePlatform = MusicSourcePlatform.YOUTUBE,
                            popularityScore = score,
                            popularityBadge = "Popular",
                            viewsLabel = viewsLabel,
                            sourceLink = "https://www.youtube.com/watch?v=$videoId",
                            youtubeVideoId = videoId
                        )
                    )
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun collectVideoRenderers(node: Any?, out: MutableList<JSONObject>) {
        if (out.size >= 28) return
        when (node) {
            is JSONObject -> {
                if (node.has("videoRenderer")) {
                    node.optJSONObject("videoRenderer")?.let { out.add(it) }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k != "videoRenderer") {
                        collectVideoRenderers(node.opt(k), out)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectVideoRenderers(node.opt(i), out)
                }
            }
        }
    }

    private fun extractRunsText(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText", "")
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text", "").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun parseDurationTextToMs(text: String): Long {
        val parts = text.trim().split(":").mapNotNull { it.trim().toLongOrNull() }
        val seconds = when (parts.size) {
            3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
            2 -> parts[0] * 60L + parts[1]
            1 -> parts[0]
            else -> 30L
        }
        return (seconds * 1000L).coerceAtLeast(5_000L)
    }

    private fun parseViewCountText(text: String): Long {
        val clean = text.lowercase(Locale.US).replace(",", "").trim()
        val numRegex = Regex("""([0-9]+(?:\.[0-9]+)?)\s*([kmb])?""")
        val match = numRegex.find(clean) ?: return 0L
        val base = match.groupValues[1].toDoubleOrNull() ?: return 0L
        val mult = when (match.groupValues[2]) {
            "b" -> 1_000_000_000.0
            "m" -> 1_000_000.0
            "k" -> 1_000.0
            else -> 1.0
        }
        return (base * mult).toLong()
    }

    private fun formatViewsCount(views: Long): String {
        return when {
            views >= 1_000_000_000L -> String.format(Locale.US, "%.1fB views", views / 1_000_000_000.0)
            views >= 1_000_000L -> String.format(Locale.US, "%.1fM views", views / 1_000_000.0)
            views >= 1_000L -> String.format(Locale.US, "%.1fK views", views / 1_000.0)
            views > 0L -> "$views views"
            else -> ""
        }
    }

    /**
     * Resolves a pasted TikTok or YouTube (or direct audio) link into the EXACT audio stream from that link!
     */
    suspend fun resolveMusicFromLink(rawInput: String): Result<ResolvedMusicLinkResult> = withContext(Dispatchers.IO) {
        val extractedUrl = extractUrlFromText(rawInput)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Please paste a valid TikTok or YouTube link (e.g. https://vt.tiktok.com/... or https://youtu.be/...)")
            )

        val platform = detectPlatformFromInput(extractedUrl) ?: MusicSourcePlatform.YOUTUBE

        runCatching {
            when (platform) {
                MusicSourcePlatform.TIKTOK -> resolveExactTikTokLink(extractedUrl)
                MusicSourcePlatform.YOUTUBE -> resolveExactYouTubeLink(extractedUrl)
                MusicSourcePlatform.DIRECT_LINK -> resolveDirectAudioLink(extractedUrl)
            }
        }
    }

    // ── EXACT YOUTUBE LINK AUDIO EXTRACTOR ────────────────────────────────────────
    private data class YouTubeExtractedStream(
        val videoId: String,
        val title: String,
        val author: String,
        val durationMs: Long,
        val viewCount: Long,
        val thumbnailUrl: String,
        val audioStreamUrl: String,
        val backupVideoStreamUrl: String?,
        val userAgent: String,
        val needsAudioDemux: Boolean
    )

    private fun resolveExactYouTubeLink(url: String): ResolvedMusicLinkResult {
        // Follow short links or redirects if videoId isn't directly in the URL string
        val videoId = extractYouTubeVideoId(url)
            ?: extractYouTubeVideoId(resolveFinalRedirectUrl(url))
            ?: throw IllegalArgumentException("Could not find a valid YouTube video ID in this link.")

        val stream = extractYouTubeAudioStream(videoId)
            ?: throw IllegalStateException("Could not extract audio stream from this YouTube video. Check internet connection or try another link.")

        val viewsLabel = formatViewsCount(stream.viewCount).ifBlank { "YouTube Direct Audio" }
        val primaryTrack = OnlineAudioTrack(
            id = "yt_$videoId",
            title = stream.title,
            artist = stream.author,
            album = "YouTube Link Import",
            durationMs = stream.durationMs,
            artworkUrl = stream.thumbnailUrl,
            previewAudioUrl = stream.audioStreamUrl,
            youtubeSearchQuery = "${stream.title} ${stream.author}",
            sourcePlatform = MusicSourcePlatform.YOUTUBE,
            popularityScore = 10_000L,
            popularityBadge = "Exact YouTube Audio",
            viewsLabel = viewsLabel,
            sourceLink = url,
            youtubeVideoId = videoId,
            backupVideoStreamUrl = stream.backupVideoStreamUrl,
            streamUserAgent = stream.userAgent,
            needsAudioDemux = stream.needsAudioDemux
        )

        return ResolvedMusicLinkResult(
            platform = MusicSourcePlatform.YOUTUBE,
            originalUrl = url,
            resolvedTitle = stream.title,
            resolvedAuthor = stream.author,
            thumbnailUrl = stream.thumbnailUrl,
            primaryTrack = primaryTrack,
            relatedTracks = emptyList()
        )
    }

    private data class InnerTubeClientProfile(
        val clientName: String,
        val clientVersion: String,
        val clientIdHeader: String,
        val userAgent: String,
        val extraClientFields: Map<String, Any>
    )

    private val INNERTUBE_CLIENTS = listOf(
        InnerTubeClientProfile(
            clientName = "ANDROID_VR",
            clientVersion = "1.60.19",
            clientIdHeader = "28",
            userAgent = ANDROID_VR_UA,
            extraClientFields = mapOf(
                "deviceMake" to "Oculus",
                "deviceModel" to "Quest 3",
                "osName" to "Android",
                "osVersion" to "12L",
                "androidSdkVersion" to 32
            )
        ),
        InnerTubeClientProfile(
            clientName = "IOS",
            clientVersion = "19.45.4",
            clientIdHeader = "5",
            userAgent = IOS_YOUTUBE_UA,
            extraClientFields = mapOf(
                "deviceMake" to "Apple",
                "deviceModel" to "iPhone16,2",
                "osName" to "iPhone",
                "osVersion" to "18.1.0.22B83"
            )
        ),
        InnerTubeClientProfile(
            clientName = "ANDROID_TESTSUITE",
            clientVersion = "1.9",
            clientIdHeader = "30",
            userAgent = ANDROID_TESTSUITE_UA,
            extraClientFields = mapOf(
                "osName" to "Android",
                "osVersion" to "11",
                "androidSdkVersion" to 30
            )
        ),
        InnerTubeClientProfile(
            clientName = "ANDROID",
            clientVersion = "19.44.38",
            clientIdHeader = "3",
            userAgent = ANDROID_YOUTUBE_UA,
            extraClientFields = mapOf(
                "osName" to "Android",
                "osVersion" to "14",
                "androidSdkVersion" to 34
            )
        )
    )

    private fun extractYouTubeAudioStream(videoId: String): YouTubeExtractedStream? {
        // 1. Try YouTube InnerTube native player clients
        for (profile in INNERTUBE_CLIENTS) {
            val extracted = runCatching {
                queryInnerTubePlayer(videoId, profile)
            }.getOrNull()
            if (extracted != null && extracted.audioStreamUrl.isNotBlank()) {
                return extracted
            }
        }

        // 2. Fallback: Try public Piped API instances
        val pipedInstances = listOf(
            "https://pipedapi.kavin.rocks",
            "https://pipedapi.tokhmi.xyz",
            "https://pipedapi.moomoo.me",
            "https://pipedapi.smnz.de"
        )
        for (host in pipedInstances) {
            val extracted = runCatching {
                queryPipedStreams(host, videoId)
            }.getOrNull()
            if (extracted != null && extracted.audioStreamUrl.isNotBlank()) {
                return extracted
            }
        }

        // 3. Fallback: Try public Invidious API instances
        val invidiousInstances = listOf(
            "https://inv.nadeko.net",
            "https://invidious.nerdvpn.de",
            "https://yewtu.be"
        )
        for (host in invidiousInstances) {
            val extracted = runCatching {
                queryInvidiousStreams(host, videoId)
            }.getOrNull()
            if (extracted != null && extracted.audioStreamUrl.isNotBlank()) {
                return extracted
            }
        }

        return null
    }

    private fun queryInnerTubePlayer(videoId: String, profile: InnerTubeClientProfile): YouTubeExtractedStream? {
        val endpoint = URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
        val clientJson = JSONObject().apply {
            put("clientName", profile.clientName)
            put("clientVersion", profile.clientVersion)
            put("hl", "en")
            put("gl", "US")
            profile.extraClientFields.forEach { (k, v) -> put(k, v) }
        }
        val payload = JSONObject().apply {
            put("videoId", videoId)
            put("context", JSONObject().put("client", clientJson))
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }

        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 7000
            readTimeout = 7000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", profile.userAgent)
            setRequestProperty("X-YouTube-Client-Name", profile.clientIdHeader)
            setRequestProperty("X-YouTube-Client-Version", profile.clientVersion)
        }

        return try {
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)

            val streamingData = root.optJSONObject("streamingData") ?: return null
            val videoDetails = root.optJSONObject("videoDetails")
            val title = videoDetails?.optString("title", "")?.takeIf { it.isNotBlank() } ?: "YouTube Audio"
            val author = videoDetails?.optString("author", "")?.takeIf { it.isNotBlank() } ?: "YouTube"
            val lengthSec = videoDetails?.optString("lengthSeconds", "30")?.toLongOrNull() ?: 30L
            val viewCount = videoDetails?.optString("viewCount", "0")?.toLongOrNull() ?: 0L
            val thumb = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

            val adaptive = streamingData.optJSONArray("adaptiveFormats") ?: JSONArray()
            val muxed = streamingData.optJSONArray("formats") ?: JSONArray()

            var bestM4aUrl: String? = null
            var bestWebmAudioUrl: String? = null
            var bestMuxedMp4Url: String? = null

            for (i in 0 until adaptive.length()) {
                val fmt = adaptive.optJSONObject(i) ?: continue
                val url = fmt.optString("url", "")
                if (url.isBlank()) continue
                val itag = fmt.optInt("itag", 0)
                val mime = fmt.optString("mimeType", "").lowercase(Locale.US)

                if (itag == 140) {
                    bestM4aUrl = url
                    break
                } else if (mime.startsWith("audio/mp4") && bestM4aUrl == null) {
                    bestM4aUrl = url
                } else if (mime.startsWith("audio/") && bestWebmAudioUrl == null) {
                    bestWebmAudioUrl = url
                }
            }

            for (i in 0 until muxed.length()) {
                val fmt = muxed.optJSONObject(i) ?: continue
                val url = fmt.optString("url", "")
                if (url.isBlank()) continue
                val itag = fmt.optInt("itag", 0)
                val mime = fmt.optString("mimeType", "").lowercase(Locale.US)
                if (itag == 18 || mime.startsWith("video/mp4")) {
                    bestMuxedMp4Url = url
                    break
                }
            }

            val chosenUrl = bestM4aUrl ?: bestMuxedMp4Url ?: bestWebmAudioUrl ?: return null
            val needsDemux = (bestM4aUrl == null && chosenUrl == bestMuxedMp4Url)

            YouTubeExtractedStream(
                videoId = videoId,
                title = title,
                author = author,
                durationMs = (lengthSec * 1000L).coerceAtLeast(5_000L),
                viewCount = viewCount,
                thumbnailUrl = thumb,
                audioStreamUrl = chosenUrl,
                backupVideoStreamUrl = bestMuxedMp4Url,
                userAgent = profile.userAgent,
                needsAudioDemux = needsDemux
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun queryPipedStreams(host: String, videoId: String): YouTubeExtractedStream? {
        val conn = (URL("$host/streams/$videoId").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 6000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", DEFAULT_MOBILE_UA)
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            val root = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val title = root.optString("title", "YouTube Audio")
            val uploader = root.optString("uploader", "YouTube")
            val durationSec = root.optLong("duration", 30L).coerceAtLeast(5L)
            val views = root.optLong("views", 0L)
            val thumb = root.optString("thumbnailUrl", "https://i.ytimg.com/vi/$videoId/hqdefault.jpg")

            val audioStreams = root.optJSONArray("audioStreams") ?: JSONArray()
            var m4aUrl: String? = null
            var anyAudioUrl: String? = null
            for (i in 0 until audioStreams.length()) {
                val s = audioStreams.optJSONObject(i) ?: continue
                val url = s.optString("url", "")
                if (url.isBlank()) continue
                val mime = s.optString("mimeType", "").lowercase(Locale.US)
                if (mime.contains("mp4") || mime.contains("m4a")) {
                    m4aUrl = url
                    break
                } else if (anyAudioUrl == null) {
                    anyAudioUrl = url
                }
            }
            val chosen = m4aUrl ?: anyAudioUrl ?: return null
            YouTubeExtractedStream(
                videoId = videoId,
                title = title,
                author = uploader,
                durationMs = durationSec * 1000L,
                viewCount = views,
                thumbnailUrl = thumb,
                audioStreamUrl = chosen,
                backupVideoStreamUrl = null,
                userAgent = DEFAULT_MOBILE_UA,
                needsAudioDemux = false
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun queryInvidiousStreams(host: String, videoId: String): YouTubeExtractedStream? {
        val conn = (URL("$host/api/v1/videos/$videoId").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 6000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", DEFAULT_MOBILE_UA)
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            val root = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val title = root.optString("title", "YouTube Audio")
            val author = root.optString("author", "YouTube")
            val durationSec = root.optLong("lengthSeconds", 30L).coerceAtLeast(5L)
            val views = root.optLong("viewCount", 0L)

            val adaptive = root.optJSONArray("adaptiveFormats") ?: JSONArray()
            var m4aUrl: String? = null
            var anyAudioUrl: String? = null
            for (i in 0 until adaptive.length()) {
                val s = adaptive.optJSONObject(i) ?: continue
                val url = s.optString("url", "")
                if (url.isBlank()) continue
                val type = s.optString("type", "").lowercase(Locale.US)
                if (type.startsWith("audio/mp4")) {
                    m4aUrl = url
                    break
                } else if (type.startsWith("audio/") && anyAudioUrl == null) {
                    anyAudioUrl = url
                }
            }
            val chosen = m4aUrl ?: anyAudioUrl ?: return null
            YouTubeExtractedStream(
                videoId = videoId,
                title = title,
                author = author,
                durationMs = durationSec * 1000L,
                viewCount = views,
                thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                audioStreamUrl = chosen,
                backupVideoStreamUrl = null,
                userAgent = DEFAULT_MOBILE_UA,
                needsAudioDemux = false
            )
        } finally {
            conn.disconnect()
        }
    }

    // ── EXACT TIKTOK LINK AUDIO EXTRACTOR ─────────────────────────────────────────
    private data class TikTokExtractedStream(
        val id: String,
        val title: String,
        val author: String,
        val durationMs: Long,
        val coverUrl: String,
        val audioStreamUrl: String,
        val backupVideoStreamUrl: String?,
        val playCount: Long,
        val referer: String,
        val cookie: String?,
        val needsAudioDemux: Boolean
    )

    private fun resolveExactTikTokLink(url: String): ResolvedMusicLinkResult {
        val extracted = extractTikTokAudioStream(url)
            ?: throw IllegalStateException("Could not extract audio from this TikTok link. Make sure the TikTok video is public.")

        val viewsText = formatViewsCount(extracted.playCount).ifBlank { "TikTok Original Sound" }
        val primaryTrack = OnlineAudioTrack(
            id = "tt_${extracted.id}",
            title = extracted.title,
            artist = extracted.author,
            album = "TikTok Link Import",
            durationMs = extracted.durationMs,
            artworkUrl = extracted.coverUrl,
            previewAudioUrl = extracted.audioStreamUrl,
            youtubeSearchQuery = "${extracted.title} ${extracted.author}",
            sourcePlatform = MusicSourcePlatform.TIKTOK,
            popularityScore = 10_000L,
            popularityBadge = "Exact TikTok Sound",
            viewsLabel = viewsText,
            sourceLink = url,
            backupVideoStreamUrl = extracted.backupVideoStreamUrl,
            streamUserAgent = DEFAULT_MOBILE_UA,
            streamReferer = extracted.referer,
            streamCookie = extracted.cookie,
            needsAudioDemux = extracted.needsAudioDemux
        )

        return ResolvedMusicLinkResult(
            platform = MusicSourcePlatform.TIKTOK,
            originalUrl = url,
            resolvedTitle = extracted.title,
            resolvedAuthor = extracted.author,
            thumbnailUrl = extracted.coverUrl,
            primaryTrack = primaryTrack,
            relatedTracks = emptyList()
        )
    }

    private fun extractTikTokAudioStream(tiktokUrl: String): TikTokExtractedStream? {
        // Provider 1: TikWM API (returns direct MP3 audio stream + direct MP4 video stream)
        runCatching {
            queryTikWmApi(tiktokUrl)
        }.getOrNull()?.let { return it }

        // Provider 2: Tiklydown API
        runCatching {
            queryTiklydownApi(tiktokUrl)
        }.getOrNull()?.let { return it }

        // Provider 3: Direct TikTok Web Page JSON (__UNIVERSAL_DATA_FOR_REHYDRATION__)
        runCatching {
            scrapeTikTokWebPage(tiktokUrl)
        }.getOrNull()?.let { return it }

        return null
    }

    private fun normalizeTikWmUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> "https://www.tikwm.com$trimmed"
            else -> "https://www.tikwm.com/$trimmed"
        }
    }

    private fun queryTikWmApi(tiktokUrl: String): TikTokExtractedStream? {
        val encoded = URLEncoder.encode(tiktokUrl, "UTF-8")
        val endpoint = URL("https://www.tikwm.com/api/?url=$encoded&hd=1")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", DEFAULT_MOBILE_UA)
            setRequestProperty("Referer", "https://www.tikwm.com/")
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            if (root.optInt("code", -1) != 0) return null
            val data = root.optJSONObject("data") ?: return null

            val id = data.optString("id", UUID.randomUUID().toString())
            val musicInfo = data.optJSONObject("music_info")
            val authorObj = data.optJSONObject("author")

            val musicUrl = normalizeTikWmUrl(
                musicInfo?.optString("play", "").orEmpty().ifBlank { data.optString("music", "") }
            )
            val videoUrl = normalizeTikWmUrl(
                data.optString("play", "").ifBlank { data.optString("wmplay", "") }
            )

            val primaryStream = musicUrl.ifBlank { videoUrl }
            if (primaryStream.isBlank()) return null

            val musicTitle = musicInfo?.optString("title", "")?.trim().orEmpty()
            val videoCaption = data.optString("title", "").trim()
            val resolvedTitle = when {
                musicTitle.isNotBlank() && !musicTitle.startsWith("original sound", ignoreCase = true) -> musicTitle
                videoCaption.isNotBlank() -> videoCaption.take(65)
                musicTitle.isNotBlank() -> musicTitle
                else -> "TikTok Sound"
            }

            val resolvedAuthor = musicInfo?.optString("author", "")?.takeIf { it.isNotBlank() }
                ?: authorObj?.optString("nickname", "")?.takeIf { it.isNotBlank() }
                ?: authorObj?.optString("unique_id", "")?.takeIf { it.isNotBlank() }
                ?: "TikTok Creator"

            val cover = normalizeTikWmUrl(
                musicInfo?.optString("cover", "").orEmpty().ifBlank { data.optString("cover", "") }
            )
            val durationSec = (musicInfo?.optInt("duration", 0)?.takeIf { it > 0 }
                ?: data.optInt("duration", 30).takeIf { it > 0 }
                ?: 30)
            val playCount = data.optLong("play_count", 0L)

            TikTokExtractedStream(
                id = id,
                title = resolvedTitle,
                author = resolvedAuthor,
                durationMs = durationSec * 1000L,
                coverUrl = cover,
                audioStreamUrl = primaryStream,
                backupVideoStreamUrl = videoUrl.takeIf { it.isNotBlank() },
                playCount = playCount,
                referer = "https://www.tikwm.com/",
                cookie = null,
                needsAudioDemux = musicUrl.isBlank() && videoUrl.isNotBlank()
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun queryTiklydownApi(tiktokUrl: String): TikTokExtractedStream? {
        val encoded = URLEncoder.encode(tiktokUrl, "UTF-8")
        val endpoint = URL("https://api.tiklydown.eu.org/api/download?url=$encoded")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", DEFAULT_MOBILE_UA)
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            val root = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val id = root.optString("id", UUID.randomUUID().toString())
            val music = root.optJSONObject("music")
            val video = root.optJSONObject("video")
            val author = root.optJSONObject("author")

            val musicUrl = music?.optString("play_url", "").orEmpty()
            val videoUrl = video?.optString("noWatermark", "").orEmpty()
                .ifBlank { video?.optString("watermark", "").orEmpty() }
            val primaryStream = musicUrl.ifBlank { videoUrl }
            if (primaryStream.isBlank()) return null

            val title = music?.optString("title", "")?.takeIf { it.isNotBlank() }
                ?: root.optString("title", "").takeIf { it.isNotBlank() }
                ?: "TikTok Sound"
            val creator = music?.optString("author", "")?.takeIf { it.isNotBlank() }
                ?: author?.optString("name", "")?.takeIf { it.isNotBlank() }
                ?: "TikTok Creator"
            val cover = music?.optString("cover_large", "").orEmpty()
                .ifBlank { video?.optString("cover", "").orEmpty() }
            val durationSec = music?.optInt("duration", 30)?.takeIf { it > 0 } ?: 30

            TikTokExtractedStream(
                id = id,
                title = title,
                author = creator,
                durationMs = durationSec * 1000L,
                coverUrl = cover,
                audioStreamUrl = primaryStream,
                backupVideoStreamUrl = videoUrl.takeIf { it.isNotBlank() },
                playCount = 0L,
                referer = "https://www.tiktok.com/",
                cookie = null,
                needsAudioDemux = musicUrl.isBlank() && videoUrl.isNotBlank()
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun scrapeTikTokWebPage(tiktokUrl: String): TikTokExtractedStream? {
        var currentUrl = tiktokUrl
        val cookies = mutableListOf<String>()

        for (hop in 0 until 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 7000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", DEFAULT_MOBILE_UA)
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                setRequestProperty("Referer", "https://www.tiktok.com/")
                if (cookies.isNotEmpty()) {
                    setRequestProperty("Cookie", cookies.joinToString("; "))
                }
            }
            try {
                val code = conn.responseCode
                conn.headerFields["Set-Cookie"]?.forEach { rawCookie ->
                    val pair = rawCookie.substringBefore(';').trim()
                    if (pair.isNotBlank()) cookies.add(pair)
                }
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: break
                    currentUrl = if (loc.startsWith("http")) loc else URL(URL(currentUrl), loc).toString()
                    continue
                }
                if (code !in 200..299) return null
                val html = conn.inputStream.bufferedReader().use { it.readText() }
                val rehydrationRegex = Regex(
                    """<script[^>]*id="__UNIVERSAL_DATA_FOR_REHYDRATION__"[^>]*>(.*?)</script>""",
                    RegexOption.DOT_MATCHES_ALL
                )
                val jsonText = rehydrationRegex.find(html)?.groupValues?.get(1) ?: return null
                val root = JSONObject(jsonText)
                val defaultScope = root.optJSONObject("__DEFAULT_SCOPE__") ?: return null
                val videoDetail = defaultScope.optJSONObject("webapp.video-detail") ?: return null
                val itemStruct = videoDetail.optJSONObject("itemInfo")?.optJSONObject("itemStruct") ?: return null

                val id = itemStruct.optString("id", UUID.randomUUID().toString())
                val music = itemStruct.optJSONObject("music")
                val video = itemStruct.optJSONObject("video")
                val author = itemStruct.optJSONObject("author")

                val musicUrl = music?.optString("playUrl", "").orEmpty()
                val videoUrl = video?.optString("playAddr", "").orEmpty()
                    .ifBlank { video?.optString("downloadAddr", "").orEmpty() }
                val primaryStream = musicUrl.ifBlank { videoUrl }
                if (primaryStream.isBlank()) return null

                val title = music?.optString("title", "")?.takeIf { it.isNotBlank() }
                    ?: itemStruct.optString("desc", "").takeIf { it.isNotBlank() }
                    ?: "TikTok Sound"
                val creator = music?.optString("authorName", "")?.takeIf { it.isNotBlank() }
                    ?: author?.optString("nickname", "")?.takeIf { it.isNotBlank() }
                    ?: "TikTok"
                val cover = music?.optString("coverLarge", "").orEmpty()
                    .ifBlank { video?.optString("cover", "").orEmpty() }
                val durationSec = music?.optInt("duration", 30)?.takeIf { it > 0 } ?: 30

                return TikTokExtractedStream(
                    id = id,
                    title = title,
                    author = creator,
                    durationMs = durationSec * 1000L,
                    coverUrl = cover,
                    audioStreamUrl = primaryStream,
                    backupVideoStreamUrl = videoUrl.takeIf { it.isNotBlank() },
                    playCount = 0L,
                    referer = "https://www.tiktok.com/",
                    cookie = cookies.joinToString("; ").takeIf { it.isNotBlank() },
                    needsAudioDemux = musicUrl.isBlank() && videoUrl.isNotBlank()
                )
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    private fun resolveDirectAudioLink(extractedUrl: String): ResolvedMusicLinkResult {
        val fileName = Uri.parse(extractedUrl).lastPathSegment
            ?.substringBeforeLast('.')
            ?.replace(Regex("[_-]+"), " ")
            ?.ifBlank { "Imported Audio Link" }
            ?: "Imported Audio Link"
        val directTrack = OnlineAudioTrack(
            id = "direct_${UUID.randomUUID()}",
            title = fileName,
            artist = "Direct Audio Link",
            album = "Link Import",
            durationMs = 30_000L,
            artworkUrl = "",
            previewAudioUrl = extractedUrl,
            youtubeSearchQuery = fileName,
            sourcePlatform = MusicSourcePlatform.DIRECT_LINK,
            popularityScore = 999L,
            popularityBadge = "Direct Audio",
            viewsLabel = "Ready to preview",
            sourceLink = extractedUrl
        )
        return ResolvedMusicLinkResult(
            platform = MusicSourcePlatform.DIRECT_LINK,
            originalUrl = extractedUrl,
            resolvedTitle = fileName,
            resolvedAuthor = "Direct Audio Stream",
            thumbnailUrl = "",
            primaryTrack = directTrack,
            relatedTracks = emptyList()
        )
    }

    private fun resolveFinalRedirectUrl(url: String): String {
        var current = url
        for (i in 0 until 5) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", DEFAULT_MOBILE_UA)
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: break
                    current = if (loc.startsWith("http")) loc else URL(URL(current), loc).toString()
                } else {
                    break
                }
            } catch (_: Exception) {
                break
            } finally {
                conn.disconnect()
            }
        }
        return current
    }

    // ── DOWNLOAD & HARDWARE AUDIO DEMUXER (.MP4 -> .M4A) ─────────────────────────
    /**
     * Downloads the track's exact audio stream to a local file in `cacheDir` so `MediaPlayer` can
     * play it reliably without HTTP 403/redirect failures.
     */
    suspend fun ensurePlayablePreviewUrl(context: Context, track: OnlineAudioTrack): String = withContext(Dispatchers.IO) {
        val cachedPath = downloadedFileCache[track.id]
        if (cachedPath != null && File(cachedPath).let { it.exists() && it.length() > 512L }) {
            return@withContext cachedPath
        }
        val cacheDir = File(context.cacheDir, "audio_previews").apply { mkdirs() }
        val downloaded = downloadTrackToLocalFile(cacheDir, "preview_${abs(track.id.hashCode())}", track)
        downloadedFileCache[track.id] = downloaded.absolutePath
        downloaded.absolutePath
    }

    /**
     * Downloads the track's exact audio into the project's local media folder for timeline import.
     */
    suspend fun downloadPreviewToProject(
        context: Context,
        projectId: String,
        track: OnlineAudioTrack
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val outDir = File(context.filesDir, "media/$projectId").apply { mkdirs() }
            val safeName = "${track.title}_${track.artist}"
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .take(36)
                .ifBlank { "song" }

            // Reuse already-downloaded preview file if user previewed first!
            val cachedPath = downloadedFileCache[track.id]
            if (cachedPath != null) {
                val cachedFile = File(cachedPath)
                if (cachedFile.exists() && cachedFile.length() > 512L) {
                    val ext = cachedFile.extension.ifBlank { "m4a" }
                    val projectFile = File(outDir, "${safeName}_${System.currentTimeMillis()}.$ext")
                    cachedFile.copyTo(projectFile, overwrite = true)
                    return@runCatching Uri.fromFile(projectFile)
                }
            }

            val finalFile = downloadTrackToLocalFile(
                outDir = outDir,
                baseName = "${safeName}_${System.currentTimeMillis()}",
                track = track
            )
            downloadedFileCache[track.id] = finalFile.absolutePath
            Uri.fromFile(finalFile)
        }
    }

    private fun downloadTrackToLocalFile(
        outDir: File,
        baseName: String,
        track: OnlineAudioTrack
    ): File {
        var resolvedTrack = track

        // If this is a YouTube search result whose stream URL hasn't been fetched yet, extract it now!
        if (resolvedTrack.previewAudioUrl.isBlank() && !resolvedTrack.youtubeVideoId.isNullOrBlank()) {
            val ytStream = extractYouTubeAudioStream(resolvedTrack.youtubeVideoId!!)
            if (ytStream != null) {
                resolvedTrack = resolvedTrack.copy(
                    previewAudioUrl = ytStream.audioStreamUrl,
                    backupVideoStreamUrl = ytStream.backupVideoStreamUrl,
                    streamUserAgent = ytStream.userAgent,
                    needsAudioDemux = ytStream.needsAudioDemux
                )
            }
        }

        val primaryUrl = resolvedTrack.previewAudioUrl
        val backupUrl = resolvedTrack.backupVideoStreamUrl
        val ua = resolvedTrack.streamUserAgent ?: DEFAULT_MOBILE_UA
        val referer = resolvedTrack.streamReferer
        val cookie = resolvedTrack.streamCookie

        val tempRawFile = File(outDir, "${baseName}_raw.tmp")

        // 1. Try downloading the primary audio stream URL
        var downloadedOk = if (primaryUrl.isNotBlank()) {
            downloadStreamWithRedirects(
                streamUrl = primaryUrl,
                targetFile = tempRawFile,
                userAgent = ua,
                referer = referer,
                cookie = cookie
            )
        } else {
            false
        }

        // 2. If primary stream failed or was empty, and backupVideoStreamUrl (e.g. TikTok MP4 or YouTube itag 18) exists, download it!
        var usedBackupVideo = false
        if ((!downloadedOk || !isValidAudioOrVideoFile(tempRawFile)) && !backupUrl.isNullOrBlank() && backupUrl != primaryUrl) {
            tempRawFile.delete()
            downloadedOk = downloadStreamWithRedirects(
                streamUrl = backupUrl,
                targetFile = tempRawFile,
                userAgent = ua,
                referer = referer,
                cookie = cookie
            )
            usedBackupVideo = downloadedOk
        }

        if (!downloadedOk || !tempRawFile.exists() || tempRawFile.length() <= 512L) {
            tempRawFile.delete()
            throw IllegalStateException("Could not download audio stream from link. Please verify the link is public.")
        }

        // 3. Check if the downloaded file contains a video track (e.g. TikTok .mp4 or YouTube itag=18 .mp4).
        // If so, demux the pure audio track into an .m4a file using Android's MediaExtractor + MediaMuxer!
        val hasVideoTrack = resolvedTrack.needsAudioDemux || usedBackupVideo || fileHasVideoTrack(tempRawFile)
        if (hasVideoTrack) {
            val demuxedM4aFile = File(outDir, "$baseName.m4a")
            val demuxSuccess = extractAudioFromVideoToM4a(tempRawFile, demuxedM4aFile)
            if (demuxSuccess && demuxedM4aFile.exists() && demuxedM4aFile.length() > 512L) {
                tempRawFile.delete()
                return demuxedM4aFile
            }
        }

        // 4. Determine proper audio file extension (.m4a, .mp3, .webm, .wav)
        val ext = detectAudioExtension(primaryUrl, tempRawFile)
        val finalFile = File(outDir, "$baseName.$ext")
        if (tempRawFile.renameTo(finalFile)) {
            return finalFile
        }
        tempRawFile.copyTo(finalFile, overwrite = true)
        tempRawFile.delete()
        return finalFile
    }

    /**
     * Downloads a stream URL while manually following HTTP redirects (301/302/303/307/308) and preserving
     * `User-Agent`, `Referer`, and `Cookie` headers across redirects. Also supports fast chunked Range
     * requests for `googlevideo.com` adaptive streams.
     */
    private fun downloadStreamWithRedirects(
        streamUrl: String,
        targetFile: File,
        userAgent: String,
        referer: String?,
        cookie: String?
    ): Boolean {
        return runCatching {
            val isGoogleVideo = streamUrl.contains("googlevideo.com", ignoreCase = true)
            if (isGoogleVideo) {
                // Download googlevideo streams using chunked byte ranges (up to 12 MB) to bypass throttling
                val downloadedRange = downloadGoogleVideoInChunks(streamUrl, targetFile, userAgent)
                if (downloadedRange && targetFile.exists() && targetFile.length() > 1024L) {
                    return@runCatching true
                }
            }

            var currentUrl = streamUrl
            var redirectCount = 0
            while (redirectCount < 8) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", userAgent)
                    setRequestProperty("Accept", "*/*")
                    if (!referer.isNullOrBlank()) {
                        setRequestProperty("Referer", referer)
                    }
                    if (!cookie.isNullOrBlank()) {
                        setRequestProperty("Cookie", cookie)
                    }
                }
                try {
                    val code = conn.responseCode
                    if (code in listOf(301, 302, 303, 307, 308)) {
                        val loc = conn.getHeaderField("Location") ?: return@runCatching false
                        currentUrl = if (loc.startsWith("http")) loc else URL(URL(currentUrl), loc).toString()
                        redirectCount++
                        continue
                    }
                    if (code !in 200..299) {
                        return@runCatching false
                    }
                    conn.inputStream.use { input ->
                        FileOutputStream(targetFile).use { output ->
                            val buf = ByteArray(16 * 1024)
                            var total = 0L
                            val maxBytes = 18L * 1024L * 1024L // 18 MB cap
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                output.write(buf, 0, read)
                                total += read
                                if (total >= maxBytes) break
                            }
                        }
                    }
                    return@runCatching targetFile.exists() && targetFile.length() > 512L
                } finally {
                    conn.disconnect()
                }
            }
            false
        }.getOrDefault(false)
    }

    private fun downloadGoogleVideoInChunks(
        streamUrl: String,
        targetFile: File,
        userAgent: String
    ): Boolean {
        return runCatching {
            val chunkSize = 1_572_864L // 1.5 MB per chunk
            val maxTotalBytes = 12_582_912L // 12 MB (~13 mins of 128kbps M4A audio)
            var currentStart = 0L

            FileOutputStream(targetFile).use { fos ->
                while (currentStart < maxTotalBytes) {
                    val currentEnd = currentStart + chunkSize - 1L
                    val conn = (URL(streamUrl).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 8000
                        readTimeout = 12000
                        instanceFollowRedirects = true
                        setRequestProperty("User-Agent", userAgent)
                        setRequestProperty("Range", "bytes=$currentStart-$currentEnd")
                    }
                    var bytesReadInChunk = 0L
                    var contentRangeTotal = -1L
                    try {
                        val code = conn.responseCode
                        if (code !in 200..299) break
                        val contentRange = conn.getHeaderField("Content-Range").orEmpty()
                        // e.g. "bytes 0-1572863/3842190"
                        if (contentRange.contains("/")) {
                            contentRangeTotal = contentRange.substringAfterLast("/").trim().toLongOrNull() ?: -1L
                        }
                        conn.inputStream.use { input ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val r = input.read(buf)
                                if (r <= 0) break
                                fos.write(buf, 0, r)
                                bytesReadInChunk += r
                            }
                        }
                    } finally {
                        conn.disconnect()
                    }
                    if (bytesReadInChunk <= 0L) break
                    currentStart += bytesReadInChunk
                    if (contentRangeTotal in 1..currentStart || bytesReadInChunk < chunkSize) {
                        break
                    }
                }
            }
            targetFile.exists() && targetFile.length() > 1024L
        }.getOrDefault(false)
    }

    /**
     * Hardware lossless audio demuxer: extracts the AAC audio track from an `.mp4` video file into
     * a standalone `.m4a` audio file using Android's `MediaExtractor` + `MediaMuxer`.
     */
    private fun extractAudioFromVideoToM4a(sourceVideoFile: File, outputM4aFile: File): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            extractor.setDataSource(sourceVideoFile.absolutePath)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) return false

            extractor.selectTrack(audioTrackIndex)
            muxer = MediaMuxer(outputM4aFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val dstTrack = muxer.addTrack(audioFormat)
            muxer.start()

            val buffer = ByteBuffer.allocate(256 * 1024)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                info.flags = extractor.sampleFlags
                muxer.writeSampleData(dstTrack, buffer, info)
                extractor.advance()
            }
            muxer.stop()
            outputM4aFile.exists() && outputM4aFile.length() > 512L
        } catch (_: Exception) {
            false
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun isValidAudioOrVideoFile(file: File): Boolean {
        if (!file.exists() || file.length() <= 512L) return false
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            hasAudio || duration > 0L
        } catch (_: Exception) {
            false
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun fileHasVideoTrack(file: File): Boolean {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
        } catch (_: Exception) {
            false
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun detectAudioExtension(url: String, file: File): String {
        val lower = url.lowercase(Locale.US)
        return when {
            lower.contains(".mp3") -> "mp3"
            lower.contains(".wav") -> "wav"
            lower.contains("mime=audio%2Fwebm") || lower.contains("mime=audio/webm") || lower.contains(".webm") -> "webm"
            else -> "m4a"
        }
    }

    // ── ITUNES SEARCH BACKUP (ONLY FOR CATALOG KEYWORD SEARCHES) ─────────────────
    private fun fetchRawItunesTracks(
        query: String,
        limit: Int = 30,
        platformTag: MusicSourcePlatform = MusicSourcePlatform.YOUTUBE
    ): List<OnlineAudioTrack> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val endpoint = URL("https://itunes.apple.com/search?term=$encoded&media=music&entity=song&limit=$limit")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode !in 200..299) return emptyList()
            val raw = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(raw)
            val arr = root.optJSONArray("results") ?: return emptyList()
            val queryLower = query.lowercase(Locale.US)

            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val previewUrl = obj.optString("previewUrl", "")
                    if (previewUrl.isBlank()) continue
                    val title = obj.optString("trackName", "Untitled")
                    val artist = obj.optString("artistName", "Unknown Artist")
                    val album = obj.optString("collectionName", "")
                    val durationMs = obj.optLong("trackTimeMillis", 30_000L).coerceAtLeast(10_000L)
                    val artwork = obj.optString("artworkUrl100", "").replace("100x100bb", "300x300bb")
                    val id = obj.optString("trackId", UUID.randomUUID().toString())

                    var score = ((limit - i) * 20).toLong()
                    if (title.lowercase(Locale.US).contains(queryLower)) score += 200L
                    if (artist.lowercase(Locale.US).contains(queryLower)) score += 160L
                    val hasLowPriority = LOW_PRIORITY_KEYWORDS.any { kw ->
                        "$title $artist".lowercase(Locale.US).contains(kw) && !queryLower.contains(kw)
                    }
                    if (hasLowPriority) score -= 800L

                    add(
                        OnlineAudioTrack(
                            id = id,
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = durationMs,
                            artworkUrl = artwork,
                            previewAudioUrl = previewUrl,
                            youtubeSearchQuery = "$title $artist official audio",
                            sourcePlatform = platformTag,
                            popularityScore = score,
                            popularityBadge = "Popular",
                            viewsLabel = "Popular Hit"
                        )
                    )
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    fun openYouTubeSearch(context: Context, query: String) {
        val q = query.trim().ifBlank { "popular songs for video editing" }
        val encoded = URLEncoder.encode(q, "UTF-8")
        val url = "https://www.youtube.com/results?search_query=$encoded"
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun openTikTokSearch(context: Context, query: String) {
        val q = query.trim().ifBlank { "trending sounds" }
        val encoded = URLEncoder.encode(q, "UTF-8")
        val url = "https://www.tiktok.com/search?q=$encoded"
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
