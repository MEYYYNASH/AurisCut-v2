package com.auriscut.app.ui.screens.editor.panels

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auriscut.app.data.model.*
import com.auriscut.app.ui.components.AurisHaptics
import com.auriscut.app.ui.components.SlidingSegmentedControl
import com.auriscut.app.ui.components.rememberAurisHaptics
import com.auriscut.app.ui.screens.editor.EditorViewModel
import com.auriscut.app.ui.theme.AURISColorScheme
import com.auriscut.app.ui.theme.AURISSpacing
import com.auriscut.app.ui.theme.AURISTypography
import kotlin.math.roundToInt

// ── Adjust Panel (Dedicated Color Adjustments: Brightness, Contrast, Saturation, Exposure, Temp, Sharpen, Highlights, Shadows) ──
@Composable
internal fun AdjustPanel(
    selectedClip: Clip?,
    isComparing: Boolean,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        PanelEmptyMessage("Select a video or photo clip to adjust color", colors, typography)
        return
    }

    val haptic = rememberAurisHaptics()
    var grade by remember(selectedClip.id, selectedClip.colorGrade) { mutableStateOf(selectedClip.colorGrade) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PanelPill("Auto", Icons.Outlined.AutoFixHigh, colors, typography) {
                haptic(AurisHaptics.TICK)
                viewModel.autoColorClip(selectedClip.id)
            }
            PanelPill(
                label = if (isComparing) "Original" else "Compare",
                icon = Icons.Outlined.Compare,
                colors = colors,
                typography = typography,
                highlighted = isComparing
            ) {
                haptic(AurisHaptics.TICK)
                viewModel.setComparingOriginal(!isComparing)
            }
            Spacer(Modifier.weight(1f))
            PanelPill("Reset", Icons.Outlined.RestartAlt, colors, typography) {
                haptic(AurisHaptics.TICK)
                grade = ColorGrade()
                viewModel.resetColorGrade(selectedClip.id)
            }
        }

        PanelSlider("Brightness", grade.brightness, -1f..1f, "${(grade.brightness * 100).roundToInt()}", colors, typography) {
            grade = grade.copy(brightness = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        PanelSlider("Contrast", grade.contrast, -1f..1f, "${(grade.contrast * 100).roundToInt()}", colors, typography) {
            grade = grade.copy(contrast = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        PanelSlider("Saturation", grade.saturation, -1f..1f, "${(grade.saturation * 100).roundToInt()}", colors, typography) {
            grade = grade.copy(saturation = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        PanelSlider("Exposure", grade.exposure, -1f..1f, "${(grade.exposure * 100).roundToInt()}", colors, typography) {
            grade = grade.copy(exposure = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        PanelSlider("Temp", grade.temperature, -1f..1f, "${(grade.temperature * 100).roundToInt()}", colors, typography) {
            grade = grade.copy(temperature = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        PanelSlider("Sharpen", grade.sharpen, 0f..1f, "${(grade.sharpen * 100).roundToInt()}", colors, typography) {
            grade = grade.copy(sharpen = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        PanelSlider("Highlights", grade.highlights, -1f..1f, "${(grade.highlights * 100).roundToInt()}", colors, typography) {
            grade = grade.copy(highlights = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        PanelSlider("Shadows", grade.shadows, -1f..1f, "${(grade.shadows * 100).roundToInt()}", colors, typography) {
            grade = grade.copy(shadows = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        PanelSlider("Fade", grade.fade, 0f..1f, "${(grade.fade * 100).roundToInt()}", colors, typography) {
            grade = grade.copy(fade = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        PanelSlider("Vignette", grade.vignette, 0f..1f, "${(grade.vignette * 100).roundToInt()}", colors, typography) {
            grade = grade.copy(vignette = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
    }
}

// ── Crop Panel ─────────────────────────────────────────────────────────────────
@Composable
internal fun CropPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        PanelEmptyMessage("Select a video or photo clip to crop", colors, typography)
        return
    }

    val haptic = rememberAurisHaptics()
    var left by remember(selectedClip.id, selectedClip.transform.cropLeft) { mutableStateOf(selectedClip.transform.cropLeft) }
    var right by remember(selectedClip.id, selectedClip.transform.cropRight) { mutableStateOf(selectedClip.transform.cropRight) }
    var top by remember(selectedClip.id, selectedClip.transform.cropTop) { mutableStateOf(selectedClip.transform.cropTop) }
    var bottom by remember(selectedClip.id, selectedClip.transform.cropBottom) { mutableStateOf(selectedClip.transform.cropBottom) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Drag handles on preview or fine-tune", style = typography.caption, color = colors.teal)
            PanelPill("Reset", Icons.Outlined.RestartAlt, colors, typography) {
                haptic(AurisHaptics.TICK)
                left = 0f; top = 0f; right = 0f; bottom = 0f
                viewModel.updateClipCrop(selectedClip.id, 0f, 0f, 0f, 0f)
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val presets = listOf(
                "Original" to listOf(0f, 0f, 0f, 0f),
                "Tight 10%" to listOf(0.10f, 0.10f, 0.10f, 0.10f),
                "Cinema 2.39" to listOf(0f, 0.16f, 0f, 0.16f),
                "Square" to listOf(0.14f, 0f, 0.14f, 0f),
                "Portrait" to listOf(0.22f, 0f, 0.22f, 0f)
            )
            items(presets) { (name, vals) ->
                PanelPill(name, Icons.Outlined.Crop, colors, typography) {
                    haptic(AurisHaptics.TICK)
                    left = vals[0]; top = vals[1]; right = vals[2]; bottom = vals[3]
                    viewModel.updateClipCrop(selectedClip.id, left, top, right, bottom)
                }
            }
        }

        PanelSlider("Left", left, 0f..0.45f, "${(left * 100).roundToInt()}%", colors, typography) {
            left = it; viewModel.updateClipCrop(selectedClip.id, left, top, right, bottom)
        }
        PanelSlider("Right", right, 0f..0.45f, "${(right * 100).roundToInt()}%", colors, typography) {
            right = it; viewModel.updateClipCrop(selectedClip.id, left, top, right, bottom)
        }
        PanelSlider("Top", top, 0f..0.45f, "${(top * 100).roundToInt()}%", colors, typography) {
            top = it; viewModel.updateClipCrop(selectedClip.id, left, top, right, bottom)
        }
        PanelSlider("Bottom", bottom, 0f..0.45f, "${(bottom * 100).roundToInt()}%", colors, typography) {
            bottom = it; viewModel.updateClipCrop(selectedClip.id, left, top, right, bottom)
        }
    }
}

// ── Animation Panel ────────────────────────────────────────────────────────────
@Composable
internal fun AnimationPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        PanelEmptyMessage("Select a clip to apply an entrance animation", colors, typography)
        return
    }
    val haptic = rememberAurisHaptics()
    var durationMs by remember(selectedClip.id, selectedClip.clipAnimationDurationMs) {
        mutableStateOf(selectedClip.clipAnimationDurationMs.toFloat().coerceIn(150f, 3000f))
    }
    var intensity by remember(selectedClip.id, selectedClip.clipAnimationIntensity) {
        mutableStateOf(selectedClip.clipAnimationIntensity.coerceIn(0.1f, 2f))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Entrance Animation & Custom Timing", style = typography.labelMedium, color = colors.textSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ClipAnimation.entries) { anim ->
                val active = selectedClip.clipAnimation == anim
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) colors.accentContainer else colors.surface)
                        .border(1.dp, if (active) colors.accent else colors.borderSubtle, RoundedCornerShape(14.dp))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            viewModel.updateClipAnimation(selectedClip.id, anim)
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("clip_anim_${anim.name.lowercase()}")
                ) {
                    Text(
                        anim.label,
                        style = typography.labelLarge.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium),
                        color = if (active) colors.accentLight else colors.textSecondary
                    )
                }
            }
        }
        if (selectedClip.clipAnimation != ClipAnimation.NONE) {
            PanelSlider(
                label = "Duration",
                value = durationMs,
                range = 150f..3000f,
                valueText = String.format("%.2fs", durationMs / 1000f),
                colors = colors,
                typography = typography
            ) {
                durationMs = it
                viewModel.updateClipAnimationParams(selectedClip.id, it.toLong(), intensity)
            }
            PanelSlider(
                label = "Intensity",
                value = intensity,
                range = 0.1f..2.0f,
                valueText = "${(intensity * 100).roundToInt()}%",
                colors = colors,
                typography = typography
            ) {
                intensity = it
                viewModel.updateClipAnimationParams(selectedClip.id, durationMs.toLong(), it)
            }
        }
    }
}

// ── Stabilize Panel ────────────────────────────────────────────────────────────
@Composable
internal fun StabilizePanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        PanelEmptyMessage("Select a video clip to configure stabilization", colors, typography)
        return
    }
    var strength by remember(selectedClip.id, selectedClip.stabilizeStrength, selectedClip.stabilizeLevel) {
        val initial = if (selectedClip.stabilizeStrength > 0f) selectedClip.stabilizeStrength else when (selectedClip.stabilizeLevel) {
            StabilizeLevel.OFF -> 0f
            StabilizeLevel.STANDARD -> 0.35f
            StabilizeLevel.CINEMA -> 0.70f
        }
        mutableStateOf(initial)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Electronic Stabilization", style = typography.labelMedium, color = colors.textSecondary)
        SlidingSegmentedControl(
            items = StabilizeLevel.entries,
            selectedItem = selectedClip.stabilizeLevel,
            labelOf = { it.label },
            onSelect = {
                strength = when (it) {
                    StabilizeLevel.OFF -> 0f
                    StabilizeLevel.STANDARD -> 0.35f
                    StabilizeLevel.CINEMA -> 0.70f
                }
                viewModel.updateClipStabilize(selectedClip.id, it)
            },
            modifier = Modifier.fillMaxWidth()
        )
        PanelSlider(
            label = "Strength",
            value = strength,
            range = 0f..1f,
            valueText = "${(strength * 100).roundToInt()}%",
            colors = colors,
            typography = typography
        ) {
            strength = it
            viewModel.updateClipStabilizeStrength(selectedClip.id, it)
        }
        Text(
            text = "Custom crop margin: +${(strength * 25f).roundToInt()}% zoom compensation for handheld motion.",
            style = typography.caption,
            color = colors.textTertiary
        )
    }
}

// ── Mask Panel ─────────────────────────────────────────────────────────────────
@Composable
internal fun MaskPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        PanelEmptyMessage("Select a video or photo clip to apply a mask", colors, typography)
        return
    }
    val haptic = rememberAurisHaptics()
    var cx by remember(selectedClip.id, selectedClip.maskCenterX) { mutableStateOf(selectedClip.maskCenterX) }
    var cy by remember(selectedClip.id, selectedClip.maskCenterY) { mutableStateOf(selectedClip.maskCenterY) }
    var scale by remember(selectedClip.id, selectedClip.maskScale) { mutableStateOf(selectedClip.maskScale) }
    var feather by remember(selectedClip.id, selectedClip.maskFeather) { mutableStateOf(selectedClip.maskFeather) }
    var rotation by remember(selectedClip.id, selectedClip.maskRotation) { mutableStateOf(selectedClip.maskRotation) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (selectedClip.maskShape == MaskShape.NONE) "Shape & Framing Mask" else "Drag & pinch mask on preview",
                style = typography.caption,
                color = if (selectedClip.maskShape == MaskShape.NONE) colors.textSecondary else colors.teal
            )
            if (selectedClip.maskShape != MaskShape.NONE) {
                PanelPill("Reset", Icons.Outlined.RestartAlt, colors, typography) {
                    haptic(AurisHaptics.TICK)
                    cx = 0.5f; cy = 0.5f; scale = 0.78f; feather = 0.25f; rotation = 0f
                    viewModel.updateClipMaskParams(selectedClip.id, cx, cy, scale, feather, rotation)
                }
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(MaskShape.entries) { shape ->
                val active = selectedClip.maskShape == shape
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) colors.accentContainer else colors.surface)
                        .border(1.dp, if (active) colors.accent else colors.borderSubtle, RoundedCornerShape(14.dp))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            viewModel.updateClipMask(selectedClip.id, shape)
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("clip_mask_${shape.name.lowercase()}")
                ) {
                    Text(
                        shape.label,
                        style = typography.labelLarge.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium),
                        color = if (active) colors.accentLight else colors.textSecondary
                    )
                }
            }
        }
        if (selectedClip.maskShape != MaskShape.NONE) {
            PanelSlider("Size", scale, 0.2f..1.5f, "${(scale * 100).roundToInt()}%", colors, typography) {
                scale = it; viewModel.updateClipMaskParams(selectedClip.id, cx, cy, scale, feather, rotation)
            }
            PanelSlider("Feather", feather, 0f..1f, "${(feather * 100).roundToInt()}%", colors, typography) {
                feather = it; viewModel.updateClipMaskParams(selectedClip.id, cx, cy, scale, feather, rotation)
            }
            PanelSlider("Pos X", cx, 0.05f..0.95f, "${((cx - 0.5f) * 200).roundToInt()}%", colors, typography) {
                cx = it; viewModel.updateClipMaskParams(selectedClip.id, cx, cy, scale, feather, rotation)
            }
            PanelSlider("Pos Y", cy, 0.05f..0.95f, "${((cy - 0.5f) * 200).roundToInt()}%", colors, typography) {
                cy = it; viewModel.updateClipMaskParams(selectedClip.id, cx, cy, scale, feather, rotation)
            }
            PanelSlider("Rotate", rotation, -180f..180f, "${rotation.roundToInt()}°", colors, typography) {
                rotation = it; viewModel.updateClipMaskParams(selectedClip.id, cx, cy, scale, feather, rotation)
            }
        }
    }
}

