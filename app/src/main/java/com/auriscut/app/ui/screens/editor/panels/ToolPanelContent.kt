package com.auriscut.app.ui.screens.editor.panels

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.auriscut.app.data.model.*
import com.auriscut.app.data.repository.CustomFontRepository
import com.auriscut.app.data.repository.ImportedFont
import com.auriscut.app.ui.components.*
import com.auriscut.app.ui.screens.editor.EditorViewModel
import com.auriscut.app.ui.screens.editor.preview.formatTimecode
import com.auriscut.app.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

fun toolPanelTitle(panel: ToolPanel): String = when (panel) {
    ToolPanel.TRIM        -> "Edit"
    ToolPanel.SPEED       -> "Speed"
    ToolPanel.FILTERS     -> "Filters"
    ToolPanel.ADJUST      -> "Adjust"
    ToolPanel.CROP        -> "Crop"
    ToolPanel.ANIMATION   -> "Animation"
    ToolPanel.STABILIZE   -> "Stabilize"
    ToolPanel.MASK        -> "Mask"
    ToolPanel.OVERLAY     -> "Overlay"
    ToolPanel.TEXT        -> "Text"
    ToolPanel.AUDIO       -> "Audio"
    ToolPanel.CAPTIONS    -> "Captions"
    ToolPanel.MEDIA       -> "Import media"
    ToolPanel.EFFECTS     -> "Effects"
    ToolPanel.TRANSITIONS -> "Transitions"
    ToolPanel.TRANSFORM   -> "Transform"
    ToolPanel.KEYFRAMES   -> "Keyframes"
    ToolPanel.STICKERS    -> "Stickers"
    ToolPanel.AI_STUDIO   -> "Automations"
    ToolPanel.MOTION_BLUR -> "Motion Blur"
    ToolPanel.NONE        -> ""
}

/**
 * Tool panel body rendered inside [StudioBottomSheetHost].
 * No outer sheet chrome or nested verticalScroll — StudioBottomSheetHost owns the handle, header, and scroll.
 */
@Composable
fun ToolPanelBody(
    panel: ToolPanel,
    selectedClip: Clip?,
    playheadMs: Long,
    hasCopiedKeyframes: Boolean,
    isComparingOriginal: Boolean,
    isRecordingVoiceover: Boolean,
    onPeekChange: (Boolean) -> Unit,
    onPickVideo: () -> Unit,
    onPickOverlayVideo: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickAudio: () -> Unit,
    onOpenAudioSearch: () -> Unit,
    onToggleVoiceoverRecord: () -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    when (panel) {
        ToolPanel.TRIM        -> TrimPanel(selectedClip, viewModel, colors, typography)
        ToolPanel.SPEED       -> SpeedPanel(selectedClip, viewModel, colors, typography)
        ToolPanel.FILTERS     -> FiltersPanel(selectedClip, isComparingOriginal, onPeekChange, viewModel, colors, typography)
        ToolPanel.ADJUST      -> AdjustPanel(selectedClip, isComparingOriginal, onPeekChange, viewModel, colors, typography, spacing)
        ToolPanel.CROP        -> CropPanel(selectedClip, onPeekChange, viewModel, colors, typography, spacing)
        ToolPanel.ANIMATION   -> AnimationPanel(selectedClip, viewModel, colors, typography, spacing)
        ToolPanel.STABILIZE   -> StabilizePanel(selectedClip, viewModel, colors, typography, spacing)
        ToolPanel.MASK        -> MaskPanel(selectedClip, onPeekChange, viewModel, colors, typography, spacing)
        ToolPanel.OVERLAY     -> OverlayPanel(selectedClip, onPeekChange, onPickOverlayVideo, onPickPhoto, viewModel, colors, typography, spacing)
        ToolPanel.TEXT        -> TextPanel(selectedClip, onPeekChange, viewModel, colors, typography)
        ToolPanel.AUDIO       -> AudioPanel(selectedClip, isRecordingVoiceover, onPickAudio, onOpenAudioSearch, onToggleVoiceoverRecord, viewModel, colors, typography)
        ToolPanel.MEDIA       -> MediaPanel(onPickVideo, onPickOverlayVideo, onPickPhoto, onPickAudio, colors, typography)
        ToolPanel.EFFECTS     -> EffectsPanel(selectedClip, onPeekChange, viewModel, colors, typography)
        ToolPanel.TRANSITIONS -> TransitionsPanel(selectedClip, viewModel, colors, typography)
        ToolPanel.TRANSFORM   -> TransformPanel(selectedClip, onPeekChange, viewModel, colors, typography)
        ToolPanel.KEYFRAMES   -> KeyframesPanel(selectedClip, playheadMs, hasCopiedKeyframes, onPeekChange, viewModel, colors, typography)
        ToolPanel.STICKERS    -> StickersPanel(viewModel, colors, typography)
        ToolPanel.AI_STUDIO   -> AIStudioPanel(viewModel, colors, typography)
        ToolPanel.CAPTIONS,
        ToolPanel.MOTION_BLUR,
        ToolPanel.NONE        -> Unit
    }
}

// ── 1. Edit / Trim Panel ───────────────────────────────────────────────────────
@Composable
private fun TrimPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a clip on the timeline to trim, split, or duplicate.", colors, typography)
        return
    }

    val haptic = rememberAurisHaptics()
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val accentSoft = if (colors.isLight) colors.accentContainer else StudioTokens.AccentSoft
    val sourceMs = selectedClip.sourceDurationMs.coerceAtLeast(selectedClip.durationMs).coerceAtLeast(500L)
    var inMs by remember(selectedClip.id, selectedClip.trimStartMs) {
        mutableStateOf(selectedClip.trimStartMs.coerceIn(0L, (sourceMs - 250L).coerceAtLeast(0L)).toFloat())
    }
    var outMs by remember(selectedClip.id, selectedClip.trimStartMs, selectedClip.durationMs) {
        mutableStateOf((selectedClip.trimStartMs + selectedClip.durationMs).coerceIn(250L, sourceMs).toFloat())
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Clip duration", style = typography.labelMedium, color = StudioTokens.Muted)
                Text(
                    text = formatTimecode((outMs - inMs).roundToLong().coerceAtLeast(250L)),
                    style = typography.mono,
                    color = accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(accentSoft)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallActionPill("Split", Icons.Outlined.ContentCut, colors, typography, highlighted = true) {
                    haptic(AurisHaptics.CLICK)
                    viewModel.splitClipAtPlayhead()
                }
                SmallActionPill("Duplicate", Icons.Outlined.ContentCopy, colors, typography) {
                    haptic(AurisHaptics.TICK)
                    viewModel.duplicateSelectedClip()
                }
            }
        }

        CompactSlider(
            label = "Trim start",
            value = inMs,
            range = 0f..(outMs - 250f).coerceAtLeast(1f),
            valueText = formatTimecode(inMs.roundToLong())
        ) { newIn ->
            inMs = newIn
            val dur = (outMs - newIn).roundToLong().coerceAtLeast(250L)
            val trimEnd = (sourceMs - newIn.roundToLong() - dur).coerceAtLeast(0L)
            viewModel.trimClipEdges(selectedClip.id, selectedClip.startTimeMs, dur, newIn.roundToLong(), trimEnd, commit = false)
        }

        CompactSlider(
            label = "Trim end",
            value = outMs,
            range = (inMs + 250f).coerceAtMost(sourceMs.toFloat())..sourceMs.toFloat().coerceAtLeast(inMs + 251f),
            valueText = formatTimecode(outMs.roundToLong())
        ) { newOut ->
            outMs = newOut
            val dur = (newOut - inMs).roundToLong().coerceAtLeast(250L)
            val trimEnd = (sourceMs - inMs.roundToLong() - dur).coerceAtLeast(0L)
            viewModel.trimClipEdges(selectedClip.id, selectedClip.startTimeMs, dur, inMs.roundToLong(), trimEnd, commit = false)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (selectedClip.type == ClipType.VIDEO) {
                StudioActionButton(
                    text = "Freeze frame",
                    icon = Icons.Outlined.PhotoCamera,
                    variant = StudioButtonVariant.SECONDARY,
                    onClick = { viewModel.freezeFrameAtPlayhead() },
                    modifier = Modifier.weight(1f)
                )
            }
            StudioActionButton(
                text = "Remove clip",
                icon = Icons.Outlined.DeleteOutline,
                variant = StudioButtonVariant.DANGER,
                onClick = { viewModel.deleteSelectedClip(ripple = false) },
                modifier = Modifier.weight(1f).testTag("trim_remove_clip_button")
            )
        }
    }
}

