package com.auriscut.app.ui.screens.home

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.auriscut.app.data.model.*
import com.auriscut.app.data.repository.ProjectRepository
import com.auriscut.app.data.repository.SettingsRepository
import com.auriscut.app.engine.AppUpdateManager
import com.auriscut.app.engine.MediaManager
import com.auriscut.app.engine.VersionComparison
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

data class HomeUiState(
    val recentProjects: List<Project> = emptyList(),
    val totalActiveCount: Int = 0,
    val searchQuery: String = "",
    val isImporting: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null,
    val latestReleaseTag: String? = null,
    val hasUpdateAvailable: Boolean = false,
    val showFeedbackCard: Boolean = false
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ProjectRepository(application)
    private val settingsRepo = SettingsRepository(application)

    private val _searchQuery = MutableStateFlow("")
    private val _isImporting = MutableStateFlow(false)
    private val _error = MutableStateFlow<String?>(null)
    private val _updateBanner = MutableStateFlow<Pair<String?, Boolean>>(null to false)
    private val _showFeedbackCardThisSession = MutableStateFlow(false)
    private var feedbackImpressionRecorded = false

    init {
        viewModelScope.launch {
            val prefs = settingsRepo.settings.first()
            if (!prefs.feedbackCardDismissed && prefs.feedbackCardShownCount < 3) {
                _showFeedbackCardThisSession.value = true
                if (!feedbackImpressionRecorded) {
                    feedbackImpressionRecorded = true
                    settingsRepo.recordFeedbackCardImpression()
                }
            }
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        repository.projects,
        _searchQuery,
        _isImporting,
        _error,
        _updateBanner,
        _showFeedbackCardThisSession
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val projects = arr[0] as List<Project>
        val query = arr[1] as String
        val importing = arr[2] as Boolean
        val error = arr[3] as String?
        @Suppress("UNCHECKED_CAST")
        val updateInfo = arr[4] as Pair<String?, Boolean>
        val showFeedback = arr[5] as Boolean

        val active = projects.filter { !it.isTrashed && !it.isArchived }
        val filtered = if (query.isBlank()) active
        else active.filter { it.name.contains(query.trim(), ignoreCase = true) }
        HomeUiState(
            recentProjects = filtered.take(15),
            totalActiveCount = active.size,
            searchQuery = query,
            isImporting = importing,
            isLoading = false,
            error = error,
            latestReleaseTag = updateInfo.first,
            hasUpdateAvailable = updateInfo.second,
            showFeedbackCard = showFeedback
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HomeUiState(isLoading = true)
    )

    fun dismissFeedbackCard() {
        _showFeedbackCardThisSession.value = false
        viewModelScope.launch {
            settingsRepo.dismissFeedbackCard()
        }
    }

    fun checkForUpdatesQuietly() {
        viewModelScope.launch {
            runCatching {
                val installed = AppUpdateManager.getInstalledAppInfo(getApplication())
                val releases = AppUpdateManager.fetchReleases()
                val latest = releases.firstOrNull { !it.isPrerelease } ?: releases.firstOrNull()
                if (latest != null) {
                    val hasNew = AppUpdateManager.compareVersions(latest.versionName, installed.versionName) ==
                        VersionComparison.UPDATE_AVAILABLE
                    _updateBanner.value = latest.tagName to hasNew
                }
            }
        }
    }

    fun refreshProjects() {
        repository.loadProjects()
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun createProject(
        name: String,
        aspectRatio: AspectRatio? = null,
        resolution: Resolution? = null,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            val defaults = settingsRepo.settings.first()
            val project = repository.createProject(
                name = name,
                aspectRatio = aspectRatio ?: defaults.defaultAspectRatio,
                resolution = resolution ?: defaults.defaultResolution,
                frameRate = defaults.defaultFrameRate
            )
            onCreated(project.id)
        }
    }

    fun createProjectFromMedia(uri: Uri, isImage: Boolean, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            _isImporting.value = true
            _error.value = null
            try {
                val defaults = settingsRepo.settings.first()
                val rawProject = repository.createProject(
                    name = "Edit_${System.currentTimeMillis() % 10000}",
                    aspectRatio = defaults.defaultAspectRatio,
                    resolution = defaults.defaultResolution,
                    frameRate = defaults.defaultFrameRate
                )
                val probed = MediaManager.importAndProbeMedia(
                    context = getApplication(),
                    sourceUri = uri,
                    projectId = rawProject.id,
                    isImage = isImage
                )
                val clip = Clip(
                    id = UUID.randomUUID().toString(),
                    mediaUri = probed.localUri,
                    label = probed.displayName,
                    type = if (isImage) ClipType.IMAGE else ClipType.VIDEO,
                    startTimeMs = 0L,
                    durationMs = probed.durationMs,
                    sourceDurationMs = probed.durationMs,
                    waveform = probed.waveform
                )
                val tracks = rawProject.tracks.map { track ->
                    if (track.type == TrackType.VIDEO) track.copy(clips = listOf(clip)) else track
                }
                val updated = rawProject.copy(
                    name = probed.displayName.substringBeforeLast('.').take(28).ifBlank { rawProject.name },
                    thumbnailPath = probed.thumbnailPath,
                    tracks = tracks
                )
                repository.saveProject(updated)
                onCreated(updated.id)
            } catch (e: Exception) {
                _error.value = "Could not import media: ${e.message}"
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun renameProject(id: String, name: String) {
        viewModelScope.launch { repository.renameProject(id, name) }
    }

    fun duplicateProject(id: String) {
        viewModelScope.launch { repository.duplicateProject(id) }
    }

    fun archiveProject(id: String) {
        viewModelScope.launch { repository.archiveProject(id, true) }
    }

    fun moveToTrash(id: String) {
        viewModelScope.launch { repository.moveToTrash(id, true) }
    }
}
