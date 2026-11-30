package com.auriscut.app.ui.screens.export

import android.app.Application
import android.content.Intent
import android.os.Environment
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auriscut.app.data.model.*
import com.auriscut.app.data.repository.ProjectRepository
import com.auriscut.app.ui.theme.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File

// ── ViewModel ──────────────────────────────────────────────────────────────────
data class ExportUiState(
    val settings: ExportSettings = ExportSettings(),
    val projectName: String = "AURIScut Project",
    val clipCount: Int = 0,
    val durationMs: Long = 0L,
    val isExporting: Boolean = false,
    val progress: Float = 0f,
    val isDone: Boolean = false,
    val isSimulatedPreviewExport: Boolean = true,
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
            "Facebook" -> current.copy(resolution = Resolution.HD_720, frameRate = FrameRate.FPS_30, format = ExportFormat.MP4, codec = VideoCodec.H264, quality = ExportQuality.STANDARD)
            else -> current
        }
        _uiState.update { it.copy(settings = updated) }
    }

    fun startExport(projectId: String) {
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            val settings = _uiState.value.settings
            _uiState.update { it.copy(isExporting = true, progress = 0f, isDone = false, error = null) }

            val exportsDir = File(getApplication<Application>().getExternalFilesDir(Environment.DIRECTORY_MOVIES), "AURIScut").apply { mkdirs() }
            val outFile = File(exportsDir, "${settings.fileName.ifBlank { "AURIScut_export" }}_${System.currentTimeMillis()}.${settings.format.ext}")

            // Simulated progress pass (full multitrack Media3 Transformer composition is on the roadmap)
            for (i in 1..100) {
                delay(35)
                _uiState.update { it.copy(progress = i / 100f) }
            }
            if (!outFile.exists()) {
                outFile.writeText("AURIScut export metadata placeholder for project $projectId")
            }
            _uiState.update {
                it.copy(
                    isExporting = false,
                    isDone = true,
                    outputPath = outFile.absolutePath
                )
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        _uiState.update { it.copy(isExporting = false, progress = 0f) }
    }
}

// ── Screen ─────────────────────────────────────────────────────────────────────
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

    Column(
        modifier = Modifier.fillMaxSize().background(colors.background).statusBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth().padding(spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Outlined.ArrowBack, "Back", tint = colors.textSecondary)
            }
            Column {
                Text("Export", style = typography.headlineMedium, color = colors.textPrimary)
                Text("${uiState.projectName} · ${uiState.clipCount} clips", style = typography.caption, color = colors.textTertiary)
            }
        }
        HorizontalDivider(color = colors.borderSubtle)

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
                },
                colors = colors,
                typography = typography,
                spacing = spacing
            )
        } else {
            ExportSettingsView(
                settings = uiState.settings,
                durationMs = uiState.durationMs,
                onSettingsChange = { viewModel.updateSettings(it) },
                onPresetClick = { viewModel.applySocialPreset(it) },
                onExport = { viewModel.startExport(projectId) },
                colors = colors,
                typography = typography,
                spacing = spacing
            )
        }
    }
}

