package com.auriscut.app.ui.screens.editor.panels

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.auriscut.app.data.model.*
import com.auriscut.app.ui.components.AurisBouncySwitch
import com.auriscut.app.ui.components.AurisHaptics
import com.auriscut.app.ui.components.SlidingSegmentedControl
import com.auriscut.app.ui.components.rememberAurisHaptics
import com.auriscut.app.ui.screens.editor.EditorViewModel
import com.auriscut.app.ui.screens.editor.preview.formatTimecode
import com.auriscut.app.ui.theme.*
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
fun ToolPanelContent(
    panel: ToolPanel,
    selectedClip: Clip?,
    hasCopiedKeyframes: Boolean,
    isComparingOriginal: Boolean,
    isRecordingVoiceover: Boolean,
    onApply: () -> Unit,
    onCancel: () -> Unit,
    onPickVideo: () -> Unit,
    onPickOverlayVideo: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickAudio: () -> Unit,
    onPickSrtFile: () -> Unit,
    onToggleVoiceoverRecord: () -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing,
    modifier: Modifier = Modifier
) {
    val haptic = rememberAurisHaptics()
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

    val title = when (panel) {
        ToolPanel.TRIM        -> "Trim"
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
        ToolPanel.MEDIA       -> "Import Media"
        ToolPanel.EFFECTS     -> "Effects"
        ToolPanel.TRANSITIONS -> "Transitions"
        ToolPanel.TRANSFORM   -> "Transform"
        ToolPanel.KEYFRAMES   -> "Keyframes"
        ToolPanel.STICKERS    -> "Stickers"
        ToolPanel.AI_STUDIO   -> "AI Studio"
        ToolPanel.NONE        -> ""
    }

    Column(
        modifier = modifier
            .clip(sheetShape)
            .background(if (colors.isLight) colors.surface else colors.surfaceElevated)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(colors.accent.copy(alpha = 0.42f), colors.borderSubtle)
                ),
                shape = sheetShape
            )
    ) {
        // Subtle drag handle
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(colors.border)
            )
        }

        // Slide-up sheet header with Cancel / Title / Apply
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(
                onClick = { haptic(AurisHaptics.TICK); onCancel() },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                    .height(34.dp)
                    .testTag("tool_panel_cancel_button")
            ) {
                Text("Cancel", style = typography.labelLarge, color = colors.textSecondary)
            }

            Text(
                text = title,
                style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.horizontalGradient(listOf(colors.accent, colors.teal)))
                    .clickable {
                        haptic(AurisHaptics.CLICK)
                        onApply()
                    }
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .testTag("tool_panel_apply_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Apply",
                    style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )
            }
        }

        HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (panel) {
                ToolPanel.TRIM        -> TrimPanel(selectedClip, viewModel, colors, typography, spacing)
                ToolPanel.SPEED       -> SpeedPanel(selectedClip, viewModel, colors, typography, spacing)
                ToolPanel.FILTERS     -> FiltersPanel(selectedClip, isComparingOriginal, viewModel, colors, typography, spacing)
                ToolPanel.ADJUST      -> AdjustPanel(selectedClip, isComparingOriginal, viewModel, colors, typography, spacing)
                ToolPanel.CROP        -> CropPanel(selectedClip, viewModel, colors, typography, spacing)
                ToolPanel.ANIMATION   -> AnimationPanel(selectedClip, viewModel, colors, typography, spacing)
                ToolPanel.STABILIZE   -> StabilizePanel(selectedClip, viewModel, colors, typography, spacing)
                ToolPanel.MASK        -> MaskPanel(selectedClip, viewModel, colors, typography, spacing)
                ToolPanel.OVERLAY     -> OverlayPanel(selectedClip, onPickOverlayVideo, onPickPhoto, viewModel, colors, typography, spacing)
                ToolPanel.TEXT        -> TextPanel(selectedClip, viewModel, colors, typography, spacing)
                ToolPanel.AUDIO       -> AudioPanel(selectedClip, isRecordingVoiceover, onPickAudio, onToggleVoiceoverRecord, viewModel, colors, typography, spacing)
                ToolPanel.CAPTIONS    -> CaptionsPanel(selectedClip, onPickSrtFile, viewModel, colors, typography, spacing)
                ToolPanel.MEDIA       -> MediaPanel(onPickVideo, onPickOverlayVideo, onPickPhoto, onPickAudio, colors, typography, spacing)
                ToolPanel.EFFECTS     -> EffectsPanel(selectedClip, viewModel, colors, typography, spacing)
                ToolPanel.TRANSITIONS -> TransitionsPanel(selectedClip, viewModel, colors, typography, spacing)
                ToolPanel.TRANSFORM   -> TransformPanel(selectedClip, viewModel, colors, typography, spacing)
                ToolPanel.KEYFRAMES   -> KeyframesPanel(selectedClip, hasCopiedKeyframes, viewModel, colors, typography, spacing)
                ToolPanel.STICKERS    -> StickersPanel(viewModel, colors, typography, spacing)
                ToolPanel.AI_STUDIO   -> AIStudioPanel(viewModel, colors, typography, spacing)
                ToolPanel.NONE        -> Unit
            }
        }
    }
}

