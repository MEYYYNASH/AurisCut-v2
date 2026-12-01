package com.auriscut.app.ui.screens.editor.sheets

import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.auriscut.app.BuildConfig
import com.auriscut.app.data.model.*
import com.auriscut.app.data.repository.AudioSearchRepository
import com.auriscut.app.data.repository.CustomFontRepository
import com.auriscut.app.data.repository.OnlineAudioTrack
import com.auriscut.app.engine.ExportFileManager
import com.auriscut.app.ui.components.*
import com.auriscut.app.ui.screens.editor.EditorSheet
import com.auriscut.app.ui.screens.editor.EditorUiState
import com.auriscut.app.ui.screens.editor.EditorViewModel
import com.auriscut.app.ui.theme.AURIScutTheme
import com.auriscut.app.ui.theme.StudioTokens
import com.auriscut.app.ui.theme.VideoFontCatalog
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

val CAPTION_LANGUAGES = listOf(
    "English",
    "Khmer",
    "Spanish",
    "French",
    "Japanese",
    "Korean",
    "Thai",
    "Vietnamese"
)

// ── 1. Captions Form Sheet Body ───────────────────────────────────────────────
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CaptionsFormSheetBody(
    linesText: String,
    onLinesChange: (String) -> Unit,
    selectedStyle: CaptionStyle,
    onStyleSelect: (CaptionStyle) -> Unit,
    wordHighlight: Boolean,
    onWordHighlightChange: (Boolean) -> Unit,
    captionLanguage: String,
    savedPresets: List<CaptionStylePreset>,
    onOpenLanguagePicker: () -> Unit,
    onAutoCaptions: () -> Unit,
    onSaveStylePreset: (String) -> Unit,
    onApplySavedPreset: (CaptionStylePreset) -> Unit,
    onDeleteSavedPreset: (String) -> Unit,
    onImportSrt: () -> Unit,
    onCopySrt: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val accent = colors.accent
    val accentSoft = colors.accentContainer
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val muted = colors.textSecondary

    var showSaveStyleInput by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }

    // Top row: Auto Captions + Language Picker
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StudioActionButton(
            text = "Auto captions",
            icon = Icons.Outlined.ClosedCaption,
            variant = StudioButtonVariant.PRIMARY,
            onClick = onAutoCaptions,
            modifier = Modifier.weight(1f).testTag("captions_auto_button")
        )
        StudioActionButton(
            text = captionLanguage,
            icon = Icons.Outlined.Language,
            variant = StudioButtonVariant.SECONDARY,
            onClick = onOpenLanguagePicker,
            modifier = Modifier.testTag("captions_language_button")
        )
    }

    // Paste lines (one cue per line)
    StudioTextField(
        value = linesText,
        onValueChange = onLinesChange,
        label = "Caption lines (one cue per line)",
        placeholder = "Paste or type lines — each line becomes a timed caption pill",
        singleLine = false,
        minLines = 3,
        maxLines = 5,
        modifier = Modifier.testTag("captions_lines_input")
    )

    // Word-by-Word Highlight switch
    StudioSwitchRow(
        title = "Word-by-word highlight",
        subtitle = "Active word turns soft blue while playing",
        checked = wordHighlight,
        onCheckedChange = onWordHighlightChange,
        modifier = Modifier.testTag("captions_word_highlight_switch")
    )

    // Style chips: Clean, Bold, Outline + "Save style" chip
    Text("Style", style = typography.labelMedium, color = muted)
    StudioChipGroup(
        items = CaptionStyle.entries,
        selectedItem = selectedStyle,
        labelOf = { it.label },
        onSelect = onStyleSelect,
        modifier = Modifier.testTag("captions_style_chips"),
        trailingChip = {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
                    .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                    .background(if (showSaveStyleInput) accentSoft else raised)
                    .border(1.dp, if (showSaveStyleInput) accent else line, RoundedCornerShape(StudioTokens.ChipRadius))
                    .clickable { showSaveStyleInput = !showSaveStyleInput }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("captions_save_style_chip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Outlined.BookmarkBorder, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Text("Save style", style = typography.labelLarge, color = accent)
            }
        }
    )

    if (showSaveStyleInput) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioTextField(
                value = presetNameInput,
                onValueChange = { presetNameInput = it },
                placeholder = "Preset name (e.g. Vlog clean)",
                modifier = Modifier.weight(1f).testTag("captions_preset_name_input")
            )
            StudioActionButton(
                text = "Save",
                variant = StudioButtonVariant.PRIMARY,
                onClick = {
                    onSaveStylePreset(presetNameInput)
                    presetNameInput = ""
                    showSaveStyleInput = false
                },
                modifier = Modifier.testTag("captions_save_preset_confirm")
            )
        }
    }

    if (savedPresets.isNotEmpty()) {
        Text("Saved styles", style = typography.labelMedium, color = muted)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            savedPresets.forEach { preset ->
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
                        .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                        .background(raised)
                        .border(1.dp, line, RoundedCornerShape(StudioTokens.ChipRadius))
                        .clickable { onApplySavedPreset(preset) }
                        .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(preset.name, style = typography.labelMedium, color = textCol)
                    IconButton(
                        onClick = { onDeleteSavedPreset(preset.id) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Outlined.Close, "Remove style", tint = muted, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }

    // SRT import & copy
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StudioActionButton(
            text = "Import SRT",
            icon = Icons.Outlined.UploadFile,
            variant = StudioButtonVariant.SECONDARY,
            onClick = onImportSrt,
            modifier = Modifier.weight(1f)
        )
        StudioActionButton(
            text = "Copy SRT",
            icon = Icons.Outlined.ContentCopy,
            variant = StudioButtonVariant.SECONDARY,
            onClick = onCopySrt,
            modifier = Modifier.weight(1f)
        )
    }

    StudioHintLine("Tap any caption clip on the timeline to reopen this sheet. Tap Apply to commit changes.")
}

// ── 2. Export Sheet Body (Resolution, FPS, Format, Progress, Share) ───────────
@Composable
fun ExportSheetBody(
    project: Project?,
    isExporting: Boolean,
    exportProgress: Float?,
    lastExportedFile: File?,
    onStartExport: (ExportSettings) -> Unit,
    onCancelExport: () -> Unit,
    onOpenExportComplete: (File) -> Unit = {},
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val accent = colors.accent
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val muted = colors.textSecondary

    var resolution by remember(project?.resolution) { mutableStateOf(project?.resolution ?: Resolution.HD_1080) }
    var frameRate by remember(project?.frameRate) {
        mutableStateOf(
            project?.frameRate?.takeIf { it in listOf(FrameRate.FPS_24, FrameRate.FPS_30, FrameRate.FPS_60) }
                ?: FrameRate.FPS_30
        )
    }
    var format by remember { mutableStateOf(ExportFormat.MP4) }
    var quality by remember { mutableStateOf(ExportQuality.HIGH) }
    var fileName by remember(project?.id) {
        mutableStateOf(ExportFileManager.defaultExportFileName("mp4").substringBeforeLast('.'))
    }

    val hasClips = project?.tracks?.any { it.clips.isNotEmpty() } == true

    StudioTextField(
        value = fileName,
        onValueChange = { fileName = it },
        label = "File name",
        placeholder = "Video_YYYY-MM-DD_HH-MM",
        modifier = Modifier.testTag("export_filename_input")
    )

    Text("Resolution", style = typography.labelMedium, color = muted)
    StudioChipGroup(
        items = Resolution.entries,
        selectedItem = resolution,
        labelOf = { it.label },
        onSelect = { resolution = it },
        modifier = Modifier.testTag("export_resolution_chips")
    )

    Text("Frame rate", style = typography.labelMedium, color = muted)
    StudioChipGroup(
        items = listOf(FrameRate.FPS_24, FrameRate.FPS_30, FrameRate.FPS_60),
        selectedItem = frameRate,
        labelOf = { it.label },
        onSelect = { frameRate = it },
        modifier = Modifier.testTag("export_fps_chips")
    )

    Text("Format", style = typography.labelMedium, color = muted)
    StudioChipGroup(
        items = ExportFormat.entries,
        selectedItem = format,
        labelOf = { it.ext.uppercase() },
        onSelect = { format = it },
        modifier = Modifier.testTag("export_format_chips")
    )

    Text("Quality", style = typography.labelMedium, color = muted)
    StudioChipGroup(
        items = listOf(ExportQuality.DRAFT, ExportQuality.STANDARD, ExportQuality.HIGH),
        selectedItem = quality,
        labelOf = { it.label },
        onSelect = { quality = it }
    )

    if (isExporting) {
        val pct = ((exportProgress ?: 0f) * 100f).roundToInt().coerceIn(0, 100)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(StudioTokens.CardRadius))
                .background(raised)
                .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Rendering video…", style = typography.bodySmall, color = textCol)
                Text("$pct%", style = typography.mono, color = accent)
            }
            LinearProgressIndicator(
                progress = { (exportProgress ?: 0f).coerceIn(0f, 1f) },
                color = accent,
                trackColor = line,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
            )
            StudioActionButton(
                text = "Cancel export",
                variant = StudioButtonVariant.DANGER,
                onClick = onCancelExport,
                modifier = Modifier.fillMaxWidth()
            )
        }
    } else {
        StudioActionButton(
            text = if (hasClips) "Export ${resolution.label} ${format.ext.uppercase()}" else "Import media to export",
            icon = Icons.Outlined.ArrowUpward,
            variant = StudioButtonVariant.PRIMARY,
            enabled = hasClips,
            onClick = {
                onStartExport(
                    ExportSettings(
                        resolution = resolution,
                        frameRate = frameRate,
                        format = format,
                        quality = quality,
                        fileName = fileName.ifBlank { "AURIScut_export" }
                    )
                )
            },
            modifier = Modifier.fillMaxWidth().testTag("export_sheet_start_button")
        )
    }

    if (lastExportedFile != null && lastExportedFile.exists() && !isExporting) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(StudioTokens.CardRadius))
                .background(raised)
                .border(1.dp, accent, RoundedCornerShape(StudioTokens.CardRadius))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Ready: ${lastExportedFile.name}", style = typography.bodySmall, color = textCol)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioActionButton(
                    text = "Save & Share",
                    icon = Icons.Outlined.CheckCircle,
                    variant = StudioButtonVariant.PRIMARY,
                    onClick = { onOpenExportComplete(lastExportedFile) },
                    modifier = Modifier.weight(1f).testTag("export_sheet_open_complete_button")
                )
                StudioActionButton(
                    text = "Quick Share",
                    icon = Icons.Outlined.Share,
                    variant = StudioButtonVariant.SECONDARY,
                    onClick = {
                        runCatching {
                            val uri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                lastExportedFile
                            )
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "video/*"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Share video"))
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("export_sheet_share_button")
                )
            }
        }
    }
}