// ── 2. Speed Panel ─────────────────────────────────────────────────────────────
@Composable
private fun SpeedPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a clip on the timeline to adjust playback speed.", colors, typography)
        return
    }

    val presets = listOf(0.25f, 0.5f, 1.0f, 1.5f, 2.0f, 4.0f)
    var speedVal by remember(selectedClip.id, selectedClip.speed) {
        mutableStateOf(selectedClip.speed.coerceIn(0.25f, 4.0f))
    }
    val nearestPreset = presets.minByOrNull { abs(it - speedVal) } ?: 1.0f

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StudioChipGroup(
            items = presets,
            selectedItem = nearestPreset,
            labelOf = { spd ->
                when (spd) {
                    1.0f -> "1x"
                    2.0f -> "2x"
                    4.0f -> "4x"
                    else -> "${spd}x"
                }
            },
            onSelect = { spd ->
                speedVal = spd
                viewModel.updateClipSpeed(selectedClip.id, spd)
            }
        )

        CompactSlider(
            label = "Fine speed",
            value = speedVal,
            range = 0.25f..4.0f,
            valueText = String.format("%.2fx", speedVal)
        ) { newSpd ->
            speedVal = newSpd
            viewModel.updateClipSpeed(selectedClip.id, newSpd)
        }

        if (selectedClip.type == ClipType.VIDEO) {
            StudioSwitchRow(
                title = "Reverse playback",
                subtitle = "Plays clip backwards on export",
                checked = selectedClip.isReversed,
                onCheckedChange = { viewModel.toggleClipReverse(selectedClip.id) }
            )
        }
    }
}

// ── 3. Filters Panel (Peek Mode enabled) ──────────────────────────────────────
private data class LookSwatch(
    val preset: ColorPreset,
    val title: String,
    val colors: List<Color>
)

@Composable
private fun FiltersPanel(
    selectedClip: Clip?,
    isComparing: Boolean,
    onPeekChange: (Boolean) -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a video or photo clip on the timeline to apply filters.", colors, typography)
        return
    }

    val haptic = rememberAurisHaptics()
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    var grade by remember(selectedClip.id, selectedClip.colorGrade) { mutableStateOf(selectedClip.colorGrade) }
    var showFineAdjust by remember { mutableStateOf(false) }

    val looks = remember {
        listOf(
            LookSwatch(ColorPreset.NONE, "Original", listOf(Color(0xFF3E3B52), Color(0xFF211E30))),
            LookSwatch(ColorPreset.VIVID, "Vivid", listOf(Color(0xFFFF3D9A), Color(0xFF00E5FF))),
            LookSwatch(ColorPreset.CINEMATIC, "Cinema", listOf(Color(0xFF0F6B7A), Color(0xFFFF8C2E))),
            LookSwatch(ColorPreset.WARM, "Golden", listOf(Color(0xFFFFB74D), Color(0xFFFF6D3B))),
            LookSwatch(ColorPreset.COOL, "Arctic", listOf(Color(0xFF42A5F5), Color(0xFF26C6DA))),
            LookSwatch(ColorPreset.VINTAGE, "Vintage", listOf(Color(0xFFD6A56B), Color(0xFF5D406B))),
            LookSwatch(ColorPreset.BW, "Mono", listOf(Color(0xFFECECEC), Color(0xFF232329)))
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(looks) { look ->
                val selected = selectedClip.colorPreset == look.preset
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(64.dp)
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            viewModel.applyColorPreset(selectedClip.id, look.preset)
                        }
                        .testTag("filter_look_${look.preset.name.lowercase()}")
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(StudioTokens.CardRadius))
                            .background(Brush.linearGradient(look.colors))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) accent else line,
                                shape = RoundedCornerShape(StudioTokens.CardRadius)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.6f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        } else if (look.preset == ColorPreset.NONE) {
                            Icon(Icons.Outlined.Block, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = look.title,
                        style = typography.labelSmall.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                        color = if (selected) accent else StudioTokens.Muted,
                        maxLines = 1
                    )
                }
            }
        }

        if (selectedClip.colorPreset != ColorPreset.NONE) {
            var strength by remember(selectedClip.id, selectedClip.filterIntensity) {
                mutableStateOf(selectedClip.filterIntensity)
            }
            CompactSlider(
                label = "Strength",
                value = strength,
                range = 0f..1f,
                valueText = "${(strength * 100).roundToInt()}%",
                onPeekChange = onPeekChange
            ) {
                strength = it
                viewModel.updateFilterIntensity(selectedClip.id, it)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SmallActionPill("Auto", Icons.Outlined.AutoFixHigh, colors, typography) {
                haptic(AurisHaptics.TICK)
                viewModel.autoColorClip(selectedClip.id)
            }
            SmallActionPill(
                label = if (isComparing) "Original" else "Compare",
                icon = Icons.Outlined.Compare,
                colors = colors,
                typography = typography,
                highlighted = isComparing
            ) {
                haptic(AurisHaptics.TICK)
                viewModel.setComparingOriginal(!isComparing)
            }
            SmallActionPill(
                label = if (showFineAdjust) "Hide fine" else "Fine tune",
                icon = Icons.Outlined.Tune,
                colors = colors,
                typography = typography,
                highlighted = showFineAdjust
            ) {
                haptic(AurisHaptics.TICK)
                showFineAdjust = !showFineAdjust
            }
        }

        AnimatedVisibility(
            visible = showFineAdjust,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactSlider("Brightness", grade.brightness, -1f..1f, "${(grade.brightness * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(brightness = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Contrast", grade.contrast, -1f..1f, "${(grade.contrast * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(contrast = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Saturation", grade.saturation, -1f..1f, "${(grade.saturation * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(saturation = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Exposure", grade.exposure, -1f..1f, "${(grade.exposure * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(exposure = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Temperature", grade.temperature, -1f..1f, "${(grade.temperature * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(temperature = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Tint", grade.tint, -1f..1f, "${(grade.tint * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(tint = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Highlights", grade.highlights, -1f..1f, "${(grade.highlights * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(highlights = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Shadows", grade.shadows, -1f..1f, "${(grade.shadows * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(shadows = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Sharpen", grade.sharpen, 0f..1f, "${(grade.sharpen * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(sharpen = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Fade", grade.fade, 0f..1f, "${(grade.fade * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(fade = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Vignette", grade.vignette, 0f..1f, "${(grade.vignette * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(vignette = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Grain", grade.grain, 0f..1f, "${(grade.grain * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(grain = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
            }
        }
    }
}

