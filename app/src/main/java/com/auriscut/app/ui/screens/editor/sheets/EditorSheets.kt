package com.auriscut.app.ui.screens.editor.sheets

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.auriscut.app.BuildConfig
import com.auriscut.app.data.model.*
import com.auriscut.app.data.repository.CustomFontRepository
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
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val accentSoft = if (colors.isLight) colors.accentContainer else StudioTokens.AccentSoft
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted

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
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted

    var resolution by remember(project?.resolution) { mutableStateOf(project?.resolution ?: Resolution.HD_1080) }
    var frameRate by remember(project?.frameRate) {
        mutableStateOf(
            project?.frameRate?.takeIf { it in listOf(FrameRate.FPS_24, FrameRate.FPS_30, FrameRate.FPS_60) }
                ?: FrameRate.FPS_30
        )
    }
    var format by remember { mutableStateOf(ExportFormat.MP4) }
    var quality by remember { mutableStateOf(ExportQuality.HIGH) }
    var fileName by remember(project?.name) {
        mutableStateOf((project?.name ?: "AURIScut_export").replace(Regex("[^a-zA-Z0-9_-]"), "_"))
    }

    val hasClips = project?.tracks?.any { it.clips.isNotEmpty() } == true

    StudioTextField(
        value = fileName,
        onValueChange = { fileName = it },
        label = "File name",
        placeholder = "AURIScut_video",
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
            Text("Saved: ${lastExportedFile.name}", style = typography.bodySmall, color = textCol)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioActionButton(
                    text = "Share video",
                    icon = Icons.Outlined.Share,
                    variant = StudioButtonVariant.PRIMARY,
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
                StudioActionButton(
                    text = "Done",
                    variant = StudioButtonVariant.SECONDARY,
                    onClick = onDone,
                    modifier = Modifier.weight(1f)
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
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent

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
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent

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
    onOpenProjectSettings: () -> Unit,
    onPickVideo: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickAudio: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted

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

// ── 5. Confirm Sheet Body (Replaces every native alert) ───────────────────────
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
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted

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
