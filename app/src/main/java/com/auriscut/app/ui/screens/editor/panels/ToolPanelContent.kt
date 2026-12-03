package com.auriscut.app.ui.screens.editor.panels

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.auriscut.app.data.model.*
import com.auriscut.app.data.repository.CustomFontRepository
import com.auriscut.app.data.repository.ImportedFont
import com.auriscut.app.engine.GeminiAiEngine
import com.auriscut.app.engine.SpeedCurveEngine
import com.auriscut.app.ui.components.*
import com.auriscut.app.ui.screens.editor.EditorSheet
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
    ToolPanel.AI_STUDIO   -> "AI Studio"
    ToolPanel.MOTION_BLUR -> "Motion Blur"
    ToolPanel.CHROMA_KEY  -> "Chroma Key"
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
        ToolPanel.CHROMA_KEY  -> ChromaKeyPanel(selectedClip, onPeekChange, viewModel, colors, typography)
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
            if (selectedClip.type == ClipType.VIDEO || selectedClip.type == ClipType.AUDIO) {
                StudioActionButton(
                    text = "Auto-cut silences",
                    icon = Icons.Outlined.GraphicEq,
                    variant = StudioButtonVariant.SECONDARY,
                    onClick = { viewModel.autoCutSilencesForSelectedClip() },
                    modifier = Modifier.weight(1f).testTag("trim_autocut_silences_button")
                )
            }
        }

        StudioActionButton(
            text = "Remove clip",
            icon = Icons.Outlined.DeleteOutline,
            variant = StudioButtonVariant.DANGER,
            onClick = { viewModel.deleteSelectedClip(ripple = false) },
            modifier = Modifier.fillMaxWidth().testTag("trim_remove_clip_button")
        )
    }
}

// ── 2. Speed Panel (Standard + Interactive Velocity Speed Curve Editor) ───────
private enum class SpeedEditorMode(val label: String) {
    STANDARD("Standard"),
    CURVE("Velocity Curve")
}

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

    val haptic = rememberAurisHaptics()
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val accentSoft = if (colors.isLight) colors.accentContainer else StudioTokens.AccentSoft
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted

    var mode by remember(selectedClip.id) {
        mutableStateOf(if (selectedClip.hasSpeedCurve) SpeedEditorMode.CURVE else SpeedEditorMode.STANDARD)
    }

    val presets = listOf(0.25f, 0.5f, 1.0f, 1.5f, 2.0f, 4.0f)
    var speedVal by remember(selectedClip.id, selectedClip.speed) {
        mutableStateOf(selectedClip.speed.coerceIn(0.25f, 4.0f))
    }
    val nearestPreset = presets.minByOrNull { abs(it - speedVal) } ?: 1.0f

    var curvePoints by remember(selectedClip.id, selectedClip.speedCurve) {
        mutableStateOf(
            if (selectedClip.speedCurve.size >= 2) {
                SpeedCurveEngine.normalizedPoints(selectedClip.speedCurve)
            } else {
                SpeedCurveEngine.presets.first().points
            }
        )
    }
    var activePresetName by remember(selectedClip.id, selectedClip.speedCurvePreset) {
        mutableStateOf(selectedClip.speedCurvePreset)
    }
    var selectedPointIdx by remember(selectedClip.id) { mutableStateOf(1) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SlidingSegmentedControl(
            items = SpeedEditorMode.entries,
            selectedItem = mode,
            labelOf = { it.label },
            onSelect = { mode = it },
            modifier = Modifier.fillMaxWidth().testTag("speed_mode_switcher")
        )

        if (mode == SpeedEditorMode.STANDARD) {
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
        } else {
            val avgSpeed = remember(curvePoints) { SpeedCurveEngine.computeAverageSpeed(curvePoints) }
            val safeSelIdx = selectedPointIdx.coerceIn(0, curvePoints.lastIndex.coerceAtLeast(0))
            val selPt = curvePoints.getOrNull(safeSelIdx)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Velocity Graph ($activePresetName)",
                        style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = textCol
                    )
                    Text(
                        text = if (selPt != null) {
                            String.format("Point #%d: %.0f%% · %.2fx  |  Avg: %.2fx", safeSelIdx + 1, selPt.position * 100f, selPt.speed, avgSpeed)
                        } else {
                            String.format("Avg speed: %.2fx", avgSpeed)
                        },
                        style = typography.mono.copy(fontSize = 10.sp),
                        color = accent
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallActionPill("+ Point", Icons.Outlined.Add, colors, typography) {
                        haptic(AurisHaptics.TICK)
                        if (curvePoints.size < 8) {
                            val idxA = safeSelIdx.coerceIn(0, (curvePoints.lastIndex - 1).coerceAtLeast(0))
                            val a = curvePoints[idxA]
                            val b = curvePoints[(idxA + 1).coerceAtMost(curvePoints.lastIndex)]
                            val midPos = ((a.position + b.position) * 0.5f).coerceIn(0.05f, 0.95f)
                            val midSpd = SpeedCurveEngine.evaluateSpeedAt(midPos, curvePoints)
                            val updated = SpeedCurveEngine.normalizedPoints(curvePoints + SpeedCurvePoint(midPos, midSpd))
                            curvePoints = updated
                            activePresetName = "Custom"
                            selectedPointIdx = updated.indexOfFirst { abs(it.position - midPos) < 0.01f }.coerceAtLeast(0)
                            viewModel.updateClipSpeedCurve(selectedClip.id, updated, "Custom")
                        }
                    }
                    if (curvePoints.size > 2 && safeSelIdx in 1 until curvePoints.lastIndex) {
                        SmallActionPill("Del", Icons.Outlined.DeleteOutline, colors, typography) {
                            haptic(AurisHaptics.TICK)
                            val updated = curvePoints.toMutableList().apply { removeAt(safeSelIdx) }
                            curvePoints = SpeedCurveEngine.normalizedPoints(updated)
                            selectedPointIdx = (safeSelIdx - 1).coerceAtLeast(0)
                            activePresetName = "Custom"
                            viewModel.updateClipSpeedCurve(selectedClip.id, curvePoints, "Custom")
                        }
                    }
                    SmallActionPill("Reset", Icons.Outlined.RestartAlt, colors, typography) {
                        haptic(AurisHaptics.TICK)
                        curvePoints = SpeedCurveEngine.presets.first().points
                        activePresetName = "Normal"
                        viewModel.clearClipSpeedCurve(selectedClip.id)
                    }
                }
            }

            // Interactive Velocity Curve Canvas (Drag points up/down for 0.2x..4.0x, left/right for timing)
            val latestPoints by rememberUpdatedState(curvePoints)
            var draggingIdx by remember { mutableStateOf(-1) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(StudioTokens.CardRadius))
                    .background(raised)
                    .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
                    .testTag("velocity_curve_canvas")
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .pointerInput(selectedClip.id) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val w = size.width.coerceAtLeast(1).toFloat()
                                    val h = size.height.coerceAtLeast(1).toFloat()
                                    val pts = latestPoints
                                    var closest = -1
                                    var bestDist = Float.MAX_VALUE
                                    pts.forEachIndexed { idx, pt ->
                                        val px = pt.position * w
                                        val py = speedToCanvasY(pt.speed, h)
                                        val d = kotlin.math.hypot(start.x - px, start.y - py)
                                        if (d < bestDist && d < 64f) {
                                            bestDist = d
                                            closest = idx
                                        }
                                    }
                                    draggingIdx = closest
                                    if (closest >= 0) selectedPointIdx = closest
                                },
                                onDragEnd = { draggingIdx = -1 },
                                onDragCancel = { draggingIdx = -1 },
                                onDrag = { change, _ ->
                                    val idx = draggingIdx
                                    if (idx < 0) return@detectDragGestures
                                    change.consume()
                                    val w = size.width.coerceAtLeast(1).toFloat()
                                    val h = size.height.coerceAtLeast(1).toFloat()
                                    val pts = latestPoints.toMutableList()
                                    if (idx !in pts.indices) return@detectDragGestures

                                    val newSpeed = canvasYToSpeed(change.position.y, h)
                                    val newPos = when (idx) {
                                        0 -> 0f
                                        pts.lastIndex -> 1f
                                        else -> {
                                            val minX = pts[idx - 1].position + 0.05f
                                            val maxX = pts[idx + 1].position - 0.05f
                                            (change.position.x / w).coerceIn(minX, maxX)
                                        }
                                    }
                                    pts[idx] = SpeedCurvePoint(newPos, newSpeed)
                                    val norm = SpeedCurveEngine.normalizedPoints(pts)
                                    curvePoints = norm
                                    activePresetName = "Custom"
                                    viewModel.updateClipSpeedCurve(selectedClip.id, norm, "Custom")
                                }
                            )
                        }
                ) {
                    val w = size.width
                    val h = size.height
                    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

                    // Horizontal speed guide lines (4x, 2x, 1x, 0.5x)
                    listOf(4.0f, 2.0f, 1.0f, 0.5f).forEach { spd ->
                        val y = speedToCanvasY(spd, h)
                        val isBase = abs(spd - 1.0f) < 0.01f
                        drawLine(
                            color = if (isBase) accent.copy(alpha = 0.45f) else line.copy(alpha = 0.6f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = if (isBase) 1.5.dp.toPx() else 1.dp.toPx(),
                            pathEffect = if (isBase) dash else null
                        )
                    }

                    // Sample smooth velocity curve path
                    val samples = 60
                    val strokePath = Path()
                    val fillPath = Path()
                    for (i in 0..samples) {
                        val t = i.toFloat() / samples.toFloat()
                        val spd = SpeedCurveEngine.evaluateSpeedAt(t, curvePoints)
                        val x = t * w
                        val y = speedToCanvasY(spd, h)
                        if (i == 0) {
                            strokePath.moveTo(x, y)
                            fillPath.moveTo(x, h)
                            fillPath.lineTo(x, y)
                        } else {
                            strokePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo(w, h)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0.02f))
                        )
                    )
                    drawPath(
                        path = strokePath,
                        color = accent,
                        style = Stroke(width = 2.6.dp.toPx())
                    )

                    // Control points
                    curvePoints.forEachIndexed { idx, pt ->
                        val cx = pt.position * w
                        val cy = speedToCanvasY(pt.speed, h)
                        val isSel = idx == safeSelIdx
                        if (isSel) {
                            drawCircle(
                                color = accent.copy(alpha = 0.28f),
                                radius = 12.dp.toPx(),
                                center = Offset(cx, cy)
                            )
                        }
                        drawCircle(
                            color = if (isSel) Color.White else accent,
                            radius = if (isSel) 6.5.dp.toPx() else 5.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                        drawCircle(
                            color = accent,
                            radius = if (isSel) 6.5.dp.toPx() else 5.dp.toPx(),
                            center = Offset(cx, cy),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }

                // Speed scale labels on left edge
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .padding(start = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("4.0x", style = typography.mono.copy(fontSize = 8.sp), color = muted)
                    Text("1.0x", style = typography.mono.copy(fontSize = 8.sp), color = accent)
                    Text("0.2x", style = typography.mono.copy(fontSize = 8.sp), color = muted)
                }
            }

            // Velocity Presets
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().testTag("velocity_presets_row")
            ) {
                items(SpeedCurveEngine.presets, key = { it.name }) { preset ->
                    val isSelected = activePresetName.equals(preset.name, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
                            .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                            .background(if (isSelected) accentSoft else raised)
                            .border(1.dp, if (isSelected) accent else line, RoundedCornerShape(StudioTokens.ChipRadius))
                            .clickable {
                                haptic(AurisHaptics.TICK)
                                activePresetName = preset.name
                                curvePoints = preset.points
                                selectedPointIdx = (preset.points.size / 2).coerceIn(0, preset.points.lastIndex)
                                if (preset.name == "Normal") {
                                    viewModel.clearClipSpeedCurve(selectedClip.id)
                                } else {
                                    viewModel.updateClipSpeedCurve(selectedClip.id, preset.points, preset.name)
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = preset.name,
                            style = typography.labelMedium.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium),
                            color = if (isSelected) accent else textCol
                        )
                    }
                }
            }
        }
    }
}