// ── 4. Text Panel (200 Font Styles + Custom .TTF/.OTF Font Import) ───────────
@Composable
private fun TextPanel(
    selectedClip: Clip?,
    onPeekChange: (Boolean) -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val haptic = rememberAurisHaptics()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val accentSoft = if (colors.isLight) colors.accentContainer else StudioTokens.AccentSoft
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted

    val importedFonts by CustomFontRepository.importedFonts.collectAsState()
    var selectedCategory by remember { mutableStateOf(FontStyleCategory.ALL) }
    var fontQuery by remember { mutableStateOf("") }
    var fontImportStatus by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        CustomFontRepository.refreshImportedFonts(context)
    }

    val latestSelectedClip by rememberUpdatedState(selectedClip)
    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = CustomFontRepository.importFontFromUri(context, uri)
                result.onSuccess { imported ->
                    fontImportStatus = "Imported font: ${imported.displayName}"
                    selectedCategory = FontStyleCategory.IMPORTED
                    val clip = latestSelectedClip
                    val td = clip?.textData
                    if (clip != null && td != null) {
                        viewModel.updateTextClip(clip.id, VideoFontCatalog.applyImportedFontTo(td, imported))
                    } else {
                        viewModel.addTextClip(
                            VideoFontCatalog.applyImportedFontTo(
                                TextClipData(text = "Title text", fontSize = 32f),
                                imported
                            ),
                            isSubtitle = false
                        )
                    }
                }.onFailure { err ->
                    fontImportStatus = err.message ?: "Could not import font (.ttf/.otf)"
                }
            }
        }
    }

    val filteredPresets = remember(selectedCategory, fontQuery) {
        val q = fontQuery.trim()
        val base = when (selectedCategory) {
            FontStyleCategory.ALL -> VideoFontCatalog.allStyles
            FontStyleCategory.IMPORTED -> emptyList()
            else -> VideoFontCatalog.allStyles.filter { it.category == selectedCategory }
        }
        if (q.isBlank()) base else base.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.familyLabel.contains(q, ignoreCase = true) ||
                it.category.label.contains(q, ignoreCase = true)
        }
    }

    val filteredImported = remember(importedFonts, fontQuery) {
        val q = fontQuery.trim()
        if (q.isBlank()) importedFonts else importedFonts.filter { it.displayName.contains(q, ignoreCase = true) }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SmallActionPill("Add title", Icons.Outlined.Title, colors, typography, highlighted = true) {
                haptic(AurisHaptics.CLICK)
                viewModel.addTextClip(TextClipData(text = "Title text", fontSize = 30f), isSubtitle = false)
            }
            SmallActionPill("Import font", Icons.Outlined.UploadFile, colors, typography) {
                haptic(AurisHaptics.CLICK)
                fontPickerLauncher.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*"))
            }
        }

        if (fontImportStatus != null) {
            Text(text = fontImportStatus!!, style = typography.caption, color = accent)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Font styles (${VideoFontCatalog.allStyles.size} + ${importedFonts.size} imported)",
                style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = textCol
            )
            Text(
                text = "+ .TTF / .OTF",
                style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                    .background(accentSoft)
                    .clickable {
                        haptic(AurisHaptics.CLICK)
                        fontPickerLauncher.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*"))
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("text_import_font_button")
            )
        }

        StudioTextField(
            value = fontQuery,
            onValueChange = { fontQuery = it },
            placeholder = "Search 200 font styles or imported fonts…",
            modifier = Modifier.testTag("font_style_search_input")
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(FontStyleCategory.entries) { category ->
                val isSelected = selectedCategory == category
                val chipLabel = when (category) {
                    FontStyleCategory.ALL -> "All (200)"
                    FontStyleCategory.IMPORTED -> "Imported (${importedFonts.size})"
                    else -> category.label
                }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
                        .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                        .background(if (isSelected) accentSoft else raised)
                        .border(1.dp, if (isSelected) accent else line, RoundedCornerShape(StudioTokens.ChipRadius))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            selectedCategory = category
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = chipLabel,
                        style = typography.labelMedium.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium),
                        color = if (isSelected) accent else textCol
                    )
                }
            }
        }

        val td = selectedClip?.textData

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().testTag("font_styles_carousel")
        ) {
            if (selectedCategory == FontStyleCategory.IMPORTED || selectedCategory == FontStyleCategory.ALL) {
                items(filteredImported, key = { it.id }) { imported ->
                    val isActive = td?.customFontPath == imported.filePath
                    val fam = remember(imported.filePath) {
                        CustomFontRepository.getComposeFontFamily(imported.filePath) ?: FontFamily.SansSerif
                    }
                    ImportedFontPreviewCard(
                        font = imported,
                        fontFamily = fam,
                        selected = isActive,
                        onSelect = {
                            haptic(AurisHaptics.TICK)
                            if (selectedClip != null && td != null) {
                                viewModel.updateTextClip(selectedClip.id, VideoFontCatalog.applyImportedFontTo(td, imported))
                            } else {
                                viewModel.addTextClip(
                                    VideoFontCatalog.applyImportedFontTo(
                                        TextClipData(text = "Title text", fontSize = 30f),
                                        imported
                                    ),
                                    isSubtitle = false
                                )
                            }
                        },
                        onDelete = {
                            haptic(AurisHaptics.CLICK)
                            scope.launch { CustomFontRepository.deleteImportedFont(context, imported) }
                        },
                        colors = colors,
                        typography = typography
                    )
                }
            }

            if (selectedCategory == FontStyleCategory.IMPORTED && filteredImported.isEmpty()) {
                item(key = "empty_imported_font_cta") {
                    Box(
                        modifier = Modifier
                            .width(180.dp)
                            .height(68.dp)
                            .clip(RoundedCornerShape(StudioTokens.CardRadius))
                            .background(raised)
                            .border(1.dp, accent, RoundedCornerShape(StudioTokens.CardRadius))
                            .clickable {
                                haptic(AurisHaptics.CLICK)
                                fontPickerLauncher.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*"))
                            }
                            .padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Outlined.UploadFile, null, tint = accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.height(3.dp))
                            Text("Import .TTF / .OTF", style = typography.labelSmall, color = textCol)
                        }
                    }
                }
            }

            items(filteredPresets, key = { it.id }) { preset ->
                val isActive = td?.fontStyleId == preset.id
                FontStylePreviewCard(
                    preset = preset,
                    selected = isActive,
                    onClick = {
                        haptic(AurisHaptics.TICK)
                        if (selectedClip != null && td != null) {
                            viewModel.updateTextClip(selectedClip.id, VideoFontCatalog.applyPresetTo(td, preset))
                        } else {
                            viewModel.addTextClip(
                                VideoFontCatalog.applyPresetTo(
                                    TextClipData(text = "Title text", fontSize = 30f),
                                    preset
                                ),
                                isSubtitle = false
                            )
                        }
                    },
                    colors = colors,
                    typography = typography
                )
            }
        }

        if (selectedClip != null && td != null) {
            var editText by remember(selectedClip.id, td.text) { mutableStateOf(td.text) }
            var tr by remember(selectedClip.id, selectedClip.transform) { mutableStateOf(selectedClip.transform) }
            var customHue by remember(selectedClip.id) { mutableStateOf(215f) }
            val currentBgAlpha = (((td.backgroundColor ushr 24) and 0xFFL).toFloat() / 255f).coerceIn(0f, 1f)
            var bgAlpha by remember(selectedClip.id, td.backgroundColor) { mutableStateOf(currentBgAlpha) }

            StudioHintLine("Drag, pinch, and rotate text directly on the preview.")

            StudioTextField(
                value = editText,
                onValueChange = {
                    editText = it
                    viewModel.updateTextClip(selectedClip.id, td.copy(text = it))
                },
                label = "Text content",
                placeholder = "Type title…"
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallActionPill("Bold", Icons.Outlined.FormatBold, colors, typography, highlighted = td.fontWeight >= 700) {
                    viewModel.updateTextClip(selectedClip.id, td.copy(fontWeight = if (td.fontWeight >= 700) 400 else 800))
                }
                SmallActionPill("Italic", Icons.Outlined.FormatItalic, colors, typography, highlighted = td.isItalic) {
                    viewModel.updateTextClip(selectedClip.id, td.copy(isItalic = !td.isItalic))
                }
                SmallActionPill("All caps", Icons.Outlined.Title, colors, typography, highlighted = td.isAllCaps) {
                    viewModel.updateTextClip(selectedClip.id, td.copy(isAllCaps = !td.isAllCaps))
                }
            }

            CompactSlider("Size", td.fontSize, 12f..84f, "${td.fontSize.roundToInt()}pt", onPeekChange) {
                viewModel.updateTextClip(selectedClip.id, td.copy(fontSize = it))
            }
            CompactSlider("Letter spacing", td.letterSpacing, -2f..12f, String.format("%.1f", td.letterSpacing), onPeekChange) {
                viewModel.updateTextClip(selectedClip.id, td.copy(letterSpacing = it))
            }
            CompactSlider("Background opacity", bgAlpha, 0f..1f, "${(bgAlpha * 100).roundToInt()}%", onPeekChange) {
                bgAlpha = it
                val alphaByte = (it * 255f).roundToInt().coerceIn(0, 255).toLong()
                val baseRgb = if (td.backgroundColor and 0x00FFFFFFL == 0L) 0x000000L else td.backgroundColor and 0x00FFFFFFL
                viewModel.updateTextClip(selectedClip.id, td.copy(backgroundColor = (alphaByte shl 24) or baseRgb))
            }
            CompactSlider("Position X", tr.positionX, -1f..1f, "${(tr.positionX * 100).roundToInt()}%", onPeekChange) {
                tr = tr.copy(positionX = it); viewModel.updateTransform(selectedClip.id, tr)
            }
            CompactSlider("Position Y", tr.positionY, -1f..1f, "${(tr.positionY * 100).roundToInt()}%", onPeekChange) {
                tr = tr.copy(positionY = it); viewModel.updateTransform(selectedClip.id, tr)
            }
            CompactSlider("Rotation", tr.rotation, -180f..180f, "${tr.rotation.roundToInt()}°", onPeekChange) {
                tr = tr.copy(rotation = it); viewModel.updateTransform(selectedClip.id, tr)
            }

            StudioChipGroup(
                items = TextAlignment.entries,
                selectedItem = td.alignment,
                labelOf = { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } },
                onSelect = { viewModel.updateTextClip(selectedClip.id, td.copy(alignment = it)) }
            )

            val palette = listOf(0xFFFFFFFFL, 0xFF6BA6FFL, 0xFFFFD166L, 0xFFFF6B6BL, 0xFF8BE9FDL, 0xFF0D0F14L)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Color", style = typography.labelMedium, color = muted)
                palette.forEach { hex ->
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                if (td.color == hex) 2.dp else 1.dp,
                                if (td.color == hex) accent else line,
                                CircleShape
                            )
                            .clickable {
                                haptic(AurisHaptics.TICK)
                                viewModel.updateTextClip(selectedClip.id, td.copy(color = hex))
                            }
                    )
                }
            }
            CompactSlider("Custom hue", customHue, 0f..360f, "${customHue.roundToInt()}°", onPeekChange) { hue ->
                customHue = hue
                val argb = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.85f, 1f))
                viewModel.updateTextClip(selectedClip.id, td.copy(color = argb.toLong() and 0xFFFFFFFFL))
            }

            Text("Text animation", style = typography.labelMedium, color = muted)
            StudioChipGroup(
                items = TextAnimation.entries,
                selectedItem = td.animation,
                labelOf = { it.label },
                onSelect = { viewModel.updateTextClip(selectedClip.id, td.copy(animation = it)) }
            )
        }
    }
}

