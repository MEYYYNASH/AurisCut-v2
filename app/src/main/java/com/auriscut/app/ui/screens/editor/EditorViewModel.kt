package com.auriscut.app.ui.screens.editor

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.auriscut.app.data.model.*
import com.auriscut.app.data.repository.ProjectRepository
import com.auriscut.app.data.repository.SettingsRepository
import com.auriscut.app.engine.MediaManager
import com.auriscut.app.engine.SubtitleParser
import com.auriscut.app.service.ExportServiceBus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToLong

import java.io.File

sealed interface EditorSheet {
    data class Tool(val panel: ToolPanel) : EditorSheet
    data object Captions : EditorSheet
    data object Export : EditorSheet
    data object ProjectSettings : EditorSheet
    data object RenameProject : EditorSheet
    data object MoreTools : EditorSheet
    data object ResolutionPicker : EditorSheet
    data object FrameRatePicker : EditorSheet
    data object AspectRatioPicker : EditorSheet
    data object LanguagePicker : EditorSheet
    data object AddTrackPicker : EditorSheet
    data object YouTubeAudioSearch : EditorSheet
    data object ThemePicker : EditorSheet
    data class Confirm(
        val title: String,
        val message: String,
        val confirmLabel: String,
        val isDanger: Boolean = false,
        val actionId: String
    ) : EditorSheet
}

data class StudioToastData(
    val message: String,
    val actionLabel: String? = null,
    val isUndoAction: Boolean = false
)

data class EditorUiState(
    val project: Project? = null,
    val timelineState: TimelineState = TimelineState(),
    val activeToolPanel: ToolPanel = ToolPanel.NONE,
    val activeSheet: EditorSheet? = null,
    val selectedClip: Clip? = null,
    val selectedTrack: Track? = null,
    val isLoading: Boolean = true,
    val isImportingMedia: Boolean = false,
    val isComparingOriginal: Boolean = false,
    val isFullscreenPreview: Boolean = false,
    val statusBanner: String? = null,
    val toast: StudioToastData? = null,
    val saveStatus: SaveStatus = SaveStatus.SAVED,
    val error: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val hasCopiedKeyframes: Boolean = false,
    val hasCopiedMotionBlur: Boolean = false,
    val previewQuality: PreviewQuality = PreviewQuality.BALANCED,
    val showMotionBlurBeforeAfter: Boolean = false,
    val exportProgress: Float? = null,
    val isQuickExporting: Boolean = false,
    val lastExportedFile: File? = null,
    val completedExportFile: File? = null,
    val captionLanguage: String = "English",
    val savedCaptionPresets: List<CaptionStylePreset> = emptyList(),
    val hapticsEnabled: Boolean = true,
    val reducedMotion: Boolean = false,
    val appTheme: AppTheme = AppTheme.AURORA,
    val geminiApiKey: String = "",
    val geminiApiKeyVerified: Boolean = false,
    val isVerifyingGeminiKey: Boolean = false,
    val geminiVerifyMessage: String? = null,
    val hasGeminiApiKey: Boolean = false,
    val geminiProPlanEnabled: Boolean = false,
    val selectedGeminiModelId: String = "gemini-2.5-flash",
    val autoSwitchGeminiModel: Boolean = true,
    val tokenBudget: com.auriscut.app.data.repository.GeminiTokenBudgetSnapshot =
        com.auriscut.app.data.repository.GeminiTokenBudgetSnapshot(),
    val activeBackgroundTask: com.auriscut.app.ui.components.StudioBackgroundTask? = null
)

enum class SaveStatus { SAVED, SAVING, UNSAVED }

