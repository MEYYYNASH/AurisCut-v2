package com.auriscut.app.ui.screens.editor.panels

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auriscut.app.data.model.*
import com.auriscut.app.engine.KeyframeEngine
import com.auriscut.app.ui.components.AurisHaptics
import com.auriscut.app.ui.components.StudioActionButton
import com.auriscut.app.ui.components.StudioButtonVariant
import com.auriscut.app.ui.components.StudioChipGroup
import com.auriscut.app.ui.components.StudioHintLine
import com.auriscut.app.ui.components.StudioSliderRow
import com.auriscut.app.ui.components.rememberAurisHaptics
import com.auriscut.app.ui.screens.editor.EditorUiState
import com.auriscut.app.ui.screens.editor.EditorViewModel
import com.auriscut.app.ui.screens.editor.preview.formatTimecode
import com.auriscut.app.ui.theme.AURIScutTheme
import com.auriscut.app.ui.theme.StudioTokens
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class MotionBlurToolTab(val label: String, val icon: ImageVector) {
    STRENGTH("Strength", Icons.Outlined.BlurOn),
    DIRECTION("Direction", Icons.Outlined.Explore),
    SHUTTER("Shutter", Icons.Outlined.Camera),
    SMOOTHNESS("Smoothness", Icons.Outlined.Waves),
    ZOOM("Zoom", Icons.Outlined.ZoomOutMap),
    BLEND("Blend", Icons.Outlined.Layers)
}

/**
 * CapCut-Pro-inspired Motion Blur mobile workspace.
 *
 * Wraps the live VideoPreviewView in the center while providing:
 * - Top bar: Back button, "Motion Blur" title + Enable switch, Reset button
 * - Center preview utility bar: Before/After split toggle, Hold-to-Compare Original, Preview Quality selector
 * - Bottom panel: Blur Strength slider + Keyframe diamond, 6-tool horizontal selector
 *   (Strength, Direction, Shutter, Smoothness, Zoom, Blend), expandable Advanced Settings
 *   (Sampling, Speed Sensitivity, Copy/Paste/Remove), and Apply/Done button.
 */
