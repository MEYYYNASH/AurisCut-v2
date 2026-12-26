package com.auriscut.app.ui.screens.export

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auriscut.app.data.model.*
import com.auriscut.app.data.repository.ProjectRepository
import com.auriscut.app.engine.ExportFileManager
import com.auriscut.app.engine.ExportedVideoInfo
import com.auriscut.app.engine.MediaExportEngine
import com.auriscut.app.ui.components.*
import com.auriscut.app.ui.theme.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File

data class ExportUiState(
    val settings: ExportSettings = ExportSettings(),
    val projectName: String = "AURIScut Project",
    val clipCount: Int = 0,
    val durationMs: Long = 0L,
    val isExporting: Boolean = false,
    val progress: Float = 0f,
    val isDone: Boolean = false,
    val usedMedia3Transformer: Boolean = false,
    val error: String? = null,
    val outputPath: String? = null,
    val exportedInfo: ExportedVideoInfo? = null,
    val savedMediaUri: Uri? = null,
    val isSavingToDevice: Boolean = false,
    val saveProgress: Float = 0f,
    val isTransforming: Boolean = false,
    val transformLabel: String? = null,
    val transformProgress: Float = 0f,
    val isDeleted: Boolean = false,
    val toastMessage: String? = null,
    val originalMediaUri: String? = null,
    val originalClipTrimStartMs: Long = 0L,
    val originalMediaIsImage: Boolean = false
)

class ExportViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ProjectRepository(application)
    private val _uiState = MutableStateFlow(ExportUiState())
    val uiState: StateFlow<ExportUiState> = _uiState.asStateFlow()

    private var exportJob: Job? = null
    private var transformJob: Job? = null

    fun loadProjectSummary(projectId: String, initialExportedFilePath: String? = null) {
        viewModelScope.launch {
            val project = repository.getProject(projectId)
            val defaultSettings = if (project != null) {
                _uiState.value.settings.copy(
                    resolution = project.resolution,
                    frameRate = project.frameRate,
                    format = ExportFormat.MP4,
                    fileName = ExportFileManager.defaultExportFileName("mp4").substringBeforeLast('.')
                )
            } else {
                _uiState.value.settings.copy(
                    fileName = ExportFileManager.defaultExportFileName("mp4").substringBeforeLast('.')
                )
            }

            if (project != null) {
                val primaryClip = findPrimaryVideoClip(project)
                _uiState.update {
                    it.copy(
                        projectName = project.name,
                        clipCount = project.tracks.sumOf { t -> t.clips.size },
                        durationMs = project.duration,
                        settings = defaultSettings,
                        originalMediaUri = primaryClip?.mediaUri?.takeIf { u -> u.isNotBlank() },
                        originalClipTrimStartMs = primaryClip?.trimStartMs?.coerceAtLeast(0L) ?: 0L,
                        originalMediaIsImage = primaryClip?.type == ClipType.IMAGE
                    )
                }
            }

            val existingFile = initialExportedFilePath?.let { File(it) }
            if (existingFile != null && existingFile.exists()) {
                val info = MediaExportEngine.probeExportedVideo(
                    context = getApplication(),
                    file = existingFile,
                    fallbackSettings = defaultSettings,
                    fallbackDurationMs = project?.duration ?: 0L
                )
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        isDone = true,
                        progress = 1f,
                        outputPath = existingFile.absolutePath,
                        exportedInfo = info
                    )
                }
            }
        }
    }

    fun copyExportedFile() {
        val info = _uiState.value.exportedInfo ?: return
        viewModelScope.launch {
            val result = ExportFileManager.copyExportedVideo(File(info.filePath))
            result.onSuccess { copied ->
                _uiState.update {
                    it.copy(toastMessage = "Created copy: ${copied.name}")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(error = err.message ?: "Could not copy exported file.")
                }
            }
        }
    }

    fun updateSettings(settings: ExportSettings) {
        _uiState.update { it.copy(settings = settings) }
    }

    fun applySocialPreset(preset: String) {
        val current = _uiState.value.settings
        val updated = when (preset) {
            "YouTube" -> current.copy(resolution = Resolution.HD_1080, frameRate = FrameRate.FPS_30, format = ExportFormat.MP4, codec = VideoCodec.H264, quality = ExportQuality.HIGH)
            "Shorts" -> current.copy(resolution = Resolution.HD_1080, frameRate = FrameRate.FPS_60, format = ExportFormat.MP4, codec = VideoCodec.H264, quality = ExportQuality.HIGH)
            "TikTok" -> current.copy(resolution = Resolution.HD_1080, frameRate = FrameRate.FPS_30, format = ExportFormat.MP4, codec = VideoCodec.H264, quality = ExportQuality.HIGH)
            "Instagram" -> current.copy(resolution = Resolution.HD_1080, frameRate = FrameRate.FPS_30, format = ExportFormat.MP4, codec = VideoCodec.H264, quality = ExportQuality.STANDARD)
            "4K Master" -> current.copy(resolution = Resolution.UHD_4K, frameRate = FrameRate.FPS_60, format = ExportFormat.MP4, codec = VideoCodec.H265, quality = ExportQuality.HIGH)
            else -> current
        }
        _uiState.update { it.copy(settings = updated) }
    }

    fun startExport(projectId: String) {
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            val project = repository.getProject(projectId) ?: Project(id = projectId, name = _uiState.value.projectName)
            val primaryClip = findPrimaryVideoClip(project)
            val settings = _uiState.value.settings
            _uiState.update {
                it.copy(
                    isExporting = true,
                    progress = 0f,
                    isDone = false,
                    isDeleted = false,
                    savedMediaUri = null,
                    exportedInfo = null,
                    error = null,
                    originalMediaUri = primaryClip?.mediaUri?.takeIf { u -> u.isNotBlank() },
                    originalClipTrimStartMs = primaryClip?.trimStartMs?.coerceAtLeast(0L) ?: 0L,
                    originalMediaIsImage = primaryClip?.type == ClipType.IMAGE
                )
            }
            try {
                val outcome = MediaExportEngine.exportProject(
                    context = getApplication(),
                    project = project,
                    settings = settings,
                    onProgress = { p -> _uiState.update { it.copy(progress = p) } }
                )
                val info = MediaExportEngine.probeExportedVideo(
                    context = getApplication(),
                    file = outcome.outputFile,
                    fallbackSettings = settings,
                    fallbackDurationMs = project.duration
                )
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        isDone = true,
                        progress = 1f,
                        usedMedia3Transformer = outcome.usedMedia3Transformer,
                        outputPath = outcome.outputFile.absolutePath,
                        exportedInfo = info,
                        toastMessage = if (outcome.usedSafeFallback) {
                            "Exported using H.264 compatibility mode"
                        } else {
                            it.toastMessage
                        }
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isExporting = false, progress = 0f) }
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        progress = 0f,
                        error = e.message?.takeIf { m -> m.isNotBlank() } ?: "Export failed. Please try H.264 or lower resolution."
                    )
                }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        _uiState.update { it.copy(isExporting = false, progress = 0f) }
    }

    private fun findPrimaryVideoClip(project: Project): Clip? {
        return project.tracks
            .filter { !it.isHidden && it.type == TrackType.VIDEO }
            .flatMap { it.clips }
            .sortedBy { it.startTimeMs }
            .firstOrNull { clip ->
                if (clip.mediaUri.isBlank()) return@firstOrNull false
                val uri = runCatching { Uri.parse(clip.mediaUri) }.getOrNull() ?: return@firstOrNull false
                if (uri.scheme == "file") uri.path?.let { File(it).exists() } == true else true
            }
    }

    fun saveToDevice() {
        val info = _uiState.value.exportedInfo ?: return
        if (_uiState.value.isSavingToDevice || _uiState.value.savedMediaUri != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingToDevice = true, saveProgress = 0.05f, error = null) }
            val result = ExportFileManager.saveToDeviceGallery(
                context = getApplication(),
                sourceFile = File(info.filePath),
                displayName = info.fileName,
                mimeType = info.mimeType,
                onProgress = { p -> _uiState.update { it.copy(saveProgress = p) } }
            )
            result.onSuccess { uri ->
                _uiState.update {
                    it.copy(
                        isSavingToDevice = false,
                        saveProgress = 1f,
                        savedMediaUri = uri,
                        toastMessage = "Saved to Movies/AURIScut"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSavingToDevice = false,
                        saveProgress = 0f,
                        error = err.message ?: "Failed to save video to device."
                    )
                }
            }
        }
    }

    fun saveToCustomUri(destUri: Uri) {
        val info = _uiState.value.exportedInfo ?: return
        if (_uiState.value.isSavingToDevice) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingToDevice = true, saveProgress = 0.05f, error = null) }
            val result = ExportFileManager.saveToCustomUri(
                context = getApplication(),
                sourceFile = File(info.filePath),
                destUri = destUri,
                onProgress = { p -> _uiState.update { it.copy(saveProgress = p) } }
            )
            result.onSuccess {
                _uiState.update {
                    it.copy(
                        isSavingToDevice = false,
                        saveProgress = 1f,
                        savedMediaUri = it.savedMediaUri ?: destUri,
                        toastMessage = "Saved to selected folder"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSavingToDevice = false,
                        saveProgress = 0f,
                        error = err.message ?: "Could not save to chosen folder."
                    )
                }
            }
        }
    }

    fun renameVideo(newBaseName: String) {
        val info = _uiState.value.exportedInfo ?: return
        viewModelScope.launch {
            val result = ExportFileManager.renameExportedVideo(
                context = getApplication(),
                file = File(info.filePath),
                savedUri = _uiState.value.savedMediaUri,
                newBaseName = newBaseName
            )
            result.onSuccess { (renamedFile, uri) ->
                _uiState.update {
                    it.copy(
                        outputPath = renamedFile.absolutePath,
                        savedMediaUri = uri,
                        exportedInfo = info.copy(
                            filePath = renamedFile.absolutePath,
                            fileName = renamedFile.name
                        ),
                        toastMessage = "Renamed to ${renamedFile.name}"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Rename failed.") }
            }
        }
    }

    fun compressVideo(preset: CompressPreset) {
        val info = _uiState.value.exportedInfo ?: return
        if (_uiState.value.isTransforming) return
        transformJob?.cancel()
        transformJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isTransforming = true,
                    transformLabel = "Compressing (${preset.title})…",
                    transformProgress = 0.02f,
                    error = null
                )
            }
            try {
                val outFile = MediaExportEngine.transcodeVideo(
                    context = getApplication(),
                    sourceFile = File(info.filePath),
                    targetHeight = preset.targetHeight,
                    codec = VideoCodec.H264,
                    suffix = "compressed_${preset.targetHeight}p",
                    onProgress = { p -> _uiState.update { it.copy(transformProgress = p) } }
                )
                val newInfo = MediaExportEngine.probeExportedVideo(
                    context = getApplication(),
                    file = outFile,
                    fallbackSettings = _uiState.value.settings,
                    fallbackDurationMs = info.durationMs
                )
                _uiState.update {
                    it.copy(
                        isTransforming = false,
                        transformLabel = null,
                        transformProgress = 1f,
                        outputPath = outFile.absolutePath,
                        exportedInfo = newInfo,
                        savedMediaUri = null,
                        toastMessage = "Compressed to ${ExportFileManager.formatFileSize(newInfo.sizeBytes)}"
                    )
                }
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        isTransforming = false,
                        transformLabel = null,
                        error = "Compression failed: ${e.message ?: "codec error"}"
                    )
                }
            }
        }
    }

    fun convertFormat(profile: SupportedConvertProfile) {
        val info = _uiState.value.exportedInfo ?: return
        if (_uiState.value.isTransforming) return
        transformJob?.cancel()
        transformJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isTransforming = true,
                    transformLabel = "Converting to ${profile.title}…",
                    transformProgress = 0.02f,
                    error = null
                )
            }
            try {
                val suffix = if (profile.codec == VideoCodec.H265) "hevc" else "h264"
                val outFile = MediaExportEngine.transcodeVideo(
                    context = getApplication(),
                    sourceFile = File(info.filePath),
                    targetHeight = null,
                    codec = profile.codec,
                    suffix = suffix,
                    onProgress = { p -> _uiState.update { it.copy(transformProgress = p) } }
                )
                val newInfo = MediaExportEngine.probeExportedVideo(
                    context = getApplication(),
                    file = outFile,
                    fallbackSettings = _uiState.value.settings.copy(codec = profile.codec, format = ExportFormat.MP4),
                    fallbackDurationMs = info.durationMs
                )
                _uiState.update {
                    it.copy(
                        isTransforming = false,
                        transformLabel = null,
                        transformProgress = 1f,
                        outputPath = outFile.absolutePath,
                        exportedInfo = newInfo,
                        savedMediaUri = null,
                        toastMessage = "Converted to ${profile.title}"
                    )
                }
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        isTransforming = false,
                        transformLabel = null,
                        error = "Conversion failed: ${e.message ?: "unsupported codec on device"}"
                    )
                }
            }
        }
    }

    fun deleteExportedVideo() {
        val info = _uiState.value.exportedInfo ?: return
        viewModelScope.launch {
            val result = ExportFileManager.deleteExportedVideo(
                context = getApplication(),
                file = File(info.filePath),
                savedUri = _uiState.value.savedMediaUri
            )
            result.onSuccess {
                _uiState.update {
                    it.copy(
                        isDeleted = true,
                        exportedInfo = null,
                        outputPath = null,
                        savedMediaUri = null,
                        toastMessage = "Exported video deleted"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Could not delete exported file.") }
            }
        }
    }

    fun exportAgain() {
        transformJob?.cancel()
        _uiState.update {
            it.copy(
                isDone = false,
                isExporting = false,
                isDeleted = false,
                isTransforming = false,
                progress = 0f,
                error = null
            )
        }
    }

    fun emitToast(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }
}

@Composable
fun ExportScreen(
    projectId: String,
    initialExportedFilePath: String? = null,
    onBack: () -> Unit,
    viewModel: ExportViewModel = viewModel()
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(projectId, initialExportedFilePath) {
        viewModel.loadProjectSummary(projectId, initialExportedFilePath)
    }

    LaunchedEffect(uiState.toastMessage) {
        val msg = uiState.toastMessage
        if (!msg.isNullOrBlank()) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            viewModel.consumeToast()
        }
    }

    Box(Modifier.fillMaxSize()) {
        AmbientGlowBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            if (!uiState.isDone) {
                // Top Bar for Settings / Rendering state
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("export_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = colors.textPrimary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Export", style = typography.headlineMedium, color = colors.textPrimary)
                        Text(
                            "${uiState.projectName} · ${uiState.clipCount} clips",
                            style = typography.caption,
                            color = colors.textSecondary
                        )
                    }
                }
            }

            when {
                uiState.isExporting -> {
                    ExportProgressView(
                        uiState = uiState,
                        onCancel = { viewModel.cancelExport() }
                    )
                }
                uiState.isDone -> {
                    ExportCompleteScreen(
                        uiState = uiState,
                        onBackToEditor = onBack,
                        onSaveToDevice = { viewModel.saveToDevice() },
                        onSaveToCustomUri = { viewModel.saveToCustomUri(it) },
                        onCopyFile = { viewModel.copyExportedFile() },
                        onRenameVideo = { viewModel.renameVideo(it) },
                        onCompressVideo = { viewModel.compressVideo(it) },
                        onConvertFormat = { viewModel.convertFormat(it) },
                        onDeleteVideo = { viewModel.deleteExportedVideo() },
                        onExportAgain = { viewModel.exportAgain() },
                        onShowMessage = { viewModel.emitToast(it) },
                        onClearError = { viewModel.clearError() }
                    )
                }
                else -> {
                    ExportSettingsView(
                        settings = uiState.settings,
                        durationMs = uiState.durationMs,
                        error = uiState.error,
                        onSettingsChange = { viewModel.updateSettings(it) },
                        onPresetClick = { viewModel.applySocialPreset(it) },
                        onExport = { viewModel.startExport(projectId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExportSettingsView(
    settings: ExportSettings,
    durationMs: Long,
    error: String?,
    onSettingsChange: (ExportSettings) -> Unit,
    onPresetClick: (String) -> Unit,
    onExport: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val spacing = AURIScutTheme.spacing

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (error != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.error.copy(alpha = 0.12f))
                    .border(1.dp, colors.error.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = colors.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Export Failed",
                        style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.error
                    )
                }
                Text(
                    text = error,
                    style = typography.bodySmall,
                    color = colors.textPrimary
                )
                AurisGlassButton(
                    text = "Retry Export",
                    onClick = onExport,
                    modifier = Modifier.fillMaxWidth(),
                    height = 42.dp
                )
            }
        }

        // Social Quick Presets
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("YouTube", "Shorts", "TikTok", "Instagram", "4K Master").forEach { preset ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (colors.isLight) colors.surface else colors.glassFill)
                        .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                        .clickable { onPresetClick(preset) }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(preset, style = typography.labelMedium, color = colors.textPrimary)
                }
            }
        }

        AurisGlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(18.dp)) {
            Text("Resolution", style = typography.labelLarge, color = colors.textSecondary)
            Spacer(Modifier.height(6.dp))
            SlidingSegmentedControl(
                items = Resolution.entries,
                selectedItem = settings.resolution,
                labelOf = { it.label },
                onSelect = { onSettingsChange(settings.copy(resolution = it)) }
            )

            Spacer(Modifier.height(14.dp))
            Text("Frame Rate", style = typography.labelLarge, color = colors.textSecondary)
            Spacer(Modifier.height(6.dp))
            SlidingSegmentedControl(
                items = listOf(FrameRate.FPS_24, FrameRate.FPS_30, FrameRate.FPS_60),
                selectedItem = if (settings.frameRate in listOf(FrameRate.FPS_24, FrameRate.FPS_30, FrameRate.FPS_60)) settings.frameRate else FrameRate.FPS_30,
                labelOf = { "${it.fps} FPS" },
                onSelect = { onSettingsChange(settings.copy(frameRate = it)) }
            )

            Spacer(Modifier.height(14.dp))
            Text("Quality", style = typography.labelLarge, color = colors.textSecondary)
            Spacer(Modifier.height(6.dp))
            SlidingSegmentedControl(
                items = ExportQuality.entries,
                selectedItem = settings.quality,
                labelOf = { it.label },
                onSelect = { onSettingsChange(settings.copy(quality = it)) }
            )

            Spacer(Modifier.height(14.dp))
            Text("Codec (MP4)", style = typography.labelLarge, color = colors.textSecondary)
            Spacer(Modifier.height(6.dp))
            SlidingSegmentedControl(
                items = listOf(VideoCodec.H264, VideoCodec.H265),
                selectedItem = if (settings.codec == VideoCodec.H265) VideoCodec.H265 else VideoCodec.H264,
                labelOf = { if (it == VideoCodec.H264) "H.264 (Default)" else "H.265 (HEVC)" },
                onSelect = { onSettingsChange(settings.copy(codec = it, format = ExportFormat.MP4)) }
            )
        }

        AurisGlassCard(cornerRadius = 22.dp, contentPadding = PaddingValues(16.dp)) {
            ExportSummaryRow("Output", "${settings.resolution.width} × ${settings.resolution.height} · ${settings.frameRate.fps} FPS")
            ExportSummaryRow("Container / Codec", "MP4 · ${settings.codec.label}")
            ExportSummaryRow("Engine", "Media3 Transformer")
            ExportSummaryRow("Est. File Size", "~${estimateSize(settings, durationMs)} MB")
        }

        AurisGradientButton(
            text = "Export Video",
            leadingIcon = Icons.Outlined.FileDownload,
            onClick = onExport,
            modifier = Modifier.fillMaxWidth().testTag("export_start_button"),
            height = 54.dp
        )
    }
}