@Composable
private fun FontStylePreviewCard(
    preset: VideoFontStylePreset,
    selected: Boolean,
    onClick: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val accentSoft = if (colors.isLight) colors.accentContainer else StudioTokens.AccentSoft
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val fontFamily = remember(preset.fontKey) { VideoFontCatalog.getFontFamilyByKey(preset.fontKey) }
    val sampleWord = if (preset.category == FontStyleCategory.KHMER) "អក្សរ" else if (preset.isAllCaps) "STUDIO" else "Studio"
    val previewBg = if ((preset.backgroundColor ushr 24) and 0xFFL > 0L) Color(preset.backgroundColor) else StudioTokens.Bg

    Column(
        modifier = Modifier
            .width(104.dp)
            .clip(RoundedCornerShape(StudioTokens.CardRadius))
            .background(if (selected) accentSoft else raised)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else line,
                shape = RoundedCornerShape(StudioTokens.CardRadius)
            )
            .clickable(onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(previewBg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = sampleWord,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = if (preset.fontKey == "press_start_2p") 10.sp else 15.sp,
                    fontWeight = FontWeight(preset.fontWeight.coerceIn(100, 900)),
                    fontStyle = if (preset.isItalic) FontStyle.Italic else FontStyle.Normal,
                    letterSpacing = (preset.letterSpacing * 0.4f).sp,
                    color = Color(preset.textColor),
                    shadow = if (preset.shadowRadius > 0.1f) {
                        Shadow(
                            color = Color(preset.shadowColor),
                            offset = Offset(1f, 1f),
                            blurRadius = preset.shadowRadius * 0.6f
                        )
                    } else null
                )
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = preset.name,
            style = typography.labelSmall.copy(fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
            color = if (selected) accent else StudioTokens.Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ImportedFontPreviewCard(
    font: ImportedFont,
    fontFamily: FontFamily,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val accentSoft = if (colors.isLight) colors.accentContainer else StudioTokens.AccentSoft
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line

    Column(
        modifier = Modifier
            .width(110.dp)
            .clip(RoundedCornerShape(StudioTokens.CardRadius))
            .background(if (selected) accentSoft else raised)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else line,
                shape = RoundedCornerShape(StudioTokens.CardRadius)
            )
            .clickable(onClick = onSelect)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(StudioTokens.Bg)
        ) {
            Text(
                text = "AaBb",
                maxLines = 1,
                style = TextStyle(fontFamily = fontFamily, fontSize = 15.sp, color = Color.White),
                modifier = Modifier.align(Alignment.Center)
            )
            Icon(
                Icons.Outlined.Close,
                contentDescription = "Remove font",
                tint = StudioTokens.Muted,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(14.dp)
                    .clickable(onClick = onDelete)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = font.displayName,
            style = typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = if (selected) accent else StudioTokens.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ── 5. Audio Panel (Volume, Pitch, Beat Sync, Music/VO/SFX) ───────────────────
@Composable
private fun AudioPanel(
    selectedClip: Clip?,
    isRecordingVoiceover: Boolean,
    onPickAudio: () -> Unit,
    onOpenAudioSearch: () -> Unit,
    onToggleVoiceoverRecord: () -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val haptic = rememberAurisHaptics()
    val accent = colors.accent
    val accentSoft = colors.accentContainer
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val muted = colors.textSecondary

    var selectedBpm by remember { mutableStateOf(120) }
    var showExtras by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (selectedClip != null) {
            var vol by remember(selectedClip.id, selectedClip.volume) { mutableStateOf(selectedClip.volume) }
            var pitch by remember(selectedClip.id, selectedClip.pitchSemitones) { mutableStateOf(selectedClip.pitchSemitones) }
            CompactSlider(
                label = "Volume",
                value = vol,
                range = 0f..2f,
                valueText = "${(vol * 100).roundToInt()}%"
            ) {
                vol = it
                viewModel.updateClipAudio(selectedClip.id, it, selectedClip.fadeInMs, selectedClip.fadeOutMs, selectedClip.isMuted)
            }
            CompactSlider(
                label = "Pitch",
                value = pitch,
                range = -12f..12f,
                valueText = "${if (pitch > 0f) "+" else ""}${pitch.roundToInt()} st"
            ) {
                pitch = it
                viewModel.updateClipPitch(selectedClip.id, it)
            }
        }

        // Audio Library, YouTube Song Search & Voiceover actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SmallActionPill("Search songs", Icons.Outlined.Search, colors, typography, highlighted = true, onClick = onOpenAudioSearch)
            SmallActionPill("Import file", Icons.Outlined.LibraryMusic, colors, typography, onClick = onPickAudio)
            SmallActionPill(
                label = if (isRecordingVoiceover) "Stop recording" else "Voiceover",
                icon = if (isRecordingVoiceover) Icons.Outlined.Stop else Icons.Outlined.Mic,
                colors = colors,
                typography = typography,
                highlighted = isRecordingVoiceover,
                onClick = onToggleVoiceoverRecord
            )
            if (selectedClip?.type == ClipType.VIDEO) {
                SmallActionPill("Extract audio", Icons.Outlined.AudioFile, colors, typography) {
                    haptic(AurisHaptics.CLICK)
                    viewModel.extractAudioFromSelectedClip()
                }
            }
            SmallActionPill(
                label = if (showExtras) "Hide SFX" else "Fades & SFX",
                icon = Icons.Outlined.Tune,
                colors = colors,
                typography = typography,
                highlighted = showExtras
            ) {
                haptic(AurisHaptics.TICK)
                showExtras = !showExtras
            }
        }

        // Beat Sync card (flat neutral surface + solid accent Sync button)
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.GraphicEq, null, tint = accent, modifier = Modifier.size(16.dp))
                        Text("Beat sync", style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = textCol)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(90, 120, 140).forEach { bpm ->
                            val active = selectedBpm == bpm
                            Text(
                                text = "$bpm BPM",
                                style = typography.mono.copy(fontSize = 11.sp),
                                color = if (active) accent else muted,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (active) accentSoft else StudioTokens.Surface)
                                    .border(1.dp, if (active) accent else line, RoundedCornerShape(8.dp))
                                    .clickable {
                                        haptic(AurisHaptics.TICK)
                                        selectedBpm = bpm
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                StudioActionButton(
                    text = "Sync",
                    variant = StudioButtonVariant.PRIMARY,
                    onClick = { viewModel.syncBeatsForProject(selectedBpm) },
                    modifier = Modifier.testTag("audio_beat_sync_button")
                )
            }
            CompactSlider(
                label = "Custom BPM",
                value = selectedBpm.toFloat(),
                range = 60f..200f,
                valueText = "$selectedBpm"
            ) {
                selectedBpm = it.roundToInt()
            }
        }

        AnimatedVisibility(
            visible = showExtras,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (selectedClip != null) {
                    var fadeIn by remember(selectedClip.id, selectedClip.fadeInMs) { mutableStateOf(selectedClip.fadeInMs.toFloat()) }
                    var fadeOut by remember(selectedClip.id, selectedClip.fadeOutMs) { mutableStateOf(selectedClip.fadeOutMs.toFloat()) }
                    CompactSlider("Fade in", fadeIn, 0f..3000f, "${fadeIn.roundToInt()}ms") {
                        fadeIn = it
                        viewModel.updateClipAudio(selectedClip.id, selectedClip.volume, it.toLong(), fadeOut.toLong(), selectedClip.isMuted)
                    }
                    CompactSlider("Fade out", fadeOut, 0f..3000f, "${fadeOut.roundToInt()}ms") {
                        fadeOut = it
                        viewModel.updateClipAudio(selectedClip.id, selectedClip.volume, fadeIn.toLong(), it.toLong(), selectedClip.isMuted)
                    }
                }
                Text("Built-in sound effects", style = typography.labelMedium, color = muted)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("Pop", "Whoosh", "Chime", "Riser", "Click")) { sfx ->
                        SmallActionPill(sfx, Icons.Outlined.GraphicEq, colors, typography) {
                            haptic(AurisHaptics.TICK)
                            viewModel.addBuiltInSfx(sfx)
                        }
                    }
                }
            }
        }
    }
}