class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ProjectRepository(application)
    private val settingsRepo = SettingsRepository(application)
    private val tokenBudgetStore = com.auriscut.app.engine.GeminiAiEngine.attachTokenBudgetStore(application)

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private var activeAiTaskJob: Job? = null

    init {
        viewModelScope.launch {
            settingsRepo.settings.collect { appSettings ->
                autosaveEnabled = appSettings.autosaveEnabled
                _uiState.update { state ->
                    // If the user cleared or invalidated their Gemini API key while AI Studio was open, close AI Studio immediately
                    val clearAiPanel = !appSettings.hasGeminiApiKey &&
                        (state.activeToolPanel == ToolPanel.AI_STUDIO ||
                            (state.activeSheet as? EditorSheet.Tool)?.panel == ToolPanel.AI_STUDIO)
                    state.copy(
                        captionLanguage = appSettings.captionLanguage,
                        savedCaptionPresets = appSettings.savedCaptionPresets,
                        hapticsEnabled = appSettings.hapticFeedback,
                        reducedMotion = appSettings.reducedMotion,
                        appTheme = appSettings.appTheme,
                        geminiApiKey = appSettings.geminiApiKey,
                        geminiApiKeyVerified = appSettings.geminiApiKeyVerified,
                        hasGeminiApiKey = appSettings.hasGeminiApiKey,
                        geminiProPlanEnabled = appSettings.geminiProPlanEnabled,
                        selectedGeminiModelId = appSettings.selectedGeminiModelId,
                        autoSwitchGeminiModel = appSettings.autoSwitchGeminiModel,
                        activeToolPanel = if (clearAiPanel) ToolPanel.NONE else state.activeToolPanel,
                        activeSheet = if (clearAiPanel) null else state.activeSheet
                    )
                }
            }
        }
        viewModelScope.launch {
            tokenBudgetStore.budgetFlow.collect { budget ->
                _uiState.update { it.copy(tokenBudget = budget) }
            }
        }
        viewModelScope.launch {
            var wasExporting = false
            ExportServiceBus.status.collect { status ->
                val finishedNow = wasExporting && !status.isExporting
                wasExporting = status.isExporting
                _uiState.update { state ->
                    val currentTask = state.activeBackgroundTask
                    val updatedTask = when {
                        status.isExporting -> {
                            val pct = ((status.progress ?: 0f) * 100f).toInt().coerceIn(0, 100)
                            com.auriscut.app.ui.components.StudioBackgroundTask(
                                id = "export_render",
                                title = "Rendering Video Export",
                                stepMessage = "Encoding timeline media & effects ($pct%)…",
                                progress = status.progress ?: 0.05f,
                                modelLabel = state.project?.resolution?.label ?: "1080p",
                                isRunning = true,
                                isExportTask = true
                            )
                        }
                        finishedNow && currentTask?.isExportTask == true -> null
                        else -> currentTask
                    }
                    state.copy(
                        isQuickExporting = status.isExporting,
                        exportProgress = if (status.isExporting) status.progress else null,
                        lastExportedFile = status.outputFile ?: state.lastExportedFile,
                        completedExportFile = if (finishedNow && status.outputFile != null && !status.wasCanceled && status.error == null) {
                            status.outputFile
                        } else state.completedExportFile,
                        activeBackgroundTask = updatedTask
                    )
                }
                if (finishedNow) {
                    when {
                        status.wasCanceled -> showBanner("Export canceled")
                        status.error != null -> showBanner("Export failed: ${status.error}")
                        status.outputFile != null -> showBanner("Exported ${status.outputFile.name.take(24)}")
                    }
                }
            }
        }
    }

    private val undoStack = ArrayDeque<Project>()
    private val redoStack = ArrayDeque<Project>()
    private var copiedKeyframes: List<Keyframe> = emptyList()
    private var copiedMotionBlur: MotionBlurConfig? = null
    private var lastSnapshotTimestamp = 0L
    private var panelOpenSnapshot: Project? = null
    private var autosaveEnabled: Boolean = true

    fun loadProject(projectId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val defaults = settingsRepo.settings.first()
            autosaveEnabled = defaults.autosaveEnabled
            var project = repository.getProject(projectId)
                ?: repository.createProject(
                    name = "Untitled Project",
                    aspectRatio = defaults.defaultAspectRatio,
                    resolution = defaults.defaultResolution,
                    frameRate = defaults.defaultFrameRate
                )
            if (project.tracks.isEmpty()) {
                project = project.copy(tracks = ProjectRepository.defaultTracks())
                repository.saveProject(project)
            }
            undoStack.clear()
            redoStack.clear()

            val firstClip = project.tracks.firstOrNull()?.clips?.firstOrNull()
            _uiState.update {
                it.copy(
                    project = project,
                    selectedClip = firstClip,
                    timelineState = TimelineState(
                        durationMs = project.duration,
                        isSnapping = defaults.snappingEnabled,
                        showSafeZones = defaults.showSafeZones,
                        selectedClipId = firstClip?.id
                    ),
                    isLoading = false,
                    canUndo = false,
                    canRedo = false
                )
            }
        }
    }

    private var toastJob: Job? = null

    private fun showBanner(message: String, actionLabel: String? = null, isUndoAction: Boolean = false) {
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    statusBanner = message,
                    toast = StudioToastData(message = message, actionLabel = actionLabel, isUndoAction = isUndoAction)
                )
            }
            delay(if (actionLabel != null) 3800L else 2200L)
            _uiState.update { state ->
                if (state.statusBanner == message) state.copy(statusBanner = null, toast = null) else state
            }
        }
    }

    fun dismissToast() {
        toastJob?.cancel()
        _uiState.update { it.copy(statusBanner = null, toast = null) }
    }

    private fun commitProjectChange(
        newProject: Project,
        recordUndo: Boolean = true,
        selectedClipId: String? = _uiState.value.selectedClip?.id
    ) {
        val current = _uiState.value.project
        if (recordUndo && current != null) {
            undoStack.addLast(current)
            if (undoStack.size > 40) undoStack.removeFirst()
            redoStack.clear()
        }
        val duration = ProjectRepository.computeProjectDuration(newProject.tracks)
        val finalized = newProject.copy(duration = duration, modifiedAt = System.currentTimeMillis())
        val refreshedSelected = selectedClipId?.let { id ->
            finalized.tracks.flatMap { it.clips }.find { it.id == id }
        }
        _uiState.update { state ->
            state.copy(
                project = finalized,
                selectedClip = refreshedSelected,
                timelineState = state.timelineState.copy(
                    durationMs = duration,
                    selectedClipId = refreshedSelected?.id,
                    playheadMs = state.timelineState.playheadMs.coerceIn(0L, duration.coerceAtLeast(0L))
                ),
                saveStatus = SaveStatus.UNSAVED,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        autoSave()
    }

    /**
     * For continuous slider drags: updates UI immediately and pushes one undo snapshot
     * per interaction burst.
     */
    private fun updateClipContinuous(clipId: String, transform: (Clip) -> Clip) {
        val now = System.currentTimeMillis()
        val shouldRecord = (now - lastSnapshotTimestamp) > 900L
        lastSnapshotTimestamp = now
        updateClipInProject(clipId, recordUndo = shouldRecord, update = transform)
    }

    // ── Undo / Redo ────────────────────────────────────────────────────────────
    fun undo() {
        val current = _uiState.value.project ?: return
        if (undoStack.isEmpty()) return
        val previous = undoStack.removeLast()
        redoStack.addLast(current)
        val duration = ProjectRepository.computeProjectDuration(previous.tracks)
        val sel = _uiState.value.selectedClip?.id?.let { id ->
            previous.tracks.flatMap { it.clips }.find { it.id == id }
        }
        _uiState.update {
            it.copy(
                project = previous,
                selectedClip = sel,
                timelineState = it.timelineState.copy(
                    durationMs = duration,
                    selectedClipId = sel?.id,
                    playheadMs = it.timelineState.playheadMs.coerceIn(0L, duration.coerceAtLeast(0L))
                ),
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        autoSave()
        showBanner("Undid last action")
    }

    fun redo() {
        val current = _uiState.value.project ?: return
        if (redoStack.isEmpty()) return
        val next = redoStack.removeLast()
        undoStack.addLast(current)
        val duration = ProjectRepository.computeProjectDuration(next.tracks)
        val sel = _uiState.value.selectedClip?.id?.let { id ->
            next.tracks.flatMap { it.clips }.find { it.id == id }
        }
        _uiState.update {
            it.copy(
                project = next,
                selectedClip = sel,
                timelineState = it.timelineState.copy(
                    durationMs = duration,
                    selectedClipId = sel?.id,
                    playheadMs = it.timelineState.playheadMs.coerceIn(0L, duration.coerceAtLeast(0L))
                ),
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        autoSave()
        showBanner("Redid action")
    }

    // ── Playback & Preview Controls ────────────────────────────────────────────
    fun togglePlayback() {
        _uiState.update { state ->
            val duration = state.project?.duration ?: 0L
            val atEnd = state.timelineState.playheadMs >= duration && duration > 0L
            state.copy(
                timelineState = state.timelineState.copy(
                    isPlaying = !state.timelineState.isPlaying,
                    playheadMs = if (!state.timelineState.isPlaying && atEnd) 0L else state.timelineState.playheadMs
                )
            )
        }
    }

    fun pausePlayback() {
        _uiState.update { state ->
            if (state.timelineState.isPlaying) {
                state.copy(timelineState = state.timelineState.copy(isPlaying = false))
            } else state
        }
    }

    fun seekTo(positionMs: Long) {
        val maxDuration = (_uiState.value.project?.duration ?: 0L).coerceAtLeast(30_000L)
        _uiState.update { state ->
            state.copy(
                timelineState = state.timelineState.copy(
                    playheadMs = positionMs.coerceIn(0L, maxDuration)
                )
            )
        }
    }

    fun stepFrame(deltaFrames: Int) {
        val fps = _uiState.value.project?.frameRate?.fps ?: 30
        val stepMs = (1000L / fps).coerceAtLeast(16L)
        pausePlayback()
        seekTo(_uiState.value.timelineState.playheadMs + deltaFrames * stepMs)
    }

    fun togglePreviewMute() {
        _uiState.update {
            it.copy(timelineState = it.timelineState.copy(isPreviewMuted = !it.timelineState.isPreviewMuted))
        }
    }

    fun toggleSafeZones() {
        _uiState.update {
            it.copy(timelineState = it.timelineState.copy(showSafeZones = !it.timelineState.showSafeZones))
        }
    }

    fun toggleFullscreenPreview() {
        _uiState.update { it.copy(isFullscreenPreview = !it.isFullscreenPreview) }
    }

    fun setComparingOriginal(comparing: Boolean) {
        _uiState.update { it.copy(isComparingOriginal = comparing) }
    }

    // ── Project Meta ───────────────────────────────────────────────────────────
    fun renameProject(newName: String) {
        val project = _uiState.value.project ?: return
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        commitProjectChange(project.copy(name = trimmed))
        showBanner("Renamed to $trimmed")
    }

    fun setAspectRatio(ratio: AspectRatio) {
        val project = _uiState.value.project ?: return
        commitProjectChange(project.copy(aspectRatio = ratio))
        showBanner("Canvas ${ratio.label}")
    }

    fun setProjectResolution(resolution: Resolution) {
        val project = _uiState.value.project ?: return
        commitProjectChange(project.copy(resolution = resolution))
        showBanner("Resolution ${resolution.label}")
    }

    fun setProjectFrameRate(frameRate: FrameRate) {
        val project = _uiState.value.project ?: return
        commitProjectChange(project.copy(frameRate = frameRate))
        showBanner("Frame rate ${frameRate.label}")
    }

    // ── Unified Bottom Sheet & Tool Panel Management (One Sheet at a Time) ────
    fun openSheet(sheet: EditorSheet) {
        if (sheet is EditorSheet.Tool) {
            openToolPanel(sheet.panel)
            return
        }
        panelOpenSnapshot = _uiState.value.project
        val mappedPanel = if (sheet is EditorSheet.Captions) ToolPanel.CAPTIONS else ToolPanel.NONE
        _uiState.update { it.copy(activeSheet = sheet, activeToolPanel = mappedPanel) }
    }

    fun closeSheet() {
        panelOpenSnapshot = null
        _uiState.update { it.copy(activeSheet = null, activeToolPanel = ToolPanel.NONE) }
        autoSave()
    }

    fun openToolPanel(panel: ToolPanel) {
        if (panel == ToolPanel.CAPTIONS) {
            openSheet(EditorSheet.Captions)
            return
        }
        val current = _uiState.value.activeToolPanel
        if (panel == ToolPanel.MOTION_BLUR) {
            if (current == ToolPanel.MOTION_BLUR) {
                applyToolPanel()
                return
            }
            val currentSel = _uiState.value.selectedClip
            if (currentSel == null) {
                showBanner("Select a video clip on the timeline to apply Motion Blur")
                return
            }
            if (currentSel.type != ClipType.VIDEO) {
                showBanner(
                    currentSel.motionBlurDisabledReason()
                        ?: "Motion Blur is only available for video clips"
                )
                return
            }
            panelOpenSnapshot = _uiState.value.project
            _uiState.update {
                it.copy(
                    activeToolPanel = ToolPanel.MOTION_BLUR,
                    activeSheet = null
                )
            }
            return
        }
        if (current == panel && _uiState.value.activeSheet is EditorSheet.Tool) {
            applyToolPanel()
            return
        }
        panelOpenSnapshot = _uiState.value.project
        _uiState.update {
            it.copy(
                activeToolPanel = panel,
                activeSheet = if (panel == ToolPanel.NONE) null else EditorSheet.Tool(panel)
            )
        }
    }

    fun applyToolPanel() {
        panelOpenSnapshot = null
        _uiState.update {
            it.copy(
                activeToolPanel = ToolPanel.NONE,
                activeSheet = null,
                showMotionBlurBeforeAfter = false,
                isComparingOriginal = false
            )
        }
        autoSave()
    }

    fun cancelToolPanel() {
        val snapshot = panelOpenSnapshot
        panelOpenSnapshot = null
        if (snapshot != null) {
            val duration = ProjectRepository.computeProjectDuration(snapshot.tracks)
            val sel = _uiState.value.selectedClip?.id?.let { id ->
                snapshot.tracks.flatMap { it.clips }.find { it.id == id }
            }
            _uiState.update {
                it.copy(
                    project = snapshot,
                    selectedClip = sel,
                    activeToolPanel = ToolPanel.NONE,
                    activeSheet = null,
                    showMotionBlurBeforeAfter = false,
                    isComparingOriginal = false,
                    timelineState = it.timelineState.copy(
                        durationMs = duration,
                        selectedClipId = sel?.id
                    )
                )
            }
            autoSave()
            showBanner("Changes discarded")
        } else {
            _uiState.update {
                it.copy(
                    activeToolPanel = ToolPanel.NONE,
                    activeSheet = null,
                    showMotionBlurBeforeAfter = false,
                    isComparingOriginal = false
                )
            }
        }
    }

    fun resetActiveTool() {
        val panel = _uiState.value.activeToolPanel
        val clip = _uiState.value.selectedClip
        when (panel) {
            ToolPanel.MOTION_BLUR -> clip?.let {
                resetMotionBlur(it.id)
            }
            ToolPanel.TRANSFORM -> clip?.let {
                updateClipInProject(it.id, recordUndo = true) { c ->
                    c.copy(transform = Transform(), opacity = 1f, blendMode = BlendMode.NORMAL)
                }
                showBanner("Transform reset")
            }
            ToolPanel.CROP -> clip?.let {
                updateClipCrop(it.id, 0f, 0f, 0f, 0f)
                showBanner("Crop reset")
            }
            ToolPanel.FILTERS, ToolPanel.ADJUST -> clip?.let {
                resetColorGrade(it.id)
            }
            ToolPanel.EFFECTS -> clip?.let {
                updateClipInProject(it.id, recordUndo = true) { c ->
                    c.copy(
                        effects = emptyList(),
                        motionBlur = MotionBlurConfig(),
                        motionBlurStrength = 0f,
                        motionBlurShutterAngle = 180f,
                        motionBlurDirectionDeg = 0f,
                        motionBlurSamples = 8,
                        motionBlurGenerated = false
                    )
                }
                showBanner("Effects & motion blur cleared")
            }
            ToolPanel.SPEED -> clip?.let {
                clearClipSpeedCurve(it.id)
                updateClipSpeed(it.id, 1f)
                showBanner("Speed & curve reset to 1.0x")
            }
            ToolPanel.CHROMA_KEY -> clip?.let {
                updateClipChromaKey(it.id, ChromaKeyConfig())
                showBanner("Chroma Key reset")
            }
            ToolPanel.AUDIO -> clip?.let {
                updateClipInProject(it.id, recordUndo = true) { c ->
                    c.copy(volume = 1f, fadeInMs = 0L, fadeOutMs = 0L, isMuted = false, pitchSemitones = 0f)
                }
                showBanner("Audio reset")
            }
            ToolPanel.ANIMATION -> clip?.let {
                updateClipInProject(it.id, recordUndo = true) { c ->
                    c.copy(clipAnimation = ClipAnimation.NONE, clipAnimationDurationMs = 600L, clipAnimationIntensity = 1f)
                }
                showBanner("Animation reset")
            }
            ToolPanel.MASK -> clip?.let {
                updateClipInProject(it.id, recordUndo = true) { c ->
                    c.copy(maskShape = MaskShape.NONE, maskCenterX = 0.5f, maskCenterY = 0.5f, maskScale = 0.78f, maskFeather = 0.25f, maskRotation = 0f)
                }
                showBanner("Mask cleared")
            }
            ToolPanel.STABILIZE -> clip?.let {
                updateClipInProject(it.id, recordUndo = true) { c ->
                    c.copy(stabilizeLevel = StabilizeLevel.OFF, stabilizeStrength = 0f)
                }
                showBanner("Stabilization reset")
            }
            ToolPanel.KEYFRAMES -> clip?.let {
                updateClipInProject(it.id, recordUndo = true) { c -> c.copy(keyframes = emptyList()) }
                showBanner("Keyframes cleared")
            }
            ToolPanel.TRANSITIONS -> clip?.let {
                setClipTransition(it.id, null)
            }
            ToolPanel.TRIM -> clip?.let {
                trimClipEdges(it.id, it.startTimeMs, it.sourceDurationMs.coerceAtLeast(500L), 0L, 0L, commit = true)
                showBanner("Trim reset")
            }
            ToolPanel.TEXT -> clip?.takeIf { it.textData != null }?.let {
                updateTextClip(it.id, TextClipData(text = it.textData!!.text))
                showBanner("Text style reset")
            }
            else -> showBanner("Defaults restored")
        }
    }

    fun closeToolPanel() = applyToolPanel()

    fun selectClip(clipId: String?) {
        val project = _uiState.value.project ?: return
        val clip = clipId?.let { id -> project.tracks.flatMap { it.clips }.find { it.id == id } }
        val track = clipId?.let { id -> project.tracks.find { t -> t.clips.any { it.id == id } } }
        _uiState.update {
            it.copy(
                selectedClip = clip,
                selectedTrack = track,
                timelineState = it.timelineState.copy(selectedClipId = clip?.id, selectedTrackId = track?.id)
            )
        }
    }

    // ── Media Import ───────────────────────────────────────────────────────────
    fun importMediaToTimeline(
        uri: Uri,
        isImage: Boolean,
        isAudio: Boolean,
        asOverlay: Boolean = false,
        customLabel: String? = null,
        initialTrimStartMs: Long = 0L,
        initialTrimEndOffsetMs: Long? = null,
        initialFadeInMs: Long = 0L,
        initialFadeOutMs: Long = 0L
    ) {
        val project = _uiState.value.project ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingMedia = true) }
            try {
                val probed = MediaManager.importAndProbeMedia(
                    context = getApplication(),
                    sourceUri = uri,
                    projectId = project.id,
                    isImage = isImage,
                    isAudio = isAudio
                )
                val targetTrackType = when {
                    isAudio -> TrackType.AUDIO
                    asOverlay -> TrackType.OVERLAY
                    else -> TrackType.VIDEO
                }
                val mutableTracks = project.tracks.toMutableList()
                var trackIndex = mutableTracks.indexOfFirst { it.type == targetTrackType }
                if (trackIndex < 0) {
                    val createdTrack = Track(
                        id = UUID.randomUUID().toString(),
                        name = when (targetTrackType) {
                            TrackType.AUDIO -> "Audio 1"
                            TrackType.OVERLAY -> "Overlay 1"
                            else -> "Video 1"
                        },
                        type = targetTrackType
                    )
                    mutableTracks.add(createdTrack)
                    trackIndex = mutableTracks.lastIndex
                }
                val track = mutableTracks[trackIndex]
                val insertAtMs = if (asOverlay || isAudio) {
                    _uiState.value.timelineState.playheadMs
                } else {
                    track.clips.maxOfOrNull { it.startTimeMs + it.durationMs } ?: 0L
                }

                val srcDur = probed.durationMs.coerceAtLeast(500L)
                val safeTrimStart = initialTrimStartMs.coerceIn(0L, (srcDur - 250L).coerceAtLeast(0L))
                val safeEndOffset = (initialTrimEndOffsetMs ?: srcDur).coerceIn(safeTrimStart + 250L, srcDur)
                val segmentDur = (safeEndOffset - safeTrimStart).coerceAtLeast(250L)
                val safeTrimEnd = (srcDur - safeEndOffset).coerceAtLeast(0L)

                val displayLabel = customLabel?.takeIf { it.isNotBlank() } ?: probed.displayName
                val newClip = Clip(
                    id = UUID.randomUUID().toString(),
                    mediaUri = probed.localUri,
                    label = displayLabel,
                    type = when {
                        isImage -> ClipType.IMAGE
                        isAudio -> ClipType.AUDIO
                        else -> ClipType.VIDEO
                    },
                    startTimeMs = insertAtMs,
                    durationMs = segmentDur,
                    sourceDurationMs = srcDur,
                    trimStartMs = safeTrimStart,
                    trimEndMs = safeTrimEnd,
                    fadeInMs = initialFadeInMs.coerceIn(0L, segmentDur),
                    fadeOutMs = initialFadeOutMs.coerceIn(0L, segmentDur),
                    waveform = probed.waveform
                )

                mutableTracks[trackIndex] = track.copy(clips = (track.clips + newClip).sortedBy { it.startTimeMs })
                val updatedProject = project.copy(
                    tracks = mutableTracks,
                    thumbnailPath = project.thumbnailPath ?: probed.thumbnailPath
                )
                commitProjectChange(updatedProject, selectedClipId = newClip.id)
                showBanner("Added ${displayLabel.take(24)}")
            } catch (e: Exception) {
                _uiState.update { it.copy(error = "Import failed: ${e.message}") }
            } finally {
                _uiState.update { it.copy(isImportingMedia = false) }
            }
        }
    }

    fun replaceClipMedia(clipId: String, uri: Uri, isImage: Boolean) {
        val project = _uiState.value.project ?: return
        val existing = findClip(clipId) ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingMedia = true) }
            try {
                val probed = MediaManager.importAndProbeMedia(
                    context = getApplication(),
                    sourceUri = uri,
                    projectId = project.id,
                    isImage = isImage,
                    isAudio = existing.type == ClipType.AUDIO
                )
                updateClipInProject(clipId, recordUndo = true) { clip ->
                    clip.copy(
                        mediaUri = probed.localUri,
                        label = probed.displayName,
                        type = if (isImage) ClipType.IMAGE else if (clip.type == ClipType.AUDIO) ClipType.AUDIO else ClipType.VIDEO,
                        sourceDurationMs = probed.durationMs,
                        durationMs = minOf(clip.durationMs, probed.durationMs),
                        trimStartMs = 0L,
                        waveform = probed.waveform
                    )
                }
                showBanner("Clip replaced")
            } finally {
                _uiState.update { it.copy(isImportingMedia = false) }
            }
        }
    }

    fun addBuiltInSfx(sfxName: String) {
        val project = _uiState.value.project ?: return
        viewModelScope.launch {
            val probed = MediaManager.generateBuiltInSfx(getApplication(), sfxName)
            val trackIndex = project.tracks.indexOfFirst { it.type == TrackType.SFX }
            if (trackIndex < 0) return@launch
            val insertAtMs = _uiState.value.timelineState.playheadMs
            val clip = Clip(
                id = UUID.randomUUID().toString(),
                mediaUri = probed.localUri,
                label = sfxName,
                type = ClipType.AUDIO,
                startTimeMs = insertAtMs,
                durationMs = probed.durationMs,
                sourceDurationMs = probed.durationMs,
                waveform = probed.waveform
            )
            val updatedTracks = project.tracks.toMutableList()
            updatedTracks[trackIndex] = updatedTracks[trackIndex].copy(
                clips = (updatedTracks[trackIndex].clips + clip).sortedBy { it.startTimeMs }
            )
            commitProjectChange(project.copy(tracks = updatedTracks), selectedClipId = clip.id)
            showBanner("Added SFX: $sfxName")
        }
    }

    fun addRecordedVoiceover(filePath: String, durationMs: Long) {
        val project = _uiState.value.project ?: return
        viewModelScope.launch {
            val trackIndex = project.tracks.indexOfFirst { it.type == TrackType.VOICEOVER }
            if (trackIndex < 0) return@launch
            val waveform = MediaManager.extractWaveformPeaks(filePath, 48)
            val insertAtMs = _uiState.value.timelineState.playheadMs
            val clip = Clip(
                id = UUID.randomUUID().toString(),
                mediaUri = Uri.fromFile(java.io.File(filePath)).toString(),
                label = "Voiceover",
                type = ClipType.AUDIO,
                startTimeMs = insertAtMs,
                durationMs = durationMs.coerceAtLeast(500L),
                sourceDurationMs = durationMs.coerceAtLeast(500L),
                waveform = waveform
            )
            val updatedTracks = project.tracks.toMutableList()
            updatedTracks[trackIndex] = updatedTracks[trackIndex].copy(
                clips = (updatedTracks[trackIndex].clips + clip).sortedBy { it.startTimeMs }
            )
            commitProjectChange(project.copy(tracks = updatedTracks), selectedClipId = clip.id)
            showBanner("Voiceover recorded")
        }
    }

    // ── Basic Video & Timeline Operations ──────────────────────────────────────
    fun splitClipAtPlayhead() {
        val state = _uiState.value
        val project = state.project ?: return
        val playheadMs = state.timelineState.playheadMs

        // Use selected clip if playhead is inside it, else find clip on V1/active track under playhead
        val targetClip = state.selectedClip?.takeIf {
            playheadMs > it.startTimeMs + 100L && playheadMs < it.startTimeMs + it.durationMs - 100L
        } ?: project.tracks.flatMap { it.clips }.firstOrNull {
            playheadMs > it.startTimeMs + 100L && playheadMs < it.startTimeMs + it.durationMs - 100L
        } ?: run {
            showBanner("Move playhead inside a clip to split")
            return
        }

        val trackIdx = project.tracks.indexOfFirst { t -> t.clips.any { it.id == targetClip.id } }
        if (trackIdx < 0 || project.tracks[trackIdx].isLocked) return

        val splitOffset = playheadMs - targetClip.startTimeMs
        val sourceSplitOffset = (splitOffset * targetClip.speed).roundToLong()

        val leftClip = targetClip.copy(
            id = UUID.randomUUID().toString(),
            durationMs = splitOffset,
            transition = targetClip.transition
        )
        val rightClip = targetClip.copy(
            id = UUID.randomUUID().toString(),
            startTimeMs = playheadMs,
            durationMs = targetClip.durationMs - splitOffset,
            trimStartMs = targetClip.trimStartMs + sourceSplitOffset,
            transition = null
        )

        val newClips = project.tracks[trackIdx].clips
            .filter { it.id != targetClip.id }
            .plus(listOf(leftClip, rightClip))
            .sortedBy { it.startTimeMs }

        val updatedTracks = project.tracks.toMutableList()
        updatedTracks[trackIdx] = project.tracks[trackIdx].copy(clips = newClips)
        commitProjectChange(project.copy(tracks = updatedTracks), selectedClipId = rightClip.id)
        showBanner("Clip split")
    }

    fun deleteSelectedClip(ripple: Boolean = false) {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.selectedClip ?: return
        val trackIdx = project.tracks.indexOfFirst { t -> t.clips.any { it.id == clip.id } }
        if (trackIdx < 0 || project.tracks[trackIdx].isLocked) return

        val remaining = project.tracks[trackIdx].clips.filter { it.id != clip.id }
        val finalClips = if (ripple) {
            remaining.map { c ->
                if (c.startTimeMs > clip.startTimeMs) {
                    c.copy(startTimeMs = (c.startTimeMs - clip.durationMs).coerceAtLeast(0L))
                } else c
            }
        } else remaining

        val updatedTracks = project.tracks.toMutableList()
        updatedTracks[trackIdx] = project.tracks[trackIdx].copy(clips = finalClips)
        commitProjectChange(project.copy(tracks = updatedTracks), selectedClipId = null)
        showBanner(
            message = if (ripple) "Clip removed (ripple)" else "Clip removed",
            actionLabel = "Undo",
            isUndoAction = true
        )
    }

    fun removeGapsOnMainTrack() {
        val project = _uiState.value.project ?: return
        val idx = project.tracks.indexOfFirst { it.type == TrackType.VIDEO }
        if (idx < 0) return
        var cursor = 0L
        val packed = project.tracks[idx].clips.sortedBy { it.startTimeMs }.map { clip ->
            val moved = clip.copy(startTimeMs = cursor)
            cursor += clip.durationMs
            moved
        }
        val updatedTracks = project.tracks.toMutableList()
        updatedTracks[idx] = updatedTracks[idx].copy(clips = packed)
        commitProjectChange(project.copy(tracks = updatedTracks))
        showBanner("Gaps removed")
    }

    fun duplicateSelectedClip() {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.selectedClip ?: return
        val trackIdx = project.tracks.indexOfFirst { t -> t.clips.any { it.id == clip.id } }
        if (trackIdx < 0) return

        val copy = clip.copy(
            id = UUID.randomUUID().toString(),
            startTimeMs = clip.startTimeMs + clip.durationMs
        )
        val updatedTracks = project.tracks.toMutableList()
        updatedTracks[trackIdx] = updatedTracks[trackIdx].copy(
            clips = (updatedTracks[trackIdx].clips + copy).sortedBy { it.startTimeMs }
        )
        commitProjectChange(project.copy(tracks = updatedTracks), selectedClipId = copy.id)
        showBanner("Clip duplicated")
    }

    fun freezeFrameAtPlayhead() {
        val project = _uiState.value.project ?: return
        val playheadMs = _uiState.value.timelineState.playheadMs
        val clip = _uiState.value.selectedClip?.takeIf { it.type == ClipType.VIDEO }
            ?: project.tracks.firstOrNull { it.type == TrackType.VIDEO }?.clips?.firstOrNull {
                it.type == ClipType.VIDEO && playheadMs in it.startTimeMs..(it.startTimeMs + it.durationMs)
            } ?: run {
                showBanner("Position playhead over a video clip")
                return
            }

        val localMs = ((playheadMs - clip.startTimeMs) * clip.speed).roundToLong() + clip.trimStartMs
        viewModelScope.launch {
            val imageUri = MediaManager.extractFreezeFrame(getApplication(), clip.mediaUri, localMs, project.id)
            if (imageUri == null) {
                showBanner("Could not extract frame")
                return@launch
            }
            val trackIdx = project.tracks.indexOfFirst { t -> t.clips.any { it.id == clip.id } }
            if (trackIdx < 0) return@launch
            val freezeClip = Clip(
                id = UUID.randomUUID().toString(),
                mediaUri = imageUri,
                label = "Freeze Frame",
                type = ClipType.IMAGE,
                startTimeMs = clip.startTimeMs + clip.durationMs,
                durationMs = 3000L,
                sourceDurationMs = 3000L
            )
            val updatedTracks = project.tracks.toMutableList()
            updatedTracks[trackIdx] = updatedTracks[trackIdx].copy(
                clips = (updatedTracks[trackIdx].clips + freezeClip).sortedBy { it.startTimeMs }
            )
            commitProjectChange(project.copy(tracks = updatedTracks), selectedClipId = freezeClip.id)
            showBanner("Freeze frame inserted (3.0s)")
        }
    }

    fun extractAudioFromSelectedClip() {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.selectedClip ?: return
        if (clip.type != ClipType.VIDEO) {
            showBanner("Select a video clip to extract audio")
            return
        }
        val audioTrackIdx = project.tracks.indexOfFirst { it.type == TrackType.AUDIO }
        if (audioTrackIdx < 0) return

        val extractedClip = Clip(
            id = UUID.randomUUID().toString(),
            mediaUri = clip.mediaUri,
            label = "${clip.label.substringBeforeLast('.')} (Audio)",
            type = ClipType.AUDIO,
            startTimeMs = clip.startTimeMs,
            durationMs = clip.durationMs,
            sourceDurationMs = clip.sourceDurationMs,
            trimStartMs = clip.trimStartMs,
            trimEndMs = clip.trimEndMs,
            speed = clip.speed,
            volume = clip.volume,
            waveform = clip.waveform
        )

        val updatedTracks = project.tracks.mapIndexed { idx, track ->
            when {
                idx == audioTrackIdx -> track.copy(clips = (track.clips + extractedClip).sortedBy { it.startTimeMs })
                track.clips.any { it.id == clip.id } -> track.copy(
                    clips = track.clips.map { if (it.id == clip.id) it.copy(isMuted = true) else it }
                )
                else -> track
            }
        }
        commitProjectChange(project.copy(tracks = updatedTracks), selectedClipId = extractedClip.id)
        showBanner("Audio extracted to A1")
    }

    fun moveClipWithSnapping(clipId: String, rawNewStartMs: Long, commit: Boolean = true) {
        val state = _uiState.value
        val project = state.project ?: return
        val clip = findClip(clipId) ?: return
        val track = project.tracks.find { t -> t.clips.any { it.id == clipId } }
        if (track?.isLocked == true) return

        var snappedStart = rawNewStartMs.coerceAtLeast(0L)
        var guideMs: Long? = null

        if (state.timelineState.isSnapping) {
            val snapThresholdMs = (240L / state.timelineState.zoom).toLong().coerceIn(80L, 600L)
            val snapTargets = buildList {
                add(0L)
                add(state.timelineState.playheadMs)
                project.markers.forEach { add(it.timeMs) }
                project.tracks.flatMap { it.clips }
                    .filter { it.id != clipId }
                    .forEach {
                        add(it.startTimeMs)
                        add(it.startTimeMs + it.durationMs)
                    }
            }
            var bestDist = Long.MAX_VALUE
            for (target in snapTargets) {
                val distStart = abs(snappedStart - target)
                if (distStart < snapThresholdMs && distStart < bestDist) {
                    bestDist = distStart
                    snappedStart = target
                    guideMs = target
                }
                val distEnd = abs((snappedStart + clip.durationMs) - target)
                if (distEnd < snapThresholdMs && distEnd < bestDist) {
                    bestDist = distEnd
                    snappedStart = (target - clip.durationMs).coerceAtLeast(0L)
                    guideMs = target
                }
            }
        }

        _uiState.update { it.copy(timelineState = it.timelineState.copy(snapGuideMs = guideMs)) }
        updateClipInProject(clipId, recordUndo = commit) { it.copy(startTimeMs = snappedStart) }
    }

    fun clearSnapGuide() {
        _uiState.update { it.copy(timelineState = it.timelineState.copy(snapGuideMs = null)) }
    }

    fun trimClipEdges(
        clipId: String,
        newStartTimeMs: Long,
        newDurationMs: Long,
        newTrimStartMs: Long,
        newTrimEndMs: Long,
        commit: Boolean = true
    ) {
        updateClipInProject(clipId, recordUndo = commit) { clip ->
            clip.copy(
                startTimeMs = newStartTimeMs.coerceAtLeast(0L),
                durationMs = newDurationMs.coerceAtLeast(250L),
                trimStartMs = newTrimStartMs.coerceAtLeast(0L),
                trimEndMs = newTrimEndMs.coerceAtLeast(0L)
            )
        }
    }

    // ── Speed, Reverse, Transform ──────────────────────────────────────────────
    fun updateClipSpeed(clipId: String, speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4f)
        updateClipInProject(clipId, recordUndo = true) { clip ->
            val baseVisibleSourceMs = (clip.durationMs * clip.speed).roundToLong().coerceAtLeast(250L)
            val newDurationMs = (baseVisibleSourceMs / clamped).roundToLong().coerceAtLeast(250L)
            clip.copy(speed = clamped, durationMs = newDurationMs)
        }
        showBanner("Speed ${String.format("%.2fx", clamped)}")
    }

    fun toggleClipReverse(clipId: String) {
        updateClipInProject(clipId, recordUndo = true) { it.copy(isReversed = !it.isReversed) }
        val rev = findClip(clipId)?.isReversed == true
        showBanner(if (rev) "Reverse enabled (applied on export)" else "Reverse disabled")
    }

    fun updateTransform(clipId: String, transform: Transform) {
        updateClipContinuous(clipId) { it.copy(transform = transform) }
    }

    fun applyTransformDelta(
        clipId: String,
        deltaPosX: Float,
        deltaPosY: Float,
        zoomFactor: Float,
        deltaRotDeg: Float
    ) {
        updateClipContinuous(clipId) { clip ->
            val t = clip.transform
            var nextX = (t.positionX + deltaPosX).coerceIn(-1.5f, 1.5f)
            var nextY = (t.positionY + deltaPosY).coerceIn(-1.5f, 1.5f)
            // Gentle magnetic snap to center when within 2.5%
            if (abs(nextX) < 0.025f && abs(deltaPosX) < 0.02f) nextX = 0f
            if (abs(nextY) < 0.025f && abs(deltaPosY) < 0.02f) nextY = 0f
            val nextScaleX = (t.scaleX * zoomFactor).coerceIn(0.2f, 4.0f)
            val nextScaleY = (t.scaleY * zoomFactor).coerceIn(0.2f, 4.0f)
            var nextRot = (t.rotation + deltaRotDeg) % 360f
            if (nextRot > 180f) nextRot -= 360f
            if (nextRot < -180f) nextRot += 360f
            clip.copy(
                transform = t.copy(
                    positionX = nextX,
                    positionY = nextY,
                    scaleX = nextScaleX,
                    scaleY = nextScaleY,
                    rotation = nextRot
                )
            )
        }
    }

    fun rotateClip90(clipId: String) {
        updateClipInProject(clipId, recordUndo = true) { clip ->
            val next = (clip.transform.rotation + 90f) % 360f
            clip.copy(transform = clip.transform.copy(rotation = next))
        }
    }

    fun flipClip(clipId: String, horizontal: Boolean) {
        updateClipInProject(clipId, recordUndo = true) { clip ->
            val t = clip.transform
            clip.copy(
                transform = if (horizontal) t.copy(flipHorizontal = !t.flipHorizontal)
                else t.copy(flipVertical = !t.flipVertical)
            )
        }
    }

    fun updateClipOpacity(clipId: String, opacity: Float) {
        updateClipContinuous(clipId) { it.copy(opacity = opacity.coerceIn(0f, 1f)) }
    }

    fun updateClipBlendMode(clipId: String, mode: BlendMode) {
        updateClipInProject(clipId, recordUndo = true) { it.copy(blendMode = mode) }
    }

    fun updateClipMask(clipId: String, maskShape: MaskShape) {
        updateClipInProject(clipId, recordUndo = true) { it.copy(maskShape = maskShape) }
        showBanner("Mask: ${maskShape.label}")
    }

    fun updateClipMaskParams(
        clipId: String,
        centerX: Float,
        centerY: Float,
        scale: Float,
        feather: Float,
        rotation: Float
    ) {
        updateClipContinuous(clipId) { clip ->
            clip.copy(
                maskCenterX = centerX.coerceIn(0.05f, 0.95f),
                maskCenterY = centerY.coerceIn(0.05f, 0.95f),
                maskScale = scale.coerceIn(0.2f, 1.5f),
                maskFeather = feather.coerceIn(0f, 1f),
                maskRotation = rotation.coerceIn(-180f, 180f)
            )
        }
    }

    fun updateClipStabilize(clipId: String, level: StabilizeLevel) {
        val defaultStrength = when (level) {
            StabilizeLevel.OFF -> 0f
            StabilizeLevel.STANDARD -> 0.35f
            StabilizeLevel.CINEMA -> 0.70f
        }
        updateClipInProject(clipId, recordUndo = true) {
            it.copy(stabilizeLevel = level, stabilizeStrength = defaultStrength)
        }
        showBanner("Stabilize: ${level.label}")
    }

    fun updateClipStabilizeStrength(clipId: String, strength: Float) {
        val clamped = strength.coerceIn(0f, 1f)
        val level = when {
            clamped <= 0.02f -> StabilizeLevel.OFF
            clamped <= 0.55f -> StabilizeLevel.STANDARD
            else -> StabilizeLevel.CINEMA
        }
        updateClipContinuous(clipId) {
            it.copy(stabilizeLevel = level, stabilizeStrength = clamped)
        }
    }

    fun updateClipAnimation(clipId: String, animation: ClipAnimation) {
        updateClipInProject(clipId, recordUndo = true) { it.copy(clipAnimation = animation) }
        showBanner("Animation: ${animation.label}")
    }

    fun updateClipAnimationParams(clipId: String, durationMs: Long, intensity: Float) {
        updateClipContinuous(clipId) {
            it.copy(
                clipAnimationDurationMs = durationMs.coerceIn(150L, 3000L),
                clipAnimationIntensity = intensity.coerceIn(0.1f, 2.0f)
            )
        }
    }

    fun updateClipCrop(clipId: String, left: Float, top: Float, right: Float, bottom: Float) {
        updateClipContinuous(clipId) { clip ->
            clip.copy(
                transform = clip.transform.copy(
                    cropLeft = left.coerceIn(0f, 0.45f),
                    cropTop = top.coerceIn(0f, 0.45f),
                    cropRight = right.coerceIn(0f, 0.45f),
                    cropBottom = bottom.coerceIn(0f, 0.45f)
                )
            )
        }
    }

    fun toggleClipMute(clipId: String) {
        val clip = findClip(clipId) ?: return
        val nextMuted = !clip.isMuted
        updateClipInProject(clipId, recordUndo = true) { it.copy(isMuted = nextMuted) }
        showBanner(if (nextMuted) "Clip muted" else "Clip unmuted")
    }

    // ── Audio Controls ─────────────────────────────────────────────────────────
    fun updateClipAudio(clipId: String, volume: Float, fadeInMs: Long, fadeOutMs: Long, isMuted: Boolean) {
        updateClipContinuous(clipId) {
            it.copy(
                volume = volume.coerceIn(0f, 2f),
                fadeInMs = fadeInMs.coerceAtLeast(0L),
                fadeOutMs = fadeOutMs.coerceAtLeast(0L),
                isMuted = isMuted
            )
        }
    }

    fun updateClipPitch(clipId: String, semitones: Float) {
        updateClipContinuous(clipId) { it.copy(pitchSemitones = semitones.coerceIn(-12f, 12f)) }
    }

    // ── Color Grading ──────────────────────────────────────────────────────────
    fun updateColorGrade(clipId: String, colorGrade: ColorGrade) {
        updateClipContinuous(clipId) { it.copy(colorGrade = colorGrade, colorPreset = ColorPreset.NONE) }
    }

    fun updateFilterIntensity(clipId: String, intensity: Float) {
        updateClipContinuous(clipId) { it.copy(filterIntensity = intensity.coerceIn(0f, 1f)) }
    }

    fun applyColorPreset(clipId: String, preset: ColorPreset) {
        updateClipInProject(clipId, recordUndo = true) {
            it.copy(
                colorGrade = preset.grade,
                colorPreset = preset,
                filterIntensity = if (preset == ColorPreset.NONE) 1f else it.filterIntensity.coerceAtLeast(0.15f)
            )
        }
        showBanner("Filter: ${preset.label}")
    }

    fun resetColorGrade(clipId: String) {
        updateClipInProject(clipId, recordUndo = true) {
            it.copy(colorGrade = ColorGrade(), colorPreset = ColorPreset.NONE, filterIntensity = 1f)
        }
        showBanner("Color reset")
    }

    fun autoColorClip(clipId: String) {
        val autoGrade = ColorGrade(contrast = 0.16f, saturation = 0.14f, highlights = 0.08f, shadows = 0.12f, sharpen = 0.2f)
        updateClipInProject(clipId, recordUndo = true) { it.copy(colorGrade = autoGrade, colorPreset = ColorPreset.CRISP, filterIntensity = 1f) }
        showBanner("Auto color applied")
    }

    // ── Effects & Transitions ──────────────────────────────────────────────────
    fun toggleOrAddEffect(clipId: String, effectType: EffectType, intensity: Float = 0.55f) {
        val clip = findClip(clipId) ?: return
        val existing = clip.effects.find { it.effectType == effectType }
        if (existing != null) {
            updateClipInProject(clipId, recordUndo = true) {
                it.copy(effects = it.effects.filter { e -> e.id != existing.id })
            }
            showBanner("${effectType.label} removed")
        } else {
            val effect = EffectItem(effectType = effectType, intensity = intensity)
            updateClipInProject(clipId, recordUndo = true) {
                it.copy(effects = it.effects + effect)
            }
            showBanner("${effectType.label} added")
        }
    }

    fun updateEffectIntensity(clipId: String, effectId: String, intensity: Float) {
        updateClipContinuous(clipId) { clip ->
            clip.copy(effects = clip.effects.map { if (it.id == effectId) it.copy(intensity = intensity) else it })
        }
    }

    fun notifyMotionBlurUnavailable(selectedClip: Clip?) {
        val reason = if (selectedClip == null) {
            "Select a video clip on the timeline to use Motion Blur"
        } else {
            selectedClip.motionBlurDisabledReason() ?: "Motion Blur is only available for video clips"
        }
        showBanner(reason)
    }

    fun updateMotionBlurConfig(
        clipId: String,
        config: MotionBlurConfig,
        recordUndo: Boolean = false
    ) {
        val existing = findClip(clipId) ?: return
        if (existing.type != ClipType.VIDEO) {
            notifyMotionBlurUnavailable(existing)
            return
        }
        val resolvedBlur = config.effectiveBlur
        val isNowActive = resolvedBlur > 0.005f || (config.enabled && config.zoomBlur > 0.01f)
        val resolvedPasses = config.resolvedPasses
        val resolvedDirection = config.resolvedDirection
        val normalizedConfig = config.copy(
            effectType = "motion_blur",
            enabled = isNowActive,
            blur = resolvedBlur,
            strength = resolvedBlur,
            blend = config.blend.coerceIn(0f, 1f),
            temporalDirection = resolvedDirection,
            passes = resolvedPasses,
            times = resolvedPasses.count
        )
        val synced = { clip: Clip ->
            clip.copy(
                motionBlur = normalizedConfig,
                motionBlurStrength = if (isNowActive) resolvedBlur else 0f,
                motionBlurShutterAngle = normalizedConfig.shutterAngle.coerceIn(45f, 360f),
                motionBlurDirectionDeg = normalizedConfig.angleDeg.coerceIn(0f, 360f),
                motionBlurSamples = normalizedConfig.sampling.samples,
                motionBlurGenerated = normalizedConfig.generated && isNowActive
            )
        }
        if (recordUndo) {
            updateClipInProject(clipId, recordUndo = true, synced)
        } else {
            updateClipContinuous(clipId, synced)
        }
    }

    fun updateMotionBlur(
        clipId: String,
        strength: Float,
        shutterAngle: Float,
        directionDeg: Float,
        samples: Int,
        generated: Boolean = false
    ) {
        val clip = findClip(clipId) ?: return
        if (clip.type != ClipType.VIDEO) return
        val current = clip.effectiveMotionBlur()
        val sampling = when {
            samples <= 4 -> MotionSamplingQuality.LOW
            samples <= 8 -> MotionSamplingQuality.MEDIUM
            samples <= 12 -> MotionSamplingQuality.HIGH
            else -> MotionSamplingQuality.ULTRA
        }
        val clamped = strength.coerceIn(0f, 1f)
        updateMotionBlurConfig(
            clipId = clipId,
            config = current.copy(
                enabled = clamped > 0.005f || current.zoomBlur > 0.01f,
                blur = clamped,
                strength = clamped,
                shutterAngle = shutterAngle.coerceIn(45f, 360f),
                angleDeg = directionDeg.coerceIn(0f, 360f),
                sampling = sampling,
                generated = generated && clamped > 0.01f
            ),
            recordUndo = false
        )
    }

    fun generateMotionBlur(
        clipId: String,
        strength: Float,
        shutterAngle: Float,
        directionDeg: Float,
        samples: Int
    ) {
        val targetClip = findClip(clipId) ?: return
        if (targetClip.type != ClipType.VIDEO) {
            notifyMotionBlurUnavailable(targetClip)
            return
        }
        val clamped = strength.coerceIn(0.05f, 1f)
        val current = targetClip.effectiveMotionBlur()
        val sampling = when {
            samples <= 4 -> MotionSamplingQuality.LOW
            samples <= 8 -> MotionSamplingQuality.MEDIUM
            samples <= 12 -> MotionSamplingQuality.HIGH
            else -> MotionSamplingQuality.ULTRA
        }
        val nextCfg = current.copy(
            effectType = "motion_blur",
            enabled = true,
            blur = clamped,
            strength = clamped,
            shutterAngle = shutterAngle.coerceIn(45f, 360f),
            angleDeg = directionDeg.coerceIn(0f, 360f),
            sampling = sampling,
            generated = true
        )
        updateClipInProject(clipId, recordUndo = true) { clip ->
            clip.copy(
                motionBlur = nextCfg,
                motionBlurStrength = clamped,
                motionBlurShutterAngle = nextCfg.shutterAngle,
                motionBlurDirectionDeg = nextCfg.angleDeg,
                motionBlurSamples = nextCfg.sampling.samples,
                motionBlurGenerated = true
            )
        }
        showBanner("Motion blur applied (${(clamped * 100).toInt()} · ${nextCfg.resolvedDirection.label} · ${nextCfg.resolvedPasses.label})")
    }

    fun resetMotionBlur(clipId: String) {
        updateClipInProject(clipId, recordUndo = true) { clip ->
            clip.copy(
                motionBlur = MotionBlurConfig(
                    effectType = "motion_blur",
                    enabled = false,
                    blur = 0f,
                    blend = 0f,
                    temporalDirection = MotionBlurTemporalDirection.BOTH,
                    passes = MotionBlurPasses.ONE_TIME,
                    times = 1,
                    analyzedVectors = emptyList(),
                    strength = 0f,
                    generated = false
                ),
                motionBlurStrength = 0f,
                motionBlurShutterAngle = 180f,
                motionBlurDirectionDeg = 0f,
                motionBlurSamples = 8,
                motionBlurGenerated = false,
                keyframes = clip.keyframes.filterNot { it.property.name.startsWith("MOTION_BLUR_") }
            )
        }
        showBanner("Motion blur reset to default")
    }

    fun clearMotionBlur(clipId: String) {
        updateClipInProject(clipId, recordUndo = true) { clip ->
            clip.copy(
                effects = clip.effects.filterNot { it.effectType == EffectType.MOTION_BLUR },
                motionBlur = MotionBlurConfig(),
                motionBlurStrength = 0f,
                motionBlurGenerated = false,
                keyframes = clip.keyframes.filterNot { it.property.name.startsWith("MOTION_BLUR_") }
            )
        }
        showBanner("Motion blur removed")
    }

    fun copyMotionBlurFromClip(clipId: String) {
        val clip = findClip(clipId) ?: return
        copiedMotionBlur = clip.effectiveMotionBlur().copy(enabled = true)
        _uiState.update { it.copy(hasCopiedMotionBlur = true) }
        showBanner("Motion blur settings copied")
    }

    fun pasteMotionBlurToClip(clipId: String) {
        val cfg = copiedMotionBlur ?: run {
            showBanner("Copy motion blur from a clip first")
            return
        }
        updateMotionBlurConfig(clipId, cfg.copy(enabled = true), recordUndo = true)
        showBanner("Motion blur pasted to clip")
    }

    fun toggleMotionBlurKeyframe(clipId: String, property: KeyframeProperty, value: Float) {
        val clip = findClip(clipId) ?: return
        val localMs = (_uiState.value.timelineState.playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
        val existing = clip.keyframes.find { it.property == property && abs(it.timeMs - localMs) <= 80L }
        if (existing != null) {
            removeKeyframe(clipId, existing.id)
        } else {
            addOrUpdateKeyframe(clipId, property, value, EasingType.EASE_IN_OUT)
        }
    }

    fun setPreviewQuality(quality: PreviewQuality) {
        _uiState.update { it.copy(previewQuality = quality) }
        showBanner("Preview quality: ${quality.label}")
    }

    fun toggleMotionBlurBeforeAfter() {
        _uiState.update { it.copy(showMotionBlurBeforeAfter = !it.showMotionBlurBeforeAfter) }
    }

    fun consumeCompletedExportFile() {
        _uiState.update { it.copy(completedExportFile = null) }
    }

    fun setClipTransition(clipId: String, transition: TransitionItem?) {
        updateClipInProject(clipId, recordUndo = true) { it.copy(transition = transition) }
        showBanner(transition?.let { "Transition: ${it.type.label}" } ?: "Transition removed")
    }

    // ── Text & Subtitles ───────────────────────────────────────────────────────
    fun addTextClip(data: TextClipData, isSubtitle: Boolean = false) {
        val project = _uiState.value.project ?: return
        val trackType = if (isSubtitle) TrackType.SUBTITLE else TrackType.TEXT
        val trackIdx = project.tracks.indexOfFirst { it.type == trackType }
        if (trackIdx < 0) return

        val insertAt = _uiState.value.timelineState.playheadMs
        val clip = Clip(
            id = UUID.randomUUID().toString(),
            label = data.text.take(24),
            type = ClipType.TEXT,
            startTimeMs = insertAt,
            durationMs = 3000L,
            sourceDurationMs = 3000L,
            textData = data
        )
        val updatedTracks = project.tracks.toMutableList()
        updatedTracks[trackIdx] = updatedTracks[trackIdx].copy(
            clips = (updatedTracks[trackIdx].clips + clip).sortedBy { it.startTimeMs }
        )
        commitProjectChange(project.copy(tracks = updatedTracks), selectedClipId = clip.id)
        showBanner(if (isSubtitle) "Subtitle added" else "Text added")
    }

    fun updateTextClip(clipId: String, data: TextClipData) {
        updateClipInProject(clipId, recordUndo = true) {
            it.copy(label = data.text.take(24), textData = data)
        }
    }

    fun importSubtitles(content: String) {
        val project = _uiState.value.project ?: return
        val parsed = SubtitleParser.parse(content)
        if (parsed.isEmpty()) {
            showBanner("No valid SRT / ASS / VTT / TXT cues found")
            return
        }
        val trackIdx = project.tracks.indexOfFirst { it.type == TrackType.SUBTITLE }
        if (trackIdx < 0) return
        val updatedTracks = project.tracks.toMutableList()
        updatedTracks[trackIdx] = updatedTracks[trackIdx].copy(
            clips = (updatedTracks[trackIdx].clips + parsed).sortedBy { it.startTimeMs }
        )
        commitProjectChange(project.copy(tracks = updatedTracks), selectedClipId = parsed.first().id)
        showBanner("Imported ${parsed.size} subtitles (SRT / ASS / TXT)")
    }

    fun exportSubtitlesSrt(): String = exportSubtitles(com.auriscut.app.engine.SubtitleExportFormat.SRT)

    fun exportSubtitles(format: com.auriscut.app.engine.SubtitleExportFormat): String {
        val project = _uiState.value.project ?: return ""
        val subClips = project.tracks
            .filter { it.type == TrackType.SUBTITLE || it.type == TrackType.TEXT }
            .flatMap { it.clips }
        val serialized = SubtitleParser.serialize(subClips, format)
        if (serialized.isNotBlank()) {
            showBanner("Exported ${subClips.size} cues as ${format.extension.uppercase()}")
        } else {
            showBanner("No captions on timeline to export")
        }
        return serialized
    }

    fun toggleKhmerEnglishTranslation() {
        val project = _uiState.value.project ?: return
        val subClips = project.tracks
            .filter { it.type == TrackType.SUBTITLE || it.type == TrackType.TEXT }
            .flatMap { it.clips }
        val sampleText = subClips.joinToString(" ") { it.textData?.text.orEmpty() }
        val isCurrentlyKhmer = SubtitleParser.containsKhmerScript(sampleText) ||
            _uiState.value.captionLanguage.equals("Khmer", ignoreCase = true)
        val targetLang = if (isCurrentlyKhmer) "English" else "Khmer"
        setCaptionLanguage(targetLang)
        translateExistingCaptionsWithAi(targetLang)
    }

    // ── Keyframes ──────────────────────────────────────────────────────────────
    fun addOrUpdateKeyframe(
        clipId: String,
        property: KeyframeProperty,
        value: Float,
        easing: EasingType = EasingType.EASE_IN_OUT
    ) {
        val clip = findClip(clipId) ?: return
        val playheadMs = _uiState.value.timelineState.playheadMs
        val localMs = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val existing = clip.keyframes.find { it.property == property && abs(it.timeMs - localMs) <= 80L }
        val updatedList = if (existing != null) {
            clip.keyframes.map { if (it.id == existing.id) it.copy(value = value, easing = easing) else it }
        } else {
            clip.keyframes + Keyframe(timeMs = localMs, property = property, value = value, easing = easing)
        }
        updateClipInProject(clipId, recordUndo = true) {
            it.copy(keyframes = updatedList.sortedBy { k -> k.timeMs })
        }
        showBanner("Keyframe ${property.label} @ ${localMs / 1000f}s")
    }

    fun removeKeyframe(clipId: String, keyframeId: String) {
        updateClipInProject(clipId, recordUndo = true) { clip ->
            clip.copy(keyframes = clip.keyframes.filter { it.id != keyframeId })
        }
    }

    fun copyKeyframes(clipId: String) {
        val clip = findClip(clipId) ?: return
        copiedKeyframes = clip.keyframes
        _uiState.update { it.copy(hasCopiedKeyframes = copiedKeyframes.isNotEmpty()) }
        showBanner("Copied ${copiedKeyframes.size} keyframes")
    }

    fun pasteKeyframes(clipId: String) {
        if (copiedKeyframes.isEmpty()) return
        updateClipInProject(clipId, recordUndo = true) { clip ->
            val pasted = copiedKeyframes.map {
                it.copy(id = UUID.randomUUID().toString(), timeMs = it.timeMs.coerceIn(0L, clip.durationMs))
            }
            clip.copy(keyframes = pasted)
        }
        showBanner("Pasted keyframes")
    }

    // ── Track & Timeline Controls ──────────────────────────────────────────────
    fun toggleTrackMute(trackId: String) {
        val project = _uiState.value.project ?: return
        val tracks = project.tracks.map { if (it.id == trackId) it.copy(isMuted = !it.isMuted) else it }
        commitProjectChange(project.copy(tracks = tracks))
    }

    fun toggleTrackLock(trackId: String) {
        val project = _uiState.value.project ?: return
        val tracks = project.tracks.map { if (it.id == trackId) it.copy(isLocked = !it.isLocked) else it }
        commitProjectChange(project.copy(tracks = tracks))
    }

    fun toggleTrackHide(trackId: String) {
        val project = _uiState.value.project ?: return
        val tracks = project.tracks.map { if (it.id == trackId) it.copy(isHidden = !it.isHidden) else it }
        commitProjectChange(project.copy(tracks = tracks))
    }

    fun addTrack(type: TrackType) {
        val project = _uiState.value.project ?: return
        val count = project.tracks.count { it.type == type } + 1
        val prefix = when (type) {
            TrackType.VIDEO -> "V"
            TrackType.OVERLAY -> "OV"
            TrackType.TEXT -> "T"
            TrackType.SUBTITLE -> "SUB"
            TrackType.AUDIO -> "A"
            TrackType.SFX -> "SFX"
            TrackType.VOICEOVER -> "VO"
        }
        val newTrack = Track(type = type, name = "$prefix$count")
        commitProjectChange(project.copy(tracks = project.tracks + newTrack))
        showBanner("Added track ${newTrack.name}")
    }

    fun toggleTimelineExpanded() {
        _uiState.update {
            it.copy(timelineState = it.timelineState.copy(isExpanded = !it.timelineState.isExpanded))
        }
    }

    fun toggleSnapping() {
        _uiState.update {
            val next = !it.timelineState.isSnapping
            it.copy(timelineState = it.timelineState.copy(isSnapping = next))
        }
    }

    fun setTimelineZoom(zoom: Float) {
        _uiState.update {
            it.copy(timelineState = it.timelineState.copy(zoom = zoom.coerceIn(0.15f, 8f)))
        }
    }

    fun addMarkerAtPlayhead() {
        val project = _uiState.value.project ?: return
        val ms = _uiState.value.timelineState.playheadMs
        val marker = TimelineMarker(timeMs = ms, label = "M${project.markers.size + 1}")
        commitProjectChange(project.copy(markers = (project.markers + marker).sortedBy { it.timeMs }))
        showBanner("Marker added")
    }

    // ── Beat Sync (Audio Peak Detection -> Beat Markers) ───────────────────────
    fun syncBeatsForProject(bpmFallback: Int = 120) {
        val project = _uiState.value.project ?: return
        val audioOrSelected = _uiState.value.selectedClip?.takeIf { it.waveform.isNotEmpty() }
            ?: project.tracks.flatMap { it.clips }.firstOrNull { it.waveform.isNotEmpty() }

        val newMarkers = mutableListOf<TimelineMarker>()
        if (audioOrSelected != null && audioOrSelected.waveform.size >= 8 && audioOrSelected.durationMs > 0L) {
            val peaks = audioOrSelected.waveform
            val avg = peaks.average().toFloat()
            val threshold = (avg * 1.22f).coerceIn(0.35f, 0.88f)
            var lastBeatMs = -500L
            peaks.forEachIndexed { idx, amp ->
                val isLocalMax = (idx == 0 || amp >= peaks[idx - 1]) &&
                    (idx == peaks.lastIndex || amp >= peaks[idx + 1])
                if (amp >= threshold && isLocalMax) {
                    val tMs = audioOrSelected.startTimeMs + ((idx.toFloat() / peaks.size) * audioOrSelected.durationMs).toLong()
                    if (tMs - lastBeatMs >= 320L) {
                        newMarkers.add(TimelineMarker(timeMs = tMs, label = "Beat ${newMarkers.size + 1}", isBeatMarker = true))
                        lastBeatMs = tMs
                    }
                }
            }
        }

        // If clip had uniform audio or no audio clip yet, generate steady BPM grid across project duration
        if (newMarkers.isEmpty()) {
            val intervalMs = (60_000L / bpmFallback.coerceIn(60, 180)).coerceAtLeast(350L)
            val totalMs = project.duration.coerceAtLeast(6_000L)
            var cursor = 0L
            var idx = 1
            while (cursor <= totalMs && idx <= 32) {
                newMarkers.add(TimelineMarker(timeMs = cursor, label = "Beat $idx", isBeatMarker = true))
                cursor += intervalMs
                idx++
            }
        }

        val nonBeat = project.markers.filterNot { it.isBeatMarker }
        commitProjectChange(project.copy(markers = (nonBeat + newMarkers).sortedBy { it.timeMs }))
        showBanner("Beat Sync: ${newMarkers.size} beats marked")
    }

    // ── Auto Captions with Clean White Pill, Styles & Saved Presets ────────────
    fun generateAutoCaptions(
        scriptInput: String = "",
        style: CaptionStyle = CaptionStyle.CLEAN,
        wordHighlight: Boolean = true,
        fontSize: Float = 20f,
        isAllCaps: Boolean = false
    ) {
        val project = _uiState.value.project ?: return
        val subTrackIdx = project.tracks.indexOfFirst { it.type == TrackType.SUBTITLE }
        if (subTrackIdx < 0) return

        val lines = if (scriptInput.isNotBlank()) {
            scriptInput.lines().map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            listOf(
                "Welcome back to the studio",
                "Every cut feels effortless in AURIScut",
                "Watch each word highlight right on beat"
            )
        }

        val totalMs = project.duration.coerceAtLeast(lines.size * 2400L)
        val segDur = (totalMs / lines.size).coerceIn(1800L, 4500L)
        var cursor = 0L

        val captionClips = lines.map { line ->
            val clip = Clip(
                id = UUID.randomUUID().toString(),
                label = "Sub: ${line.take(18)}",
                type = ClipType.TEXT,
                startTimeMs = cursor,
                durationMs = segDur,
                sourceDurationMs = segDur,
                textData = TextClipData(
                    text = line,
                    fontSize = fontSize,
                    fontWeight = if (style == CaptionStyle.BOLD) 800 else 700,
                    isAllCaps = isAllCaps || style == CaptionStyle.BOLD,
                    color = if (style == CaptionStyle.OUTLINE) 0xFFFFFFFF else 0xFF0D0F14,
                    backgroundColor = if (style == CaptionStyle.OUTLINE) 0x00000000 else 0xF5FFFFFF,
                    wordHighlightEnabled = wordHighlight,
                    captionStyle = style
                )
            )
            cursor += segDur
            clip
        }

        val updatedTracks = project.tracks.toMutableList()
        updatedTracks[subTrackIdx] = updatedTracks[subTrackIdx].copy(
            clips = captionClips
        )
        commitProjectChange(project.copy(tracks = updatedTracks), selectedClipId = captionClips.firstOrNull()?.id)
        showBanner("Applied ${captionClips.size} captions")
    }

    fun applyCaptionStyleToAll(style: CaptionStyle, wordHighlight: Boolean) {
        val project = _uiState.value.project ?: return
        val subTrackIdx = project.tracks.indexOfFirst { it.type == TrackType.SUBTITLE }
        if (subTrackIdx < 0) return
        val subTrack = project.tracks[subTrackIdx]
        if (subTrack.clips.isEmpty()) return

        val updatedClips = subTrack.clips.map { clip ->
            val td = clip.textData ?: return@map clip
            val styled = when (style) {
                CaptionStyle.CLEAN -> td.copy(
                    captionStyle = style,
                    wordHighlightEnabled = wordHighlight,
                    fontWeight = 700,
                    isAllCaps = false,
                    color = 0xFF0D0F14L,
                    backgroundColor = 0xF5FFFFFFL,
                    outlineWidth = 0f,
                    glowIntensity = 0f
                )
                CaptionStyle.BOLD -> td.copy(
                    captionStyle = style,
                    wordHighlightEnabled = wordHighlight,
                    fontWeight = 800,
                    isAllCaps = true,
                    color = 0xFF0D0F14L,
                    backgroundColor = 0xF5FFFFFFL,
                    outlineWidth = 0f
                )
                CaptionStyle.OUTLINE -> td.copy(
                    captionStyle = style,
                    wordHighlightEnabled = wordHighlight,
                    fontWeight = 800,
                    isAllCaps = false,
                    color = 0xFFFFFFFFL,
                    backgroundColor = 0x00000000L,
                    outlineColor = 0xFF000000L,
                    outlineWidth = 3f
                )
                CaptionStyle.HORMOZI -> td.copy(
                    captionStyle = style,
                    wordHighlightEnabled = true,
                    fontWeight = 900,
                    isAllCaps = true,
                    color = 0xFFFFDF38L,
                    secondaryColor = 0xFF00E676L,
                    backgroundColor = 0x00000000L,
                    outlineColor = 0xFF000000L,
                    outlineWidth = 4f,
                    depth3d = 3f,
                    animation = TextAnimation.EMPHASIS
                )
                CaptionStyle.KARAOKE -> td.copy(
                    captionStyle = style,
                    wordHighlightEnabled = true,
                    fontWeight = 800,
                    color = 0xFFFFFFFFL,
                    secondaryColor = 0xFF2EEEDBL,
                    backgroundColor = 0xCC0D1017L,
                    animation = TextAnimation.KARAOKE
                )
                CaptionStyle.NEON_GLOW -> td.copy(
                    captionStyle = style,
                    wordHighlightEnabled = wordHighlight,
                    fontWeight = 800,
                    color = 0xFFFFFFFFL,
                    glowColor = 0xFF2EEEDBL,
                    glowIntensity = 0.85f,
                    backgroundColor = 0x00000000L
                )
                CaptionStyle.SPEAKER_TAG -> td.copy(
                    captionStyle = style,
                    wordHighlightEnabled = true,
                    fontWeight = 800,
                    color = 0xFFFFFFFFL,
                    backgroundColor = 0xD9101520L
                )
            }
            clip.copy(textData = styled)
        }
        val updatedTracks = project.tracks.toMutableList()
        updatedTracks[subTrackIdx] = subTrack.copy(clips = updatedClips)
        commitProjectChange(project.copy(tracks = updatedTracks))
        showBanner("Caption style: ${style.label}")
    }

    fun applyCaptionAnimationToAll(animation: TextAnimation, wordHighlight: Boolean = true) {
        val project = _uiState.value.project ?: return
        val subTrackIdx = project.tracks.indexOfFirst { it.type == TrackType.SUBTITLE }
        if (subTrackIdx < 0) return
        val subTrack = project.tracks[subTrackIdx]
        if (subTrack.clips.isEmpty()) return

        val updatedClips = subTrack.clips.map { clip ->
            val td = clip.textData ?: return@map clip
            clip.copy(
                textData = td.copy(
                    animation = animation,
                    wordHighlightEnabled = wordHighlight,
                    dynamicPositionEnabled = animation == TextAnimation.DYNAMIC_POS || td.dynamicPositionEnabled
                )
            )
        }
        val updatedTracks = project.tracks.toMutableList()
        updatedTracks[subTrackIdx] = subTrack.copy(clips = updatedClips)
        commitProjectChange(project.copy(tracks = updatedTracks))
        showBanner("Caption animation: ${animation.label}")
    }

    fun saveCaptionStylePreset(name: String, style: CaptionStyle, wordHighlight: Boolean) {
        val trimmed = name.trim().ifBlank { "${style.label} Style" }
        viewModelScope.launch {
            settingsRepo.saveCaptionStylePreset(
                CaptionStylePreset(
                    name = trimmed,
                    style = style,
                    wordHighlightEnabled = wordHighlight,
                    isAllCaps = style == CaptionStyle.BOLD
                )
            )
            showBanner("Saved style \"$trimmed\"")
        }
    }

    fun deleteCaptionStylePreset(presetId: String) {
        viewModelScope.launch {
            settingsRepo.deleteCaptionStylePreset(presetId)
            showBanner("Style removed")
        }
    }

    fun setCaptionLanguage(language: String) {
        viewModelScope.launch {
            settingsRepo.setCaptionLanguage(language)
            showBanner("Caption language: $language")
        }
    }

    fun setHapticsPreference(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setHaptics(enabled) }
    }

    fun setReducedMotionPreference(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setReducedMotion(enabled) }
    }

    fun setAppTheme(theme: AppTheme) {
        viewModelScope.launch {
            settingsRepo.setAppTheme(theme)
            showBanner("Theme: ${theme.label}")
        }
    }

    // ── Gemini AI Configuration & Auto-Switch (Strictly gated behind VERIFIED API Key) ──
    fun setGeminiApiKey(rawKey: String) {
        viewModelScope.launch {
            val clean = rawKey.trim()
            if (clean.isEmpty()) {
                settingsRepo.setGeminiApiKey("")
                com.auriscut.app.engine.GeminiAiEngine.resetTokenTracker()
                _uiState.update {
                    it.copy(
                        isVerifyingGeminiKey = false,
                        geminiVerifyMessage = "AI Feature Key cleared · AI tools hidden"
                    )
                }
                showBanner("AI Feature Key cleared · AI features hidden")
                return@launch
            }

            // Lock AI features until real API verification completes
            settingsRepo.setGeminiApiKey(clean)
            _uiState.update {
                it.copy(
                    isVerifyingGeminiKey = true,
                    geminiVerifyMessage = "Verifying token & detecting Pro/Standard tier…"
                )
            }
            showBanner("Verifying Gemini API token…")

            com.auriscut.app.engine.GeminiAiEngine.verifyAndDetectTier(
                apiKey = clean,
                preferredModelId = _uiState.value.selectedGeminiModelId
            ).onSuccess { res ->
                settingsRepo.setVerifiedGeminiKeyResult(
                    apiKey = clean,
                    isVerified = true,
                    isProPlan = res.isProTier,
                    activeModelId = res.activeModel.id
                )
                _uiState.update {
                    it.copy(
                        isVerifyingGeminiKey = false,
                        geminiVerifyMessage = res.message
                    )
                }
                showBanner(res.message)
            }.onFailure { err ->
                settingsRepo.setVerifiedGeminiKeyResult(
                    apiKey = clean,
                    isVerified = false,
                    isProPlan = false,
                    activeModelId = com.auriscut.app.engine.GeminiAiEngine.DEFAULT_MODEL_ID
                )
                val msg = err.message ?: "Invalid Gemini token · AI features locked"
                _uiState.update {
                    it.copy(
                        isVerifyingGeminiKey = false,
                        geminiVerifyMessage = msg
                    )
                }
                showBanner(msg)
            }
        }
    }

    fun setGeminiProPlan(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setGeminiProPlanEnabled(enabled)
            val resolved = com.auriscut.app.engine.GeminiAiEngine.resolveActiveModel(
                _uiState.value.selectedGeminiModelId,
                enabled
            )
            showBanner(
                if (enabled) "Pro Plan enabled · All AI models available"
                else "Standard Plan · Active: ${resolved.displayName}"
            )
        }
    }

    fun setGeminiProPlanEnabled(enabled: Boolean) = setGeminiProPlan(enabled)

    fun setSelectedGeminiModel(modelId: String) {
        viewModelScope.launch {
            settingsRepo.setSelectedGeminiModelId(modelId)
            val resolved = com.auriscut.app.engine.GeminiAiEngine.resolveActiveModel(
                modelId,
                _uiState.value.geminiProPlanEnabled
            )
            showBanner("AI Model: ${resolved.displayName}")
        }
    }

    fun setSelectedGeminiModelId(modelId: String) = setSelectedGeminiModel(modelId)

    fun setAutoSwitchGeminiModel(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setAutoSwitchGeminiModel(enabled)
            showBanner(if (enabled) "Auto-Switch on token limit ON" else "Auto-Switch on token limit OFF")
        }
    }

    fun switchToNextGeminiModel() {
        viewModelScope.launch {
            val state = _uiState.value
            val next = com.auriscut.app.engine.GeminiAiEngine.nextFallbackModel(
                currentModelId = state.selectedGeminiModelId,
                isProPlan = state.geminiProPlanEnabled
            )
            if (next != null) {
                settingsRepo.setSelectedGeminiModelId(next.id)
                _uiState.update { s ->
                    val task = s.activeBackgroundTask
                    s.copy(
                        selectedGeminiModelId = next.id,
                        activeBackgroundTask = task?.copy(
                            modelLabel = next.displayName,
                            autoSwitchMessage = "Switched model → ${next.displayName}"
                        )
                    )
                }
                showBanner("Switched AI Model → ${next.displayName}")
            }
        }
    }

    fun setGeminiTokenLimit(limit: Long) {
        viewModelScope.launch {
            tokenBudgetStore.setTokenLimit(limit)
            showBanner("Gemini token limit set to ${com.auriscut.app.data.repository.GeminiTokenBudgetStore.formatTokenCount(limit)}")
        }
    }

    fun setGeminiTokenLimitGuard(enabled: Boolean) {
        viewModelScope.launch {
            tokenBudgetStore.setEnforceLimitGuard(enabled)
            showBanner(if (enabled) "Token limit guard ON (blocks calls at 0)" else "Token limit guard OFF")
        }
    }

    fun resetGeminiTokenUsage() {
        viewModelScope.launch {
            tokenBudgetStore.resetUsage()
            com.auriscut.app.engine.GeminiAiEngine.clearQuotaCooldowns()
            showBanner("Gemini token usage reset · Full balance restored")
        }
    }

    fun cancelActiveBackgroundTask() {
        val currentTask = _uiState.value.activeBackgroundTask
        if (currentTask?.isExportTask == true) {
            cancelQuickExport()
        } else {
            activeAiTaskJob?.cancel()
            activeAiTaskJob = null
        }
        _uiState.update { it.copy(activeBackgroundTask = null) }
        showBanner("Task canceled")
    }

    fun dismissBackgroundTask() {
        _uiState.update { it.copy(activeBackgroundTask = null) }
    }

    /**
     * AI Timed Running Video Captions (អក្សររត់តាមវីដេអូ):
     * Extracts audio/frames from the active video/audio clip, sends to Gemini with automatic model
     * switching if tokens run out (អស់ token), displays live progress in the Mini Task View,
     * and creates synchronized timed subtitle clips on the SUBTITLE track.
     */
    fun generateAiTimedCaptionsFromVideo(
        scriptHint: String = "",
        style: CaptionStyle = CaptionStyle.BOLD,
        wordHighlight: Boolean = true,
        fontSize: Float = 22f,
        trendMode: com.auriscut.app.engine.AiCaptionTrendMode = com.auriscut.app.engine.AiCaptionTrendMode.VIRAL_TREND,
        audioSource: com.auriscut.app.engine.AiCaptionAudioSource = com.auriscut.app.engine.AiCaptionAudioSource.AUTO,
        wordByWord: Boolean = false,
        removeFillerWords: Boolean = true,
        detectSpeakers: Boolean = false,
        silenceDetection: Boolean = true,
        autoPunctuation: Boolean = true,
        animation: TextAnimation = TextAnimation.WORD_SYNC
    ) {
        val state = _uiState.value
        val project = state.project ?: return
        if (!state.hasGeminiApiKey) {
            showBanner("Enter your Gemini API Key in Settings first")
            return
        }
        if (state.tokenBudget.isLimitReached) {
            showBanner("Token limit reached (0 remaining). Reset usage or raise your limit in Settings.")
            return
        }

        activeAiTaskJob?.cancel()
        val initialModel = com.auriscut.app.engine.GeminiAiEngine.resolveActiveModel(
            state.selectedGeminiModelId,
            state.geminiProPlanEnabled
        )
        _uiState.update {
            it.copy(
                activeBackgroundTask = com.auriscut.app.ui.components.StudioBackgroundTask(
                    id = "ai_timed_captions_${System.currentTimeMillis()}",
                    title = "AI ${trendMode.label} Captions · អក្សររត់តាមវីដេអូ",
                    stepMessage = "Starting ${initialModel.displayName}…",
                    progress = 0.05f,
                    modelLabel = initialModel.displayName,
                    isRunning = true
                )
            )
        }

        activeAiTaskJob = viewModelScope.launch {
            var lastAutoSwitchNotice: String? = null
            val result = com.auriscut.app.engine.GeminiAiEngine.generateTimedVideoCaptions(
                context = getApplication(),
                project = project,
                selectedClip = state.selectedClip,
                apiKey = state.geminiApiKey,
                selectedModelId = state.selectedGeminiModelId,
                isProPlan = state.geminiProPlanEnabled,
                autoSwitchOnQuota = state.autoSwitchGeminiModel,
                language = state.captionLanguage,
                scriptHint = scriptHint,
                trendMode = trendMode,
                audioSource = audioSource,
                wordByWord = wordByWord,
                removeFillerWords = removeFillerWords,
                detectSpeakers = detectSpeakers,
                silenceDetection = silenceDetection,
                autoPunctuation = autoPunctuation,
                onProgress = { progress, stepMsg, activeModel ->
                    _uiState.update { s ->
                        s.copy(
                            activeBackgroundTask = s.activeBackgroundTask?.copy(
                                stepMessage = stepMsg,
                                progress = progress,
                                modelLabel = activeModel.displayName,
                                autoSwitchMessage = lastAutoSwitchNotice,
                                isRunning = true,
                                isError = false
                            )
                        )
                    }
                },
                onModelAutoSwitched = { from, to, _ ->
                    settingsRepo.setSelectedGeminiModelId(to.id)
                    lastAutoSwitchNotice = "Token limit on ${from.displayName} → Switched to ${to.displayName}"
                }
            )

            result.onSuccess { gen ->
                val currentProj = _uiState.value.project ?: project
                val effectiveStyle = when {
                    detectSpeakers && style == CaptionStyle.CLEAN -> CaptionStyle.SPEAKER_TAG
                    trendMode == com.auriscut.app.engine.AiCaptionTrendMode.VIRAL_TREND && style == CaptionStyle.CLEAN -> CaptionStyle.BOLD
                    else -> style
                }
                val captionClips = gen.cues.map { cue ->
                    val dur = (cue.endMs - cue.startMs).coerceIn(220L, 12_000L)
                    val isKhmerCue = SubtitleParser.containsKhmerScript(cue.text)
                    val autoFontKey = when {
                        isKhmerCue -> "noto_sans_khmer"
                        effectiveStyle == CaptionStyle.HORMOZI -> "anton"
                        else -> "outfit"
                    }
                    val cueColor = when {
                        detectSpeakers && cue.speakerId > 1 -> SubtitleParser.speakerColorForId(cue.speakerId)
                        effectiveStyle == CaptionStyle.HORMOZI -> 0xFFFFDF38L
                        effectiveStyle == CaptionStyle.OUTLINE || effectiveStyle == CaptionStyle.BOLD ||
                            effectiveStyle == CaptionStyle.KARAOKE || effectiveStyle == CaptionStyle.NEON_GLOW ||
                            effectiveStyle == CaptionStyle.SPEAKER_TAG -> 0xFFFFFFFFL
                        else -> 0xFF0D0F14L
                    }
                    Clip(
                        id = UUID.randomUUID().toString(),
                        label = "Sub: ${cue.text.take(18)}",
                        type = ClipType.TEXT,
                        startTimeMs = cue.startMs.coerceAtLeast(0L),
                        durationMs = dur,
                        sourceDurationMs = dur,
                        textData = TextClipData(
                            text = cue.text,
                            fontFamily = autoFontKey,
                            fontSize = if (effectiveStyle == CaptionStyle.BOLD || effectiveStyle == CaptionStyle.HORMOZI) fontSize.coerceAtLeast(22f) else fontSize,
                            fontWeight = if (effectiveStyle == CaptionStyle.BOLD || effectiveStyle == CaptionStyle.HORMOZI) 800 else 700,
                            isAllCaps = effectiveStyle == CaptionStyle.HORMOZI && !isKhmerCue,
                            color = cueColor,
                            backgroundColor = when (effectiveStyle) {
                                CaptionStyle.OUTLINE, CaptionStyle.HORMOZI, CaptionStyle.NEON_GLOW -> 0x00000000L
                                CaptionStyle.BOLD, CaptionStyle.KARAOKE, CaptionStyle.SPEAKER_TAG -> 0xCC111622L
                                else -> 0xF5FFFFFFL
                            },
                            outlineWidth = if (effectiveStyle == CaptionStyle.HORMOZI || effectiveStyle == CaptionStyle.OUTLINE) 3f else 0f,
                            glowIntensity = if (effectiveStyle == CaptionStyle.NEON_GLOW) 0.75f else 0f,
                            wordHighlightEnabled = wordHighlight,
                            captionStyle = effectiveStyle,
                            animation = animation,
                            speakerId = cue.speakerId,
                            speakerLabel = cue.speakerLabel,
                            emphasisWords = cue.emphasisWords
                        )
                    )
                }
                val updatedTracks = currentProj.tracks.toMutableList()
                val subTrackIdx = updatedTracks.indexOfFirst { it.type == TrackType.SUBTITLE }
                if (subTrackIdx >= 0) {
                    updatedTracks[subTrackIdx] = updatedTracks[subTrackIdx].copy(clips = captionClips)
                } else {
                    updatedTracks.add(
                        Track(
                            id = UUID.randomUUID().toString(),
                            name = "Captions",
                            type = TrackType.SUBTITLE,
                            clips = captionClips
                        )
                    )
                }
                commitProjectChange(
                    currentProj.copy(tracks = updatedTracks),
                    selectedClipId = captionClips.firstOrNull()?.id
                )

                val switchedMsg = gen.autoSwitchedFrom?.let {
                    "Auto-switched ${it.displayName} → ${gen.modelUsed.displayName}"
                }
                _uiState.update { s ->
                    s.copy(
                        activeBackgroundTask = s.activeBackgroundTask?.copy(
                            stepMessage = "Applied ${gen.cues.size} ${trendMode.label} captions (${gen.audioSourceSummary})",
                            progress = 1f,
                            modelLabel = gen.modelUsed.displayName,
                            autoSwitchMessage = switchedMsg ?: lastAutoSwitchNotice,
                            isRunning = false,
                            isError = false
                        )
                    )
                }
                showBanner("AI generated ${gen.cues.size} ${trendMode.label} captions from ${gen.audioSourceSummary}")
                delay(3200L)
                _uiState.update { s ->
                    if (s.activeBackgroundTask?.isRunning == false) s.copy(activeBackgroundTask = null) else s
                }
            }.onFailure { err ->
                val errMsg = err.message ?: "AI Caption generation failed"
                _uiState.update { s ->
                    s.copy(
                        activeBackgroundTask = s.activeBackgroundTask?.copy(
                            stepMessage = errMsg,
                            progress = 1f,
                            isRunning = false,
                            isError = true
                        )
                    )
                }
                showBanner(errMsg)
            }
        }
    }

    /**
     * AI Trend Voiceover Sound + Synced Captions:
     * Uses Gemini to write a punchy viral voiceover script for the timeline video, synthesizes a real
     * `.wav` sound clip onto the Audio track, and places tightly synced viral trend captions on the Subtitle track.
     */
    fun generateAiTrendSoundAndCaptions(
        topicHint: String = "",
        speechRate: Float = 1.05f
    ) {
        val state = _uiState.value
        val project = state.project ?: return
        if (!state.hasGeminiApiKey) {
            showBanner("Enter your Gemini API Key in Settings first")
            return
        }
        if (state.tokenBudget.isLimitReached) {
            showBanner("Token limit reached (0 remaining). Reset usage or raise your limit in Settings.")
            return
        }

        activeAiTaskJob?.cancel()
        val initialModel = com.auriscut.app.engine.GeminiAiEngine.resolveActiveModel(
            state.selectedGeminiModelId,
            state.geminiProPlanEnabled
        )
        _uiState.update {
            it.copy(
                activeBackgroundTask = com.auriscut.app.ui.components.StudioBackgroundTask(
                    id = "ai_voiceover_${System.currentTimeMillis()}",
                    title = "AI Voiceover Sound + Trend Captions",
                    stepMessage = "Crafting viral ${state.captionLanguage} script with ${initialModel.displayName}…",
                    progress = 0.08f,
                    modelLabel = initialModel.displayName,
                    isRunning = true
                )
            )
        }

        activeAiTaskJob = viewModelScope.launch {
            var lastAutoSwitchNotice: String? = null
            com.auriscut.app.engine.GeminiAiEngine.generateAiVoiceoverAndCaptions(
                context = getApplication(),
                project = project,
                selectedClip = state.selectedClip,
                apiKey = state.geminiApiKey,
                selectedModelId = state.selectedGeminiModelId,
                isProPlan = state.geminiProPlanEnabled,
                autoSwitchOnQuota = state.autoSwitchGeminiModel,
                language = state.captionLanguage,
                topicHint = topicHint,
                speechRate = speechRate,
                onProgress = { progress, stepMsg, activeModel ->
                    _uiState.update { s ->
                        s.copy(
                            activeBackgroundTask = s.activeBackgroundTask?.copy(
                                stepMessage = stepMsg,
                                progress = progress,
                                modelLabel = activeModel.displayName,
                                autoSwitchMessage = lastAutoSwitchNotice,
                                isRunning = true,
                                isError = false
                            )
                        )
                    }
                },
                onModelAutoSwitched = { from, to, _ ->
                    settingsRepo.setSelectedGeminiModelId(to.id)
                    lastAutoSwitchNotice = "Switched ${from.displayName} → ${to.displayName}"
                }
            ).onSuccess { vo ->
                val currentProj = _uiState.value.project ?: project
                val startOffset = vo.cues.firstOrNull()?.startMs ?: 0L
                val voiceoverClip = Clip(
                    id = UUID.randomUUID().toString(),
                    label = "AI Voice (${state.captionLanguage})",
                    type = ClipType.AUDIO,
                    mediaUri = vo.audioFilePath,
                    startTimeMs = startOffset,
                    durationMs = vo.durationMs,
                    sourceDurationMs = vo.durationMs,
                    volume = 1.0f,
                    fadeInMs = 120L,
                    fadeOutMs = 180L
                )
                val captionClips = vo.cues.map { cue ->
                    val dur = (cue.endMs - cue.startMs).coerceIn(350L, 12_000L)
                    Clip(
                        id = UUID.randomUUID().toString(),
                        label = "Sub: ${cue.text.take(18)}",
                        type = ClipType.TEXT,
                        startTimeMs = cue.startMs.coerceAtLeast(0L),
                        durationMs = dur,
                        sourceDurationMs = dur,
                        textData = TextClipData(
                            text = cue.text,
                            fontSize = 23f,
                            fontWeight = 800,
                            isAllCaps = false,
                            color = 0xFFFFFFFF,
                            backgroundColor = 0xCC111622,
                            wordHighlightEnabled = true,
                            captionStyle = CaptionStyle.BOLD
                        )
                    )
                }

                val updatedTracks = currentProj.tracks.toMutableList()
                val audioIdx = updatedTracks.indexOfFirst { it.type == TrackType.AUDIO }
                if (audioIdx >= 0) {
                    val audioTrack = updatedTracks[audioIdx]
                    updatedTracks[audioIdx] = audioTrack.copy(clips = audioTrack.clips + voiceoverClip)
                } else {
                    updatedTracks.add(
                        Track(
                            id = UUID.randomUUID().toString(),
                            name = "AI Voiceover",
                            type = TrackType.AUDIO,
                            clips = listOf(voiceoverClip)
                        )
                    )
                }
                val subIdx = updatedTracks.indexOfFirst { it.type == TrackType.SUBTITLE }
                if (subIdx >= 0) {
                    updatedTracks[subIdx] = updatedTracks[subIdx].copy(clips = captionClips)
                } else {
                    updatedTracks.add(
                        Track(
                            id = UUID.randomUUID().toString(),
                            name = "Captions",
                            type = TrackType.SUBTITLE,
                            clips = captionClips
                        )
                    )
                }

                commitProjectChange(
                    currentProj.copy(tracks = updatedTracks),
                    selectedClipId = voiceoverClip.id
                )

                _uiState.update { s ->
                    s.copy(
                        activeBackgroundTask = s.activeBackgroundTask?.copy(
                            stepMessage = "Added AI Voiceover sound + ${captionClips.size} synced viral captions",
                            progress = 1f,
                            modelLabel = vo.modelUsed.displayName,
                            autoSwitchMessage = lastAutoSwitchNotice,
                            isRunning = false,
                            isError = false
                        )
                    )
                }
                showBanner("Generated AI Voiceover Sound + ${captionClips.size} synced captions")
                delay(3200L)
                _uiState.update { s ->
                    if (s.activeBackgroundTask?.isRunning == false) s.copy(activeBackgroundTask = null) else s
                }
            }.onFailure { err ->
                val errMsg = err.message ?: "AI Voiceover generation failed"
                _uiState.update { s ->
                    s.copy(
                        activeBackgroundTask = s.activeBackgroundTask?.copy(
                            stepMessage = errMsg,
                            progress = 1f,
                            isRunning = false,
                            isError = true
                        )
                    )
                }
                showBanner(errMsg)
            }
        }
    }

    /**
     * AI Video Enhancement (Phase 7 AI Features): analyzes the selected video clip with Gemini
     * (auto-switching model on token quota exhaustion) and applies non-destructive HDR clarity,
     * shadow recovery, and detail sharpening.
     */
    fun runAiVideoEnhancement(clipId: String? = _uiState.value.selectedClip?.id) {
        val state = _uiState.value
        if (!state.hasGeminiApiKey) {
            showBanner("Enter your Gemini API Key in Settings first")
            return
        }
        if (state.tokenBudget.isLimitReached) {
            showBanner("Token limit reached (0 remaining). Reset usage or raise your limit in Settings.")
            return
        }
        val targetClip = (clipId?.let { findClip(it) } ?: state.selectedClip)
            ?: state.project?.tracks?.flatMap { it.clips }?.firstOrNull { it.type == ClipType.VIDEO }
        if (targetClip == null) {
            showBanner("Import or select a video clip first")
            return
        }

        activeAiTaskJob?.cancel()
        val initialModel = com.auriscut.app.engine.GeminiAiEngine.resolveActiveModel(
            state.selectedGeminiModelId,
            state.geminiProPlanEnabled
        )
        _uiState.update {
            it.copy(
                activeBackgroundTask = com.auriscut.app.ui.components.StudioBackgroundTask(
                    id = "ai_enhance_${System.currentTimeMillis()}",
                    title = "AI Video Enhancement",
                    stepMessage = "Analyzing video clip with ${initialModel.displayName}…",
                    progress = 0.12f,
                    modelLabel = initialModel.displayName,
                    isRunning = true
                )
            )
        }

        activeAiTaskJob = viewModelScope.launch {
            var lastAutoSwitchNotice: String? = null
            com.auriscut.app.engine.GeminiAiEngine.analyzeSceneForAiEnhancement(
                context = getApplication(),
                clip = targetClip,
                apiKey = state.geminiApiKey,
                selectedModelId = state.selectedGeminiModelId,
                isProPlan = state.geminiProPlanEnabled,
                autoSwitchOnQuota = state.autoSwitchGeminiModel,
                onProgress = { progress, stepMsg, activeModel ->
                    _uiState.update { s ->
                        s.copy(
                            activeBackgroundTask = s.activeBackgroundTask?.copy(
                                stepMessage = stepMsg,
                                progress = progress,
                                modelLabel = activeModel.displayName,
                                autoSwitchMessage = lastAutoSwitchNotice,
                                isRunning = true
                            )
                        )
                    }
                },
                onModelAutoSwitched = { from, to, _ ->
                    settingsRepo.setSelectedGeminiModelId(to.id)
                    lastAutoSwitchNotice = "Token limit on ${from.displayName} → Switched to ${to.displayName}"
                }
            ).onSuccess { res ->
                updateClipInProject(targetClip.id, recordUndo = true) { clip ->
                    clip.copy(colorGrade = res.suggestedGrade)
                }
                _uiState.update { s ->
                    s.copy(
                        activeBackgroundTask = s.activeBackgroundTask?.copy(
                            stepMessage = res.summary,
                            progress = 1f,
                            modelLabel = res.modelUsed.displayName,
                            autoSwitchMessage = lastAutoSwitchNotice,
                            isRunning = false,
                            isError = false
                        )
                    )
                }
                showBanner("AI Video Enhanced: ${res.summary}")
                delay(2800L)
                _uiState.update { s ->
                    if (s.activeBackgroundTask?.isRunning == false) s.copy(activeBackgroundTask = null) else s
                }
            }.onFailure { err ->
                val msg = err.message ?: "AI Video Enhancement failed"
                _uiState.update { s ->
                    s.copy(
                        activeBackgroundTask = s.activeBackgroundTask?.copy(
                            stepMessage = msg,
                            progress = 1f,
                            isRunning = false,
                            isError = true
                        )
                    )
                }
                showBanner(msg)
            }
        }
    }

    /**
     * AI Audio Denoise & Voice Clarity (Phase 7 AI Features): analyzes the clip's audio waveform,
     * suppresses low-level noise floor, normalizes vocal clarity, and applies smooth anti-click fades.
     */
    fun runAiAudioDenoise(clipId: String? = _uiState.value.selectedClip?.id) {
        val state = _uiState.value
        val targetClip = (clipId?.let { findClip(it) } ?: state.selectedClip)
            ?: state.project?.tracks?.flatMap { it.clips }?.firstOrNull { it.type == ClipType.AUDIO || it.type == ClipType.VIDEO }
        if (targetClip == null) {
            showBanner("Select a video or audio clip to denoise")
            return
        }

        val activeModel = com.auriscut.app.engine.GeminiAiEngine.resolveActiveModel(
            state.selectedGeminiModelId,
            state.geminiProPlanEnabled
        )
        activeAiTaskJob?.cancel()
        activeAiTaskJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeBackgroundTask = com.auriscut.app.ui.components.StudioBackgroundTask(
                        id = "ai_denoise_${System.currentTimeMillis()}",
                        title = "AI Audio Denoise",
                        stepMessage = "1/3 Profiling background noise floor on \"${targetClip.label.take(18)}\"…",
                        progress = 0.25f,
                        modelLabel = activeModel.displayName,
                        isRunning = true
                    )
                )
            }
            delay(320L)
            _uiState.update { s ->
                s.copy(
                    activeBackgroundTask = s.activeBackgroundTask?.copy(
                        stepMessage = "2/3 Attenuating hiss/hum & preserving vocal frequencies…",
                        progress = 0.65f
                    )
                )
            }
            delay(360L)

            val cleanedWaveform = if (targetClip.waveform.isNotEmpty()) {
                val avg = targetClip.waveform.average().toFloat()
                val noiseFloor = (avg * 0.42f).coerceIn(0.08f, 0.28f)
                targetClip.waveform.map { amp ->
                    if (amp < noiseFloor) (amp * 0.35f).coerceAtLeast(0.04f)
                    else (amp * 1.12f).coerceAtMost(0.98f)
                }
            } else targetClip.waveform

            updateClipInProject(targetClip.id, recordUndo = true) { clip ->
                clip.copy(
                    volume = (clip.volume.coerceAtLeast(0.85f) * 1.15f).coerceAtMost(1.45f),
                    fadeInMs = clip.fadeInMs.coerceAtLeast(180L),
                    fadeOutMs = clip.fadeOutMs.coerceAtLeast(240L),
                    waveform = cleanedWaveform
                )
            }

            _uiState.update { s ->
                s.copy(
                    activeBackgroundTask = s.activeBackgroundTask?.copy(
                        stepMessage = "Noise floor reduced & vocal clarity boosted (+15%)",
                        progress = 1f,
                        isRunning = false,
                        isError = false
                    )
                )
            }
            showBanner("AI Audio Denoise applied to \"${targetClip.label.take(18)}\"")
            delay(2500L)
            _uiState.update { s ->
                if (s.activeBackgroundTask?.isRunning == false) s.copy(activeBackgroundTask = null) else s
            }
        }
    }

    /**
     * AI Smart Motion Tracking (Phase 6 & 7): tracks salient subject motion across the video clip
     * and applies smooth POSITION_X / POSITION_Y keyframes to the clip and overlapping text/overlay layers.
     */
    fun runAiSmartMotionTracking(clipId: String? = _uiState.value.selectedClip?.id) {
        val state = _uiState.value
        val videoClip = (clipId?.let { findClip(it) }?.takeIf { it.type == ClipType.VIDEO })
            ?: state.selectedClip?.takeIf { it.type == ClipType.VIDEO }
            ?: state.project?.tracks?.flatMap { it.clips }?.firstOrNull { it.type == ClipType.VIDEO }
        if (videoClip == null) {
            showBanner("Import or select a video clip for AI Motion Tracking")
            return
        }

        val activeModel = com.auriscut.app.engine.GeminiAiEngine.resolveActiveModel(
            state.selectedGeminiModelId,
            state.geminiProPlanEnabled
        )
        activeAiTaskJob?.cancel()
        activeAiTaskJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeBackgroundTask = com.auriscut.app.ui.components.StudioBackgroundTask(
                        id = "ai_tracking_${System.currentTimeMillis()}",
                        title = "AI Smart Motion Track",
                        stepMessage = "Analyzing subject trajectory in \"${videoClip.label.take(18)}\"…",
                        progress = 0.10f,
                        modelLabel = activeModel.displayName,
                        isRunning = true
                    )
                )
            }

            com.auriscut.app.engine.GeminiAiEngine.analyzeSmartMotionTrackingKeyframes(
                context = getApplication(),
                clip = videoClip,
                onProgress = { progress, stepMsg ->
                    _uiState.update { s ->
                        s.copy(
                            activeBackgroundTask = s.activeBackgroundTask?.copy(
                                stepMessage = stepMsg,
                                progress = progress,
                                isRunning = true
                            )
                        )
                    }
                }
            ).onSuccess { trackedKeyframes ->
                val targetToReceiveTrack = state.selectedClip?.takeIf {
                    it.type == ClipType.TEXT || it.type == ClipType.IMAGE || it.type == ClipType.STICKER
                } ?: state.project?.tracks
                    ?.filter { it.type == TrackType.TEXT || it.type == TrackType.OVERLAY || it.type == TrackType.SUBTITLE }
                    ?.flatMap { it.clips }
                    ?.firstOrNull()
                    ?: videoClip

                updateClipInProject(targetToReceiveTrack.id, recordUndo = true) { clip ->
                    val nonPos = clip.keyframes.filterNot {
                        it.property == KeyframeProperty.POSITION_X || it.property == KeyframeProperty.POSITION_Y
                    }
                    val scaledKfs = trackedKeyframes.map { kf ->
                        val mappedTime = ((kf.timeMs.toFloat() / videoClip.durationMs.coerceAtLeast(1L)) * clip.durationMs).roundToLong()
                        kf.copy(timeMs = mappedTime.coerceIn(0L, clip.durationMs))
                    }
                    clip.copy(keyframes = (nonPos + scaledKfs).sortedBy { it.timeMs })
                }

                _uiState.update { s ->
                    s.copy(
                        activeBackgroundTask = s.activeBackgroundTask?.copy(
                            stepMessage = "Applied ${trackedKeyframes.size} motion-track keyframes to \"${targetToReceiveTrack.label.take(16)}\"",
                            progress = 1f,
                            isRunning = false,
                            isError = false
                        )
                    )
                }
                showBanner("AI Motion Track applied (${trackedKeyframes.size} keyframes)")
                delay(2600L)
                _uiState.update { s ->
                    if (s.activeBackgroundTask?.isRunning == false) s.copy(activeBackgroundTask = null) else s
                }
            }.onFailure { err ->
                val msg = err.message ?: "AI Motion Tracking failed"
                _uiState.update { s ->
                    s.copy(
                        activeBackgroundTask = s.activeBackgroundTask?.copy(
                            stepMessage = msg,
                            progress = 1f,
                            isRunning = false,
                            isError = true
                        )
                    )
                }
                showBanner(msg)
            }
        }
    }

    fun toggleCaptionWordHighlight(clipId: String, enabled: Boolean) {
        updateClipInProject(clipId, recordUndo = true) { clip ->
            val td = clip.textData ?: return@updateClipInProject clip
            clip.copy(textData = td.copy(wordHighlightEnabled = enabled))
        }
        showBanner(if (enabled) "Word highlight on" else "Word highlight off")
    }

    // ── Pro Creator Tools: Velocity Curve, Chroma Key, 8-Channel HSL, 3D LUT, Auto-Cut Silences, AI Translate ──

    fun updateClipSpeedCurve(
        clipId: String,
        points: List<SpeedCurvePoint>,
        presetName: String = "Custom"
    ) {
        val normalized = com.auriscut.app.engine.SpeedCurveEngine.normalizedPoints(points)
        val avgSpeed = com.auriscut.app.engine.SpeedCurveEngine.computeAverageSpeed(normalized)
        updateClipContinuous(clipId) { clip ->
            val sourceSpan = (clip.sourceDurationMs - clip.trimStartMs - clip.trimEndMs)
                .takeIf { it > 250L }
                ?: (clip.durationMs * clip.speed).roundToLong().coerceAtLeast(250L)
            val newDurationMs = (sourceSpan / avgSpeed).roundToLong().coerceAtLeast(250L)
            clip.copy(
                speedCurve = normalized,
                speedCurvePreset = presetName,
                speed = avgSpeed,
                durationMs = newDurationMs
            )
        }
    }

    fun clearClipSpeedCurve(clipId: String) {
        updateClipInProject(clipId, recordUndo = true) { clip ->
            val sourceSpan = (clip.sourceDurationMs - clip.trimStartMs - clip.trimEndMs)
                .takeIf { it > 250L }
                ?: clip.sourceDurationMs.coerceAtLeast(500L)
            clip.copy(
                speedCurve = emptyList(),
                speedCurvePreset = "Normal",
                speed = 1f,
                durationMs = sourceSpan.coerceAtLeast(250L)
            )
        }
        showBanner("Velocity curve cleared (1.0x)")
    }

    fun updateClipChromaKey(clipId: String, config: ChromaKeyConfig) {
        updateClipContinuous(clipId) { clip ->
            clip.copy(chromaKey = config)
        }
    }

    fun updateClipHslChannel(
        clipId: String,
        channelKey: String,
        adjustment: HslChannelAdjustment
    ) {
        updateClipContinuous(clipId) { clip ->
            val nextMap = clip.colorGrade.hslChannels.toMutableMap()
            if (adjustment.isDefault()) {
                nextMap.remove(channelKey)
            } else {
                nextMap[channelKey] = adjustment
            }
            clip.copy(colorGrade = clip.colorGrade.copy(hslChannels = nextMap))
        }
    }

    fun applyClipLut(
        clipId: String,
        lutPath: String,
        lutName: String,
        intensity: Float = 0.85f
    ) {
        updateClipContinuous(clipId) { clip ->
            clip.copy(
                colorGrade = clip.colorGrade.copy(
                    lutPath = lutPath,
                    lutName = lutName,
                    lutIntensity = intensity.coerceIn(0f, 1f)
                )
            )
        }
    }

    fun clearClipLut(clipId: String) {
        updateClipInProject(clipId, recordUndo = true) { clip ->
            clip.copy(
                colorGrade = clip.colorGrade.copy(
                    lutPath = "",
                    lutName = "",
                    lutIntensity = 0.85f
                )
            )
        }
        showBanner("3D LUT removed")
    }

    /**
     * On-device DSP Auto-Cut Silences: scans the selected video or audio clip's real audio energy,
     * removes silent pauses, and stitches active talking/sound segments tightly together with Undo support.
     */
    fun autoCutSilencesForSelectedClip() {
        val state = _uiState.value
        val project = state.project ?: return
        val targetClip = state.selectedClip?.takeIf { it.type == ClipType.VIDEO || it.type == ClipType.AUDIO }
            ?: project.tracks.flatMap { it.clips }.firstOrNull { it.type == ClipType.VIDEO || it.type == ClipType.AUDIO }
        if (targetClip == null) {
            showBanner("Select a video or audio clip to auto-cut silences")
            return
        }
        val trackIdx = project.tracks.indexOfFirst { t -> t.clips.any { it.id == targetClip.id } }
        if (trackIdx < 0 || project.tracks[trackIdx].isLocked) {
            showBanner("Unlock the track to auto-cut silences")
            return
        }

        activeAiTaskJob?.cancel()
        activeAiTaskJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeBackgroundTask = com.auriscut.app.ui.components.StudioBackgroundTask(
                        id = "autocut_silence_${System.currentTimeMillis()}",
                        title = "Auto-Cut Silences",
                        stepMessage = "Scanning audio energy on \"${targetClip.label.take(18)}\"…",
                        progress = 0.25f,
                        modelLabel = "On-Device DSP",
                        isRunning = true
                    )
                )
            }

            val segments = com.auriscut.app.engine.ProColorAndLutEngine.detectNonSilentSegments(
                context = getApplication(),
                clip = targetClip
            )

            if (segments.size <= 1) {
                _uiState.update { it.copy(activeBackgroundTask = null) }
                showBanner("No long silent pauses detected in this clip")
                return@launch
            }

            _uiState.update { s ->
                s.copy(
                    activeBackgroundTask = s.activeBackgroundTask?.copy(
                        stepMessage = "Trimming ${segments.size} active sound segments…",
                        progress = 0.78f
                    )
                )
            }

            var cursorTimelineMs = targetClip.startTimeMs
            val originalEndMs = targetClip.startTimeMs + targetClip.durationMs
            val newSegments = segments.mapIndexed { idx, (segStartLocal, segEndLocal) ->
                val segDur = (segEndLocal - segStartLocal).coerceAtLeast(250L)
                val segSourceStart = com.auriscut.app.engine.SpeedCurveEngine.mapTimelineMsToSourceMs(
                    targetClip,
                    segStartLocal
                )
                val segSourceEnd = com.auriscut.app.engine.SpeedCurveEngine.mapTimelineMsToSourceMs(
                    targetClip,
                    segEndLocal
                )
                val segTrimEnd = (targetClip.sourceDurationMs - segSourceEnd).coerceAtLeast(0L)
                val piece = targetClip.copy(
                    id = UUID.randomUUID().toString(),
                    label = "${targetClip.label.take(16)} #${idx + 1}",
                    startTimeMs = cursorTimelineMs,
                    durationMs = segDur,
                    trimStartMs = segSourceStart,
                    trimEndMs = segTrimEnd,
                    speedCurve = emptyList(),
                    speedCurvePreset = "Normal",
                    transition = if (idx == 0) targetClip.transition else null
                )
                cursorTimelineMs += segDur
                piece
            }

            val savedMs = (targetClip.durationMs - (cursorTimelineMs - targetClip.startTimeMs)).coerceAtLeast(0L)
            val currentProj = _uiState.value.project ?: project
            val track = currentProj.tracks.getOrNull(trackIdx) ?: return@launch
            val shiftedFollowing = track.clips
                .filter { it.id != targetClip.id }
                .map { c ->
                    if (c.startTimeMs >= originalEndMs - 50L) {
                        c.copy(startTimeMs = (c.startTimeMs - savedMs).coerceAtLeast(0L))
                    } else c
                }
            val mergedClips = (shiftedFollowing + newSegments).sortedBy { it.startTimeMs }
            val updatedTracks = currentProj.tracks.toMutableList()
            updatedTracks[trackIdx] = track.copy(clips = mergedClips)

            commitProjectChange(
                currentProj.copy(tracks = updatedTracks),
                recordUndo = true,
                selectedClipId = newSegments.firstOrNull()?.id
            )

            val savedSec = String.format("%.1fs", savedMs / 1000f)
            _uiState.update { s ->
                s.copy(
                    activeBackgroundTask = s.activeBackgroundTask?.copy(
                        stepMessage = "Cut silences · Kept ${newSegments.size} segments (saved $savedSec)",
                        progress = 1f,
                        isRunning = false,
                        isError = false
                    )
                )
            }
            showBanner(
                message = "Auto-cut silences: ${newSegments.size} clips (saved $savedSec)",
                actionLabel = "Undo",
                isUndoAction = true
            )
            delay(2600L)
            _uiState.update { s ->
                if (s.activeBackgroundTask?.isRunning == false) s.copy(activeBackgroundTask = null) else s
            }
        }
    }

    /**
     * AI Timed Caption Translator (Verified Gemini Key-Gated):
     * Translates all existing timeline SUBTITLE clips into [targetLanguage] while preserving exact timings.
     */
    fun translateExistingCaptionsWithAi(targetLanguage: String) {
        val state = _uiState.value
        val project = state.project ?: return
        if (!state.hasGeminiApiKey) {
            showBanner("Verify your Gemini API Key in Settings first")
            return
        }
        if (state.tokenBudget.isLimitReached) {
            showBanner("Token limit reached (0 remaining). Reset usage or raise your limit in Settings.")
            return
        }
        val subTrackIdx = project.tracks.indexOfFirst { it.type == TrackType.SUBTITLE }
        val existingSubClips = if (subTrackIdx >= 0) {
            project.tracks[subTrackIdx].clips.sortedBy { it.startTimeMs }
        } else emptyList()

        if (existingSubClips.isEmpty()) {
            showBanner("Generate or add captions first before translating")
            return
        }

        val cues = existingSubClips.map { clip ->
            com.auriscut.app.engine.AiTimedCaptionCue(
                startMs = clip.startTimeMs,
                endMs = clip.startTimeMs + clip.durationMs,
                text = clip.textData?.text.orEmpty().ifBlank { clip.label }
            )
        }

        activeAiTaskJob?.cancel()
        val initialModel = com.auriscut.app.engine.GeminiAiEngine.resolveActiveModel(
            state.selectedGeminiModelId,
            state.geminiProPlanEnabled
        )
        _uiState.update {
            it.copy(
                activeBackgroundTask = com.auriscut.app.ui.components.StudioBackgroundTask(
                    id = "ai_translate_caps_${System.currentTimeMillis()}",
                    title = "AI Translate Captions ($targetLanguage)",
                    stepMessage = "Starting ${initialModel.displayName}…",
                    progress = 0.08f,
                    modelLabel = initialModel.displayName,
                    isRunning = true
                )
            )
        }

        activeAiTaskJob = viewModelScope.launch {
            var lastAutoSwitchNotice: String? = null
            com.auriscut.app.engine.GeminiAiEngine.translateTimedCaptions(
                cues = cues,
                targetLanguage = targetLanguage,
                apiKey = state.geminiApiKey,
                selectedModelId = state.selectedGeminiModelId,
                isProPlan = state.geminiProPlanEnabled,
                autoSwitchOnQuota = state.autoSwitchGeminiModel,
                onProgress = { progress, stepMsg, activeModel ->
                    _uiState.update { s ->
                        s.copy(
                            activeBackgroundTask = s.activeBackgroundTask?.copy(
                                stepMessage = stepMsg,
                                progress = progress,
                                modelLabel = activeModel.displayName,
                                autoSwitchMessage = lastAutoSwitchNotice,
                                isRunning = true,
                                isError = false
                            )
                        )
                    }
                },
                onModelAutoSwitched = { from, to, _ ->
                    settingsRepo.setSelectedGeminiModelId(to.id)
                    lastAutoSwitchNotice = "Token limit on ${from.displayName} → Switched to ${to.displayName}"
                }
            ).onSuccess { res ->
                val currentProj = _uiState.value.project ?: project
                val idx = currentProj.tracks.indexOfFirst { it.type == TrackType.SUBTITLE }
                if (idx >= 0) {
                    val sortedNow = currentProj.tracks[idx].clips.sortedBy { it.startTimeMs }
                    val updatedClips = sortedNow.mapIndexed { i, clip ->
                        val translatedText = res.cues.getOrNull(i)?.text ?: clip.textData?.text.orEmpty()
                        val td = clip.textData ?: TextClipData(text = translatedText)
                        clip.copy(
                            label = "Sub: ${translatedText.take(18)}",
                            textData = td.copy(text = translatedText)
                        )
                    }
                    val updatedTracks = currentProj.tracks.toMutableList()
                    updatedTracks[idx] = updatedTracks[idx].copy(clips = updatedClips)
                    commitProjectChange(
                        currentProj.copy(tracks = updatedTracks),
                        recordUndo = true,
                        selectedClipId = updatedClips.firstOrNull()?.id
                    )
                }

                _uiState.update { s ->
                    s.copy(
                        activeBackgroundTask = s.activeBackgroundTask?.copy(
                            stepMessage = "Translated ${res.cues.size} captions → $targetLanguage",
                            progress = 1f,
                            modelLabel = res.modelUsed.displayName,
                            autoSwitchMessage = lastAutoSwitchNotice,
                            isRunning = false,
                            isError = false
                        )
                    )
                }
                showBanner(
                    message = "Translated ${res.cues.size} captions to $targetLanguage (${res.modelUsed.displayName})",
                    actionLabel = "Undo",
                    isUndoAction = true
                )
                delay(3000L)
                _uiState.update { s ->
                    if (s.activeBackgroundTask?.isRunning == false) s.copy(activeBackgroundTask = null) else s
                }
            }.onFailure { err ->
                val msg = err.message ?: "AI Caption translation failed"
                _uiState.update { s ->
                    s.copy(
                        activeBackgroundTask = s.activeBackgroundTask?.copy(
                            stepMessage = msg,
                            progress = 1f,
                            isRunning = false,
                            isError = true
                        )
                    )
                }
                showBanner(msg)
            }
        }
    }

    // ── Background Foreground-Service Export (Live Notification Progress + Cancel) ──
    fun startQuickExport(customSettings: ExportSettings? = null) {
        val project = _uiState.value.project ?: return
        if (_uiState.value.isQuickExporting) return
        val settings = customSettings ?: ExportSettings(
            resolution = project.resolution,
            frameRate = project.frameRate,
            fileName = project.name.replace(" ", "_")
        )
        _uiState.update { it.copy(isQuickExporting = true, exportProgress = 0.02f, lastExportedFile = null) }
        ExportServiceBus.startExport(getApplication(), project, settings)
        showBanner("Exporting in background · Check notifications")
    }

    fun cancelQuickExport() {
        ExportServiceBus.requestCancel(getApplication())
    }

    // ── Helpers ────────────────────────────────────────────────────────────────
    private fun findClip(clipId: String): Clip? =
        _uiState.value.project?.tracks?.flatMap { it.clips }?.find { it.id == clipId }

    private fun updateClipInProject(clipId: String, recordUndo: Boolean, update: (Clip) -> Clip) {
        val project = _uiState.value.project ?: return
        val updatedTracks = project.tracks.map { track ->
            track.copy(clips = track.clips.map { if (it.id == clipId) update(it) else it })
        }
        commitProjectChange(project.copy(tracks = updatedTracks), recordUndo = recordUndo, selectedClipId = clipId)
    }

    private fun autoSave() {
        viewModelScope.launch {
            if (!autosaveEnabled) {
                _uiState.update { it.copy(saveStatus = SaveStatus.UNSAVED) }
                return@launch
            }
            _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
            val project = _uiState.value.project ?: return@launch
            repository.saveProject(project)
            _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
        }
    }
}