private fun speedToCanvasY(speed: Float, height: Float): Float {
    val norm = ((speed - SpeedCurveEngine.MIN_SPEED) / (SpeedCurveEngine.MAX_SPEED - SpeedCurveEngine.MIN_SPEED))
        .coerceIn(0f, 1f)
    return height * (1f - norm)
}

private fun canvasYToSpeed(y: Float, height: Float): Float {
    val norm = (1f - (y / height.coerceAtLeast(1f))).coerceIn(0f, 1f)
    return (SpeedCurveEngine.MIN_SPEED + norm * (SpeedCurveEngine.MAX_SPEED - SpeedCurveEngine.MIN_SPEED))
        .coerceIn(SpeedCurveEngine.MIN_SPEED, SpeedCurveEngine.MAX_SPEED)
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
                label = if (isComparing) "Before" else "Compare",
                icon = Icons.Outlined.Compare,
                colors = colors,
                typography = typography,
                highlighted = isComparing
            ) {
                haptic(AurisHaptics.TICK)
                viewModel.setComparingOriginal(!isComparing)
            }
            SmallActionPill(
                label = "Split B/A",
                icon = Icons.Outlined.VerticalSplit,
                colors = colors,
                typography = typography
            ) {
                haptic(AurisHaptics.TICK)
                viewModel.toggleMotionBlurBeforeAfter()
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

private enum class TextStudioFeatureTab(
    val label: String,
    val khmerHint: String,
    val icon: ImageVector
) {
    FONTS_500("500+ Fonts", "ឃ្លាំងពុម្ពអក្សរ", Icons.Outlined.FontDownload),
    PREVIEW_STUDIO("Preview Studio", "សាកពុម្ពអក្សរ", Icons.Outlined.AutoAwesome),
    STYLE_FILL("Style & Fill", "ពណ៌ & ទំហំ", Icons.Outlined.FormatColorFill),
    EFFECTS_3D("3D · Glow", "3D · ភ្លឺ · កោង", Icons.Outlined.ViewInAr),
    VOICE_ANIM("Animation", "ចលនាអក្សរ", Icons.Outlined.Animation),
    PRO_PRESETS("Presets", "ម៉ូតស្រាប់", Icons.Outlined.AutoFixHigh)
}

private data class ProTextStyleQuickPreset(
    val id: String,
    val label: String,
    val badge: String,
    val apply: (TextClipData) -> TextClipData
)

// ── 4. Pro Text & 500+ Font Preview Studio Panel (Clean Dedicated Feature Buttons) ──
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
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val accentSoft = if (colors.isLight) colors.accentContainer else StudioTokens.AccentSoft
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted

    val importedFonts by CustomFontRepository.importedFonts.collectAsState()
    val favoriteIds by VideoFontCatalog.favoriteFontIds.collectAsState()
    val recentIds by VideoFontCatalog.recentFontIds.collectAsState()

    var activeFeatureTab by remember { mutableStateOf(TextStudioFeatureTab.FONTS_500) }
    var selectedCategory by remember { mutableStateOf(FontStyleCategory.ALL) }
    var sortMode by remember { mutableStateOf(FontSortMode.POPULAR) }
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
                    val khmerNote = if (imported.supportsKhmer) " · Khmer Unicode ✓" else ""
                    fontImportStatus = "Imported ${imported.extension}: ${imported.displayName}$khmerNote"
                    selectedCategory = FontStyleCategory.IMPORTED
                    activeFeatureTab = TextStudioFeatureTab.FONTS_500
                    val clip = latestSelectedClip
                    val td = clip?.textData
                    if (clip != null && td != null) {
                        viewModel.updateTextClip(clip.id, VideoFontCatalog.applyImportedFontTo(td, imported))
                    } else {
                        viewModel.addTextClip(
                            VideoFontCatalog.applyImportedFontTo(
                                TextClipData(text = if (imported.supportsKhmer) "សួស្តី Mey Astra" else "Mey Astra", fontSize = 34f),
                                imported
                            ),
                            isSubtitle = false
                        )
                    }
                }.onFailure { err ->
                    fontImportStatus = err.message ?: "Could not import font (.ttf/.otf/.woff)"
                }
            }
        }
    }

    val filteredPresets = remember(selectedCategory, fontQuery, sortMode, favoriteIds, recentIds) {
        val q = fontQuery.trim()
        val base = when (selectedCategory) {
            FontStyleCategory.ALL -> VideoFontCatalog.allStyles
            FontStyleCategory.FAVORITES -> VideoFontCatalog.allStyles.filter { it.id in favoriteIds }
            FontStyleCategory.RECENT -> recentIds.mapNotNull { id -> VideoFontCatalog.allStyles.firstOrNull { it.id == id } }
            FontStyleCategory.KHMER -> VideoFontCatalog.allStyles.filter { it.isKhmer }
            FontStyleCategory.ENGLISH -> VideoFontCatalog.allStyles.filter { !it.isKhmer }
            FontStyleCategory.IMPORTED -> emptyList()
            else -> VideoFontCatalog.allStyles.filter { it.category == selectedCategory }
        }
        val searched = if (q.isBlank()) base else base.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.familyLabel.contains(q, ignoreCase = true) ||
                it.category.label.contains(q, ignoreCase = true) ||
                (it.isKhmer && "khmer".contains(q, ignoreCase = true))
        }
        when (sortMode) {
            FontSortMode.POPULAR -> if (selectedCategory == FontStyleCategory.RECENT) searched else searched.sortedBy { it.popularityRank }
            FontSortMode.A_TO_Z -> searched.sortedBy { it.name.lowercase() }
            FontSortMode.NEWEST -> searched.sortedByDescending { it.releaseOrder }
        }
    }

    val filteredImported = remember(importedFonts, fontQuery, selectedCategory) {
        val q = fontQuery.trim()
        val langFiltered = if (selectedCategory == FontStyleCategory.KHMER) {
            importedFonts.filter { it.supportsKhmer }
        } else importedFonts
        if (q.isBlank()) langFiltered else langFiltered.filter { it.displayName.contains(q, ignoreCase = true) }
    }

    val td = selectedClip?.textData

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Quick Add Bar: Add Title, Add Khmer Title, Import Font
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SmallActionPill("+ Add Title", Icons.Outlined.Title, colors, typography, highlighted = true) {
                haptic(AurisHaptics.CLICK)
                viewModel.addTextClip(
                    TextClipData(text = "Mey Astra", fontFamily = "outfit", fontSize = 32f, animation = TextAnimation.WORD_SYNC),
                    isSubtitle = false
                )
            }
            SmallActionPill("+ Khmer 🇰🇭", Icons.Outlined.Translate, colors, typography) {
                haptic(AurisHaptics.CLICK)
                viewModel.addTextClip(
                    TextClipData(
                        text = "សួស្តីកម្ពុជា · អក្សររត់តាមវីដេអូ",
                        fontFamily = "noto_sans_khmer",
                        fontStyleId = "noto_sans_khmer_clean",
                        fontSize = 30f,
                        animation = TextAnimation.WORD_SYNC
                    ),
                    isSubtitle = false
                )
            }
            SmallActionPill("+ Import .TTF/.OTF/.WOFF", Icons.Outlined.UploadFile, colors, typography) {
                haptic(AurisHaptics.CLICK)
                fontPickerLauncher.launch(arrayOf("font/ttf", "font/otf", "font/woff", "application/x-font-ttf", "application/octet-stream", "*/*"))
            }
        }

        if (fontImportStatus != null) {
            Text(text = fontImportStatus!!, style = typography.caption, color = accent)
        }

        // ── Dedicated 6-Feature Button Bar (1 Button = 1 Focused Feature) ───────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .testTag("text_studio_feature_tabs"),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextStudioFeatureTab.entries.forEach { tab ->
                val isSelected = activeFeatureTab == tab
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) accent else raised)
                        .border(1.dp, if (isSelected) accent else line, RoundedCornerShape(12.dp))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            activeFeatureTab = tab
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("text_tab_${tab.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (isSelected) colors.onAccent else accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Column {
                        Text(
                            text = tab.label,
                            style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (isSelected) colors.onAccent else textCol
                        )
                        Text(
                            text = tab.khmerHint,
                            style = typography.caption.copy(fontSize = 9.sp),
                            color = if (isSelected) colors.onAccent.copy(alpha = 0.85f) else muted
                        )
                    }
                }
            }
        }

        // ── Focused Feature View (Shows ONLY the active Feature Button's content) ──
        when (activeFeatureTab) {
            TextStudioFeatureTab.FONTS_500 -> {
                // Search + Sort Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        StudioTextField(
                            value = fontQuery,
                            onValueChange = { fontQuery = it },
                            placeholder = "Search 500+ fonts (Khmer, Gaming, Serif…)",
                            modifier = Modifier.testTag("font_style_search_input")
                        )
                    }
                    FontSortMode.entries.forEach { mode ->
                        val isSortActive = sortMode == mode
                        Text(
                            text = mode.label,
                            style = typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = if (isSortActive) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isSortActive) accent else muted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSortActive) accentSoft else raised)
                                .border(1.dp, if (isSortActive) accent else line, RoundedCornerShape(8.dp))
                                .clickable {
                                    haptic(AurisHaptics.TICK)
                                    sortMode = mode
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                        )
                    }
                }

                // Category Filter Row
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(FontStyleCategory.entries) { category ->
                        val isSelected = selectedCategory == category
                        val count = VideoFontCatalog.getCategoryCount(category, importedFonts.size)
                        val chipLabel = when (category) {
                            FontStyleCategory.ALL -> "All (500)"
                            FontStyleCategory.FAVORITES -> "★ Favorites (${favoriteIds.size})"
                            FontStyleCategory.RECENT -> "Recent (${recentIds.size})"
                            FontStyleCategory.KHMER -> "Khmer 🇰🇭 ($count)"
                            FontStyleCategory.ENGLISH -> "English ($count)"
                            FontStyleCategory.IMPORTED -> "Imported (${importedFonts.size})"
                            else -> "${category.label} ($count)"
                        }
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                                .background(if (isSelected) accentSoft else raised)
                                .border(1.dp, if (isSelected) accent else line, RoundedCornerShape(StudioTokens.ChipRadius))
                                .clickable {
                                    haptic(AurisHaptics.TICK)
                                    selectedCategory = category
                                }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = chipLabel,
                                style = typography.labelMedium.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium),
                                color = if (isSelected) accent else textCol
                            )
                        }
                    }
                }

                // Font Styles Carousel
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().testTag("font_styles_carousel")
                ) {
                    if (selectedCategory == FontStyleCategory.IMPORTED || selectedCategory == FontStyleCategory.ALL || selectedCategory == FontStyleCategory.KHMER) {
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
                                                TextClipData(text = if (imported.supportsKhmer) "សួស្តីកម្ពុជា" else "Mey Astra", fontSize = 30f),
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
                                    .width(190.dp)
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(StudioTokens.CardRadius))
                                    .background(raised)
                                    .border(1.dp, accent, RoundedCornerShape(StudioTokens.CardRadius))
                                    .clickable {
                                        haptic(AurisHaptics.CLICK)
                                        fontPickerLauncher.launch(arrayOf("font/ttf", "font/otf", "font/woff", "application/x-font-ttf", "application/octet-stream", "*/*"))
                                    }
                                    .padding(10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Outlined.UploadFile, null, tint = accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.height(3.dp))
                                    Text("Import .TTF / .OTF / .WOFF", style = typography.labelSmall, color = textCol)
                                }
                            }
                        }
                    }

                    items(filteredPresets, key = { it.id }) { preset ->
                        val isActive = td?.fontStyleId == preset.id
                        val isFav = preset.id in favoriteIds
                        FontStylePreviewCard(
                            preset = preset,
                            selected = isActive,
                            isFavorite = isFav,
                            onToggleFavorite = {
                                haptic(AurisHaptics.TICK)
                                VideoFontCatalog.toggleFavorite(preset.id)
                            },
                            onClick = {
                                haptic(AurisHaptics.TICK)
                                if (selectedClip != null && td != null) {
                                    viewModel.updateTextClip(selectedClip.id, VideoFontCatalog.applyPresetTo(td, preset))
                                } else {
                                    viewModel.addTextClip(
                                        VideoFontCatalog.applyPresetTo(
                                            TextClipData(
                                                text = if (preset.isKhmer) "សួស្តីកម្ពុជា" else "Mey Astra",
                                                fontSize = 30f
                                            ),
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

                // Compact Font Pairing Recommendation Bar
                if (selectedClip != null && td != null) {
                    val (pairKey, pairLabel) = remember(td.fontFamily) {
                        VideoFontCatalog.getRecommendedPairingFor(td.fontFamily)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(raised)
                            .border(1.dp, line, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, null, tint = accent, modifier = Modifier.size(14.dp))
                            Text(
                                text = "Pair with: $pairLabel",
                                style = typography.caption.copy(fontWeight = FontWeight.Medium),
                                color = textCol,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "+ Add Subtitle",
                            style = typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(accentSoft)
                                .clickable {
                                    haptic(AurisHaptics.CLICK)
                                    viewModel.addTextClip(
                                        TextClipData(
                                            text = if (VideoFontCatalog.isKhmerFontKey(pairKey)) "អក្សររងសម្រាប់វីដេអូ" else "Paired Subtitle Line",
                                            fontFamily = pairKey,
                                            fontSize = 20f,
                                            fontWeight = 600,
                                            animation = TextAnimation.WORD_SYNC
                                        ),
                                        isSubtitle = true
                                    )
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            TextStudioFeatureTab.PREVIEW_STUDIO -> {
                LiveFontPreviewStudioCard(
                    selectedTextData = td,
                    onApplyToTimeline = { previewFontKey, previewWeight, previewSizePt, previewText ->
                        haptic(AurisHaptics.CLICK)
                        if (selectedClip != null && td != null) {
                            viewModel.updateTextClip(
                                selectedClip.id,
                                td.copy(
                                    text = previewText.ifBlank { td.text },
                                    fontFamily = previewFontKey,
                                    fontWeight = previewWeight,
                                    fontSize = previewSizePt,
                                    customFontPath = null
                                )
                            )
                        } else {
                            viewModel.addTextClip(
                                TextClipData(
                                    text = previewText.ifBlank { "Mey Astra" },
                                    fontFamily = previewFontKey,
                                    fontWeight = previewWeight,
                                    fontSize = previewSizePt,
                                    animation = TextAnimation.WORD_SYNC
                                ),
                                isSubtitle = false
                            )
                        }
                    },
                    onCopyText = { copied ->
                        haptic(AurisHaptics.TICK)
                        clipboardManager.setText(AnnotatedString(copied))
                        fontImportStatus = "Copied preview text: \"$copied\""
                    },
                    colors = colors,
                    typography = typography
                )
            }

            TextStudioFeatureTab.STYLE_FILL -> {
                if (selectedClip == null || td == null) {
                    EmptySelectionMessage("Tap '+ Add Title' above or select a text clip on the timeline to edit style & fill.", colors, typography)
                } else {
                    var editText by remember(selectedClip.id, td.text) { mutableStateOf(td.text) }
                    var tr by remember(selectedClip.id, selectedClip.transform) { mutableStateOf(selectedClip.transform) }
                    var customHue by remember(selectedClip.id) { mutableStateOf(215f) }
                    val currentBgAlpha = (((td.backgroundColor ushr 24) and 0xFFL).toFloat() / 255f).coerceIn(0f, 1f)
                    var bgAlpha by remember(selectedClip.id, td.backgroundColor) { mutableStateOf(currentBgAlpha) }

                    StudioTextField(
                        value = editText,
                        onValueChange = {
                            editText = it
                            viewModel.updateTextClip(selectedClip.id, td.copy(text = it))
                        },
                        label = "Text / Caption Content (Khmer & English)",
                        placeholder = "Type title or Khmer script…"
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Regular" to 400, "Medium" to 500, "Bold" to 700, "Black" to 900).forEach { (wLabel, wVal) ->
                            val isWSelected = td.fontWeight in (wVal - 90)..(wVal + 90)
                            SmallActionPill(wLabel, Icons.Outlined.FormatBold, colors, typography, highlighted = isWSelected) {
                                haptic(AurisHaptics.TICK)
                                viewModel.updateTextClip(selectedClip.id, td.copy(fontWeight = wVal))
                            }
                        }
                        SmallActionPill("Italic", Icons.Outlined.FormatItalic, colors, typography, highlighted = td.isItalic) {
                            viewModel.updateTextClip(selectedClip.id, td.copy(isItalic = !td.isItalic))
                        }
                        SmallActionPill("All caps", Icons.Outlined.Title, colors, typography, highlighted = td.isAllCaps) {
                            viewModel.updateTextClip(selectedClip.id, td.copy(isAllCaps = !td.isAllCaps))
                        }
                    }

                    Text("Text Fill Mode", style = typography.labelMedium, color = muted)
                    StudioChipGroup(
                        items = TextFillMode.entries,
                        selectedItem = td.fillMode,
                        labelOf = { it.label },
                        onSelect = { viewModel.updateTextClip(selectedClip.id, td.copy(fillMode = it)) }
                    )

                    val palette = listOf(0xFFFFFFFFL, 0xFFFFDF38L, 0xFF2EEEDBL, 0xFF6BA6FFL, 0xFFFF4DA6L, 0xFFFF7A45L, 0xFF00E676L, 0xFF0D0F14L)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        Text(if (td.fillMode == TextFillMode.GRADIENT) "Color 1" else "Color", style = typography.labelMedium, color = muted)
                        palette.forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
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

                    if (td.fillMode == TextFillMode.GRADIENT) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            Text("Color 2", style = typography.labelMedium, color = muted)
                            palette.forEach { hex ->
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex))
                                        .border(
                                            if (td.secondaryColor == hex) 2.dp else 1.dp,
                                            if (td.secondaryColor == hex) accent else line,
                                            CircleShape
                                        )
                                        .clickable {
                                            haptic(AurisHaptics.TICK)
                                            viewModel.updateTextClip(selectedClip.id, td.copy(secondaryColor = hex))
                                        }
                                )
                            }
                        }
                    }

                    CompactSlider("Custom hue", customHue, 0f..360f, "${customHue.roundToInt()}°", onPeekChange) { hue ->
                        customHue = hue
                        val argb = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.85f, 1f))
                        viewModel.updateTextClip(selectedClip.id, td.copy(color = argb.toLong() and 0xFFFFFFFFL))
                    }

                    CompactSlider("Font Size", td.fontSize, 12f..84f, "${td.fontSize.roundToInt()}px", onPeekChange) {
                        viewModel.updateTextClip(selectedClip.id, td.copy(fontSize = it))
                    }
                    CompactSlider("Text Opacity", td.textOpacity, 0.1f..1f, "${(td.textOpacity * 100).roundToInt()}%", onPeekChange) {
                        viewModel.updateTextClip(selectedClip.id, td.copy(textOpacity = it))
                    }
                    CompactSlider("Background Box", bgAlpha, 0f..1f, "${(bgAlpha * 100).roundToInt()}%", onPeekChange) {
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
                }
            }

            TextStudioFeatureTab.EFFECTS_3D -> {
                if (selectedClip == null || td == null) {
                    EmptySelectionMessage("Tap '+ Add Title' above or select a text clip on the timeline to add 3D, Glow & Curve effects.", colors, typography)
                } else {
                    CompactSlider("Text Stroke (Outline)", td.outlineWidth, 0f..8f, String.format("%.1fpx", td.outlineWidth), onPeekChange) {
                        viewModel.updateTextClip(selectedClip.id, td.copy(outlineWidth = it))
                    }
                    CompactSlider("Text Shadow Blur", td.shadowRadius, 0f..24f, "${td.shadowRadius.roundToInt()}px", onPeekChange) {
                        viewModel.updateTextClip(selectedClip.id, td.copy(shadowRadius = it))
                    }
                    CompactSlider("Text Glow (Neon)", td.glowIntensity, 0f..1f, "${(td.glowIntensity * 100).roundToInt()}%", onPeekChange) {
                        viewModel.updateTextClip(selectedClip.id, td.copy(glowIntensity = it))
                    }
                    val glowPalette = listOf(0xFF2EEEDBL, 0xFFFF4DA6L, 0xFF6BA6FFL, 0xFFFFDF38L, 0xFF00E676L, 0xFFB388FFL)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Glow Color", style = typography.labelMedium, color = muted)
                        glowPalette.forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(
                                        if (td.glowColor == hex) 2.dp else 1.dp,
                                        if (td.glowColor == hex) accent else line,
                                        CircleShape
                                    )
                                    .clickable {
                                        haptic(AurisHaptics.TICK)
                                        viewModel.updateTextClip(
                                            selectedClip.id,
                                            td.copy(glowColor = hex, glowIntensity = td.glowIntensity.coerceAtLeast(0.6f))
                                        )
                                    }
                            )
                        }
                    }
                    CompactSlider("3D Text Extrusion", td.depth3d, 0f..6f, "${td.depth3d.roundToInt()} layers", onPeekChange) {
                        viewModel.updateTextClip(selectedClip.id, td.copy(depth3d = it))
                    }
                    CompactSlider("Text Curve (Arc)", td.curveAngle, -45f..45f, "${td.curveAngle.roundToInt()}°", onPeekChange) {
                        viewModel.updateTextClip(selectedClip.id, td.copy(curveAngle = it, isCurved = abs(it) > 1f))
                    }
                    CompactSlider("Text Tracking (Spacing)", td.letterSpacing, -2f..14f, String.format("%.1f", td.letterSpacing), onPeekChange) {
                        viewModel.updateTextClip(selectedClip.id, td.copy(letterSpacing = it))
                    }
                    CompactSlider("Line Spacing", td.lineSpacing, 0.75f..1.8f, String.format("%.2fx", td.lineSpacing), onPeekChange) {
                        viewModel.updateTextClip(selectedClip.id, td.copy(lineSpacing = it))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SmallActionPill(
                            label = if (td.reflectionEnabled) "Text Reflection: ON" else "Text Reflection: OFF",
                            icon = Icons.Outlined.Flip,
                            colors = colors,
                            typography = typography,
                            highlighted = td.reflectionEnabled
                        ) {
                            haptic(AurisHaptics.TICK)
                            viewModel.updateTextClip(selectedClip.id, td.copy(reflectionEnabled = !td.reflectionEnabled))
                        }
                    }
                    if (td.reflectionEnabled) {
                        CompactSlider("Reflection Opacity", td.reflectionAlpha, 0.1f..0.7f, "${(td.reflectionAlpha * 100).roundToInt()}%", onPeekChange) {
                            viewModel.updateTextClip(selectedClip.id, td.copy(reflectionAlpha = it))
                        }
                    }
                }
            }

            TextStudioFeatureTab.VOICE_ANIM -> {
                if (selectedClip == null || td == null) {
                    EmptySelectionMessage("Tap '+ Add Title' above or select a text clip on the timeline to apply speech & kinetic animations.", colors, typography)
                } else {
                    Text("Text-Following-Video & Speech Animations", style = typography.labelMedium, color = muted)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextAnimation.entries.chunked(2).forEach { rowAnims ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowAnims.forEach { anim ->
                                    val isSelected = td.animation == anim
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isSelected) accentSoft else raised)
                                            .border(1.dp, if (isSelected) accent else line, RoundedCornerShape(10.dp))
                                            .clickable {
                                                haptic(AurisHaptics.CLICK)
                                                val enableHighlight = anim == TextAnimation.WORD_SYNC ||
                                                    anim == TextAnimation.KARAOKE ||
                                                    anim == TextAnimation.POP_UP_WORDS ||
                                                    anim == TextAnimation.BOUNCING_BALL ||
                                                    anim == TextAnimation.EMPHASIS ||
                                                    anim == TextAnimation.FOLLOW_VOICE
                                                viewModel.updateTextClip(
                                                    selectedClip.id,
                                                    td.copy(animation = anim, wordHighlightEnabled = enableHighlight || td.wordHighlightEnabled)
                                                )
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = anim.label,
                                            style = typography.labelMedium.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium),
                                            color = if (isSelected) accent else textCol,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (isSelected) {
                                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                                        }
                                    }
                                }
                                if (rowAnims.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    Text("Animation Timing / Loop Mode", style = typography.labelMedium, color = muted)
                    StudioChipGroup(
                        items = TextAnimLoopMode.entries,
                        selectedItem = td.animLoopMode,
                        labelOf = { it.label },
                        onSelect = { viewModel.updateTextClip(selectedClip.id, td.copy(animLoopMode = it)) }
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SmallActionPill(
                            label = if (td.wordHighlightEnabled) "Word Sync: ON" else "Word Sync: OFF",
                            icon = Icons.Outlined.GraphicEq,
                            colors = colors,
                            typography = typography,
                            highlighted = td.wordHighlightEnabled
                        ) {
                            haptic(AurisHaptics.TICK)
                            viewModel.updateTextClip(selectedClip.id, td.copy(wordHighlightEnabled = !td.wordHighlightEnabled))
                        }
                        SmallActionPill(
                            label = if (td.dynamicPositionEnabled) "Dynamic Pos: ON" else "Dynamic Pos: OFF",
                            icon = Icons.Outlined.OpenWith,
                            colors = colors,
                            typography = typography,
                            highlighted = td.dynamicPositionEnabled
                        ) {
                            haptic(AurisHaptics.TICK)
                            viewModel.updateTextClip(selectedClip.id, td.copy(dynamicPositionEnabled = !td.dynamicPositionEnabled))
                        }
                        SmallActionPill(
                            label = if (td.followObjectTracking) "Follow Object: ON" else "Follow Object: OFF",
                            icon = Icons.Outlined.MyLocation,
                            colors = colors,
                            typography = typography,
                            highlighted = td.followObjectTracking
                        ) {
                            haptic(AurisHaptics.TICK)
                            viewModel.updateTextClip(selectedClip.id, td.copy(followObjectTracking = !td.followObjectTracking))
                        }
                    }
                }
            }

            TextStudioFeatureTab.PRO_PRESETS -> {
                val proQuickPresets = remember {
                    listOf(
                        ProTextStyleQuickPreset("hormozi", "Alex Hormozi", "VIRAL") { cur ->
                            cur.copy(
                                fontFamily = "anton",
                                fontWeight = 900,
                                isAllCaps = true,
                                color = 0xFFFFDF38L,
                                secondaryColor = 0xFF00E676L,
                                outlineColor = 0xFF000000L,
                                outlineWidth = 4f,
                                depth3d = 4f,
                                captionStyle = CaptionStyle.HORMOZI,
                                animation = TextAnimation.EMPHASIS,
                                wordHighlightEnabled = true
                            )
                        },
                        ProTextStyleQuickPreset("karaoke_neon", "Karaoke Fill", "KARAOKE") { cur ->
                            cur.copy(
                                fontFamily = "outfit",
                                fontWeight = 800,
                                color = 0xFFFFFFFFL,
                                secondaryColor = 0xFF2EEEDBL,
                                glowColor = 0xFF2EEEDBL,
                                glowIntensity = 0.7f,
                                captionStyle = CaptionStyle.KARAOKE,
                                animation = TextAnimation.KARAOKE,
                                wordHighlightEnabled = true
                            )
                        },
                        ProTextStyleQuickPreset("bouncing_ball", "Bouncing Ball", "LYRICS") { cur ->
                            cur.copy(
                                fontFamily = "poppins",
                                fontWeight = 800,
                                color = 0xFFFFFFFFL,
                                backgroundColor = 0xCC0D1017L,
                                animation = TextAnimation.BOUNCING_BALL,
                                wordHighlightEnabled = true
                            )
                        },
                        ProTextStyleQuickPreset("khmer_gold", "Khmer Royale Gold", "KHMER 🇰🇭") { cur ->
                            cur.copy(
                                fontFamily = "moul",
                                fontWeight = 700,
                                fillMode = TextFillMode.GRADIENT,
                                color = 0xFFFFD56BL,
                                secondaryColor = 0xFFFF8F00L,
                                outlineColor = 0xFF1A0F00L,
                                outlineWidth = 2.5f,
                                depth3d = 3f,
                                animation = TextAnimation.WORD_SYNC
                            )
                        },
                        ProTextStyleQuickPreset("cyber_3d", "Cyber Gaming 3D", "3D GLOW") { cur ->
                            cur.copy(
                                fontFamily = "orbitron",
                                fontWeight = 900,
                                isAllCaps = true,
                                fillMode = TextFillMode.GRADIENT,
                                color = 0xFF2EEEDBL,
                                secondaryColor = 0xFFFF4DA6L,
                                glowColor = 0xFF2EEEDBL,
                                glowIntensity = 0.85f,
                                depth3d = 5f,
                                reflectionEnabled = true,
                                animation = TextAnimation.ROLLING_3D
                            )
                        },
                        ProTextStyleQuickPreset("pop_voice", "Pop-Up Voice", "SPEECH") { cur ->
                            cur.copy(
                                fontFamily = "bebas_neue",
                                fontWeight = 800,
                                isAllCaps = true,
                                color = 0xFFFFFFFFL,
                                outlineWidth = 3f,
                                animation = TextAnimation.POP_UP_WORDS,
                                wordHighlightEnabled = true
                            )
                        }
                    )
                }

                Text("1-Tap Pro Text & Caption Studio Presets", style = typography.labelMedium, color = muted)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    proQuickPresets.chunked(2).forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowPresets.forEach { p ->
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(raised)
                                        .border(1.dp, line, RoundedCornerShape(12.dp))
                                        .clickable {
                                            haptic(AurisHaptics.CLICK)
                                            if (selectedClip != null && td != null) {
                                                viewModel.updateTextClip(selectedClip.id, p.apply(td))
                                            } else {
                                                val defaultText = if (p.id == "khmer_gold") "សួស្តីកម្ពុជា" else "Mey Astra"
                                                viewModel.addTextClip(
                                                    p.apply(TextClipData(text = defaultText, fontSize = 32f)),
                                                    isSubtitle = false
                                                )
                                            }
                                        }
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = p.badge,
                                        style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                        color = accent
                                    )
                                    Text(
                                        text = p.label,
                                        style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = textCol,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Interactive Live Font Preview Studio ("Font Preview Studio · Interactive Demo")
 * Features mood tags (Modern, Gaming, Elegant, Minimal, Creative, Rounded),
 * live header ("LIVE PREVIEW · MODERN"), "Mey Astra" display specimen,
 * Khmer & English specimen lines, Regular / Medium / Bold weight pills,
 * Font Size slider (12px–72px, default 36px), and Copy Preview Text button.
 */
@Composable
private fun LiveFontPreviewStudioCard(
    selectedTextData: TextClipData?,
    onApplyToTimeline: (fontKey: String, fontWeight: Int, fontSizePt: Float, sampleText: String) -> Unit,
    onCopyText: (String) -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val haptic = rememberAurisHaptics()
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val accentSoft = if (colors.isLight) colors.accentContainer else StudioTokens.AccentSoft
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted

    var selectedMood by remember { mutableStateOf(LivePreviewMoodTag.MODERN) }
    var previewWeight by remember { mutableIntStateOf(selectedTextData?.fontWeight ?: 700) }
    var previewSizePx by remember { mutableFloatStateOf(selectedTextData?.fontSize ?: 36f) }
    var customPreviewText by remember { mutableStateOf(selectedMood.sampleTitle) }

    val activeFontKey = selectedTextData?.fontFamily?.takeIf { it.isNotBlank() && it != "SansSerif" }
        ?: selectedMood.defaultFontKey
    val previewFontFamily = remember(activeFontKey, selectedTextData?.customFontPath) {
        if (!selectedTextData?.customFontPath.isNullOrBlank()) {
            CustomFontRepository.getComposeFontFamily(selectedTextData?.customFontPath)
                ?: VideoFontCatalog.getFontFamilyByKey(activeFontKey)
        } else {
            VideoFontCatalog.getFontFamilyByKey(activeFontKey)
        }
    }
    val khmerFontFamily = remember(activeFontKey) {
        if (VideoFontCatalog.isKhmerFontKey(activeFontKey)) {
            VideoFontCatalog.getFontFamilyByKey(activeFontKey)
        } else {
            VideoFontCatalog.getFontFamilyByKey("noto_sans_khmer")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(raised)
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(12.dp)
            .testTag("live_font_preview_studio_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header Row: "Font Preview Studio" + "Interactive demo" badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Text(
                    text = "Font Preview Studio",
                    style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = textCol
                )
            }
            Text(
                text = "Interactive demo",
                style = typography.mono.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                color = accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(accentSoft)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }

        // Mood tags: Modern, Gaming, Elegant, Minimal, Creative, Rounded
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LivePreviewMoodTag.entries.forEach { mood ->
                val active = selectedMood == mood
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) accent else colors.surface)
                        .border(1.dp, if (active) accent else line, RoundedCornerShape(8.dp))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            selectedMood = mood
                            customPreviewText = mood.sampleTitle
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = mood.label,
                        style = typography.labelSmall.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                        color = if (active) colors.onAccent else textCol
                    )
                }
            }
        }

        // Live Specimen Stage Card ("LIVE PREVIEW · MODERN" / "Mey Astra")
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(StudioTokens.Bg)
                .border(1.dp, line, RoundedCornerShape(12.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = selectedMood.badgeTitle,
                    style = typography.mono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = accent
                )
                Text(
                    text = activeFontKey.replace('_', ' ').uppercase(),
                    style = typography.mono.copy(fontSize = 9.sp),
                    color = StudioTokens.Muted
                )
            }

            Text(
                text = customPreviewText.ifBlank { selectedMood.sampleTitle },
                style = TextStyle(
                    fontFamily = previewFontFamily,
                    fontSize = (previewSizePx * 0.78f).coerceIn(14f, 44f).sp,
                    fontWeight = FontWeight(previewWeight.coerceIn(100, 900)),
                    color = Color.White
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = selectedMood.sampleKhmer,
                style = TextStyle(
                    fontFamily = khmerFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight(previewWeight.coerceIn(400, 800)),
                    color = Color(0xFF2EEEDB)
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "Modern typography for creators & designers · 0123456789",
                style = TextStyle(
                    fontFamily = previewFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Normal,
                    color = Color.White.copy(alpha = 0.68f)
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Weight Switcher: Regular / Medium / Bold + Font Size Slider (12px–72px, default 36px)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Regular" to 400, "Medium" to 500, "Bold" to 700).forEach { (wLabel, wVal) ->
                    val isWActive = previewWeight == wVal
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isWActive) accentSoft else colors.surface)
                            .border(1.dp, if (isWActive) accent else line, RoundedCornerShape(8.dp))
                            .clickable {
                                haptic(AurisHaptics.TICK)
                                previewWeight = wVal
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = wLabel,
                            style = typography.labelSmall.copy(fontWeight = if (isWActive) FontWeight.Bold else FontWeight.Medium),
                            color = if (isWActive) accent else textCol
                        )
                    }
                }
            }
            Text(
                text = "Font Size: ${previewSizePx.roundToInt()}px",
                style = typography.mono.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                color = accent
            )
        }

        CompactSlider(
            label = "Size (12px–72px)",
            value = previewSizePx,
            range = 12f..72f,
            valueText = "${previewSizePx.roundToInt()}px"
        ) {
            previewSizePx = it
        }

        // Copy Preview Text & Apply to Timeline buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioActionButton(
                text = "Copy Preview Text",
                onClick = { onCopyText(customPreviewText.ifBlank { selectedMood.sampleTitle }) },
                variant = StudioButtonVariant.SECONDARY,
                icon = Icons.Outlined.ContentCopy,
                modifier = Modifier.weight(1f).testTag("copy_font_preview_text_button")
            )
            StudioActionButton(
                text = "Use in Video",
                onClick = {
                    onApplyToTimeline(
                        selectedMood.defaultFontKey,
                        previewWeight,
                        previewSizePx,
                        customPreviewText.ifBlank { selectedMood.sampleTitle }
                    )
                },
                variant = StudioButtonVariant.PRIMARY,
                icon = Icons.Outlined.Check,
                modifier = Modifier.weight(1f).testTag("apply_font_preview_button")
            )
        }
    }
}

