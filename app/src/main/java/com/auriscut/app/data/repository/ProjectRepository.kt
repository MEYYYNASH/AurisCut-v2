package com.auriscut.app.data.repository

import android.content.Context
import com.auriscut.app.data.model.*
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class ProjectRepository(private val context: Context) {

    private val appContext = context.applicationContext
    private val projectsDir: File by lazy {
        File(appContext.filesDir, "projects").also { it.mkdirs() }
    }

    val projects: Flow<List<Project>> = sharedProjects.asStateFlow()

    init {
        if (!hasLoadedOnce) {
            loadProjects()
        }
    }

    fun loadProjects() {
        ioScope.launch {
            loadProjectsBlocking()
        }
    }

    suspend fun loadProjectsIO(): List<Project> = withContext(Dispatchers.IO) {
        loadProjectsBlocking()
    }

    private fun loadProjectsBlocking(): List<Project> {
        val list = projectsDir.listFiles()
            ?.filter { it.extension == "json" }
            ?.mapNotNull { file ->
                try {
                    sharedGson.fromJson(file.readText(), Project::class.java)
                } catch (_: Exception) {
                    null
                }
            }
            ?.sortedByDescending { it.modifiedAt }
            ?: emptyList()
        hasLoadedOnce = true
        sharedProjects.value = list
        return list
    }

    suspend fun createProject(
        name: String,
        aspectRatio: AspectRatio = AspectRatio.VERTICAL_9_16,
        resolution: Resolution = Resolution.HD_1080,
        frameRate: FrameRate = FrameRate.FPS_30,
        folderName: String = "Drafts"
    ): Project {
        val project = Project(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "Untitled Project" },
            folderName = folderName,
            createdAt = System.currentTimeMillis(),
            modifiedAt = System.currentTimeMillis(),
            aspectRatio = aspectRatio,
            resolution = resolution,
            frameRate = frameRate,
            tracks = defaultTracks()
        )
        saveProject(project)
        return project
    }

    suspend fun createFromTemplate(template: ProjectTemplate): Project {
        val tracks = defaultTracks().toMutableList()
        val textTrackIndex = tracks.indexOfFirst { it.type == TrackType.TEXT }
        if (textTrackIndex >= 0 && template.starterTitles.isNotEmpty()) {
            var cursor = 0L
            val perTitleMs = (template.durationSec * 1000L / template.starterTitles.size).coerceAtLeast(2000L)
            val titleClips = template.starterTitles.map { title ->
                val clip = Clip(
                    id = UUID.randomUUID().toString(),
                    label = title,
                    type = ClipType.TEXT,
                    startTimeMs = cursor,
                    durationMs = perTitleMs,
                    sourceDurationMs = perTitleMs,
                    textData = TextClipData(
                        text = title,
                        fontSize = 30f,
                        fontWeight = 700,
                        color = 0xFFFFFFFF,
                        backgroundColor = 0x66000000,
                        animation = TextAnimation.SLIDE_UP
                    )
                )
                cursor += perTitleMs
                clip
            }
            tracks[textTrackIndex] = tracks[textTrackIndex].copy(clips = titleClips)
        }

        val project = Project(
            id = UUID.randomUUID().toString(),
            name = template.name,
            folderName = template.category,
            createdAt = System.currentTimeMillis(),
            modifiedAt = System.currentTimeMillis(),
            duration = computeProjectDuration(tracks),
            aspectRatio = template.aspectRatio,
            resolution = template.resolution,
            frameRate = template.frameRate,
            tracks = tracks
        )
        saveProject(project)
        return project
    }

    suspend fun saveProject(project: Project) = withContext(Dispatchers.IO) {
        val updated = project.copy(
            duration = computeProjectDuration(project.tracks),
            modifiedAt = System.currentTimeMillis()
        )
        val file = File(projectsDir, "${updated.id}.json")
        file.writeText(sharedGson.toJson(updated))
        loadProjectsBlocking()
    }

    suspend fun getProject(id: String): Project? = withContext(Dispatchers.IO) {
        sharedProjects.value.firstOrNull { it.id == id }?.let { cached ->
            val file = File(projectsDir, "$id.json")
            if (!file.exists()) return@withContext cached
        }
        val file = File(projectsDir, "$id.json")
        if (file.exists()) {
            try { sharedGson.fromJson(file.readText(), Project::class.java) } catch (_: Exception) { null }
        } else null
    }

    suspend fun renameProject(id: String, newName: String) {
        val project = getProject(id) ?: return
        saveProject(project.copy(name = newName.trim().ifBlank { project.name }))
    }

    suspend fun archiveProject(id: String, archived: Boolean) {
        val project = getProject(id) ?: return
        saveProject(project.copy(isArchived = archived))
    }

    suspend fun moveToTrash(id: String, trashed: Boolean) {
        val project = getProject(id) ?: return
        saveProject(project.copy(isTrashed = trashed))
    }

    suspend fun deleteProject(id: String) = withContext(Dispatchers.IO) {
        File(projectsDir, "$id.json").delete()
        File(appContext.filesDir, "media/$id").deleteRecursively()
        loadProjectsBlocking()
    }

    suspend fun duplicateProject(id: String): Project? {
        val original = getProject(id) ?: return null
        val copy = original.copy(
            id = UUID.randomUUID().toString(),
            name = "${original.name} (Copy)",
            createdAt = System.currentTimeMillis(),
            modifiedAt = System.currentTimeMillis()
        )
        saveProject(copy)
        return copy
    }

    companion object {
        private val sharedGson = Gson()
        private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val sharedProjects = MutableStateFlow<List<Project>>(emptyList())
        @Volatile
        private var hasLoadedOnce = false
        fun computeProjectDuration(tracks: List<Track>): Long =
            tracks.flatMap { it.clips }.maxOfOrNull { it.startTimeMs + it.durationMs } ?: 0L

        fun defaultTracks(): List<Track> = listOf(
            Track(id = UUID.randomUUID().toString(), type = TrackType.VIDEO, name = "V1"),
            Track(id = UUID.randomUUID().toString(), type = TrackType.OVERLAY, name = "V2"),
            Track(id = UUID.randomUUID().toString(), type = TrackType.TEXT, name = "T1"),
            Track(id = UUID.randomUUID().toString(), type = TrackType.SUBTITLE, name = "T2"),
            Track(id = UUID.randomUUID().toString(), type = TrackType.AUDIO, name = "A1"),
            Track(id = UUID.randomUUID().toString(), type = TrackType.SFX, name = "A2"),
            Track(id = UUID.randomUUID().toString(), type = TrackType.VOICEOVER, name = "A3")
        )

        val BUILTIN_TEMPLATES = listOf(
            ProjectTemplate(
                id = "reels_cinematic",
                name = "Reels Cinematic",
                category = "Social",
                description = "9:16 vertical storytelling with animated titles",
                aspectRatio = AspectRatio.VERTICAL_9_16,
                resolution = Resolution.HD_1080,
                frameRate = FrameRate.FPS_30,
                durationSec = 15,
                accentColorHex = 0xFF7C4DFF,
                starterTitles = listOf("YOUR STORY STARTS HERE", "CAPTURE THE MOMENT")
            ),
            ProjectTemplate(
                id = "car_lifestyle",
                name = "Lifestyle 4:5",
                category = "Lifestyle",
                description = "4:5 portrait feed edit inspired by editorial cuts",
                aspectRatio = AspectRatio.PORTRAIT_4_5,
                resolution = Resolution.HD_1080,
                frameRate = FrameRate.FPS_60,
                durationSec = 12,
                accentColorHex = 0xFFFF6B2C,
                starterTitles = listOf("DAILY LIFESTYLE", "SHOT ON MOBILE")
            ),
            ProjectTemplate(
                id = "youtube_studio",
                name = "YouTube Studio",
                category = "YouTube",
                description = "16:9 widescreen 1080p 60fps creator layout",
                aspectRatio = AspectRatio.HORIZONTAL_16_9,
                resolution = Resolution.HD_1080,
                frameRate = FrameRate.FPS_60,
                durationSec = 20,
                accentColorHex = 0xFF00D4AA,
                starterTitles = listOf("CHAPTER 01", "SUBSCRIBE FOR MORE")
            ),
            ProjectTemplate(
                id = "square_promo",
                name = "Square Spotlight",
                category = "Promo",
                description = "1:1 crisp product or highlight showcase",
                aspectRatio = AspectRatio.SQUARE_1_1,
                resolution = Resolution.HD_1080,
                frameRate = FrameRate.FPS_30,
                durationSec = 10,
                accentColorHex = 0xFF54A0FF,
                starterTitles = listOf("NEW DROP", "OUT NOW")
            )
        )
    }
}