// ── 1. Trim Panel ──────────────────────────────────────────────────────────────
@Composable
private fun TrimPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a clip on the timeline to trim", colors, typography)
        return
    }

    val haptic = rememberAurisHaptics()
    val sourceMs = selectedClip.sourceDurationMs.coerceAtLeast(selectedClip.durationMs).coerceAtLeast(500L)
    var inMs by remember(selectedClip.id, selectedClip.trimStartMs) {
        mutableStateOf(selectedClip.trimStartMs.coerceIn(0L, (sourceMs - 250L).coerceAtLeast(0L)).toFloat())
    }
    var outMs by remember(selectedClip.id, selectedClip.trimStartMs, selectedClip.durationMs) {
        mutableStateOf((selectedClip.trimStartMs + selectedClip.durationMs).coerceIn(250L, sourceMs).toFloat())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Duration badge + quick split/reset actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Duration", style = typography.labelMedium, color = colors.textSecondary)
                Text(
                    text = formatTimecode((outMs - inMs).roundToLong().coerceAtLeast(250L)),
                    style = typography.mono,
                    color = colors.accentLight,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.accentContainer)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallActionPill("Split", Icons.Outlined.ContentCut, colors, typography, highlighted = true) {
                    haptic(AurisHaptics.CLICK)
                    viewModel.splitClipAtPlayhead()
                }
                SmallActionPill("Reset", Icons.Outlined.RestartAlt, colors, typography) {
                    haptic(AurisHaptics.TICK)
                    inMs = 0f
                    outMs = sourceMs.toFloat()
                    viewModel.trimClipEdges(selectedClip.id, selectedClip.startTimeMs, sourceMs, 0L, 0L, commit = true)
                }
            }
        }

        CompactSlider(
            label = "Trim In",
            value = inMs,
            range = 0f..(outMs - 250f).coerceAtLeast(1f),
            valueText = formatTimecode(inMs.roundToLong()),
            colors = colors,
            typography = typography
        ) { newIn ->
            inMs = newIn
            val dur = (outMs - newIn).roundToLong().coerceAtLeast(250L)
            val trimEnd = (sourceMs - newIn.roundToLong() - dur).coerceAtLeast(0L)
            viewModel.trimClipEdges(selectedClip.id, selectedClip.startTimeMs, dur, newIn.roundToLong(), trimEnd, commit = false)
        }

        CompactSlider(
            label = "Trim Out",
            value = outMs,
            range = (inMs + 250f).coerceAtMost(sourceMs.toFloat())..sourceMs.toFloat().coerceAtLeast(inMs + 251f),
            valueText = formatTimecode(outMs.roundToLong()),
            colors = colors,
            typography = typography
        ) { newOut ->
            outMs = newOut
            val dur = (newOut - inMs).roundToLong().coerceAtLeast(250L)
            val trimEnd = (sourceMs - inMs.roundToLong() - dur).coerceAtLeast(0L)
            viewModel.trimClipEdges(selectedClip.id, selectedClip.startTimeMs, dur, inMs.roundToLong(), trimEnd, commit = false)
        }
    }
}

// ── 2. Speed Panel (0.5x – 2x) ─────────────────────────────────────────────────
@Composable
private fun SpeedPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a clip to adjust playback speed", colors, typography)
        return
    }

    val presets = listOf(0.25f, 0.5f, 1.0f, 1.5f, 2.0f, 4.0f)
    var speedVal by remember(selectedClip.id, selectedClip.speed) {
        mutableStateOf(selectedClip.speed.coerceIn(0.25f, 4.0f))
    }
    val nearestPreset = presets.minByOrNull { kotlin.math.abs(it - speedVal) } ?: 1.0f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SlidingSegmentedControl(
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
            },
            modifier = Modifier.fillMaxWidth()
        )

        CompactSlider(
            label = "Fine Speed",
            value = speedVal,
            range = 0.25f..4.0f,
            valueText = String.format("%.2fx", speedVal),
            colors = colors,
            typography = typography
        ) { newSpd ->
            speedVal = newSpd
            viewModel.updateClipSpeed(selectedClip.id, newSpd)
        }

        if (selectedClip.type == ClipType.VIDEO) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Reverse Playback", style = typography.titleSmall, color = colors.textPrimary)
                    Text("Plays clip backwards on export", style = typography.caption, color = colors.textTertiary)
                }
                AurisBouncySwitch(
                    checked = selectedClip.isReversed,
                    onCheckedChange = { viewModel.toggleClipReverse(selectedClip.id) }
                )
            }
        }
    }
}