@Composable
private fun FontStylePreviewCard(
    preset: VideoFontStylePreset,
    selected: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val accentSoft = if (colors.isLight) colors.accentContainer else StudioTokens.AccentSoft
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val fontFamily = remember(preset.fontKey) { VideoFontCatalog.getFontFamilyByKey(preset.fontKey) }
    val sampleWord = if (preset.isKhmer) "អក្សរខ្មែរ" else if (preset.isAllCaps) "ASTRA" else "Mey Astra"
    val previewBg = if ((preset.backgroundColor ushr 24) and 0xFFL > 0L) Color(preset.backgroundColor) else StudioTokens.Bg

    Column(
        modifier = Modifier
            .width(114.dp)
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
                .height(42.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(previewBg)
        ) {
            Text(
                text = sampleWord,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.Center),
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = if (preset.fontKey == "press_start_2p") 9.sp else 14.sp,
                    fontWeight = FontWeight(preset.fontWeight.coerceIn(100, 900)),
                    fontStyle = if (preset.isItalic) FontStyle.Italic else FontStyle.Normal,
                    letterSpacing = (preset.letterSpacing * 0.35f).sp,
                    color = Color(preset.textColor),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    shadow = if (preset.shadowRadius > 0.1f) {
                        Shadow(
                            color = Color(preset.shadowColor),
                            offset = Offset(1f, 1f),
                            blurRadius = preset.shadowRadius * 0.6f
                        )
                    } else null
                )
            )

            // Favorite Star toggle in top-right corner
            Icon(
                imageVector = if (isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                contentDescription = "Favorite font",
                tint = if (isFavorite) Color(0xFFFFD56B) else StudioTokens.Muted.copy(alpha = 0.65f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(13.dp)
                    .clickable(onClick = onToggleFavorite)
            )

            if (preset.isKhmer) {
                Text(
                    text = "KH",
                    style = typography.mono.copy(fontSize = 7.sp, fontWeight = FontWeight.Bold),
                    color = Color(0xFF2EEEDB),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = preset.name,
            style = typography.labelSmall.copy(fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
            color = if (selected) accent else StudioTokens.Muted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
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
            .width(116.dp)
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
                .height(42.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(StudioTokens.Bg)
        ) {
            Text(
                text = if (font.supportsKhmer) "អក្សរ Aa" else "AaBb",
                maxLines = 1,
                style = TextStyle(fontFamily = fontFamily, fontSize = 14.sp, color = Color.White),
                modifier = Modifier.align(Alignment.Center)
            )
            if (font.supportsKhmer) {
                Text(
                    text = "KH ✓",
                    style = typography.mono.copy(fontSize = 7.sp, fontWeight = FontWeight.Bold),
                    color = Color(0xFF2EEEDB),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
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

// ── 5. Audio Panel (Trim Segment, Fade In/Out, Volume, Pitch, Beat Sync, Music/VO/SFX) ──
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
    val uiState by viewModel.uiState.collectAsState()
    val accent = colors.accent
    val accentSoft = colors.accentContainer
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val muted = colors.textSecondary

    var selectedBpm by remember { mutableStateOf(120) }
    var showSfxRow by remember { mutableStateOf(false) }

    // Collect all audio clips in the project so the user can always trim & fade imported music
    // even if they opened the Audio panel before tapping a clip on the timeline.
    val allAudioClips = remember(uiState.project) {
        uiState.project?.tracks
            ?.filter { it.type == TrackType.AUDIO || it.type == TrackType.VOICEOVER || it.type == TrackType.SFX }
            ?.flatMap { it.clips }
            .orEmpty()
    }

    val targetClip = remember(selectedClip, allAudioClips, uiState.timelineState.playheadMs) {
        when {
            selectedClip != null && (selectedClip.type == ClipType.AUDIO || selectedClip.type == ClipType.VIDEO) -> selectedClip
            allAudioClips.isNotEmpty() -> {
                val ph = uiState.timelineState.playheadMs
                allAudioClips.firstOrNull { ph in it.startTimeMs..(it.startTimeMs + it.durationMs) }
                    ?: allAudioClips.first()
            }
            else -> selectedClip
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Audio Library, YouTube Popular Song Search, TikTok/YT Link Import & Voiceover actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SmallActionPill("YouTube Search", Icons.Outlined.Whatshot, colors, typography, highlighted = true, onClick = onOpenAudioSearch)
            SmallActionPill("TikTok / YT Link", Icons.Outlined.Link, colors, typography, highlighted = true, onClick = onOpenAudioSearch)
            SmallActionPill("Import file", Icons.Outlined.LibraryMusic, colors, typography, onClick = onPickAudio)
            SmallActionPill(
                label = if (isRecordingVoiceover) "Stop recording" else "Voiceover",
                icon = if (isRecordingVoiceover) Icons.Outlined.Stop else Icons.Outlined.Mic,
                colors = colors,
                typography = typography,
                highlighted = isRecordingVoiceover,
                onClick = onToggleVoiceoverRecord
            )
            if (targetClip?.type == ClipType.VIDEO) {
                SmallActionPill("Extract audio", Icons.Outlined.AudioFile, colors, typography) {
                    haptic(AurisHaptics.CLICK)
                    viewModel.extractAudioFromSelectedClip()
                }
            }
            if (targetClip != null && (targetClip.type == ClipType.VIDEO || targetClip.type == ClipType.AUDIO)) {
                SmallActionPill("Auto-cut silences", Icons.Outlined.ContentCut, colors, typography) {
                    haptic(AurisHaptics.CLICK)
                    viewModel.autoCutSilencesForSelectedClip()
                }
            }
            SmallActionPill(
                label = if (showSfxRow) "Hide SFX" else "Built-in SFX",
                icon = Icons.Outlined.GraphicEq,
                colors = colors,
                typography = typography,
                highlighted = showSfxRow
            ) {
                haptic(AurisHaptics.TICK)
                showSfxRow = !showSfxRow
            }
        }

        // Quick Audio Clip Switcher if multiple audio clips exist on timeline
        if (allAudioClips.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Clips:", style = typography.labelSmall, color = muted)
                allAudioClips.forEach { audioClip ->
                    val isCurrent = targetClip?.id == audioClip.id
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                            .background(if (isCurrent) accentSoft else raised)
                            .border(1.dp, if (isCurrent) accent else line, RoundedCornerShape(StudioTokens.ChipRadius))
                            .clickable {
                                haptic(AurisHaptics.TICK)
                                viewModel.selectClip(audioClip.id)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = audioClip.label.ifBlank { "Audio Clip" }.take(20),
                            style = typography.labelSmall.copy(
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isCurrent) accent else textCol
                        )
                    }
                }
            }
        }

        if (targetClip != null && (targetClip.type == ClipType.AUDIO || targetClip.type == ClipType.VIDEO)) {
            // ── 1. Interactive Audio Segment Trimmer UI Component ─────────────────
            AudioSegmentTrimmerCard(
                clip = targetClip,
                viewModel = viewModel,
                colors = colors,
                typography = typography
            )

            // ── 2. Fade-In & Fade-Out Studio Card ─────────────────────────────────
            AudioFadeInOutCard(
                clip = targetClip,
                viewModel = viewModel,
                colors = colors,
                typography = typography
            )

            // ── 3. Volume & Pitch Sliders ─────────────────────────────────────────
            var vol by remember(targetClip.id, targetClip.volume) { mutableStateOf(targetClip.volume) }
            var pitch by remember(targetClip.id, targetClip.pitchSemitones) { mutableStateOf(targetClip.pitchSemitones) }
            CompactSlider(
                label = "Volume",
                value = vol,
                range = 0f..2f,
                valueText = "${(vol * 100).roundToInt()}%"
            ) {
                vol = it
                viewModel.updateClipAudio(targetClip.id, it, targetClip.fadeInMs, targetClip.fadeOutMs, targetClip.isMuted)
            }
            CompactSlider(
                label = "Pitch",
                value = pitch,
                range = -12f..12f,
                valueText = "${if (pitch > 0f) "+" else ""}${pitch.roundToInt()} st"
            ) {
                pitch = it
                viewModel.updateClipPitch(targetClip.id, it)
            }
        } else {
            StudioHintLine("Import a song from YouTube, a TikTok/YouTube link, or your device to trim its start/end segment and apply Fade-In & Fade-Out effects.")
        }

        AnimatedVisibility(
            visible = showSfxRow,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
    }
}

/**
 * Interactive Audio Trimming UI Component:
 * Allows selecting a specific start and end time segment from an imported music or audio clip
 * using both an interactive draggable waveform canvas (showing trimmed regions + fade envelope)
 * and precision Start / End sliders with fine +/- 0.5s nudge controls.
 */
@Composable
private fun AudioSegmentTrimmerCard(
    clip: Clip,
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

    val sourceMs = clip.sourceDurationMs.coerceAtLeast(clip.trimStartMs + clip.durationMs).coerceAtLeast(1000L)
    var inMs by remember(clip.id, clip.trimStartMs) {
        mutableFloatStateOf(clip.trimStartMs.coerceIn(0L, (sourceMs - 250L).coerceAtLeast(0L)).toFloat())
    }
    var outMs by remember(clip.id, clip.trimStartMs, clip.durationMs) {
        mutableFloatStateOf((clip.trimStartMs + clip.durationMs).coerceIn(250L, sourceMs).toFloat())
    }

    val selectedDurationMs = (outMs - inMs).roundToLong().coerceAtLeast(250L)

    fun applyTrimSegment(newStartMs: Float, newEndMs: Float, commit: Boolean) {
        val safeIn = newStartMs.coerceIn(0f, (sourceMs - 250L).toFloat())
        val safeOut = newEndMs.coerceIn(safeIn + 250f, sourceMs.toFloat())
        inMs = safeIn
        outMs = safeOut
        val dur = (safeOut - safeIn).roundToLong().coerceAtLeast(250L)
        val trimStart = safeIn.roundToLong().coerceAtLeast(0L)
        val trimEnd = (sourceMs - trimStart - dur).coerceAtLeast(0L)
        viewModel.trimClipEdges(
            clipId = clip.id,
            newStartTimeMs = clip.startTimeMs,
            newDurationMs = dur,
            newTrimStartMs = trimStart,
            newTrimEndMs = trimEnd,
            commit = commit
        )
    }

    val waveformPeaks = remember(clip.id, clip.waveform) {
        if (clip.waveform.size >= 8) clip.waveform
        else List(72) { i ->
            val seed = abs(clip.id.hashCode()) % 29
            val phrase = 0.40f + 0.38f * sin((i + seed) * 0.24).toFloat()
            val beat = 0.30f + 0.70f * abs(sin((i + seed * 2) * 0.75)).toFloat()
            (phrase * beat).coerceIn(0.15f, 0.96f)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(StudioTokens.CardRadius))
            .background(raised)
            .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
            .padding(12.dp)
            .testTag("audio_segment_trimmer_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header row: clip title, selected duration badge, Reset Full button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.ContentCut, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Column {
                    Text(
                        text = "Trim Music Segment",
                        style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = textCol
                    )
                    Text(
                        text = clip.label.ifBlank { "Selected Audio" }.take(28),
                        style = typography.caption.copy(fontSize = 11.sp),
                        color = muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "${formatTimecode(selectedDurationMs)} / ${formatTimecode(sourceMs)}",
                    style = typography.mono.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    color = accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(accentSoft)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                if (inMs > 50f || outMs < sourceMs - 50f) {
                    Text(
                        text = "Reset",
                        style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = muted,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surface)
                            .border(1.dp, line, RoundedCornerShape(8.dp))
                            .clickable {
                                haptic(AurisHaptics.CLICK)
                                applyTrimSegment(0f, sourceMs.toFloat(), commit = true)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("audio_trim_reset_button")
                    )
                }
            }
        }

        // Interactive Waveform Segment Selector Canvas (drag start or end handle directly)
        val latestInMs by rememberUpdatedState(inMs)
        val latestOutMs by rememberUpdatedState(outMs)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surface)
                .border(1.dp, line, RoundedCornerShape(10.dp))
                .pointerInput(clip.id, sourceMs) {
                    var draggingStart = true
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val startX = (latestInMs / sourceMs.toFloat()) * w
                            val endX = (latestOutMs / sourceMs.toFloat()) * w
                            draggingStart = abs(offset.x - startX) <= abs(offset.x - endX)
                            haptic(AurisHaptics.TICK)
                        },
                        onDragEnd = {
                            applyTrimSegment(latestInMs, latestOutMs, commit = true)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val deltaMs = (dragAmount / w) * sourceMs.toFloat()
                            if (draggingStart) {
                                val nextIn = (latestInMs + deltaMs).coerceIn(0f, (latestOutMs - 250f).coerceAtLeast(0f))
                                applyTrimSegment(nextIn, latestOutMs, commit = false)
                            } else {
                                val nextOut = (latestOutMs + deltaMs).coerceIn((latestInMs + 250f).coerceAtMost(sourceMs.toFloat()), sourceMs.toFloat())
                                applyTrimSegment(latestInMs, nextOut, commit = false)
                            }
                        }
                    )
                }
                .testTag("audio_trim_waveform_canvas")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val startFrac = (inMs / sourceMs.toFloat()).coerceIn(0f, 1f)
                val endFrac = (outMs / sourceMs.toFloat()).coerceIn(startFrac, 1f)
                val startX = startFrac * w
                val endX = endFrac * w
                val activeW = (endX - startX).coerceAtLeast(2f)

                // Active selected segment background highlight
                drawRect(
                    color = accent.copy(alpha = 0.14f),
                    topLeft = Offset(startX, 0f),
                    size = Size(activeW, h)
                )

                // Draw waveform bars with Fade-In / Fade-Out tapering inside the selected segment
                val barW = 2.5.dp.toPx()
                val gap = 2.dp.toPx()
                val step = barW + gap
                val count = (w / step).toInt().coerceAtLeast(16)
                val centerY = h * 0.52f
                val maxHalfH = h * 0.38f

                val segDurF = (outMs - inMs).coerceAtLeast(250f)
                val fadeInFrac = (clip.fadeInMs.toFloat() / segDurF).coerceIn(0f, 1f)
                val fadeOutFrac = (clip.fadeOutMs.toFloat() / segDurF).coerceIn(0f, 1f)

                for (i in 0 until count) {
                    val x = i * step
                    val norm = (x / w).coerceIn(0f, 1f)
                    val peakIdx = (norm * (waveformPeaks.size - 1)).toInt().coerceIn(0, waveformPeaks.lastIndex)
                    val rawAmp = waveformPeaks[peakIdx]
                    val inSegment = x in startX..endX

                    val segProgress = if (inSegment && activeW > 1f) {
                        ((x - startX) / activeW).coerceIn(0f, 1f)
                    } else 0f

                    val fadeGain = if (inSegment) {
                        val fIn = if (fadeInFrac > 0.005f && segProgress < fadeInFrac) {
                            (segProgress / fadeInFrac).coerceIn(0.1f, 1f)
                        } else 1f
                        val fOut = if (fadeOutFrac > 0.005f && (1f - segProgress) < fadeOutFrac) {
                            ((1f - segProgress) / fadeOutFrac).coerceIn(0.1f, 1f)
                        } else 1f
                        fIn * fOut
                    } else 1f

                    val halfH = (rawAmp * fadeGain * maxHalfH).coerceAtLeast(2.dp.toPx())
                    val barColor = if (inSegment) accent else muted.copy(alpha = 0.26f)
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x, centerY - halfH),
                        size = Size(barW, halfH * 2f),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }

                // Draw Fade-In & Fade-Out envelope curves inside the selected segment
                val topY = 8.dp.toPx()
                val botY = h - 8.dp.toPx()
                if (fadeInFrac > 0.005f) {
                    val fInEndX = (startX + activeW * fadeInFrac).coerceIn(startX, endX)
                    val path = Path().apply {
                        moveTo(startX, botY)
                        quadraticTo(startX + (fInEndX - startX) * 0.45f, topY + (botY - topY) * 0.3f, fInEndX, topY)
                    }
                    drawPath(path, Color.White.copy(alpha = 0.85f), style = Stroke(width = 1.6.dp.toPx()))
                }
                if (fadeOutFrac > 0.005f) {
                    val fOutStartX = (endX - activeW * fadeOutFrac).coerceIn(startX, endX)
                    val path = Path().apply {
                        moveTo(fOutStartX, topY)
                        quadraticTo(fOutStartX + (endX - fOutStartX) * 0.55f, topY + (botY - topY) * 0.3f, endX, botY)
                    }
                    drawPath(path, Color.White.copy(alpha = 0.85f), style = Stroke(width = 1.6.dp.toPx()))
                }

                // Top & bottom border lines of selected segment
                drawLine(accent, Offset(startX, 1.dp.toPx()), Offset(endX, 1.dp.toPx()), strokeWidth = 2.dp.toPx())
                drawLine(accent, Offset(startX, h - 1.dp.toPx()), Offset(endX, h - 1.dp.toPx()), strokeWidth = 2.dp.toPx())

                // Left (Start / IN) handle pill
                val handleW = 10.dp.toPx()
                drawRoundRect(
                    color = accent,
                    topLeft = Offset((startX - handleW / 2f).coerceIn(0f, w - handleW), 0f),
                    size = Size(handleW, h),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawLine(
                    color = colors.onAccent,
                    start = Offset(startX.coerceIn(handleW / 2f, w - handleW / 2f), h * 0.32f),
                    end = Offset(startX.coerceIn(handleW / 2f, w - handleW / 2f), h * 0.68f),
                    strokeWidth = 1.5.dp.toPx()
                )

                // Right (End / OUT) handle pill
                drawRoundRect(
                    color = accent,
                    topLeft = Offset((endX - handleW / 2f).coerceIn(0f, w - handleW), 0f),
                    size = Size(handleW, h),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawLine(
                    color = colors.onAccent,
                    start = Offset(endX.coerceIn(handleW / 2f, w - handleW / 2f), h * 0.32f),
                    end = Offset(endX.coerceIn(handleW / 2f, w - handleW / 2f), h * 0.68f),
                    strokeWidth = 1.5.dp.toPx()
                )
            }
        }

        // Start & End Time Readout Row with +/- 0.5s Fine Nudge Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Start time pill + nudge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Start:", style = typography.caption, color = muted)
                Text(
                    text = formatTimecode(inMs.roundToLong()),
                    style = typography.mono.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = textCol
                )
                Text(
                    text = "-0.5s",
                    style = typography.mono.copy(fontSize = 10.sp),
                    color = muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surface)
                        .border(1.dp, line, RoundedCornerShape(6.dp))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            applyTrimSegment((inMs - 500f).coerceAtLeast(0f), outMs, commit = true)
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Text(
                    text = "+0.5s",
                    style = typography.mono.copy(fontSize = 10.sp),
                    color = muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surface)
                        .border(1.dp, line, RoundedCornerShape(6.dp))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            applyTrimSegment((inMs + 500f).coerceAtMost(outMs - 250f), outMs, commit = true)
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            // End time pill + nudge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("End:", style = typography.caption, color = muted)
                Text(
                    text = formatTimecode(outMs.roundToLong()),
                    style = typography.mono.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = textCol
                )
                Text(
                    text = "-0.5s",
                    style = typography.mono.copy(fontSize = 10.sp),
                    color = muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surface)
                        .border(1.dp, line, RoundedCornerShape(6.dp))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            applyTrimSegment(inMs, (outMs - 500f).coerceAtLeast(inMs + 250f), commit = true)
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Text(
                    text = "+0.5s",
                    style = typography.mono.copy(fontSize = 10.sp),
                    color = muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surface)
                        .border(1.dp, line, RoundedCornerShape(6.dp))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            applyTrimSegment(inMs, (outMs + 500f).coerceAtMost(sourceMs.toFloat()), commit = true)
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        // Precision Sliders for Start Time and End Time
        CompactSlider(
            label = "Start time",
            value = inMs,
            range = 0f..(outMs - 250f).coerceAtLeast(1f),
            valueText = formatTimecode(inMs.roundToLong())
        ) { newIn ->
            applyTrimSegment(newIn, outMs, commit = false)
        }

        CompactSlider(
            label = "End time",
            value = outMs,
            range = (inMs + 250f).coerceAtMost(sourceMs.toFloat())..sourceMs.toFloat().coerceAtLeast(inMs + 251f),
            valueText = formatTimecode(outMs.roundToLong())
        ) { newOut ->
            applyTrimSegment(inMs, newOut, commit = false)
        }
    }
}

/**
 * Dedicated Audio Fade-In & Fade-Out Card:
 * Provides quick duration presets (Off, 0.5s, 1.0s, 1.5s, 2.0s, 3.0s) and smooth sliders
 * to apply fade-in at the beginning and fade-out at the end of audio clips.
 */
@Composable
private fun AudioFadeInOutCard(
    clip: Clip,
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

    val maxFadeMs = (clip.durationMs * 0.75f).coerceIn(1000f, 5000f)
    var fadeIn by remember(clip.id, clip.fadeInMs) {
        mutableFloatStateOf(clip.fadeInMs.toFloat().coerceIn(0f, maxFadeMs))
    }
    var fadeOut by remember(clip.id, clip.fadeOutMs) {
        mutableFloatStateOf(clip.fadeOutMs.toFloat().coerceIn(0f, maxFadeMs))
    }

    fun formatSec(ms: Float): String {
        val sec = ms / 1000f
        return if (ms < 50f) "Off" else String.format(java.util.Locale.US, "%.1fs", sec)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(StudioTokens.CardRadius))
            .background(raised)
            .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
            .padding(12.dp)
            .testTag("audio_fade_in_out_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Outlined.Tune, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Text(
                    text = "Fade In & Fade Out",
                    style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = textCol
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "In ${formatSec(fadeIn)} · Out ${formatSec(fadeOut)}",
                    style = typography.mono.copy(fontSize = 11.sp),
                    color = if (fadeIn > 50f || fadeOut > 50f) accent else muted
                )
                if (fadeIn > 50f || fadeOut > 50f) {
                    Text(
                        text = "Reset",
                        style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = muted,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surface)
                            .border(1.dp, line, RoundedCornerShape(8.dp))
                            .clickable {
                                haptic(AurisHaptics.CLICK)
                                fadeIn = 0f
                                fadeOut = 0f
                                viewModel.updateClipAudio(clip.id, clip.volume, 0L, 0L, clip.isMuted)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("audio_fade_reset_button")
                    )
                }
            }
        }

        // Quick Fade Presets Row (applies smooth fade-in & fade-out in one tap)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val presets = listOf(
                "Off" to 0L,
                "0.5s" to 500L,
                "1.0s" to 1000L,
                "1.5s" to 1500L,
                "2.0s" to 2000L,
                "3.0s" to 3000L
            )
            presets.forEach { (label, ms) ->
                val clampedMs = ms.toFloat().coerceAtMost(maxFadeMs).toLong()
                val isSelected = abs(fadeIn - clampedMs) < 80f && abs(fadeOut - clampedMs) < 80f
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) accentSoft else colors.surface)
                        .border(1.dp, if (isSelected) accent else line, RoundedCornerShape(8.dp))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            fadeIn = clampedMs.toFloat()
                            fadeOut = clampedMs.toFloat()
                            viewModel.updateClipAudio(clip.id, clip.volume, clampedMs, clampedMs, clip.isMuted)
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("audio_fade_preset_$label")
                ) {
                    Text(
                        text = label,
                        style = typography.mono.copy(
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isSelected) accent else textCol
                    )
                }
            }
        }

        CompactSlider(
            label = "Fade in (beginning)",
            value = fadeIn,
            range = 0f..maxFadeMs,
            valueText = formatSec(fadeIn)
        ) { newFadeIn ->
            fadeIn = newFadeIn
            viewModel.updateClipAudio(clip.id, clip.volume, newFadeIn.toLong(), fadeOut.toLong(), clip.isMuted)
        }

        CompactSlider(
            label = "Fade out (end)",
            value = fadeOut,
            range = 0f..maxFadeMs,
            valueText = formatSec(fadeOut)
        ) { newFadeOut ->
            fadeOut = newFadeOut
            viewModel.updateClipAudio(clip.id, clip.volume, fadeIn.toLong(), newFadeOut.toLong(), clip.isMuted)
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
        // ── Motion Blur Card (Strictly enabled for Video Clips only) ──
        val isVideoClip = selectedClip.type == ClipType.VIDEO
        val activeMb = selectedClip.effectiveMotionBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(StudioTokens.CardRadius))
                .background(raised)
                .border(1.dp, if (isVideoClip && activeMb.isActive) accent else line, RoundedCornerShape(StudioTokens.CardRadius))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        Icons.Outlined.BlurOn,
                        null,
                        tint = if (isVideoClip) accent else muted,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        "Motion Blur",
                        style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isVideoClip) textCol else muted
                    )
                }
                Text(
                    text = when {
                        !isVideoClip -> "Video Only"
                        activeMb.isActive -> {
                            "Blur ${(activeMb.effectiveBlur * 100).roundToInt()} · Blend ${(activeMb.blend * 100).roundToInt()} · ${activeMb.resolvedDirection.label} · ${activeMb.resolvedPasses.label}"
                        }
                        else -> "Off"
                    },
                    style = typography.mono.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = if (isVideoClip && activeMb.isActive) accent else muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isVideoClip && activeMb.isActive) accentSoft else colors.surface)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            if (!isVideoClip) {
                Text(
                    text = selectedClip.motionBlurDisabledReason()
                        ?: "Motion Blur is only available for video clips.",
                    style = typography.bodySmall,
                    color = muted
                )
            } else {
                MiniMotionBlurPreviewStrip(
                    strength = if (activeMb.isActive) activeMb.effectiveBlur else 0.35f,
                    shutterAngle = activeMb.shutterAngle,
                    directionDeg = activeMb.angleDeg,
                    samples = (4 + activeMb.resolvedPasses.count * 2).coerceIn(4, 16),
                    isActive = activeMb.isActive,
                    accentColor = accent,
                    surfaceBg = colors.background,
                    borderColor = line
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioActionButton(
                        text = if (activeMb.isActive) "Edit Motion Blur" else "Open Motion Blur",
                        icon = Icons.Outlined.BlurOn,
                        variant = StudioButtonVariant.PRIMARY,
                        onClick = {
                            haptic(AurisHaptics.CLICK)
                            viewModel.openToolPanel(ToolPanel.MOTION_BLUR)
                        },
                        modifier = Modifier.weight(1f).testTag("effects_open_motion_blur_studio_button")
                    )
                    if (activeMb.isActive) {
                        StudioActionButton(
                            text = "Remove",
                            variant = StudioButtonVariant.SECONDARY,
                            onClick = {
                                mbStrength = 0f
                                viewModel.clearMotionBlur(selectedClip.id)
                            }
                        )
                    }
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

private enum class AiStudioFeatureTab(
    val label: String,
    val khmerHint: String,
    val icon: ImageVector
) {
    AI_CAPTIONS("AI Captions", "អក្សររត់ AI", Icons.Outlined.ClosedCaption),
    AI_VOICEOVER("AI Voiceover", "សំឡេង AI", Icons.Outlined.RecordVoiceOver),
    AI_TRANSLATE("Translate", "បកប្រែអក្សរ", Icons.Outlined.Translate),
    AI_ENHANCE("Enhance & Audio", "ច្បាស់ & សំឡេង", Icons.Outlined.AutoFixHigh),
    AI_TRACK_BEAT("Track & Beat", "ចាប់ចលនា & ចង្វាក់", Icons.Outlined.CenterFocusStrong),
    AI_MODELS_TOKEN("Model & Token", "ប្តូរ Model", Icons.Outlined.AutoAwesome)
}

// ── 12. AI Studio Panel (Clean Dedicated Feature Buttons · Strictly Key-Gated) ──
@Composable
private fun AIStudioPanel(
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val uiState by viewModel.uiState.collectAsState()
    val haptic = rememberAurisHaptics()
    val accent = colors.accent
    val accentSoft = colors.accentContainer
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val muted = colors.textSecondary

    // STRICT KEY-GATE: If the user hasn't entered a Gemini API Key, do NOT show AI models or AI generation buttons
    if (!uiState.hasGeminiApiKey) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(StudioTokens.CardRadius))
                .background(raised)
                .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "AI Feature Key Required",
                style = typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = textCol
            )
            Text(
                text = "Input your Gemini API Key in Settings to unlock AI Timed Video Captions (អក្សររត់តាមវីដេអូ) and AI Studio tools.",
                style = typography.caption,
                color = muted
            )
            StudioActionButton(
                text = "Input AI Feature Key in Settings",
                icon = Icons.Outlined.Key,
                variant = StudioButtonVariant.PRIMARY,
                onClick = { viewModel.openSheet(EditorSheet.ProjectSettings) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        return
    }

    val tokenState by GeminiAiEngine.tokenUsageState.collectAsState()
    LaunchedEffect(uiState.geminiApiKey, uiState.hasGeminiApiKey) {
        GeminiAiEngine.syncLiveModelsIfNeeded(uiState.geminiApiKey)
    }
    val availableModels = remember(uiState.geminiProPlanEnabled, tokenState.discoveredModels) {
        GeminiAiEngine.availableModels(uiState.geminiProPlanEnabled)
    }
    val activeModel = remember(
        uiState.selectedGeminiModelId,
        uiState.geminiProPlanEnabled,
        tokenState.discoveredModels,
        tokenState.unavailableModelIds
    ) {
        GeminiAiEngine.resolveActiveModel(uiState.selectedGeminiModelId, uiState.geminiProPlanEnabled)
    }

    var activeTab by remember { mutableStateOf(AiStudioFeatureTab.AI_CAPTIONS) }
    var selectedTrendMode by remember { mutableStateOf(com.auriscut.app.engine.AiCaptionTrendMode.VIRAL_TREND) }
    var selectedAudioSource by remember { mutableStateOf(com.auriscut.app.engine.AiCaptionAudioSource.AUTO) }
    var captionTopicHint by remember { mutableStateOf("") }
    var voiceoverTopicInput by remember { mutableStateOf("") }
    var voiceoverPace by remember { mutableFloatStateOf(1.05f) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ── Compact 1-Line Model & Token Status Bar ──
        val budget = uiState.tokenBudget
        val remStr = com.auriscut.app.data.repository.GeminiTokenBudgetStore.formatTokenCount(budget.remainingTokens)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(raised)
                .border(1.dp, if (budget.isLimitReached) colors.error.copy(alpha = 0.55f) else line, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                Text(
                    text = "${activeModel.displayName} · $remStr left (${budget.remainingPercent}%)",
                    style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (budget.isLimitReached) colors.error else textCol,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(accentSoft)
                    .clickable { viewModel.switchToNextGeminiModel() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("ai_studio_switch_model_btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Outlined.Autorenew, contentDescription = "Switch Model", tint = accent, modifier = Modifier.size(12.dp))
                Text("Switch Model", style = typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = accent)
            }
        }

        // Token Limit Reached Guard Banner (only when balance == 0)
        if (uiState.tokenBudget.isLimitReached) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.error.copy(alpha = 0.14f))
                    .border(1.dp, colors.error.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("ai_studio_token_limit_blocked_banner"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Token Limit Reached · AI Calls Paused",
                        style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.error
                    )
                    Text(
                        text = "0 tokens left. Tap Reset to resume.",
                        style = typography.caption.copy(fontSize = 10.sp),
                        color = textCol
                    )
                }
                Text(
                    text = "Reset",
                    style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.onAccent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.error)
                        .clickable { viewModel.resetGeminiTokenUsage() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("ai_studio_reset_token_usage_btn")
                )
            }
        }

        // ── Dedicated 6-Feature Button Bar (1 Button = 1 Focused AI Feature) ────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .testTag("ai_studio_feature_tabs"),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AiStudioFeatureTab.entries.forEach { tab ->
                val isSelected = activeTab == tab
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) accent else raised)
                        .border(1.dp, if (isSelected) accent else line, RoundedCornerShape(12.dp))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            activeTab = tab
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("ai_studio_tab_${tab.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (isSelected) colors.onAccent else accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Column {
                        Text(
                            text = tab.label,
                            style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (isSelected) colors.onAccent else textCol
                        )
                        Text(
                            text = tab.khmerHint,
                            style = typography.caption.copy(fontSize = 9.sp),
                            color = if (isSelected) colors.onAccent.copy(alpha = 0.85f) else muted
                        )
                    }
                }
            }
        }

        // ── Focused AI Feature View (Shows ONLY the 1 Selected Feature) ─────────
        when (activeTab) {
            AiStudioFeatureTab.AI_CAPTIONS -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(StudioTokens.CardRadius))
                        .background(raised)
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(StudioTokens.CardRadius))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "AI Trend Captions · អក្សររត់តាមសំឡេង & វីដេអូ",
                                style = typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = textCol
                            )
                            Text(
                                text = selectedTrendMode.subtitle,
                                style = typography.caption,
                                color = muted
                            )
                        }
                        StudioActionButton(
                            text = "Style & Anim",
                            icon = Icons.Outlined.Tune,
                            variant = StudioButtonVariant.SECONDARY,
                            onClick = { viewModel.openSheet(EditorSheet.Captions) }
                        )
                    }

                    // Single horizontal row for Caption Mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .testTag("ai_studio_caption_trend_mode_chips"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        com.auriscut.app.engine.AiCaptionTrendMode.entries.forEach { mode ->
                            val active = selectedTrendMode == mode
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) accent else colors.surface)
                                    .border(1.dp, if (active) accent else line, RoundedCornerShape(10.dp))
                                    .clickable {
                                        haptic(AurisHaptics.TICK)
                                        selectedTrendMode = mode
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = mode.label,
                                    style = typography.labelMedium.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                                    color = if (active) colors.onAccent else textCol
                                )
                            }
                        }
                    }

                    // Single horizontal row for Sound Source
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .testTag("ai_studio_caption_audio_source_chips"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        com.auriscut.app.engine.AiCaptionAudioSource.entries.forEach { src ->
                            val active = selectedAudioSource == src
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) accentSoft else colors.surface)
                                    .border(1.dp, if (active) accent else line, RoundedCornerShape(10.dp))
                                    .clickable {
                                        haptic(AurisHaptics.TICK)
                                        selectedAudioSource = src
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = src.label,
                                    style = typography.labelMedium.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                                    color = if (active) accent else textCol
                                )
                            }
                        }
                    }

                    StudioTextField(
                        value = captionTopicHint,
                        onValueChange = { captionTopicHint = it },
                        placeholder = "Optional: song name, lyrics hint, or topic…",
                        modifier = Modifier.fillMaxWidth().testTag("ai_studio_caption_hint_input")
                    )

                    StudioActionButton(
                        text = "Generate ${selectedTrendMode.label} (${uiState.captionLanguage})",
                        icon = Icons.Outlined.AutoAwesome,
                        variant = StudioButtonVariant.PRIMARY,
                        enabled = !uiState.tokenBudget.isLimitReached,
                        onClick = {
                            viewModel.generateAiTimedCaptionsFromVideo(
                                scriptHint = captionTopicHint.trim(),
                                style = if (selectedTrendMode == com.auriscut.app.engine.AiCaptionTrendMode.CLEAN_SUBTITLE) {
                                    CaptionStyle.CLEAN
                                } else {
                                    CaptionStyle.BOLD
                                },
                                wordHighlight = true,
                                trendMode = selectedTrendMode,
                                audioSource = selectedAudioSource
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("ai_studio_generate_video_captions")
                    )
                }
            }

            AiStudioFeatureTab.AI_VOICEOVER -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(StudioTokens.CardRadius))
                        .background(raised)
                        .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "AI Trend Sound (Voiceover) + Synced Captions",
                        style = typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = textCol
                    )
                    Text(
                        text = "Writes a viral ${uiState.captionLanguage} script from your video, generates a voiceover audio clip, and syncs running captions.",
                        style = typography.caption,
                        color = muted
                    )
                    StudioTextField(
                        value = voiceoverTopicInput,
                        onValueChange = { voiceoverTopicInput = it },
                        placeholder = "Topic or vibe (e.g. street food review, travel vlog…)",
                        modifier = Modifier.fillMaxWidth().testTag("ai_studio_voiceover_topic_input")
                    )
                    val paceOptions = remember { listOf("0.9x Calm" to 0.90f, "1.05x Trend" to 1.05f, "1.2x Fast" to 1.20f) }
                    StudioChipGroup(
                        items = paceOptions,
                        selectedItem = paceOptions.minByOrNull { kotlin.math.abs(it.second - voiceoverPace) } ?: paceOptions[1],
                        labelOf = { it.first },
                        onSelect = { voiceoverPace = it.second }
                    )
                    StudioActionButton(
                        text = "Generate AI Sound + Captions (${uiState.captionLanguage})",
                        icon = Icons.Outlined.GraphicEq,
                        variant = StudioButtonVariant.PRIMARY,
                        enabled = !uiState.tokenBudget.isLimitReached,
                        onClick = {
                            viewModel.generateAiTrendSoundAndCaptions(
                                topicHint = voiceoverTopicInput.trim(),
                                speechRate = voiceoverPace
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("ai_studio_generate_voiceover_sound_btn")
                    )
                }
            }

            AiStudioFeatureTab.AI_TRANSLATE -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(StudioTokens.CardRadius))
                        .background(raised)
                        .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "AI Translate Captions (បកប្រែអក្សររត់)",
                        style = typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = textCol
                    )
                    Text(
                        text = "Translates existing timeline subtitles while keeping exact timestamps.",
                        style = typography.caption,
                        color = muted
                    )

                    StudioActionButton(
                        text = "1-Tap Khmer 🇰🇭 ↔ English",
                        icon = Icons.Outlined.SwapHoriz,
                        variant = StudioButtonVariant.PRIMARY,
                        enabled = !uiState.tokenBudget.isLimitReached,
                        onClick = { viewModel.toggleKhmerEnglishTranslation() },
                        modifier = Modifier.fillMaxWidth()
                    )

                    val translateLangs = remember {
                        listOf("Khmer", "English", "Thai", "Vietnamese", "Japanese", "Korean", "Spanish", "French")
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().testTag("ai_translate_language_chips")
                    ) {
                        translateLangs.chunked(2).forEach { rowLangs ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowLangs.forEach { lang ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(accentSoft)
                                            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                            .clickable { viewModel.translateExistingCaptionsWithAi(lang) }
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                            .testTag("ai_translate_${lang.lowercase()}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "→ $lang",
                                            style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = accent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AiStudioFeatureTab.AI_ENHANCE -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(StudioTokens.CardRadius))
                        .background(raised)
                        .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "AI Video & Audio Enhancement",
                        style = typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = textCol
                    )
                    StudioActionButton(
                        text = "AI Enhance Video Clarity & Color",
                        icon = Icons.Outlined.AutoFixHigh,
                        variant = StudioButtonVariant.PRIMARY,
                        onClick = { viewModel.runAiVideoEnhancement() },
                        modifier = Modifier.fillMaxWidth().testTag("ai_studio_enhance_video_btn")
                    )
                    StudioActionButton(
                        text = "AI Audio Denoise & Voice Boost",
                        icon = Icons.Outlined.GraphicEq,
                        variant = StudioButtonVariant.SECONDARY,
                        onClick = { viewModel.runAiAudioDenoise() },
                        modifier = Modifier.fillMaxWidth().testTag("ai_studio_audio_denoise_btn")
                    )
                }
            }

            AiStudioFeatureTab.AI_TRACK_BEAT -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(StudioTokens.CardRadius))
                        .background(raised)
                        .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "AI Smart Motion Track & Beat Sync",
                        style = typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = textCol
                    )
                    StudioActionButton(
                        text = "AI Smart Motion Track",
                        icon = Icons.Outlined.CenterFocusStrong,
                        variant = StudioButtonVariant.PRIMARY,
                        onClick = { viewModel.runAiSmartMotionTracking() },
                        modifier = Modifier.fillMaxWidth().testTag("ai_studio_motion_track_btn")
                    )
                    StudioActionButton(
                        text = "Auto Beat Sync (120 BPM)",
                        icon = Icons.Outlined.MusicNote,
                        variant = StudioButtonVariant.SECONDARY,
                        onClick = { viewModel.syncBeatsForProject(120) },
                        modifier = Modifier.fillMaxWidth().testTag("ai_studio_beat_sync_btn")
                    )
                }
            }

            AiStudioFeatureTab.AI_MODELS_TOKEN -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(StudioTokens.CardRadius))
                        .background(raised)
                        .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface)
                                .border(1.dp, line, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("ai_studio_verified_tier_badge"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (uiState.geminiProPlanEnabled) Icons.Outlined.WorkspacePremium else Icons.Outlined.Verified,
                                contentDescription = null,
                                tint = if (uiState.tokenBudget.isLimitReached) colors.error else if (uiState.geminiProPlanEnabled) accent else colors.success,
                                modifier = Modifier.size(15.dp)
                            )
                            Column {
                                Text(
                                    text = if (uiState.geminiProPlanEnabled) "Pro Plan (Verified)" else "Free Tier (Verified)",
                                    style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = textCol
                                )
                                Text(
                                    text = "${com.auriscut.app.data.repository.GeminiTokenBudgetStore.formatTokenCount(uiState.tokenBudget.remainingTokens)} left (${uiState.tokenBudget.remainingPercent}%)",
                                    style = typography.caption.copy(fontSize = 10.sp),
                                    color = if (uiState.tokenBudget.isLimitReached) colors.error else muted,
                                    maxLines = 1
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (uiState.autoSwitchGeminiModel) accentSoft else colors.surface)
                                .border(1.dp, if (uiState.autoSwitchGeminiModel) accent else line, RoundedCornerShape(10.dp))
                                .clickable { viewModel.setAutoSwitchGeminiModel(!uiState.autoSwitchGeminiModel) }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("ai_studio_auto_switch_toggle"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Autorenew,
                                contentDescription = null,
                                tint = if (uiState.autoSwitchGeminiModel) accent else muted,
                                modifier = Modifier.size(15.dp)
                            )
                            Column {
                                Text(
                                    text = if (uiState.autoSwitchGeminiModel) "Auto-Switch: ON" else "Auto-Switch: OFF",
                                    style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (uiState.autoSwitchGeminiModel) accent else textCol
                                )
                                Text(
                                    text = "ប្តូរ Model ពេលអស់ token",
                                    style = typography.caption.copy(fontSize = 10.sp),
                                    color = muted,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Text("Select Gemini AI Model", style = typography.labelMedium, color = muted)
                    StudioChipGroup(
                        items = availableModels,
                        selectedItem = activeModel,
                        labelOf = { m ->
                            val proTag = if (m.isProPlanOnly) " [PRO]" else ""
                            val statusTag = when {
                                m.id in tokenState.unavailableModelIds -> " (N/A)"
                                m.id in tokenState.exhaustedModelIds -> " (429)"
                                else -> ""
                            }
                            "${m.displayName}$proTag$statusTag"
                        },
                        onSelect = { viewModel.setSelectedGeminiModelId(it.id) },
                        modifier = Modifier.testTag("ai_studio_model_chips")
                    )
                }
            }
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