@Composable
private fun ExportProgressView(
    uiState: ExportUiState,
    onCancel: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val reducedMotion = AURIScutTheme.reducedMotion
    val animProgress by animateFloatAsState(
        targetValue = uiState.progress,
        animationSpec = tween(if (reducedMotion) 0 else 180, easing = FastOutSlowInEasing),
        label = "expProg"
    )

    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        AurisGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 28.dp,
            contentPadding = PaddingValues(28.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(modifier = Modifier.size(124.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                        val strokePx = 8.dp.toPx()
                        val d = size.minDimension - strokePx
                        val tl = Offset((size.width - d) / 2f, (size.height - d) / 2f)
                        drawArc(
                            color = colors.borderSubtle,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = tl,
                            size = Size(d, d),
                            style = Stroke(strokePx, cap = StrokeCap.Round)
                        )
                        drawArc(
                            brush = Brush.sweepGradient(listOf(colors.accent, colors.teal, colors.accent)),
                            startAngle = -90f,
                            sweepAngle = (360f * animProgress).coerceAtLeast(8f),
                            useCenter = false,
                            topLeft = tl,
                            size = Size(d, d),
                            style = Stroke(strokePx, cap = StrokeCap.Round)
                        )
                    }
                    Text(
                        text = "${(animProgress * 100).toInt()}%",
                        style = typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text("Rendering with Media3…", style = typography.titleLarge, color = colors.textPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "${uiState.settings.resolution.label} · ${uiState.settings.frameRate.fps} FPS · ${uiState.settings.codec.label}",
                    style = typography.mono,
                    color = colors.textSecondary
                )
                Spacer(Modifier.height(22.dp))
                AurisGlassButton(
                    text = "Cancel",
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth(),
                    height = 46.dp
                )
            }
        }
    }
}

@Composable
private fun ExportSummaryRow(label: String, value: String) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = typography.bodySmall, color = colors.textTertiary)
        Text(value, style = typography.mono, color = colors.textPrimary)
    }
}

private fun estimateSize(settings: ExportSettings, durationMs: Long): Int {
    val baseMbPerMin = when (settings.quality) {
        ExportQuality.DRAFT -> 40
        ExportQuality.STANDARD -> 120
        ExportQuality.HIGH -> 260
        ExportQuality.CUSTOM -> settings.bitrateMbps * 7
    }
    val resMult = when (settings.resolution) {
        Resolution.SD_480 -> 0.3f
        Resolution.HD_720 -> 0.6f
        Resolution.HD_1080 -> 1f
        Resolution.QHD_2K -> 2f
        Resolution.UHD_4K -> 3.8f
    }
    val minutes = (durationMs.coerceAtLeast(15_000L) / 60_000f)
    return (baseMbPerMin * resMult * minutes).toInt().coerceAtLeast(1)
}