// ── 3. Filters Panel (6 Curated Live Looks + Collapsible Fine Adjust) ──────────
private data class LookSwatch(
    val preset: ColorPreset,
    val title: String,
    val colors: List<Color>
)

@Composable
private fun FiltersPanel(
    selectedClip: Clip?,
    isComparing: Boolean,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a video or photo clip to apply looks", colors, typography)
        return
    }

    val haptic = rememberAurisHaptics()
    var grade by remember(selectedClip.id, selectedClip.colorGrade) { mutableStateOf(selectedClip.colorGrade) }
    var showFineAdjust by remember { mutableStateOf(false) }

    // Original + 6 signature looks (live on preview)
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
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 6 Visual Look Cards (+ Original)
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
                            .clip(RoundedCornerShape(16.dp))
                            .background(Brush.linearGradient(look.colors))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) colors.accent else colors.borderSubtle,
                                shape = RoundedCornerShape(16.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f)),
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
                        color = if (selected) colors.accentLight else colors.textSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        // Manual Filter Strength slider (custom intensity 0–100% for every look!)
        if (selectedClip.colorPreset != ColorPreset.NONE) {
            var strength by remember(selectedClip.id, selectedClip.filterIntensity) {
                mutableStateOf(selectedClip.filterIntensity)
            }
            CompactSlider(
                label = "Strength",
                value = strength,
                range = 0f..1f,
                valueText = "${(strength * 100).roundToInt()}%",
                colors = colors,
                typography = typography
            ) {
                strength = it
                viewModel.updateFilterIntensity(selectedClip.id, it)
            }
        }

        // Calm secondary row (Auto Color, Compare, Inline Fine Adjust toggle)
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
                label = if (showFineAdjust) "Hide Fine" else "Custom",
                icon = Icons.Outlined.Tune,
                colors = colors,
                typography = typography,
                highlighted = showFineAdjust
            ) {
                haptic(AurisHaptics.TICK)
                showFineAdjust = !showFineAdjust
            }
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = {
                    haptic(AurisHaptics.TICK)
                    viewModel.resetColorGrade(selectedClip.id)
                },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.Outlined.RestartAlt, "Reset Grade", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            }
        }

        // Secondary 12 sliders tucked cleanly until Fine Adjust is opened
        AnimatedVisibility(
            visible = showFineAdjust,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactSlider("Brightness", grade.brightness, -1f..1f, null, colors, typography) {
                    grade = grade.copy(brightness = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Contrast", grade.contrast, -1f..1f, null, colors, typography) {
                    grade = grade.copy(contrast = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Saturation", grade.saturation, -1f..1f, null, colors, typography) {
                    grade = grade.copy(saturation = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Exposure", grade.exposure, -1f..1f, null, colors, typography) {
                    grade = grade.copy(exposure = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Temp", grade.temperature, -1f..1f, null, colors, typography) {
                    grade = grade.copy(temperature = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Tint", grade.tint, -1f..1f, null, colors, typography) {
                    grade = grade.copy(tint = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Highlights", grade.highlights, -1f..1f, null, colors, typography) {
                    grade = grade.copy(highlights = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Shadows", grade.shadows, -1f..1f, null, colors, typography) {
                    grade = grade.copy(shadows = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Sharpen", grade.sharpen, 0f..1f, null, colors, typography) {
                    grade = grade.copy(sharpen = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Fade", grade.fade, 0f..1f, null, colors, typography) {
                    grade = grade.copy(fade = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Vignette", grade.vignette, 0f..1f, null, colors, typography) {
                    grade = grade.copy(vignette = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                CompactSlider("Grain", grade.grain, 0f..1f, null, colors, typography) {
                    grade = grade.copy(grain = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
            }
        }
    }
}

// ── 4. Text Panel ──────────────────────────────────────────────────────────────
@Composable
private fun TextPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    val haptic = rememberAurisHaptics()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallActionPill("Add Title", Icons.Outlined.Title, colors, typography, highlighted = true) {
                haptic(AurisHaptics.CLICK)
                viewModel.addTextClip(TextClipData(text = "Title Text", fontSize = 30f), isSubtitle = false)
            }
            SmallActionPill("Add Subtitle", Icons.Outlined.ClosedCaption, colors, typography) {
                haptic(AurisHaptics.CLICK)
                viewModel.addTextClip(TextClipData(text = "Subtitle line", fontSize = 18f), isSubtitle = true)
            }
        }

        val td = selectedClip?.textData
        if (selectedClip != null && td != null) {
            var editText by remember(selectedClip.id, td.text) { mutableStateOf(td.text) }
            var tr by remember(selectedClip.id, selectedClip.transform) { mutableStateOf(selectedClip.transform) }
            var customHue by remember(selectedClip.id) { mutableStateOf(260f) }
            val currentBgAlpha = (((td.backgroundColor ushr 24) and 0xFFL).toFloat() / 255f).coerceIn(0f, 1f)
            var bgAlpha by remember(selectedClip.id, td.backgroundColor) { mutableStateOf(currentBgAlpha) }

            Text("Drag, pinch & twist text directly on preview", style = typography.caption, color = colors.teal)

            OutlinedTextField(
                value = editText,
                onValueChange = {
                    editText = it
                    viewModel.updateTextClip(selectedClip.id, td.copy(text = it))
                },
                label = { Text("Text Content", style = typography.caption) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            CompactSlider("Size", td.fontSize, 12f..84f, "${td.fontSize.roundToInt()}pt", colors, typography) {
                viewModel.updateTextClip(selectedClip.id, td.copy(fontSize = it))
            }
            CompactSlider("Spacing", td.letterSpacing, -2f..12f, String.format("%.1f", td.letterSpacing), colors, typography) {
                viewModel.updateTextClip(selectedClip.id, td.copy(letterSpacing = it))
            }
            CompactSlider("Bg Alpha", bgAlpha, 0f..1f, "${(bgAlpha * 100).roundToInt()}%", colors, typography) {
                bgAlpha = it
                val alphaByte = (it * 255f).roundToInt().coerceIn(0, 255).toLong()
                val baseRgb = if (td.backgroundColor and 0x00FFFFFFL == 0L) 0x000000L else td.backgroundColor and 0x00FFFFFFL
                viewModel.updateTextClip(selectedClip.id, td.copy(backgroundColor = (alphaByte shl 24) or baseRgb))
            }
            CompactSlider("Pos X", tr.positionX, -1f..1f, "${(tr.positionX * 100).roundToInt()}%", colors, typography) {
                tr = tr.copy(positionX = it); viewModel.updateTransform(selectedClip.id, tr)
            }
            CompactSlider("Pos Y", tr.positionY, -1f..1f, "${(tr.positionY * 100).roundToInt()}%", colors, typography) {
                tr = tr.copy(positionY = it); viewModel.updateTransform(selectedClip.id, tr)
            }
            CompactSlider("Rotate", tr.rotation, -180f..180f, "${tr.rotation.roundToInt()}°", colors, typography) {
                tr = tr.copy(rotation = it); viewModel.updateTransform(selectedClip.id, tr)
            }

            // Alignment selector
            SlidingSegmentedControl(
                items = TextAlignment.entries,
                selectedItem = td.alignment,
                labelOf = { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } },
                onSelect = { viewModel.updateTextClip(selectedClip.id, td.copy(alignment = it)) },
                modifier = Modifier.fillMaxWidth()
            )

            // Quick color swatches + Custom Hue slider
            val palette = listOf(0xFFFFFFFFL, 0xFFFFB930L, 0xFF7C5CFFL, 0xFF2FD4C4L, 0xFFFF3D7FL, 0xFF111111L)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Color", style = typography.labelSmall, color = colors.textSecondary)
                palette.forEach { hex ->
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                if (td.color == hex) 2.dp else 1.dp,
                                if (td.color == hex) colors.accent else colors.border,
                                CircleShape
                            )
                            .clickable {
                                haptic(AurisHaptics.TICK)
                                viewModel.updateTextClip(selectedClip.id, td.copy(color = hex))
                            }
                    )
                }
            }
            CompactSlider("Custom Hue", customHue, 0f..360f, "${customHue.roundToInt()}°", colors, typography) { hue ->
                customHue = hue
                val argb = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.85f, 1f))
                viewModel.updateTextClip(selectedClip.id, td.copy(color = argb.toLong() and 0xFFFFFFFFL))
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(TextAnimation.entries) { anim ->
                    FilterChip(
                        selected = td.animation == anim,
                        onClick = {
                            haptic(AurisHaptics.TICK)
                            viewModel.updateTextClip(selectedClip.id, td.copy(animation = anim))
                        },
                        label = { Text(anim.label, style = typography.labelSmall) }
                    )
                }
            }
        }
    }
}

// ── 5. Audio Panel (Volume + Beat Sync + Music/VO/SFX) ─────────────────────────
@Composable
private fun AudioPanel(
    selectedClip: Clip?,
    isRecordingVoiceover: Boolean,
    onPickAudio: () -> Unit,
    onToggleVoiceoverRecord: () -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    val haptic = rememberAurisHaptics()
    var selectedBpm by remember { mutableStateOf(120) }
    var showExtras by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Volume & Pitch sliders prominently first when a clip is selected
        if (selectedClip != null) {
            var vol by remember(selectedClip.id, selectedClip.volume) { mutableStateOf(selectedClip.volume) }
            var pitch by remember(selectedClip.id, selectedClip.pitchSemitones) { mutableStateOf(selectedClip.pitchSemitones) }
            CompactSlider(
                label = "Volume",
                value = vol,
                range = 0f..2f,
                valueText = "${(vol * 100).roundToInt()}%",
                colors = colors,
                typography = typography
            ) {
                vol = it
                viewModel.updateClipAudio(selectedClip.id, it, selectedClip.fadeInMs, selectedClip.fadeOutMs, selectedClip.isMuted)
            }
            CompactSlider(
                label = "Pitch",
                value = pitch,
                range = -12f..12f,
                valueText = "${if (pitch > 0f) "+" else ""}${pitch.roundToInt()} st",
                colors = colors,
                typography = typography
            ) {
                pitch = it
                viewModel.updateClipPitch(selectedClip.id, it)
            }
        }

        // Beat Sync card with presets + Custom BPM slider (60–200 BPM)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.teal.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Outlined.GraphicEq, null, tint = colors.teal, modifier = Modifier.size(16.dp))
                        Text("Beat Sync", style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary)
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf(90, 120, 140).forEach { bpm ->
                            val active = selectedBpm == bpm
                            Text(
                                text = "$bpm",
                                style = typography.mono.copy(fontSize = 10.sp),
                                color = if (active) Color.White else colors.textSecondary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (active) colors.teal else colors.surfaceHighest)
                                    .clickable {
                                        haptic(AurisHaptics.TICK)
                                        selectedBpm = bpm
                                    }
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.horizontalGradient(listOf(colors.accent, colors.teal)))
                        .clickable {
                            haptic(AurisHaptics.CLICK)
                            viewModel.syncBeatsForProject(selectedBpm)
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("audio_beat_sync_button")
                ) {
                    Text("Sync", style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                }
            }
            CompactSlider(
                label = "Custom BPM",
                value = selectedBpm.toFloat(),
                range = 60f..200f,
                valueText = "$selectedBpm",
                colors = colors,
                typography = typography
            ) {
                selectedBpm = it.roundToInt()
            }
        }

        // Primary audio actions
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SmallActionPill("Music", Icons.Outlined.LibraryMusic, colors, typography, onClick = onPickAudio)
            }
            item {
                SmallActionPill(
                    label = if (isRecordingVoiceover) "Stop Rec" else "Voiceover",
                    icon = if (isRecordingVoiceover) Icons.Outlined.Stop else Icons.Outlined.Mic,
                    colors = colors,
                    typography = typography,
                    highlighted = isRecordingVoiceover,
                    onClick = onToggleVoiceoverRecord
                )
            }
            if (selectedClip?.type == ClipType.VIDEO) {
                item {
                    SmallActionPill("Extract", Icons.Outlined.AudioFile, colors, typography) {
                        haptic(AurisHaptics.CLICK)
                        viewModel.extractAudioFromSelectedClip()
                    }
                }
            }
            item {
                SmallActionPill(
                    label = if (showExtras) "Less" else "Fades & SFX",
                    icon = Icons.Outlined.Tune,
                    colors = colors,
                    typography = typography,
                    highlighted = showExtras
                ) {
                    haptic(AurisHaptics.TICK)
                    showExtras = !showExtras
                }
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
                    CompactSlider("Fade In", fadeIn, 0f..3000f, "${fadeIn.roundToInt()}ms", colors, typography) {
                        fadeIn = it
                        viewModel.updateClipAudio(selectedClip.id, selectedClip.volume, it.toLong(), fadeOut.toLong(), selectedClip.isMuted)
                    }
                    CompactSlider("Fade Out", fadeOut, 0f..3000f, "${fadeOut.roundToInt()}ms", colors, typography) {
                        fadeOut = it
                        viewModel.updateClipAudio(selectedClip.id, selectedClip.volume, fadeIn.toLong(), it.toLong(), selectedClip.isMuted)
                    }
                }
                Text("Built-in SFX", style = typography.labelMedium, color = colors.textSecondary)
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

// ── 6. Captions Panel (Auto Captions + Word-by-Word Highlight + SRT) ───────────
@Composable
private fun CaptionsPanel(
    selectedClip: Clip?,
    onPickSrtFile: () -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    val haptic = rememberAurisHaptics()
    val clipboard = LocalClipboardManager.current
    var scriptInput by remember { mutableStateOf("") }
    var exportedNotice by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Auto Captions card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Auto Captions", style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary)
                Text("Timed cues with word-by-word highlight", style = typography.caption, color = colors.textTertiary)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.horizontalGradient(listOf(colors.accent, colors.teal)))
                    .clickable {
                        haptic(AurisHaptics.CLICK)
                        viewModel.generateAutoCaptions(scriptInput)
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("auto_captions_generate_button")
            ) {
                Text("Generate", style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
            }
        }

        // Optional script input
        OutlinedTextField(
            value = scriptInput,
            onValueChange = { scriptInput = it },
            placeholder = { Text("Optional: paste lines (one cue per line)", style = typography.caption) },
            maxLines = 2,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        // Word-by-word toggle & manual size/position customization for selected caption clip
        val td = selectedClip?.textData
        if (selectedClip != null && td != null) {
            var tr by remember(selectedClip.id, selectedClip.transform) { mutableStateOf(selectedClip.transform) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Word-by-Word Highlight", style = typography.titleSmall, color = colors.textPrimary)
                    Text("Highlights active word on preview", style = typography.caption, color = colors.textTertiary)
                }
                AurisBouncySwitch(
                    checked = td.wordHighlightEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.toggleCaptionWordHighlight(selectedClip.id, enabled)
                    }
                )
            }
            CompactSlider("Size", td.fontSize, 12f..48f, "${td.fontSize.roundToInt()}pt", colors, typography) {
                viewModel.updateTextClip(selectedClip.id, td.copy(fontSize = it))
            }
            CompactSlider("Pos Y", tr.positionY, -1f..0.4f, "${(tr.positionY * 100).roundToInt()}%", colors, typography) {
                tr = tr.copy(positionY = it)
                viewModel.updateTransform(selectedClip.id, tr)
            }
        }

        // Manual & SRT tools
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SmallActionPill("Add Cue", Icons.Outlined.Subtitles, colors, typography) {
                    haptic(AurisHaptics.TICK)
                    viewModel.addTextClip(
                        TextClipData(text = "New caption line", fontSize = 20f, wordHighlightEnabled = true),
                        isSubtitle = true
                    )
                }
            }
            item {
                SmallActionPill("Import SRT/VTT", Icons.Outlined.FileUpload, colors, typography, onClick = onPickSrtFile)
            }
            item {
                SmallActionPill("Copy SRT", Icons.Outlined.ContentCopy, colors, typography) {
                    val srt = viewModel.exportSubtitlesSrt()
                    if (srt.isNotBlank()) {
                        clipboard.setText(AnnotatedString(srt))
                        exportedNotice = "Copied SRT subtitles to clipboard"
                    } else {
                        exportedNotice = "No subtitle clips to export"
                    }
                }
            }
        }

        exportedNotice?.let {
            Text(it, style = typography.caption, color = colors.teal)
        }
    }
}