@Composable
fun MotionBlurStudioControls(
    uiState: EditorUiState,
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    onApplyDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()
    val clip = uiState.selectedClip

    BackHandler { onBack() }

    if (clip == null) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .background(colors.surface)
                .navigationBarsPadding()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Outlined.BlurOn, null, tint = colors.accent, modifier = Modifier.size(32.dp))
            Text("Select a video clip on the timeline to apply Motion Blur.", style = typography.bodyMedium, color = colors.textSecondary)
            StudioActionButton(
                text = "Back to Timeline",
                variant = StudioButtonVariant.PRIMARY,
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            )
        }
        return
    }

    val mb = clip.effectiveMotionBlur()
    var activeTab by remember { mutableStateOf(MotionBlurToolTab.STRENGTH) }
    var showAdvanced by remember { mutableStateOf(false) }

    val playheadMs = uiState.timelineState.playheadMs
    val localMs = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
    val evaluated = remember(clip, playheadMs) { KeyframeEngine.evaluateClip(clip, playheadMs) }
    val velocity = remember(clip, localMs) { KeyframeEngine.estimateMotionVelocity(clip, localMs) }

    val hasStrengthKf = clip.keyframes.any { it.property == KeyframeProperty.MOTION_BLUR_STRENGTH && abs(it.timeMs - localMs) <= 80L }
    val hasAngleKf = clip.keyframes.any { it.property == KeyframeProperty.MOTION_BLUR_ANGLE && abs(it.timeMs - localMs) <= 80L }
    val hasZoomKf = clip.keyframes.any { it.property == KeyframeProperty.MOTION_BLUR_ZOOM && abs(it.timeMs - localMs) <= 80L }

    val totalMbKeyframes = clip.keyframes.count { it.property.name.startsWith("MOTION_BLUR_") }

    fun updateCfg(transform: (MotionBlurConfig) -> MotionBlurConfig, recordUndo: Boolean = false) {
        val next = transform(mb)
        viewModel.updateMotionBlurConfig(clip.id, next, recordUndo = recordUndo)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = StudioTokens.SheetRadius, topEnd = StudioTokens.SheetRadius))
            .background(colors.surface)
            .border(
                width = 1.dp,
                color = colors.borderSubtle,
                shape = RoundedCornerShape(topStart = StudioTokens.SheetRadius, topEnd = StudioTokens.SheetRadius)
            )
            .navigationBarsPadding()
            .testTag("motion_blur_studio_panel")
    ) {
        // ── Quick Preview Utility Strip (Before/After, Hold Compare, Preview Quality, Enable Toggle) ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Enable / Disable Motion Blur Switch Pill
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (mb.enabled) colors.accentContainer else colors.surfaceElevated)
                    .border(1.dp, if (mb.enabled) colors.accent else colors.borderSubtle, RoundedCornerShape(10.dp))
                    .clickable {
                        haptic(AurisHaptics.CLICK)
                        updateCfg({ it.copy(enabled = !it.enabled) }, recordUndo = true)
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("motion_blur_enable_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (mb.enabled) colors.accent else colors.textTertiary)
                )
                Text(
                    text = if (mb.enabled) "On" else "Off",
                    style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (mb.enabled) colors.accent else colors.textSecondary
                )
            }

            // Before / After Split Toggle
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (uiState.showMotionBlurBeforeAfter) colors.accentContainer else colors.surfaceElevated)
                    .border(
                        1.dp,
                        if (uiState.showMotionBlurBeforeAfter) colors.accent else colors.borderSubtle,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable {
                        haptic(AurisHaptics.TICK)
                        viewModel.toggleMotionBlurBeforeAfter()
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("motion_blur_before_after_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    Icons.Outlined.Compare,
                    contentDescription = "Before and After",
                    tint = if (uiState.showMotionBlurBeforeAfter) colors.accent else colors.textSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    "Split",
                    style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (uiState.showMotionBlurBeforeAfter) colors.accent else colors.textSecondary
                )
            }

            // Hold-to-Compare Original button
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (uiState.isComparingOriginal) colors.accentContainer else colors.surfaceElevated)
                    .border(
                        1.dp,
                        if (uiState.isComparingOriginal) colors.accent else colors.borderSubtle,
                        RoundedCornerShape(10.dp)
                    )
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                viewModel.setComparingOriginal(true)
                                tryAwaitRelease()
                                viewModel.setComparingOriginal(false)
                            }
                        )
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("motion_blur_compare_hold"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Hold Orig",
                    style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = if (uiState.isComparingOriginal) colors.accent else colors.textSecondary
                )
            }

            Spacer(Modifier.weight(1f))

            // Preview Quality Cycle Pill (Fast / Balanced / High)
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                    .clickable {
                        haptic(AurisHaptics.TICK)
                        val entries = PreviewQuality.entries
                        val next = entries[(entries.indexOf(uiState.previewQuality) + 1) % entries.size]
                        viewModel.setPreviewQuality(next)
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("motion_blur_preview_quality"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Outlined.Speed, null, tint = colors.accent, modifier = Modifier.size(14.dp))
                Text(
                    text = uiState.previewQuality.label,
                    style = typography.mono.copy(fontSize = 10.sp),
                    color = colors.textPrimary
                )
            }
        }

        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)

        // ── Scrollable Active Control Area ──
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 228.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (activeTab) {
                MotionBlurToolTab.STRENGTH -> {
                    KeyframeSliderHeader(
                        label = "Blur strength",
                        valueLabel = "${(evaluated.motionBlurStrength * 100f).roundToInt()}",
                        hasKeyframe = hasStrengthKf,
                        keyframeCount = clip.keyframes.count { it.property == KeyframeProperty.MOTION_BLUR_STRENGTH },
                        onToggleKeyframe = {
                            haptic(AurisHaptics.CLICK)
                            if (!mb.enabled) updateCfg({ it.copy(enabled = true) })
                            viewModel.toggleMotionBlurKeyframe(clip.id, KeyframeProperty.MOTION_BLUR_STRENGTH, evaluated.motionBlurStrength)
                        }
                    )
                    Slider(
                        value = evaluated.motionBlurStrength.coerceIn(0f, 1f),
                        onValueChange = { v ->
                            updateCfg({ it.copy(enabled = true, strength = v) })
                            if (clip.keyframes.any { it.property == KeyframeProperty.MOTION_BLUR_STRENGTH }) {
                                viewModel.addOrUpdateKeyframe(clip.id, KeyframeProperty.MOTION_BLUR_STRENGTH, v, EasingType.EASE_IN_OUT)
                            }
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = colors.border
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("motion_blur_strength_slider")
                    )

                    StudioSliderRow(
                        label = "Blur amount",
                        value = mb.amount,
                        valueRange = 0f..1f,
                        valueLabel = "${(mb.amount * 100f).roundToInt()}%",
                        onValueChange = { v -> updateCfg({ it.copy(enabled = true, amount = v) }) }
                    )
                }

                MotionBlurToolTab.DIRECTION -> {
                    Text("Motion direction", style = typography.labelMedium, color = colors.textSecondary)
                    StudioChipGroup(
                        items = MotionBlurDirection.entries,
                        selectedItem = mb.direction,
                        labelOf = { it.label },
                        onSelect = { dir ->
                            val autoAngle = when (dir) {
                                MotionBlurDirection.HORIZONTAL -> 0f
                                MotionBlurDirection.VERTICAL -> 90f
                                MotionBlurDirection.DIAGONAL -> 45f
                                else -> mb.angleDeg
                            }
                            updateCfg({ it.copy(enabled = true, direction = dir, angleDeg = autoAngle) }, recordUndo = true)
                        },
                        modifier = Modifier.testTag("motion_blur_direction_chips")
                    )

                    KeyframeSliderHeader(
                        label = if (mb.direction == MotionBlurDirection.AUTO) {
                            "Auto vector (${velocity.angleDeg.roundToInt()}°) · Offset"
                        } else {
                            "Directional angle"
                        },
                        valueLabel = "${evaluated.motionBlurAngle.roundToInt()}°",
                        hasKeyframe = hasAngleKf,
                        keyframeCount = clip.keyframes.count { it.property == KeyframeProperty.MOTION_BLUR_ANGLE },
                        onToggleKeyframe = {
                            haptic(AurisHaptics.CLICK)
                            if (!mb.enabled) updateCfg({ it.copy(enabled = true) })
                            viewModel.toggleMotionBlurKeyframe(clip.id, KeyframeProperty.MOTION_BLUR_ANGLE, evaluated.motionBlurAngle)
                        }
                    )
                    Slider(
                        value = evaluated.motionBlurAngle.coerceIn(0f, 360f),
                        onValueChange = { deg ->
                            updateCfg({ it.copy(enabled = true, angleDeg = deg) })
                            if (clip.keyframes.any { it.property == KeyframeProperty.MOTION_BLUR_ANGLE }) {
                                viewModel.addOrUpdateKeyframe(clip.id, KeyframeProperty.MOTION_BLUR_ANGLE, deg, EasingType.EASE_IN_OUT)
                            }
                        },
                        valueRange = 0f..360f,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = colors.border
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("motion_blur_angle_slider")
                    )
                }

                MotionBlurToolTab.SHUTTER -> {
                    Text("Shutter angle", style = typography.labelMedium, color = colors.textSecondary)
                    StudioChipGroup(
                        items = listOf(45f, 90f, 180f, 270f, 360f),
                        selectedItem = mb.shutterAngle,
                        labelOf = { "${it.toInt()}°" },
                        onSelect = { angle -> updateCfg({ it.copy(enabled = true, shutterAngle = angle) }, recordUndo = true) },
                        modifier = Modifier.testTag("motion_blur_shutter_chips")
                    )
                    Text("Motion sampling", style = typography.labelMedium, color = colors.textSecondary)
                    StudioChipGroup(
                        items = MotionSamplingQuality.entries,
                        selectedItem = mb.sampling,
                        labelOf = { "${it.label} (${it.samples}x)" },
                        onSelect = { q -> updateCfg({ it.copy(enabled = true, sampling = q) }, recordUndo = true) },
                        modifier = Modifier.testTag("motion_blur_sampling_chips")
                    )
                }

                MotionBlurToolTab.SMOOTHNESS -> {
                    StudioSliderRow(
                        label = "Smoothness",
                        value = mb.smoothness,
                        valueRange = 0f..1f,
                        valueLabel = "${(mb.smoothness * 100f).roundToInt()}%",
                        onValueChange = { v -> updateCfg({ it.copy(enabled = true, smoothness = v) }) }
                    )
                    StudioSliderRow(
                        label = "Speed sensitivity",
                        value = mb.speedSensitivity,
                        valueRange = 0f..1f,
                        valueLabel = "${(mb.speedSensitivity * 100f).roundToInt()}%",
                        onValueChange = { v -> updateCfg({ it.copy(enabled = true, speedSensitivity = v) }) }
                    )
                    StudioHintLine("Auto-scales blur using clip playback speed (${String.format("%.1f", clip.speed)}x) and transform keyframe motion.")
                }

                MotionBlurToolTab.ZOOM -> {
                    KeyframeSliderHeader(
                        label = "Zoom blur",
                        valueLabel = "${(evaluated.motionBlurZoom * 100f).roundToInt()}%",
                        hasKeyframe = hasZoomKf,
                        keyframeCount = clip.keyframes.count { it.property == KeyframeProperty.MOTION_BLUR_ZOOM },
                        onToggleKeyframe = {
                            haptic(AurisHaptics.CLICK)
                            if (!mb.enabled) updateCfg({ it.copy(enabled = true) })
                            viewModel.toggleMotionBlurKeyframe(clip.id, KeyframeProperty.MOTION_BLUR_ZOOM, evaluated.motionBlurZoom)
                        }
                    )
                    Slider(
                        value = evaluated.motionBlurZoom.coerceIn(0f, 1f),
                        onValueChange = { v ->
                            updateCfg({ it.copy(enabled = true, zoomBlur = v) })
                            if (clip.keyframes.any { it.property == KeyframeProperty.MOTION_BLUR_ZOOM }) {
                                viewModel.addOrUpdateKeyframe(clip.id, KeyframeProperty.MOTION_BLUR_ZOOM, v, EasingType.EASE_IN_OUT)
                            }
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = colors.border
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("motion_blur_zoom_slider")
                    )
                    StudioHintLine("Pulls directional streaks radially from center — great for speed ramps and punch-ins.")
                }

                MotionBlurToolTab.BLEND -> {
                    StudioSliderRow(
                        label = "Original vs Blurred blend",
                        value = mb.blend,
                        valueRange = 0f..1f,
                        valueLabel = "${(mb.blend * 100f).roundToInt()}%",
                        onValueChange = { v -> updateCfg({ it.copy(enabled = true, blend = v) }) }
                    )
                    StudioHintLine("0% = crisp original footage · 100% = full GPU motion blur mix.")
                }
            }

            // ── Expandable Advanced Settings & Timeline Clip Actions ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                    .clickable {
                        haptic(AurisHaptics.TICK)
                        showAdvanced = !showAdvanced
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .testTag("motion_blur_advanced_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Tune, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (totalMbKeyframes > 0) "Advanced & clip actions · $totalMbKeyframes KF" else "Advanced & clip actions",
                        style = typography.labelLarge,
                        color = colors.textPrimary
                    )
                }
                Icon(
                    if (showAdvanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = "Toggle advanced",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(
                visible = showAdvanced,
                enter = expandVertically(tween(200)),
                exit = shrinkVertically(tween(180))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StudioActionButton(
                            text = "Copy",
                            icon = Icons.Outlined.ContentCopy,
                            variant = StudioButtonVariant.SECONDARY,
                            onClick = { viewModel.copyMotionBlurFromClip(clip.id) },
                            modifier = Modifier.weight(1f).testTag("motion_blur_copy_button")
                        )
                        StudioActionButton(
                            text = "Paste",
                            icon = Icons.Outlined.ContentPaste,
                            variant = StudioButtonVariant.SECONDARY,
                            enabled = uiState.hasCopiedMotionBlur,
                            onClick = { viewModel.pasteMotionBlurToClip(clip.id) },
                            modifier = Modifier.weight(1f).testTag("motion_blur_paste_button")
                        )
                    }
                    StudioActionButton(
                        text = "Remove Motion Blur (keep video)",
                        icon = Icons.Outlined.DeleteOutline,
                        variant = StudioButtonVariant.DANGER,
                        enabled = mb.enabled || totalMbKeyframes > 0,
                        onClick = { viewModel.clearMotionBlur(clip.id) },
                        modifier = Modifier.fillMaxWidth().testTag("motion_blur_remove_button")
                    )
                    StudioHintLine(
                        "Export runs a real OpenGL ES multi-sample directional/radial/zoom shader at full video resolution with keyframe interpolation. " +
                            "Auto mode tracks clip transform keyframes and speed (per-pixel dense optical flow is not available on mobile)."
                    )
                }
            }
        }

        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)

        // ── Horizontal Tool Selector (Strength, Direction, Shutter, Smoothness, Zoom, Blend) ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MotionBlurToolTab.entries.forEach { tab ->
                val selected = activeTab == tab
                val bg by animateColorAsState(
                    targetValue = if (selected) colors.accentContainer else Color.Transparent,
                    animationSpec = tween(160),
                    label = "mbTabBg"
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) colors.accent else colors.textSecondary,
                    animationSpec = tween(160),
                    label = "mbTabFg"
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 66.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .border(
                            width = if (selected) 1.dp else 0.dp,
                            color = if (selected) colors.accent.copy(alpha = 0.55f) else Color.Transparent,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            activeTab = tab
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("mb_tab_${tab.name.lowercase()}")
                ) {
                    Icon(tab.icon, contentDescription = tab.label, tint = fg, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = tab.label,
                        style = typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = fg,
                        maxLines = 1
                    )
                }
            }
        }

        // ── Bottom Apply / Done Bar ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 10.dp, top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (mb.isActive) {
                        "${mb.direction.label} · ${(evaluated.motionBlurStrength * 100f).roundToInt()} · ${mb.shutterAngle.toInt()}°"
                    } else "Motion blur off",
                    style = typography.mono.copy(fontSize = 11.sp),
                    color = if (mb.isActive) colors.accent else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${mb.sampling.label} (${mb.sampling.samples}x) · ${formatTimecode(playheadMs)}",
                    style = typography.caption,
                    color = colors.textTertiary,
                    maxLines = 1
                )
            }
            StudioActionButton(
                text = "Apply",
                icon = Icons.Outlined.Check,
                variant = StudioButtonVariant.PRIMARY,
                onClick = {
                    haptic(AurisHaptics.CLICK)
                    if (mb.isActive) {
                        viewModel.updateMotionBlurConfig(clip.id, mb.copy(generated = true), recordUndo = true)
                    }
                    onApplyDone()
                },
                modifier = Modifier.width(124.dp).testTag("motion_blur_apply_button")
            )
        }
    }
}

