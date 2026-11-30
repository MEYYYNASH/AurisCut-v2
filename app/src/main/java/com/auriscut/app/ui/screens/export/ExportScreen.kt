package com.auriscut.app.ui.screens.export

import android.app.Application
import android.content.Intent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auriscut.app.data.model.*
import com.auriscut.app.data.repository.ProjectRepository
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
    val outputPath: String? = null
)

class ExportViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ProjectRepository(application)
    private val _uiState = MutableStateFlow(ExportUiState())
    val uiState: StateFlow<ExportUiState> = _uiState.asStateFlow()

    private var exportJob: Job? = null

    fun loadProjectSummary(projectId: String) {
        viewModelScope.launch {
            val project = repository.getProject(projectId) ?: return@launch
            _uiState.update {
                it.copy(
                    projectName = project.name,
                    clipCount = project.tracks.sumOf { t -> t.clips.size },
                    durationMs = project.duration,
                    settings = it.settings.copy(
                        resolution = project.resolution,
                        frameRate = project.frameRate,
                        fileName = project.name.replace(" ", "_")
                    )
                )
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
            val settings = _uiState.value.settings
            _uiState.update { it.copy(isExporting = true, progress = 0f, isDone = false, error = null) }
            try {
                val outcome = MediaExportEngine.exportProject(
                    context = getApplication(),
                    project = project,
                    settings = settings,
                    onProgress = { p -> _uiState.update { it.copy(progress = p) } }
                )
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        isDone = true,
                        progress = 1f,
                        usedMedia3Transformer = outcome.usedMedia3Transformer,
                        outputPath = outcome.outputFile.absolutePath
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isExporting = false, progress = 0f) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isExporting = false, error = "Export failed: ${e.message}") }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        _uiState.update { it.copy(isExporting = false, progress = 0f) }
    }
}

@Composable
fun ExportScreen(
    projectId: String,
    onBack: () -> Unit,
    viewModel: ExportViewModel = viewModel()
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val spacing = AURIScutTheme.spacing
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(projectId) {
        viewModel.loadProjectSummary(projectId)
    }

    Box(Modifier.fillMaxSize()) {
        AmbientGlowBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = colors.textPrimary)
                }
                Column {
                    Text("Export", style = typography.headlineMedium, color = colors.textPrimary)
                    Text("${uiState.projectName} · ${uiState.clipCount} clips", style = typography.caption, color = colors.textSecondary)
                }
            }

            if (uiState.isExporting || uiState.isDone) {
                ExportProgressView(
                    uiState = uiState,
                    onCancel = { viewModel.cancelExport() },
                    onShare = {
                        val path = uiState.outputPath ?: return@ExportProgressView
                        val file = File(path)
                        if (file.exists()) {
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = uiState.settings.format.mimeType
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Share Export"))
                        }
                    }
                )
            } else {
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
            Text(error, style = typography.bodySmall, color = colors.error)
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
                items = FrameRate.entries,
                selectedItem = settings.frameRate,
                labelOf = { "${it.fps}" },
                onSelect = { onSettingsChange(settings.copy(frameRate = it)) }
            )

            Spacer(Modifier.height(14.dp))
            Text("Format", style = typography.labelLarge, color = colors.textSecondary)
            Spacer(Modifier.height(6.dp))
            SlidingSegmentedControl(
                items = ExportFormat.entries,
                selectedItem = settings.format,
                labelOf = { it.name },
                onSelect = { onSettingsChange(settings.copy(format = it)) }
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
            Text("Codec", style = typography.labelLarge, color = colors.textSecondary)
            Spacer(Modifier.height(6.dp))
            SlidingSegmentedControl(
                items = VideoCodec.entries,
                selectedItem = settings.codec,
                labelOf = { it.name },
                onSelect = { onSettingsChange(settings.copy(codec = it)) }
            )
        }

        AurisGlassCard(cornerRadius = 22.dp, contentPadding = PaddingValues(16.dp)) {
            ExportSummaryRow("Output", "${settings.resolution.width} × ${settings.resolution.height} · ${settings.frameRate.fps}fps")
            ExportSummaryRow("Container / Codec", "${settings.format.name} · ${settings.codec.label}")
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
    onCancel: () -> Unit,
    onShare: () -> Unit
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
                if (uiState.isDone) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(colors.success.copy(alpha = 0.18f))
                            .border(2.dp, colors.success, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Check, null, tint = colors.success, modifier = Modifier.size(36.dp))
                    }
                    Spacer(Modifier.height(18.dp))
                    Text("Export Complete", style = typography.headlineMedium, color = colors.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = uiState.outputPath?.substringAfterLast('/') ?: "",
                        style = typography.mono,
                        color = colors.textSecondary
                    )
                    Spacer(Modifier.height(22.dp))
                    AurisGradientButton(
                        text = "Share Video",
                        leadingIcon = Icons.Outlined.Share,
                        onClick = onShare,
                        modifier = Modifier.fillMaxWidth(),
                        height = 50.dp
                    )
                } else {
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
                        "${uiState.settings.resolution.label} · ${uiState.settings.frameRate.fps}fps · ${uiState.settings.codec.label}",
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