// ── Secondary Panels (Media, Effects, Transitions, Transform, Keyframes, Stickers, AI) ──
@Composable
private fun MediaPanel(
    onPickVideo: () -> Unit,
    onPickOverlayVideo: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickAudio: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Import Media to Timeline", style = typography.titleSmall, color = colors.textPrimary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SmallActionPill("Video (V1)", Icons.Outlined.Videocam, colors, typography, highlighted = true, onClick = onPickVideo) }
            item { SmallActionPill("Overlay (OV1)", Icons.Outlined.Layers, colors, typography, onClick = onPickOverlayVideo) }
            item { SmallActionPill("Photo", Icons.Outlined.Photo, colors, typography, onClick = onPickPhoto) }
            item { SmallActionPill("Audio", Icons.Outlined.AudioFile, colors, typography, onClick = onPickAudio) }
        }
    }
}

@Composable
private fun EffectsPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a clip to apply visual effects", colors, typography)
        return
    }
    val haptic = rememberAurisHaptics()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(EffectType.entries) { effect ->
                val activeItem = selectedClip.effects.find { it.effectType == effect }
                val isActive = activeItem != null
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isActive) colors.accentContainer else colors.surface)
                        .border(1.dp, if (isActive) colors.accent else colors.borderSubtle, RoundedCornerShape(12.dp))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            viewModel.toggleOrAddEffect(selectedClip.id, effect)
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        effect.label,
                        style = typography.labelMedium,
                        color = if (isActive) colors.accentLight else colors.textSecondary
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
                colors = colors,
                typography = typography
            ) { newVal ->
                viewModel.updateEffectIntensity(selectedClip.id, effectItem.id, newVal)
            }
        }
    }
}