@Composable
private fun ExportSettingsView(
    settings: ExportSettings,
    durationMs: Long,
    onSettingsChange: (ExportSettings) -> Unit,
    onPresetClick: (String) -> Unit,
    onExport: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.lg)
    ) {
        // Resolution
        ExportSection("Resolution", colors, typography) {
            ExportChipRow(
                items = Resolution.entries.map { it.label },
                selected = settings.resolution.label,
                onSelect = { label ->
                    Resolution.entries.find { it.label == label }?.let {
                        onSettingsChange(settings.copy(resolution = it))
                    }
                },
                colors = colors, typography = typography
            )
        }

        // Frame Rate
        ExportSection("Frame Rate", colors, typography) {
            ExportChipRow(
                items = FrameRate.entries.map { it.label },
                selected = settings.frameRate.label,
                onSelect = { label ->
                    FrameRate.entries.find { it.label == label }?.let {
                        onSettingsChange(settings.copy(frameRate = it))
                    }
                },
                colors = colors, typography = typography
            )
        }

        // Format
        ExportSection("Format", colors, typography) {
            ExportChipRow(
                items = ExportFormat.entries.map { it.name },
                selected = settings.format.name,
                onSelect = { name ->
                    ExportFormat.entries.find { it.name == name }?.let {
                        onSettingsChange(settings.copy(format = it))
                    }
                },
                colors = colors, typography = typography
            )
        }

        // Quality
        ExportSection("Quality", colors, typography) {
            ExportChipRow(
                items = ExportQuality.entries.map { it.label },
                selected = settings.quality.label,
                onSelect = { label ->
                    ExportQuality.entries.find { it.label == label }?.let {
                        onSettingsChange(settings.copy(quality = it))
                    }
                },
                colors = colors, typography = typography
            )
        }

        // Codec
        ExportSection("Codec", colors, typography) {
            ExportChipRow(
                items = VideoCodec.entries.map { it.label },
                selected = settings.codec.label,
                onSelect = { label ->
                    VideoCodec.entries.find { it.label == label }?.let {
                        onSettingsChange(settings.copy(codec = it))
                    }
                },
                colors = colors, typography = typography
            )
        }

        // Export Presets
        ExportSection("Presets", colors, typography) {
            val presets = listOf("YouTube", "Shorts", "TikTok", "Instagram", "Facebook")
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { preset ->
                    OutlinedButton(
                        onClick = { onPresetClick(preset) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
                        border = BorderStroke(1.dp, colors.border),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(preset, style = typography.labelSmall, color = colors.textSecondary)
                    }
                }
            }
        }

        // Summary
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceElevated)
                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                .padding(spacing.md)
        ) {
            Column {
                ExportSummaryRow("Resolution", "${settings.resolution.width}x${settings.resolution.height}", colors, typography)
                ExportSummaryRow("Frame Rate", settings.frameRate.label, colors, typography)
                ExportSummaryRow("Format", settings.format.name, colors, typography)
                ExportSummaryRow("Codec", settings.codec.label, colors, typography)
                ExportSummaryRow("Quality", settings.quality.label, colors, typography)
                ExportSummaryRow("Est. Size", "~${estimateSize(settings, durationMs)} MB", colors, typography)
            }
        }

        // Export button
        Button(
            onClick = onExport,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Outlined.FileDownload, null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Export Video", style = typography.titleMedium)
        }
    }
}

@Composable
private fun ExportProgressView(
    uiState: ExportUiState,
    onCancel: () -> Unit,
    onShare: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(spacing.xxxl)
        ) {
            if (uiState.isDone) {
                Icon(Icons.Outlined.CheckCircle, null, tint = colors.success, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(16.dp))
                Text("Export Complete!", style = typography.headlineMedium, color = colors.textPrimary)
                Spacer(Modifier.height(8.dp))
                Text(uiState.outputPath ?: "", style = typography.bodySmall, color = colors.textTertiary)
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onShare,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Outlined.Share, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share", style = typography.labelLarge)
                }
            } else {
                CircularProgressIndicator(
                    progress = { uiState.progress },
                    color = colors.accent,
                    modifier = Modifier.size(80.dp),
                    strokeWidth = 6.dp
                )
                Spacer(Modifier.height(16.dp))
                Text("Exporting…", style = typography.headlineSmall, color = colors.textPrimary)
                Spacer(Modifier.height(4.dp))
                Text("${(uiState.progress * 100).toInt()}%", style = typography.headlineMedium, color = colors.accent)
                Spacer(Modifier.height(24.dp))
                OutlinedButton(
                    onClick = onCancel,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                    border = BorderStroke(1.dp, colors.error.copy(0.5f)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

// ── Helpers ────────────────────────────────────────────────────────────────────
@Composable
private fun ExportSection(title: String, colors: AURISColorScheme, typography: AURISTypography, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = typography.labelLarge, color = colors.textSecondary)
        content()
    }
}

@Composable
private fun ExportChipRow(items: List<String>, selected: String, onSelect: (String) -> Unit, colors: AURISColorScheme, typography: AURISTypography) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { item ->
            val isSelected = item == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) colors.accentContainer else colors.surface)
                    .border(1.dp, if (isSelected) colors.accent else colors.border, RoundedCornerShape(8.dp))
                    .clickable { onSelect(item) }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(item, style = typography.labelMedium, color = if (isSelected) colors.accentLight else colors.textSecondary)
            }
        }
    }
}

@Composable
private fun ExportSummaryRow(label: String, value: String, colors: AURISColorScheme, typography: AURISTypography) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = typography.bodySmall, color = colors.textTertiary)
        Text(value, style = typography.bodySmall, color = colors.textPrimary)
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