// ── Overlay Panel ──────────────────────────────────────────────────────────────
@Composable
internal fun OverlayPanel(
    selectedClip: Clip?,
    onPickOverlayVideo: () -> Unit,
    onPickPhoto: () -> Unit,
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
            PanelPill("Add Video Overlay", Icons.Outlined.Layers, colors, typography, highlighted = true) {
                haptic(AurisHaptics.CLICK)
                onPickOverlayVideo()
            }
            PanelPill("Add Photo", Icons.Outlined.Photo, colors, typography) {
                haptic(AurisHaptics.TICK)
                onPickPhoto()
            }
        }

        if (selectedClip != null) {
            var opacity by remember(selectedClip.id, selectedClip.opacity) { mutableStateOf(selectedClip.opacity) }
            PanelSlider("Opacity", opacity, 0f..1f, "${(opacity * 100).roundToInt()}%", colors, typography) {
                opacity = it
                viewModel.updateClipOpacity(selectedClip.id, it)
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
}

@Composable
private fun PanelSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    colors: AURISColorScheme,
    typography: AURISTypography,
    onValueChange: (Float) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = typography.labelSmall, color = colors.textSecondary, modifier = Modifier.width(80.dp))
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
        Text(valueText, style = typography.mono.copy(fontSize = 10.sp), color = colors.textTertiary, modifier = Modifier.width(46.dp))
    }
}

@Composable
private fun PanelPill(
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
private fun PanelEmptyMessage(message: String, colors: AURISColorScheme, typography: AURISTypography) {
    Box(modifier = Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.Center) {
        Text(message, style = typography.bodySmall, color = colors.textTertiary)
    }
}