// ── 3. Project Settings Sheet Body (Everything in a Sheet) ────────────────────
@Composable
fun ProjectSettingsSheetBody(
    uiState: EditorUiState,
    viewModel: EditorViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val muted = colors.textSecondary
    val accent = colors.accent

    val project = uiState.project
    val importedFonts by CustomFontRepository.importedFonts.collectAsState()
    var fontMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        CustomFontRepository.refreshImportedFonts(context)
    }

    val importFontLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                CustomFontRepository.importFontFromUri(context, uri)
                    .onSuccess { fontMessage = "Imported \"${it.displayName}\"" }
                    .onFailure { fontMessage = it.message ?: "Could not import font" }
            }
        }
    }

    SettingsNavRow("Theme", uiState.appTheme.label, Icons.Outlined.Palette) {
        viewModel.openSheet(EditorSheet.ThemePicker)
    }
    SettingsNavRow("Project name", project?.name ?: "Untitled project", Icons.Outlined.Edit) {
        viewModel.openSheet(EditorSheet.RenameProject)
    }
    SettingsNavRow("Aspect ratio", project?.aspectRatio?.label ?: "9:16", Icons.Outlined.AspectRatio) {
        viewModel.openSheet(EditorSheet.AspectRatioPicker)
    }
    SettingsNavRow("Resolution", project?.resolution?.label ?: "1080p", Icons.Outlined.HighQuality) {
        viewModel.openSheet(EditorSheet.ResolutionPicker)
    }
    SettingsNavRow("Frame rate", project?.frameRate?.label ?: "30 fps", Icons.Outlined.Speed) {
        viewModel.openSheet(EditorSheet.FrameRatePicker)
    }

    StudioSwitchRow(
        title = "Safe area guides",
        subtitle = "Show 90% action and 80% title guides",
        checked = uiState.timelineState.showSafeZones,
        onCheckedChange = { viewModel.toggleSafeZones() }
    )
    StudioSwitchRow(
        title = "Timeline snapping",
        subtitle = "Snap clips to edges, playhead and beats",
        checked = uiState.timelineState.isSnapping,
        onCheckedChange = { viewModel.toggleSnapping() }
    )
    StudioSwitchRow(
        title = "Haptic feedback",
        subtitle = "Subtle vibration ticks on gestures",
        checked = uiState.hapticsEnabled,
        onCheckedChange = { viewModel.setHapticsPreference(it) }
    )
    StudioSwitchRow(
        title = "Reduced motion",
        subtitle = "Minimize sheet and control transitions",
        checked = uiState.reducedMotion,
        onCheckedChange = { viewModel.setReducedMotionPreference(it) }
    )

    // Custom Fonts inline manager
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(StudioTokens.CardRadius))
            .background(raised)
            .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Video fonts", style = typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = textCol)
                Text(
                    "${VideoFontCatalog.allStyles.size} built-in · ${importedFonts.size} imported",
                    style = typography.caption,
                    color = muted
                )
            }
            StudioActionButton(
                text = "Import font",
                icon = Icons.Outlined.UploadFile,
                variant = StudioButtonVariant.SECONDARY,
                onClick = {
                    importFontLauncher.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream", "*/*"))
                }
            )
        }
        if (fontMessage != null) {
            Text(fontMessage!!, style = typography.caption, color = accent)
        }
    }

    // Feedback & About card inside Settings sheet
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StudioActionButton(
            text = "Feedback $TELEGRAM_FEEDBACK_HANDLE",
            icon = Icons.Outlined.Feedback,
            variant = StudioButtonVariant.SECONDARY,
            onClick = { openTelegramFeedback(context, "Feedback", "") },
            modifier = Modifier.weight(1f)
        )
    }

    StudioHintLine("AURIScut v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) · Calm Sheet Edition")
}

@Composable
private fun SettingsNavRow(
    label: String,
    value: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val muted = colors.textSecondary
    val accent = colors.accent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(StudioTokens.CardRadius))
            .background(raised)
            .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = muted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = typography.bodyMedium, color = textCol, modifier = Modifier.weight(1f))
        Text(value, style = typography.labelLarge, color = accent)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = muted, modifier = Modifier.size(18.dp))
    }
}

// ── 4. More Tools Sheet Body ──────────────────────────────────────────────────
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoreToolsSheetBody(
    hasSelection: Boolean,
    onSelectPanel: (ToolPanel) -> Unit,
    onOpenCaptions: () -> Unit,
    onOpenAudioSearch: () -> Unit,
    onOpenProjectSettings: () -> Unit,
    onPickVideo: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickAudio: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val accent = colors.accent
    val muted = colors.textSecondary

    Text("Import media", style = typography.labelMedium, color = muted)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StudioActionButton("Video", onPickVideo, icon = Icons.Outlined.VideoLibrary, modifier = Modifier.weight(1f))
        StudioActionButton("Photo", onPickPhoto, icon = Icons.Outlined.Photo, modifier = Modifier.weight(1f))
        StudioActionButton("Audio", onPickAudio, icon = Icons.Outlined.MusicNote, modifier = Modifier.weight(1f))
    }

    Text("Studio tools", style = typography.labelMedium, color = muted)
    val tools = listOf(
        Triple("Motion Blur", Icons.Outlined.BlurOn) { onSelectPanel(ToolPanel.MOTION_BLUR) },
        Triple("Song search", Icons.Outlined.Search) { onOpenAudioSearch() },
        Triple("Captions", Icons.Outlined.ClosedCaption) { onOpenCaptions() },
        Triple("Filters", Icons.Outlined.AutoAwesome) { onSelectPanel(ToolPanel.FILTERS) },
        Triple("Adjust", Icons.Outlined.Tune) { onSelectPanel(ToolPanel.ADJUST) },
        Triple("Crop", Icons.Outlined.Crop) { onSelectPanel(ToolPanel.CROP) },
        Triple("Transform", Icons.Outlined.Transform) { onSelectPanel(ToolPanel.TRANSFORM) },
        Triple("Speed", Icons.Outlined.Speed) { onSelectPanel(ToolPanel.SPEED) },
        Triple("Animation", Icons.Outlined.Animation) { onSelectPanel(ToolPanel.ANIMATION) },
        Triple("Keyframes", Icons.Outlined.Diamond) { onSelectPanel(ToolPanel.KEYFRAMES) },
        Triple("Transitions", Icons.Outlined.AutoAwesomeMotion) { onSelectPanel(ToolPanel.TRANSITIONS) },
        Triple("Mask", Icons.Outlined.FilterTiltShift) { onSelectPanel(ToolPanel.MASK) },
        Triple("Stabilize", Icons.Outlined.CenterFocusStrong) { onSelectPanel(ToolPanel.STABILIZE) },
        Triple("Stickers", Icons.Outlined.EmojiEmotions) { onSelectPanel(ToolPanel.STICKERS) },
        Triple("Settings", Icons.Outlined.Settings) { onOpenProjectSettings() }
    )

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tools.forEach { (label, icon, action) ->
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
                    .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                    .background(raised)
                    .border(1.dp, line, RoundedCornerShape(StudioTokens.ChipRadius))
                    .clickable(onClick = action)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Text(label, style = typography.labelLarge, color = textCol)
            }
        }
    }

    if (!hasSelection) {
        StudioHintLine("Tip: select a clip on the timeline to unlock clip-specific tools.")
    }
}

// ── 5. YouTube & Online Song Search Sheet Body ────────────────────────────────
@Composable
fun YouTubeAudioSearchSheetBody(
    projectId: String,
    onImportAudioUri: (Uri) -> Unit,
    onPickLocalAudioFile: () -> Unit,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()

    var query by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<OnlineAudioTrack>>(emptyList()) }
    var playingTrackId by remember { mutableStateOf<String?>(null) }
    var downloadingTrackId by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val mediaPlayerRef = remember { mutableStateOf<MediaPlayer?>(null) }

    fun stopPreview() {
        runCatching {
            mediaPlayerRef.value?.stop()
            mediaPlayerRef.value?.release()
        }
        mediaPlayerRef.value = null
        playingTrackId = null
    }

    fun togglePreview(track: OnlineAudioTrack) {
        if (playingTrackId == track.id) {
            stopPreview()
            return
        }
        stopPreview()
        playingTrackId = track.id
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(track.previewAudioUrl)
                setOnPreparedListener { it.start() }
                setOnCompletionListener {
                    playingTrackId = null
                }
                setOnErrorListener { _, _, _ ->
                    playingTrackId = null
                    true
                }
                prepareAsync()
            }
            mediaPlayerRef.value = mp
        }.onFailure {
            playingTrackId = null
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopPreview() }
    }

    fun runSearch(term: String) {
        val trimmed = term.trim()
        if (trimmed.isEmpty()) return
        stopPreview()
        scope.launch {
            isSearching = true
            searchError = null
            statusMessage = null
            AudioSearchRepository.searchSongs(trimmed)
                .onSuccess { list ->
                    results = list
                    if (list.isEmpty()) searchError = "No songs found for \"$trimmed\""
                }
                .onFailure { err ->
                    searchError = err.message ?: "Search failed. Check internet connection."
                }
            isSearching = false
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StudioTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Search song, artist, or YouTube audio…",
            modifier = Modifier.weight(1f).testTag("youtube_audio_search_input")
        )
        StudioActionButton(
            text = "Search",
            icon = Icons.Outlined.Search,
            variant = StudioButtonVariant.PRIMARY,
            enabled = query.isNotBlank() && !isSearching,
            onClick = {
                haptic(AurisHaptics.CLICK)
                runSearch(query)
            },
            modifier = Modifier.testTag("youtube_audio_search_submit")
        )
    }

    // Quick search tags
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf("Phonk slowed", "Lo-fi chill", "Cinematic", "Vlog upbeat", "Khmer remix").forEach { tag ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(StudioTokens.ChipRadius))
                    .clickable {
                        haptic(AurisHaptics.TICK)
                        query = tag
                        runSearch(tag)
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(tag, style = typography.labelSmall, color = colors.textSecondary)
            }
        }
    }

    // YouTube + Device Audio quick actions
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StudioActionButton(
            text = "Open YouTube",
            icon = Icons.Outlined.PlayCircleOutline,
            variant = StudioButtonVariant.SECONDARY,
            onClick = {
                haptic(AurisHaptics.TICK)
                AudioSearchRepository.openYouTubeSearch(context, query)
            },
            modifier = Modifier.weight(1f).testTag("open_youtube_search_button")
        )
        StudioActionButton(
            text = "Import file",
            icon = Icons.Outlined.LibraryMusic,
            variant = StudioButtonVariant.SECONDARY,
            onClick = {
                stopPreview()
                onPickLocalAudioFile()
            },
            modifier = Modifier.weight(1f).testTag("import_downloaded_audio_button")
        )
    }

    if (statusMessage != null) {
        Text(statusMessage!!, style = typography.caption, color = colors.accent)
    }
    if (searchError != null) {
        Text(searchError!!, style = typography.caption, color = StudioTokens.DangerText)
    }

    if (isSearching) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text("Searching songs…", style = typography.bodySmall, color = colors.textSecondary)
        }
    }

    if (results.isNotEmpty()) {
        results.forEach { track ->
            val isPlayingThis = playingTrackId == track.id
            val isDownloadingThis = downloadingTrackId == track.id
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(StudioTokens.CardRadius))
                    .background(colors.surfaceElevated)
                    .border(
                        1.dp,
                        if (isPlayingThis) colors.accent else colors.borderSubtle,
                        RoundedCornerShape(StudioTokens.CardRadius)
                    )
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface)
                        .clickable { togglePreview(track) },
                    contentAlignment = Alignment.Center
                ) {
                    if (track.artworkUrl.isNotBlank()) {
                        AsyncImage(
                            model = track.artworkUrl,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(colors.background.copy(alpha = 0.78f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlayingThis) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                            contentDescription = if (isPlayingThis) "Stop preview" else "Play preview",
                            tint = colors.accent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} · Preview 0:30",
                        style = typography.caption.copy(fontSize = 11.sp),
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = { AudioSearchRepository.openYouTubeSearch(context, track.youtubeSearchQuery) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Outlined.OpenInNew, "Find on YouTube", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                }

                StudioActionButton(
                    text = if (isDownloadingThis) "…" else "Import",
                    variant = StudioButtonVariant.PRIMARY,
                    enabled = downloadingTrackId == null,
                    onClick = {
                        haptic(AurisHaptics.CLICK)
                        stopPreview()
                        scope.launch {
                            downloadingTrackId = track.id
                            statusMessage = "Downloading ${track.title.take(24)}…"
                            AudioSearchRepository.downloadPreviewToProject(context, projectId, track)
                                .onSuccess { uri ->
                                    onImportAudioUri(uri)
                                    onDone()
                                }
                                .onFailure { err ->
                                    statusMessage = null
                                    searchError = err.message ?: "Download failed"
                                }
                            downloadingTrackId = null
                        }
                    }
                )
            }
        }
    } else if (!isSearching && searchError == null) {
        StudioHintLine("Search any song to preview and import straight onto your audio track, or open YouTube to find tracks and import saved audio files.")
    }
}

// ── 6. Confirm Sheet Body (Replaces every native alert) ───────────────────────
@Composable
fun ConfirmSheetBody(
    title: String,
    message: String,
    confirmLabel: String,
    isDanger: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val textCol = colors.textPrimary
    val muted = colors.textSecondary

    Text(
        text = title,
        style = typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = textCol
    )
    Text(
        text = message,
        style = typography.bodySmall,
        color = muted
    )
    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StudioActionButton(
            text = "Cancel",
            variant = StudioButtonVariant.SECONDARY,
            onClick = onCancel,
            modifier = Modifier.weight(1f).testTag("confirm_sheet_cancel")
        )
        StudioActionButton(
            text = confirmLabel,
            variant = if (isDanger) StudioButtonVariant.DANGER else StudioButtonVariant.PRIMARY,
            onClick = onConfirm,
            modifier = Modifier.weight(1f).testTag("confirm_sheet_confirm")
        )
    }
}