// ── 6. Media Import Panel ──────────────────────────────────────────────────────
@Composable
private fun MediaPanel(
    onPickVideo: () -> Unit,
    onPickOverlayVideo: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickAudio: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StudioHintLine("Choose media from your device to place on the timeline.")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioActionButton("Import video", onPickVideo, StudioButtonVariant.PRIMARY, Icons.Outlined.Videocam, modifier = Modifier.weight(1f))
            StudioActionButton("Overlay", onPickOverlayVideo, StudioButtonVariant.SECONDARY, Icons.Outlined.Layers, modifier = Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioActionButton("Photo", onPickPhoto, StudioButtonVariant.SECONDARY, Icons.Outlined.Photo, modifier = Modifier.weight(1f))
            StudioActionButton("Audio", onPickAudio, StudioButtonVariant.SECONDARY, Icons.Outlined.MusicNote, modifier = Modifier.weight(1f))
        }
    }
}

// ── 7. Effects & Motion Blur Studio Panel (Peek Mode + Mini Motion Blur Generator) ──
@Composable
private fun EffectsPanel(
    selectedClip: Clip?,
    onPeekChange: (Boolean) -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a clip on the timeline to apply visual effects or motion blur.", colors, typography)
        return
    }
    val haptic = rememberAurisHaptics()
    val scope = rememberCoroutineScope()
    val accent = colors.accent
    val accentSoft = colors.accentContainer
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val muted = colors.textSecondary

    var selectedCategory by remember { mutableStateOf(EffectCategory.ALL) }
    var mbStrength by remember(selectedClip.id, selectedClip.motionBlurStrength) {
        mutableStateOf(selectedClip.motionBlurStrength.coerceIn(0f, 1f))
    }
    var mbShutter by remember(selectedClip.id, selectedClip.motionBlurShutterAngle) {
        mutableStateOf(selectedClip.motionBlurShutterAngle.coerceIn(45f, 360f))
    }
    var mbDirection by remember(selectedClip.id, selectedClip.motionBlurDirectionDeg) {
        mutableStateOf(selectedClip.motionBlurDirectionDeg.coerceIn(0f, 360f))
    }
    var mbSamples by remember(selectedClip.id, selectedClip.motionBlurSamples) {
        mutableStateOf(selectedClip.motionBlurSamples.coerceIn(4, 16))
    }
    var isGeneratingMb by remember(selectedClip.id) { mutableStateOf(false) }
    var mbGenProgress by remember(selectedClip.id) { mutableStateOf(0f) }

    val filteredEffects = remember(selectedCategory) {
        if (selectedCategory == EffectCategory.ALL) EffectType.entries
        else EffectType.entries.filter { it.category == selectedCategory }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ── Motion Blur Studio Card with Mini Live Preview + Generate Action ──
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(StudioTokens.CardRadius))
                .background(raised)
                .border(1.dp, if (selectedClip.motionBlurGenerated) accent else line, RoundedCornerShape(StudioTokens.CardRadius))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.BlurOn, null, tint = accent, modifier = Modifier.size(17.dp))
                    Text(
                        "Motion blur studio",
                        style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = textCol
                    )
                }
                Text(
                    text = if (selectedClip.motionBlurGenerated) {
                        "Generated · ${mbShutter.roundToInt()}° · ${mbSamples}x"
                    } else {
                        "${(mbStrength * 100).roundToInt()}% · ${mbShutter.roundToInt()}°"
                    },
                    style = typography.mono.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = if (selectedClip.motionBlurGenerated) accent else muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selectedClip.motionBlurGenerated) accentSoft else colors.surface)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            // Mini Live Motion Blur Preview Strip
            MiniMotionBlurPreviewStrip(
                strength = if (mbStrength > 0.02f) mbStrength else 0.45f,
                shutterAngle = mbShutter,
                directionDeg = mbDirection,
                samples = mbSamples,
                isActive = mbStrength > 0.02f || selectedClip.motionBlurGenerated,
                accentColor = accent,
                surfaceBg = colors.background,
                borderColor = line
            )

            CompactSlider(
                label = "Blur strength",
                value = mbStrength,
                range = 0f..1f,
                valueText = "${(mbStrength * 100).roundToInt()}%",
                onPeekChange = onPeekChange
            ) {
                mbStrength = it
                viewModel.updateMotionBlur(selectedClip.id, it, mbShutter, mbDirection, mbSamples, selectedClip.motionBlurGenerated)
            }

            CompactSlider(
                label = "Shutter angle",
                value = mbShutter,
                range = 45f..360f,
                valueText = "${mbShutter.roundToInt()}°",
                onPeekChange = onPeekChange
            ) {
                mbShutter = it
                viewModel.updateMotionBlur(selectedClip.id, mbStrength, it, mbDirection, mbSamples, selectedClip.motionBlurGenerated)
            }

            CompactSlider(
                label = "Motion angle",
                value = mbDirection,
                range = 0f..360f,
                valueText = "${mbDirection.roundToInt()}°",
                onPeekChange = onPeekChange
            ) {
                mbDirection = it
                viewModel.updateMotionBlur(selectedClip.id, mbStrength, mbShutter, it, mbSamples, selectedClip.motionBlurGenerated)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Quality samples", style = typography.labelMedium, color = muted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(4, 8, 16).forEach { s ->
                        val active = mbSamples == s
                        Text(
                            text = "${s}x",
                            style = typography.mono.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = if (active) accent else muted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) accentSoft else colors.surface)
                                .border(1.dp, if (active) accent else line, RoundedCornerShape(8.dp))
                                .clickable {
                                    haptic(AurisHaptics.TICK)
                                    mbSamples = s
                                    viewModel.updateMotionBlur(selectedClip.id, mbStrength, mbShutter, mbDirection, s, selectedClip.motionBlurGenerated)
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            if (isGeneratingMb) {
                LinearProgressIndicator(
                    progress = { mbGenProgress },
                    color = accent,
                    trackColor = line,
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioActionButton(
                    text = "Open Motion Blur Studio",
                    icon = Icons.Outlined.BlurOn,
                    variant = StudioButtonVariant.PRIMARY,
                    enabled = !isGeneratingMb,
                    onClick = {
                        haptic(AurisHaptics.CLICK)
                        viewModel.openToolPanel(ToolPanel.MOTION_BLUR)
                    },
                    modifier = Modifier.weight(1f).testTag("effects_open_motion_blur_studio_button")
                )
                StudioActionButton(
                    text = if (isGeneratingMb) {
                        "${(mbGenProgress * 100).roundToInt()}%…"
                    } else {
                        "Quick Gen"
                    },
                    icon = Icons.Outlined.MotionPhotosOn,
                    variant = StudioButtonVariant.SECONDARY,
                    enabled = !isGeneratingMb,
                    onClick = {
                        haptic(AurisHaptics.CLICK)
                        val targetStrength = if (mbStrength < 0.1f) 0.55f else mbStrength
                        mbStrength = targetStrength
                        scope.launch {
                            isGeneratingMb = true
                            for (step in 1..14) {
                                mbGenProgress = step / 14f
                                delay(45L)
                            }
                            viewModel.generateMotionBlur(
                                clipId = selectedClip.id,
                                strength = targetStrength,
                                shutterAngle = mbShutter,
                                directionDeg = mbDirection,
                                samples = mbSamples
                            )
                            isGeneratingMb = false
                            mbGenProgress = 0f
                        }
                    },
                    modifier = Modifier.testTag("effects_generate_motion_blur_button")
                )
                if (selectedClip.effectiveMotionBlur().isActive) {
                    StudioActionButton(
                        text = "Clear",
                        variant = StudioButtonVariant.SECONDARY,
                        enabled = !isGeneratingMb,
                        onClick = {
                            mbStrength = 0f
                            viewModel.clearMotionBlur(selectedClip.id)
                        }
                    )
                }
            }
        }

        // ── Categorized Studio Effects Library ──
        Text("Studio effects", style = typography.labelMedium, color = muted)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(EffectCategory.entries) { category ->
                val active = selectedCategory == category
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                        .background(if (active) accentSoft else raised)
                        .border(1.dp, if (active) accent else line, RoundedCornerShape(StudioTokens.ChipRadius))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            selectedCategory = category
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        category.label,
                        style = typography.labelMedium.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium),
                        color = if (active) accent else muted
                    )
                }
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filteredEffects) { effect ->
                val isActive = selectedClip.effects.any { it.effectType == effect }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
                        .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                        .background(if (isActive) accentSoft else raised)
                        .border(1.dp, if (isActive) accent else line, RoundedCornerShape(StudioTokens.ChipRadius))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            viewModel.toggleOrAddEffect(selectedClip.id, effect)
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        effect.label,
                        style = typography.labelLarge,
                        color = if (isActive) accent else textCol
                    )
                }
            }
        }

        selectedClip.effects.forEach { effectItem ->
            CompactSlider(
                label = effectItem.effectType.label,
                value = effectItem.intensity,
                range = 0f..1f,
                valueText = "${(effectItem.intensity * 100).roundToInt()}%",
                onPeekChange = onPeekChange
            ) { newVal ->
                viewModel.updateEffectIntensity(selectedClip.id, effectItem.id, newVal)
            }
        }
    }
}