/**
 * Clean Top Header Bar when Motion Blur Studio mode is active (Back | Motion Blur | Reset).
 */
@Composable
fun MotionBlurTopBar(
    onBack: () -> Unit,
    onReset: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(StudioTokens.TopBarHeight)
            .background(colors.background)
            .padding(horizontal = 8.dp)
    ) {
        IconButton(
            onClick = {
                haptic(AurisHaptics.TICK)
                onBack()
            },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(StudioTokens.MinTouchTarget)
                .testTag("motion_blur_back_button")
        ) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
        }

        Row(
            modifier = Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Outlined.BlurOn, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
            Text(
                text = "Motion Blur",
                style = typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary
            )
        }

        TextButton(
            onClick = {
                haptic(AurisHaptics.CLICK)
                onReset()
            },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
                .testTag("motion_blur_reset_button")
        ) {
            Text(
                text = "Reset",
                style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textSecondary
            )
        }
    }
}

@Composable
private fun KeyframeSliderHeader(
    label: String,
    valueLabel: String,
    hasKeyframe: Boolean,
    keyframeCount: Int,
    onToggleKeyframe: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = valueLabel,
                style = typography.mono,
                color = colors.accent
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (hasKeyframe) colors.accentContainer else colors.surfaceElevated)
                    .border(
                        1.dp,
                        if (hasKeyframe) colors.accent else colors.borderSubtle,
                        RoundedCornerShape(8.dp)
                    )
                    .clickable(onClick = onToggleKeyframe)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    Icons.Outlined.Diamond,
                    contentDescription = if (hasKeyframe) "Remove keyframe" else "Add keyframe",
                    tint = if (hasKeyframe) colors.accent else colors.textSecondary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (keyframeCount > 0) "$keyframeCount" else "KF",
                    style = typography.mono.copy(fontSize = 10.sp),
                    color = if (hasKeyframe) colors.accent else colors.textSecondary
                )
            }
        }
    }
}
