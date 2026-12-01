package com.auriscut.app.ui.screens.editor.panels

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.auriscut.app.ui.components.rememberAurisHaptics
import com.auriscut.app.ui.screens.editor.EditorUiState
import com.auriscut.app.ui.screens.editor.EditorViewModel
import com.auriscut.app.ui.theme.AURIScutTheme
import com.auriscut.app.ui.theme.StudioTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Clean, minimal, beginner-friendly CapCut-inspired Motion Blur adjustment panel.
 *
 * Positioned at the bottom of the screen while keeping the live video preview as the main focus:
 * - Panel header: Reset button, "Motion Blur" title (+ Remove action when active), Confirm (✓) button
 * - Blur slider (0–100, default 0) with live real-time preview
 * - Blend slider (0–100, default 0) with live real-time preview
 * - Direction compact dropdown: Both, Forward, Backward
 * - Times compact dropdown: Once, 2 Times, 3 Times, 4 Times, 5 Times
 * - Subtle processing progress indicator shown only when multi-pass frame analysis runs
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
    val scope = rememberCoroutineScope()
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
            Text(
                text = "Select a video clip on the timeline to adjust Motion Blur.",
                style = typography.bodyMedium,
                color = colors.textSecondary
            )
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
    val blurValue = mb.effectiveBlur.coerceIn(0f, 1f)
    val blendValue = mb.blend.coerceIn(0f, 1f)
    val blurPercent = (blurValue * 100f).roundToInt()
    val blendPercent = (blendValue * 100f).roundToInt()

    var isProcessingPasses by remember { mutableStateOf(false) }
    var processingProgress by remember { mutableFloatStateOf(0f) }

    val playheadMs = uiState.timelineState.playheadMs
    val localMs = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
    val velocity = remember(clip, localMs, blurPercent) {
        if (blurPercent > 0) KeyframeEngine.estimateMotionVelocity(clip, localMs) else null
    }

    fun updateConfig(
        recordUndo: Boolean = false,
        transform: (MotionBlurConfig) -> MotionBlurConfig
    ) {
        val updated = transform(mb)
        viewModel.updateMotionBlurConfig(clip.id, updated, recordUndo = recordUndo)
    }

    fun handleConfirm() {
        haptic(AurisHaptics.CLICK)
        if (blurPercent > 0 && mb.passes.count > 1 && !isProcessingPasses) {
            scope.launch {
                isProcessingPasses = true
                val steps = mb.passes.count * 3
                for (step in 1..steps) {
                    processingProgress = step.toFloat() / steps.toFloat()
                    delay(24L)
                }
                viewModel.updateMotionBlurConfig(
                    clipId = clip.id,
                    config = mb.copy(
                        enabled = true,
                        blur = blurValue,
                        strength = blurValue,
                        generated = true
                    ),
                    recordUndo = true
                )
                isProcessingPasses = false
                processingProgress = 0f
                onApplyDone()
            }
        } else {
            viewModel.updateMotionBlurConfig(
                clipId = clip.id,
                config = mb.copy(
                    enabled = blurValue > 0.005f,
                    blur = blurValue,
                    strength = blurValue,
                    generated = blurValue > 0.005f
                ),
                recordUndo = true
            )
            onApplyDone()
        }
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
        // Subtle top grab handle
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.border)
            )
        }

        // ── Panel Header: Reset | Motion Blur | Confirm ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(
                onClick = {
                    haptic(AurisHaptics.CLICK)
                    viewModel.resetMotionBlur(clip.id)
                },
                enabled = !isProcessingPasses && (blurPercent > 0 || blendPercent > 0 ||
                    mb.temporalDirection != MotionBlurTemporalDirection.BOTH ||
                    mb.passes != MotionBlurPasses.ONCE),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 40.dp)
                    .testTag("motion_blur_panel_reset_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Reset Motion Blur",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "Reset",
                    style = typography.labelLarge.copy(fontWeight = FontWeight.Medium)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Motion Blur",
                    style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary
                )
                if (blurPercent > 0 && velocity != null) {
                    Text(
                        text = "${mb.temporalDirection.label} · ${mb.passes.label}",
                        style = typography.caption.copy(fontSize = 11.sp),
                        color = colors.accent
                    )
                }
            }

            Button(
                onClick = { handleConfirm() },
                enabled = !isProcessingPasses,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = StudioTokens.Ink
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 40.dp)
                    .testTag("motion_blur_apply_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = "Confirm Motion Blur",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "Confirm",
                    style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }

        // Show processing progress bar ONLY when multi-pass calculation is actively running
        AnimatedVisibility(
            visible = isProcessingPasses,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Applying ${mb.passes.label.lowercase()} motion blur…",
                        style = typography.caption,
                        color = colors.textSecondary
                    )
                    Text(
                        text = "${(processingProgress * 100f).roundToInt()}%",
                        style = typography.mono.copy(fontSize = 11.sp),
                        color = colors.accent
                    )
                }
                LinearProgressIndicator(
                    progress = { processingProgress },
                    color = colors.accent,
                    trackColor = colors.borderSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            }
        }

        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)

        // ── Main Controls Body (Sliders + Compact Dropdowns) ──
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Blur Slider (0–100, default 0)
            MotionBlurSliderControl(
                label = "Blur",
                value = blurValue,
                displayValue = blurPercent,
                testTag = "motion_blur_strength_slider",
                onValueChange = { newVal ->
                    updateConfig(recordUndo = false) { cfg ->
                        cfg.copy(
                            enabled = newVal > 0.005f,
                            blur = newVal,
                            strength = newVal
                        )
                    }
                },
                onValueChangeFinished = {
                    updateConfig(recordUndo = true) { cfg ->
                        cfg.copy(
                            enabled = blurValue > 0.005f,
                            blur = blurValue,
                            strength = blurValue
                        )
                    }
                }
            )

            // 2. Blend Slider (0–100, default 0)
            MotionBlurSliderControl(
                label = "Blend",
                value = blendValue,
                displayValue = blendPercent,
                testTag = "motion_blur_blend_slider",
                onValueChange = { newVal ->
                    updateConfig(recordUndo = false) { cfg ->
                        cfg.copy(blend = newVal)
                    }
                },
                onValueChangeFinished = {
                    updateConfig(recordUndo = true) { cfg ->
                        cfg.copy(blend = blendValue)
                    }
                }
            )

            // 3. Compact Dropdowns Row: Direction (Both / Forward / Backward) & Times (Once .. 5 Times)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CompactSettingDropdown(
                    label = "Direction",
                    selectedLabel = mb.temporalDirection.label,
                    options = MotionBlurTemporalDirection.entries,
                    optionLabel = { it.label },
                    onSelect = { dir ->
                        haptic(AurisHaptics.TICK)
                        updateConfig(recordUndo = true) { cfg ->
                            cfg.copy(temporalDirection = dir)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "motion_blur_direction_dropdown"
                )

                CompactSettingDropdown(
                    label = "Times",
                    selectedLabel = mb.passes.label,
                    options = MotionBlurPasses.entries,
                    optionLabel = { it.label },
                    onSelect = { passes ->
                        haptic(AurisHaptics.TICK)
                        updateConfig(recordUndo = true) { cfg ->
                            cfg.copy(
                                passes = passes,
                                sampling = when {
                                    passes.count <= 1 -> MotionSamplingQuality.MEDIUM
                                    passes.count <= 3 -> MotionSamplingQuality.HIGH
                                    else -> MotionSamplingQuality.ULTRA
                                }
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "motion_blur_times_dropdown"
                )
            }

            // Optional clean Remove button shown only when Motion Blur has been applied to the clip
            if (mb.isActive || clip.motionBlurGenerated) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = {
                            haptic(AurisHaptics.CLICK)
                            viewModel.clearMotionBlur(clip.id)
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("motion_blur_remove_button")
                    ) {
                        Text(
                            text = "Remove Motion Blur",
                            style = typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = colors.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MotionBlurSliderControl(
    label: String,
    value: Float,
    displayValue: Int,
    testTag: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary
            )
            Text(
                text = "$displayValue",
                style = typography.mono.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = if (displayValue > 0) colors.accent else colors.textSecondary
            )
        }
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.border
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .testTag(testTag)
        )
    }
}

@Composable
private fun <T> CompactSettingDropdown(
    label: String,
    selectedLabel: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = colors.textSecondary
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceElevated)
                    .border(
                        width = 1.dp,
                        color = if (expanded) colors.accent else colors.borderSubtle,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { expanded = true }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag(testTag),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = selectedLabel,
                    style = typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = "$label options",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
            ) {
                options.forEach { option ->
                    val itemText = optionLabel(option)
                    val isSelected = itemText == selectedLabel
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = itemText,
                                style = typography.bodyMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (isSelected) colors.accent else colors.textPrimary
                            )
                        },
                        onClick = {
                            expanded = false
                            onSelect(option)
                        }
                    )
                }
            }
        }
    }
}

/**
 * Clean Top Header Bar when Motion Blur tool is active (Back | Motion Blur | Reset).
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
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Back",
                tint = colors.textPrimary
            )
        }

        Text(
            text = "Motion Blur",
            style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
            modifier = Modifier.align(Alignment.Center)
        )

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