@Composable
private fun TransitionsPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a clip to set its outgoing transition", colors, typography)
        return
    }
    val currentTransition = selectedClip.transition
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = currentTransition == null,
                    onClick = { viewModel.setClipTransition(selectedClip.id, null) },
                    label = { Text("None", style = typography.labelSmall) }
                )
            }
            items(TransitionType.entries) { type ->
                val active = currentTransition?.type == type
                FilterChip(
                    selected = active,
                    onClick = {
                        viewModel.setClipTransition(
                            selectedClip.id,
                            TransitionItem(type = type, durationMs = currentTransition?.durationMs ?: 500L)
                        )
                    },
                    label = { Text(type.label, style = typography.labelSmall) }
                )
            }
        }

        if (currentTransition != null) {
            CompactSlider(
                label = "Duration",
                value = currentTransition.durationMs.toFloat(),
                range = 150f..2000f,
                valueText = "${currentTransition.durationMs}ms",
                colors = colors,
                typography = typography
            ) { newDur ->
                viewModel.setClipTransition(
                    selectedClip.id,
                    currentTransition.copy(durationMs = newDur.toLong())
                )
            }
        }
    }
}

@Composable
private fun TransformPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a clip to transform or blend", colors, typography)
        return
    }

    var tr by remember(selectedClip.id, selectedClip.transform) { mutableStateOf(selectedClip.transform) }
    var opacity by remember(selectedClip.id, selectedClip.opacity) { mutableStateOf(selectedClip.opacity) }
    var lockScaleRatio by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Drag, pinch & twist clip directly on preview", style = typography.caption, color = colors.teal)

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
                    label = if (lockScaleRatio) "Linked" else "Free Scale",
                    icon = if (lockScaleRatio) Icons.Outlined.Link else Icons.Outlined.LinkOff,
                    colors = colors,
                    typography = typography,
                    highlighted = !lockScaleRatio
                ) {
                    lockScaleRatio = !lockScaleRatio
                }
            }
            item {
                SmallActionPill("Reset", Icons.Outlined.RestartAlt, colors, typography) {
                    viewModel.updateTransform(selectedClip.id, Transform())
                    viewModel.updateClipOpacity(selectedClip.id, 1f)
                }
            }
        }

        if (lockScaleRatio) {
            CompactSlider("Scale", tr.scaleX, 0.2f..4f, "${(tr.scaleX * 100).roundToInt()}%", colors, typography) {
                tr = tr.copy(scaleX = it, scaleY = it); viewModel.updateTransform(selectedClip.id, tr)
            }
        } else {
            CompactSlider("Scale X", tr.scaleX, 0.2f..4f, "${(tr.scaleX * 100).roundToInt()}%", colors, typography) {
                tr = tr.copy(scaleX = it); viewModel.updateTransform(selectedClip.id, tr)
            }
            CompactSlider("Scale Y", tr.scaleY, 0.2f..4f, "${(tr.scaleY * 100).roundToInt()}%", colors, typography) {
                tr = tr.copy(scaleY = it); viewModel.updateTransform(selectedClip.id, tr)
            }
        }
        CompactSlider("Pos X", tr.positionX, -1.5f..1.5f, "${(tr.positionX * 100).roundToInt()}%", colors, typography) {
            tr = tr.copy(positionX = it); viewModel.updateTransform(selectedClip.id, tr)
        }
        CompactSlider("Pos Y", tr.positionY, -1.5f..1.5f, "${(tr.positionY * 100).roundToInt()}%", colors, typography) {
            tr = tr.copy(positionY = it); viewModel.updateTransform(selectedClip.id, tr)
        }
        CompactSlider("Rotate", tr.rotation, -180f..180f, "${tr.rotation.roundToInt()}°", colors, typography) {
            tr = tr.copy(rotation = it); viewModel.updateTransform(selectedClip.id, tr)
        }
        CompactSlider("Opacity", opacity, 0f..1f, "${(opacity * 100).roundToInt()}%", colors, typography) {
            opacity = it; viewModel.updateClipOpacity(selectedClip.id, it)
        }

        Text("Blend Mode", style = typography.caption, color = colors.textSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(BlendMode.entries) { mode ->
                FilterChip(
                    selected = selectedClip.blendMode == mode,
                    onClick = { viewModel.updateClipBlendMode(selectedClip.id, mode) },
                    label = { Text(mode.label, style = typography.caption) }
                )
            }
        }
    }
}