@Composable
private fun MiniMotionBlurPreviewStrip(
    strength: Float,
    shutterAngle: Float,
    directionDeg: Float,
    samples: Int,
    isActive: Boolean,
    accentColor: Color,
    surfaceBg: Color,
    borderColor: Color
) {
    val reducedMotion = AURIScutTheme.reducedMotion
    var phase by remember { mutableStateOf(0.5f) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            phase = 0.5f
            return@LaunchedEffect
        }
        var t = 0f
        while (true) {
            t = (t + 0.045f) % (Math.PI * 2.0).toFloat()
            phase = 0.5f + 0.34f * sin(t.toDouble()).toFloat()
            delay(32L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(surfaceBg)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * phase
            val cy = h * 0.5f
            val radius = (h * 0.24f).coerceAtLeast(10f)

            // Subtle velocity reference ticks
            for (i in 1..7) {
                val tx = w * (i / 8f)
                drawLine(
                    color = borderColor.copy(alpha = 0.55f),
                    start = Offset(tx, h * 0.22f),
                    end = Offset(tx, h * 0.78f),
                    strokeWidth = 1f
                )
            }

            // Directional multi-sample motion smear ghosts
            val rad = Math.toRadians(directionDeg.toDouble())
            val dirX = cos(rad).toFloat()
            val dirY = sin(rad).toFloat()
            val smearMax = w * 0.22f * strength * (shutterAngle / 180f).coerceIn(0.25f, 2f)
            val ghostCount = samples.coerceIn(4, 16)
            for (i in ghostCount downTo 1) {
                val frac = i.toFloat() / ghostCount.toFloat()
                val alpha = ((1f - frac) * (if (isActive) 0.38f else 0.18f)).coerceIn(0.03f, 0.42f)
                val gx = cx - dirX * smearMax * frac
                val gy = (cy - dirY * smearMax * frac * 0.35f).coerceIn(radius, h - radius)
                drawRoundRect(
                    color = accentColor.copy(alpha = alpha),
                    topLeft = Offset(gx - radius, gy - radius),
                    size = Size(radius * 2f, radius * 2f),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
            }

            // Crisp moving subject frame
            drawRoundRect(
                color = if (isActive) accentColor else accentColor.copy(alpha = 0.75f),
                topLeft = Offset(cx - radius, cy - radius),
                size = Size(radius * 2f, radius * 2f),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            )
        }
    }
}

// ── 8. Transitions Panel ───────────────────────────────────────────────────────
@Composable
private fun TransitionsPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a clip on the timeline to set its outgoing transition.", colors, typography)
        return
    }
    val currentTransition = selectedClip.transition
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val options: List<TransitionType?> = listOf(null) + TransitionType.entries
        StudioChipGroup(
            items = options,
            selectedItem = currentTransition?.type,
            labelOf = { it?.label ?: "None" },
            onSelect = { type ->
                if (type == null) {
                    viewModel.setClipTransition(selectedClip.id, null)
                } else {
                    viewModel.setClipTransition(
                        selectedClip.id,
                        TransitionItem(type = type, durationMs = currentTransition?.durationMs ?: 500L)
                    )
                }
            }
        )

        if (currentTransition != null) {
            CompactSlider(
                label = "Duration",
                value = currentTransition.durationMs.toFloat(),
                range = 150f..2000f,
                valueText = "${currentTransition.durationMs}ms"
            ) { newDur ->
                viewModel.setClipTransition(
                    selectedClip.id,
                    currentTransition.copy(durationMs = newDur.toLong())
                )
            }
        }
    }
}

