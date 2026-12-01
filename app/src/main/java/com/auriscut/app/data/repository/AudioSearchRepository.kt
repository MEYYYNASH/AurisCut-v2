package com.auriscut.app.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class OnlineAudioTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkUrl: String,
    val previewAudioUrl: String,
    val youtubeSearchQuery: String
)

/**
 * Real online song search & YouTube music helper.
 * - Searches public music metadata & playable 30s `.m4a` audio previews via iTunes Search API.
 * - Opens YouTube / YouTube Music search cleanly via standard Android Intents.
 * - Downloads selected open preview audio tracks to the project's local media folder for timeline import.
 */
object AudioSearchRepository {

    suspend fun searchSongs(query: String): Result<List<OnlineAudioTrack>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

        runCatching {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val endpoint = URL("https://itunes.apple.com/search?term=$encoded&media=music&entity=song&limit=18")
            val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/json")
            }
            try {
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("Search error (HTTP ${conn.responseCode})")
                }
                val raw = conn.inputStream.bufferedReader().use { it.readText() }
                val root = JSONObject(raw)
                val arr = root.optJSONArray("results") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val previewUrl = obj.optString("previewUrl", "")
                        if (previewUrl.isBlank()) continue
                        val title = obj.optString("trackName", "Untitled")
                        val artist = obj.optString("artistName", "Unknown Artist")
                        val album = obj.optString("collectionName", "")
                        val durationMs = obj.optLong("trackTimeMillis", 30_000L).coerceAtLeast(10_000L)
                        val artwork = obj.optString("artworkUrl100", "")
                        val id = obj.optString("trackId", UUID.randomUUID().toString())
                        add(
                            OnlineAudioTrack(
                                id = id,
                                title = title,
                                artist = artist,
                                album = album,
                                durationMs = durationMs,
                                artworkUrl = artwork,
                                previewAudioUrl = previewUrl,
                                youtubeSearchQuery = "$title $artist audio"
                            )
                        )
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun downloadPreviewToProject(
        context: Context,
        projectId: String,
        track: OnlineAudioTrack
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val outDir = File(context.filesDir, "media/$projectId").apply { mkdirs() }
            val safeName = "${track.artist}_${track.title}"
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .take(36)
                .ifBlank { "song" }
            val outFile = File(outDir, "${safeName}_${System.currentTimeMillis()}.m4a")

            val conn = (URL(track.previewAudioUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = true
            }
            try {
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("Download failed (HTTP ${conn.responseCode})")
                }
                conn.inputStream.use { input ->
                    outFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            } finally {
                conn.disconnect()
            }
            if (!outFile.exists() || outFile.length() == 0L) {
                throw IllegalStateException("Audio file was empty")
            }
            Uri.fromFile(outFile)
        }
    }

    fun openYouTubeSearch(context: Context, query: String) {
        val q = query.trim().ifBlank { "no copyright music for video editing" }
        val encoded = URLEncoder.encode(q, "UTF-8")
        val url = "https://www.youtube.com/results?search_query=$encoded"
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