@Composable
private fun KeyframesPanel(
    selectedClip: Clip?,
    hasCopiedKeyframes: Boolean,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a clip to animate keyframes", colors, typography)
        return
    }

    var prop by remember { mutableStateOf(KeyframeProperty.SCALE_X) }
    var value by remember(prop) { mutableStateOf(prop.defaultVal) }
    var easing by remember { mutableStateOf(EasingType.EASE_IN_OUT) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(KeyframeProperty.entries) { item ->
                FilterChip(
                    selected = prop == item,
                    onClick = { prop = item; value = item.defaultVal },
                    label = { Text(item.label, style = typography.caption) }
                )
            }
        }

        CompactSlider(prop.label, value, prop.min..prop.max, null, colors, typography) { value = it }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(EasingType.entries) { e ->
                FilterChip(
                    selected = easing == e,
                    onClick = { easing = e },
                    label = { Text(e.label, style = typography.caption) }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallActionPill("Set Keyframe", Icons.Outlined.Diamond, colors, typography, highlighted = true) {
                viewModel.addOrUpdateKeyframe(selectedClip.id, prop, value, easing)
            }
            SmallActionPill("Copy", Icons.Outlined.ContentCopy, colors, typography) {
                viewModel.copyKeyframes(selectedClip.id)
            }
            if (hasCopiedKeyframes) {
                SmallActionPill("Paste", Icons.Outlined.ContentPaste, colors, typography) {
                    viewModel.pasteKeyframes(selectedClip.id)
                }
            }
        }

        if (selectedClip.keyframes.isNotEmpty()) {
            Text("Keyframes (${selectedClip.keyframes.size})", style = typography.caption, color = colors.textSecondary)
            selectedClip.keyframes.forEach { kf ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "${kf.property.label} = ${String.format("%.2f", kf.value)} @ ${kf.timeMs / 1000f}s (${kf.easing.label})",
                        style = typography.caption,
                        color = colors.textPrimary
                    )
                    IconButton(
                        onClick = { viewModel.removeKeyframe(selectedClip.id, kf.id) },
                        modifier = Modifier.size(22.dp)
                    ) {
                        Icon(Icons.Outlined.Delete, "Remove Keyframe", tint = colors.error, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StickersPanel(
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    val badges = listOf("★", "🔥", "⚡", "▶", "SUBSCRIBE", "NEW", "4K", "100%")
    Column(
        modifier = Modifier.fillMaxSize().padding(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Tap to insert badge overlay at playhead", style = typography.labelMedium, color = colors.textSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(badges) { badge ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                        .clickable {
                            viewModel.addTextClip(
                                TextClipData(
                                    text = badge,
                                    fontSize = 36f,
                                    backgroundColor = 0x887C5CFF
                                ),
                                isSubtitle = false
                            )
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(badge, style = typography.titleSmall, color = colors.textPrimary)
                }
            }
        }
    }
}

@Composable
private fun AIStudioPanel(
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("On-Device Studio Automations", style = typography.labelMedium, color = colors.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallActionPill("Auto Captions", Icons.Outlined.ClosedCaption, colors, typography, highlighted = true) {
                viewModel.generateAutoCaptions()
            }
            SmallActionPill("Beat Sync", Icons.Outlined.GraphicEq, colors, typography, highlighted = true) {
                viewModel.syncBeatsForProject(120)
            }
        }
        Text(
            "Additional generative tools are planned for future releases.",
            style = typography.caption,
            color = colors.textTertiary
        )
    }
}

// ── Shared Helpers ─────────────────────────────────────────────────────────────
@Composable
private fun CompactSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String? = null,
    colors: AURISColorScheme,
    typography: AURISTypography,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = typography.labelSmall,
            color = colors.textSecondary,
            modifier = Modifier.width(82.dp)
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.weight(1f).height(28.dp),
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.border
            )
        )
        Text(
            text = valueText ?: String.format("%.2f", value),
            style = typography.mono.copy(fontSize = 10.sp),
            color = colors.textTertiary,
            modifier = Modifier.width(54.dp)
        )
    }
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
    OutlinedButton(
        onClick = onClick,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (highlighted) colors.accentContainer else colors.surface,
            contentColor = if (highlighted) colors.accentLight else colors.textPrimary
        ),
        border = BorderStroke(1.dp, if (highlighted) colors.accent.copy(alpha = 0.7f) else colors.borderSubtle),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp),
        modifier = Modifier.height(34.dp)
    ) {
        Icon(icon, null, modifier = Modifier.size(15.dp), tint = if (highlighted) colors.accentLight else colors.accent)
        Spacer(Modifier.width(5.dp))
        Text(label, style = typography.labelSmall)
    }
}

@Composable
private fun EmptySelectionMessage(message: String, colors: AURISColorScheme, typography: AURISTypography) {
    Box(modifier = Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.Center) {
        Text(message, style = typography.bodySmall, color = colors.textTertiary)
    }
}