// ── 9. Transform Panel (Peek Mode enabled) ────────────────────────────────────
@Composable
private fun TransformPanel(
    selectedClip: Clip?,
    onPeekChange: (Boolean) -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a clip on the timeline to transform or blend.", colors, typography)
        return
    }

    var tr by remember(selectedClip.id, selectedClip.transform) { mutableStateOf(selectedClip.transform) }
    var opacity by remember(selectedClip.id, selectedClip.opacity) { mutableStateOf(selectedClip.opacity) }
    var lockScaleRatio by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StudioHintLine("Drag sliders to peek through at the preview, or pinch directly on canvas.")

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SmallActionPill("Rotate 90°", Icons.Outlined.RotateRight, colors, typography) {
                    viewModel.rotateClip90(selectedClip.id)
                }
            }
            item {
                SmallActionPill("Flip H", Icons.Outlined.Flip, colors, typography, highlighted = tr.flipHorizontal) {
                    viewModel.flipClip(selectedClip.id, horizontal = true)
                }
            }
            item {
                SmallActionPill("Flip V", Icons.Outlined.SwapVert, colors, typography, highlighted = tr.flipVertical) {
                    viewModel.flipClip(selectedClip.id, horizontal = false)
                }
            }
            item {
                SmallActionPill(
                    label = if (lockScaleRatio) "Linked scale" else "Free scale",
                    icon = if (lockScaleRatio) Icons.Outlined.Link else Icons.Outlined.LinkOff,
                    colors = colors,
                    typography = typography,
                    highlighted = !lockScaleRatio
                ) {
                    lockScaleRatio = !lockScaleRatio
                }
            }
        }

        if (lockScaleRatio) {
            CompactSlider("Scale", tr.scaleX, 0.2f..4f, "${(tr.scaleX * 100).roundToInt()}%", onPeekChange) {
                tr = tr.copy(scaleX = it, scaleY = it); viewModel.updateTransform(selectedClip.id, tr)
            }
        } else {
            CompactSlider("Scale X", tr.scaleX, 0.2f..4f, "${(tr.scaleX * 100).roundToInt()}%", onPeekChange) {
                tr = tr.copy(scaleX = it); viewModel.updateTransform(selectedClip.id, tr)
            }
            CompactSlider("Scale Y", tr.scaleY, 0.2f..4f, "${(tr.scaleY * 100).roundToInt()}%", onPeekChange) {
                tr = tr.copy(scaleY = it); viewModel.updateTransform(selectedClip.id, tr)
            }
        }
        CompactSlider("Position X", tr.positionX, -1.5f..1.5f, "${(tr.positionX * 100).roundToInt()}%", onPeekChange) {
            tr = tr.copy(positionX = it); viewModel.updateTransform(selectedClip.id, tr)
        }
        CompactSlider("Position Y", tr.positionY, -1.5f..1.5f, "${(tr.positionY * 100).roundToInt()}%", onPeekChange) {
            tr = tr.copy(positionY = it); viewModel.updateTransform(selectedClip.id, tr)
        }
        CompactSlider("Rotation", tr.rotation, -180f..180f, "${tr.rotation.roundToInt()}°", onPeekChange) {
            tr = tr.copy(rotation = it); viewModel.updateTransform(selectedClip.id, tr)
        }
        CompactSlider("Opacity", opacity, 0f..1f, "${(opacity * 100).roundToInt()}%", onPeekChange) {
            opacity = it; viewModel.updateClipOpacity(selectedClip.id, it)
        }

        Text("Blend mode", style = typography.labelMedium, color = StudioTokens.Muted)
        StudioChipGroup(
            items = BlendMode.entries,
            selectedItem = selectedClip.blendMode,
            labelOf = { it.label },
            onSelect = { viewModel.updateClipBlendMode(selectedClip.id, it) }
        )
    }
}

// ── 10. Keyframes Panel (Mini Timeline Strip + One-Tap Diamond at Playhead) ───
@Composable
private fun KeyframesPanel(
    selectedClip: Clip?,
    playheadMs: Long,
    hasCopiedKeyframes: Boolean,
    onPeekChange: (Boolean) -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a clip on the timeline to animate keyframes.", colors, typography)
        return
    }

    val haptic = rememberAurisHaptics()
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted

    var prop by remember { mutableStateOf(KeyframeProperty.SCALE_X) }
    var value by remember(prop) { mutableStateOf(prop.defaultVal) }
    var easing by remember { mutableStateOf(EasingType.EASE_IN_OUT) }

    val clipDur = selectedClip.durationMs.coerceAtLeast(100L)
    val localMs = (playheadMs - selectedClip.startTimeMs).coerceIn(0L, clipDur)
    val playheadFraction = (localMs.toFloat() / clipDur.toFloat()).coerceIn(0f, 1f)
    val existingAtPlayhead = selectedClip.keyframes.find { it.property == prop && abs(it.timeMs - localMs) <= 80L }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Mini timeline strip inside the sheet (scrub playhead + see every diamond)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(StudioTokens.CardRadius))
                .background(raised)
                .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Clip timeline", style = typography.labelMedium, color = muted)
                Text(
                    text = "${formatTimecode(localMs)} / ${formatTimecode(clipDur)}",
                    style = typography.mono,
                    color = accent
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(StudioTokens.ClipRadius))
                    .background(StudioTokens.Bg)
                    .border(1.dp, line, RoundedCornerShape(StudioTokens.ClipRadius))
                    .pointerInput(selectedClip.id, clipDur) {
                        detectTapGestures { offset ->
                            val frac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            viewModel.seekTo(selectedClip.startTimeMs + (frac * clipDur).roundToLong())
                        }
                    }
                    .pointerInput(selectedClip.id, clipDur) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            val frac = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            viewModel.seekTo(selectedClip.startTimeMs + (frac * clipDur).roundToLong())
                        }
                    }
                    .testTag("keyframes_mini_timeline")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val midY = size.height / 2f
                    // Center rail line
                    drawRoundRect(
                        color = StudioTokens.Line2,
                        topLeft = Offset(12f, midY - 2.dp.toPx()),
                        size = Size((size.width - 24f).coerceAtLeast(1f), 4.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx())
                    )
                    // Keyframe diamonds
                    selectedClip.keyframes.forEach { kf ->
                        val kfFrac = (kf.timeMs.toFloat() / clipDur.toFloat()).coerceIn(0f, 1f)
                        val cx = 12f + kfFrac * (size.width - 24f)
                        val r = if (kf.property == prop) 7.dp.toPx() else 5.dp.toPx()
                        val diamond = Path().apply {
                            moveTo(cx, midY - r)
                            lineTo(cx + r, midY)
                            lineTo(cx, midY + r)
                            lineTo(cx - r, midY)
                            close()
                        }
                        drawPath(
                            path = diamond,
                            color = if (kf.property == prop) accent else StudioTokens.Muted
                        )
                        drawPath(
                            path = diamond,
                            color = StudioTokens.Bg,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }
                    // Playhead line
                    val px = 12f + playheadFraction * (size.width - 24f)
                    drawLine(
                        color = accent,
                        start = Offset(px, 4.dp.toPx()),
                        end = Offset(px, size.height - 4.dp.toPx()),
                        strokeWidth = 2.dp.toPx()
                    )
                }
            }

            // One-tap diamond action at playhead
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioActionButton(
                    text = if (existingAtPlayhead != null) "Update diamond" else "Add diamond",
                    icon = Icons.Outlined.Diamond,
                    variant = StudioButtonVariant.PRIMARY,
                    onClick = {
                        haptic(AurisHaptics.CLICK)
                        viewModel.addOrUpdateKeyframe(selectedClip.id, prop, value, easing)
                    },
                    modifier = Modifier.weight(1f).testTag("keyframes_add_diamond_button")
                )
                StudioActionButton(
                    text = "Copy",
                    icon = Icons.Outlined.ContentCopy,
                    variant = StudioButtonVariant.SECONDARY,
                    onClick = { viewModel.copyKeyframes(selectedClip.id) }
                )
                if (hasCopiedKeyframes) {
                    StudioActionButton(
                        text = "Paste",
                        icon = Icons.Outlined.ContentPaste,
                        variant = StudioButtonVariant.SECONDARY,
                        onClick = { viewModel.pasteKeyframes(selectedClip.id) }
                    )
                }
            }
        }

        Text("Property", style = typography.labelMedium, color = muted)
        StudioChipGroup(
            items = KeyframeProperty.entries,
            selectedItem = prop,
            labelOf = { it.label },
            onSelect = { prop = it; value = it.defaultVal }
        )

        CompactSlider(
            label = prop.label,
            value = value,
            range = prop.min..prop.max,
            valueText = String.format("%.2f", value),
            onPeekChange = onPeekChange
        ) { value = it }

        Text("Easing", style = typography.labelMedium, color = muted)
        StudioChipGroup(
            items = EasingType.entries,
            selectedItem = easing,
            labelOf = { it.label },
            onSelect = { easing = it }
        )

        if (selectedClip.keyframes.isNotEmpty()) {
            Text("Keyframes (${selectedClip.keyframes.size})", style = typography.labelMedium, color = muted)
            selectedClip.keyframes.forEach { kf ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
                        .clip(RoundedCornerShape(StudioTokens.CardRadius))
                        .background(raised)
                        .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
                        .clickable {
                            viewModel.seekTo(selectedClip.startTimeMs + kf.timeMs)
                            prop = kf.property
                            value = kf.value
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "${kf.property.label} · ${String.format("%.2f", kf.value)} @ ${String.format("%.2f", kf.timeMs / 1000f)}s (${kf.easing.label})",
                        style = typography.bodySmall,
                        color = textCol,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { viewModel.removeKeyframe(selectedClip.id, kf.id) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, "Remove keyframe", tint = StudioTokens.DangerText, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

// ── 11. Stickers Panel ─────────────────────────────────────────────────────────
@Composable
private fun StickersPanel(
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val badges = listOf("★", "🔥", "⚡", "▶", "SUBSCRIBE", "NEW", "4K", "100%")
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StudioHintLine("Tap a badge to place it on the timeline at the playhead.")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(badges) { badge ->
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
                        .clip(RoundedCornerShape(StudioTokens.CardRadius))
                        .background(raised)
                        .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
                        .clickable {
                            viewModel.addTextClip(
                                TextClipData(
                                    text = badge,
                                    fontSize = 36f,
                                    backgroundColor = 0xCC1B1F28
                                ),
                                isSubtitle = false
                            )
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(badge, style = typography.titleSmall, color = textCol)
                }
            }
        }
    }
}

// ── 12. Automations Panel ──────────────────────────────────────────────────────
@Composable
private fun AIStudioPanel(
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StudioHintLine("Quick on-device studio automations.")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioActionButton(
                text = "Auto captions",
                icon = Icons.Outlined.ClosedCaption,
                variant = StudioButtonVariant.PRIMARY,
                onClick = { viewModel.generateAutoCaptions() },
                modifier = Modifier.weight(1f)
            )
            StudioActionButton(
                text = "Beat sync 120",
                icon = Icons.Outlined.GraphicEq,
                variant = StudioButtonVariant.SECONDARY,
                onClick = { viewModel.syncBeatsForProject(120) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// ── Shared Helpers ─────────────────────────────────────────────────────────────
@Composable
private fun CompactSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String? = null,
    onPeekChange: (Boolean) -> Unit = {},
    onValueChange: (Float) -> Unit
) {
    StudioSliderRow(
        label = label,
        value = value,
        valueRange = range,
        valueLabel = valueText ?: String.format("%.2f", value),
        onValueChange = onValueChange,
        onDragStateChange = onPeekChange
    )
}

@Composable
private fun SmallActionPill(
    label: String,
    icon: ImageVector,
    colors: AURISColorScheme,
    typography: AURISTypography,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val accent = colors.accent
    val accentSoft = colors.accentContainer
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary

    OutlinedButton(
        onClick = onClick,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (highlighted) accentSoft else raised,
            contentColor = if (highlighted) accent else textCol
        ),
        border = BorderStroke(1.dp, if (highlighted) accent else line),
        shape = RoundedCornerShape(StudioTokens.ChipRadius),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = Modifier.defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
    ) {
        Icon(icon, null, modifier = Modifier.size(16.dp), tint = if (highlighted) accent else colors.textSecondary)
        Spacer(Modifier.width(6.dp))
        Text(label, style = typography.labelLarge.copy(fontSize = 12.sp))
    }
}

@Composable
private fun EmptySelectionMessage(message: String, colors: AURISColorScheme, typography: AURISTypography) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = typography.bodySmall,
            color = colors.textSecondary
        )
    }
}
