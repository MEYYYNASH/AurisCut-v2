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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auriscut.app.data.model.*
import com.auriscut.app.engine.MotionBlurFrameEngine
import com.auriscut.app.ui.components.AurisHaptics
import com.auriscut.app.ui.components.StudioActionButton
import com.auriscut.app.ui.components.StudioButtonVariant
import com.auriscut.app.ui.components.rememberAurisHaptics
import com.auriscut.app.ui.screens.editor.EditorUiState
import com.auriscut.app.ui.screens.editor.EditorViewModel
import com.auriscut.app.ui.theme.AURIScutTheme
import com.auriscut.app.ui.theme.StudioTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * CapCut-inspired Motion Blur adjustment panel for AURIScut.
 *
 * Layout:
 * - Video preview remains at the top as the main focus.
 * - Bottom panel header: Reset on the left, "Motion Blur" centered, Confirm on the right.
 * - Four controls:
 *   1. Blur slider (0–100, default 0) + tap value for precise numeric input
 *   2. Blend slider (0–100, default 0) + tap value for precise numeric input
 *   3. Direction dropdown (Forward, Backward, Both; default Both)
 *   4. Times dropdown (1 Time, 2 Times, 4 Times, 6 Times; default 1 Time)
 * - Strictly available only when a video clip is selected; displays a clear explanation if a
 *   non-video item (image, sticker, text, audio) or no item is selected.
 * - Cancellable frame-based motion analysis & multi-pass processing on Confirm.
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clip = uiState.selectedClip

    var processingJob by remember { mutableStateOf<Job?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var processingProgress by remember { mutableFloatStateOf(0f) }

    // Precise numeric input dialog state ("Blur" or "Blend")
    var numericInputTarget by remember { mutableStateOf<String?>(null) }
    var numericInputText by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose {
            processingJob?.cancel()
        }
    }

    BackHandler {
        if (isProcessing) {
            processingJob?.cancel()
            isProcessing = false
            processingProgress = 0f
        } else {
            onBack()
        }
    }

    // 1. Availability Check: Only video clips support Motion Blur
    if (clip == null || clip.type != ClipType.VIDEO) {
        val disabledReason = if (clip == null) {
            "Select a video clip on the timeline to enable Motion Blur."
        } else {
            clip.motionBlurDisabledReason()
                ?: "Motion Blur is only available for video clips."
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
                .padding(20.dp)
                .testTag("motion_blur_disabled_panel"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.BlurOn,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = "Motion Blur Unavailable",
                style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary
            )
            Text(
                text = disabledReason,
                style = typography.bodySmall,
                color = colors.textSecondary
            )
            StudioActionButton(
                text = "Return to Timeline",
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
    val blurPercent = (blurValue * 100f).roundToInt().coerceIn(0, 100)
    val blendPercent = (blendValue * 100f).roundToInt().coerceIn(0, 100)
    val resolvedDirection = mb.resolvedDirection
    val resolvedPasses = mb.resolvedPasses

    fun updateConfig(
        recordUndo: Boolean = false,
        transform: (MotionBlurConfig) -> MotionBlurConfig
    ) {
        val updated = transform(mb)
        viewModel.updateMotionBlurConfig(clip.id, updated, recordUndo = recordUndo)
    }

    fun cancelProcessing() {
        haptic(AurisHaptics.TICK)
        processingJob?.cancel()
        processingJob = null
        isProcessing = false
        processingProgress = 0f
    }

    fun handleConfirm() {
        haptic(AurisHaptics.CLICK)
        if (clip.type != ClipType.VIDEO) {
            viewModel.notifyMotionBlurUnavailable(clip)
            return
        }
        if (blurPercent <= 0) {
            // Blur is 0 -> effect disabled, save immediately and return
            viewModel.updateMotionBlurConfig(
                clipId = clip.id,
                config = mb.copy(
                    effectType = "motion_blur",
                    enabled = false,
                    blur = 0f,
                    strength = 0f,
                    blend = blendValue,
                    temporalDirection = resolvedDirection,
                    passes = resolvedPasses,
                    times = resolvedPasses.count,
                    generated = false
                ),
                recordUndo = true
            )
            onApplyDone()
            return
        }

        if (isProcessing) return

        processingJob = scope.launch {
            try {
                isProcessing = true
                processingProgress = 0.05f
                val targetConfig = mb.copy(
                    effectType = "motion_blur",
                    enabled = true,
                    blur = blurValue,
                    strength = blurValue,
                    blend = blendValue,
                    temporalDirection = resolvedDirection,
                    passes = resolvedPasses,
                    times = resolvedPasses.count
                )
                val analyzedVectors = MotionBlurFrameEngine.analyzeAndProcessClipMotion(
                    context = context,
                    clip = clip,
                    config = targetConfig,
                    onProgress = { p -> processingProgress = p }
                )
                viewModel.updateMotionBlurConfig(
                    clipId = clip.id,
                    config = targetConfig.copy(
                        analyzedVectors = analyzedVectors,
                        generated = true
                    ),
                    recordUndo = true
                )
                isProcessing = false
                processingProgress = 0f
                onApplyDone()
            } catch (_: CancellationException) {
                isProcessing = false
                processingProgress = 0f
            } catch (_: Exception) {
                isProcessing = false
                processingProgress = 0f
                viewModel.updateMotionBlurConfig(
                    clipId = clip.id,
                    config = mb.copy(
                        effectType = "motion_blur",
                        enabled = true,
                        blur = blurValue,
                        strength = blurValue,
                        blend = blendValue,
                        temporalDirection = resolvedDirection,
                        passes = resolvedPasses,
                        times = resolvedPasses.count,
                        generated = true
                    ),
                    recordUndo = true
                )
                onApplyDone()
            }
        }
    }

    // Optional precise numeric input modal when user taps the Blur or Blend value
    val currentNumericTarget = numericInputTarget
    if (currentNumericTarget != null) {
        AlertDialog(
            onDismissRequest = { numericInputTarget = null },
            containerColor = colors.surfaceElevated,
            title = {
                Text(
                    text = "Set $currentNumericTarget (0–100)",
                    style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary
                )
            },
            text = {
                OutlinedTextField(
                    value = numericInputText,
                    onValueChange = { text ->
                        numericInputText = text.filter { it.isDigit() }.take(3)
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text("Value (0–100)") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val parsed = (numericInputText.toIntOrNull() ?: 0).coerceIn(0, 100)
                        val norm = parsed / 100f
                        if (currentNumericTarget == "Blur") {
                            updateConfig(recordUndo = true) { cfg ->
                                cfg.copy(
                                    enabled = norm > 0.005f,
                                    blur = norm,
                                    strength = norm
                                )
                            }
                        } else {
                            updateConfig(recordUndo = true) { cfg ->
                                cfg.copy(blend = norm)
                            }
                        }
                        numericInputTarget = null
                    }
                ) {
                    Text("Apply", color = colors.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { numericInputTarget = null }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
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
        // Subtle grab handle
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

        // ── Bottom Panel Header: Reset (left) | Motion Blur (center) | Confirm (right) ──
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
                enabled = !isProcessing && (blurPercent > 0 || blendPercent > 0 ||
                    resolvedDirection != MotionBlurTemporalDirection.BOTH ||
                    resolvedPasses != MotionBlurPasses.ONE_TIME),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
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
                if (blurPercent > 0) {
                    Text(
                        text = "${resolvedDirection.label} · ${resolvedPasses.label}",
                        style = typography.caption.copy(fontSize = 11.sp),
                        color = colors.accent
                    )
                }
            }

            if (isProcessing) {
                OutlinedButton(
                    onClick = { cancelProcessing() },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .testTag("motion_blur_cancel_processing_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Cancel processing",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Cancel",
                        style = typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        color = colors.textPrimary
                    )
                }
            } else {
                Button(
                    onClick = { handleConfirm() },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = StudioTokens.Ink
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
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
        }

        // Processing progress indicator with percentage (shown only during active frame analysis)
        AnimatedVisibility(
            visible = isProcessing,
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
                        text = "Processing ${resolvedPasses.label} (${resolvedDirection.label}) motion vectors…",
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

        // ── Main Motion Blur Controls (Blur, Blend, Direction, Times) ──
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Blur Slider (0–100, default 0)
            MotionBlurSliderControl(
                label = "Blur",
                value = blurValue,
                displayValue = blurPercent,
                enabled = !isProcessing,
                testTag = "motion_blur_strength_slider",
                onTapNumericValue = {
                    numericInputText = blurPercent.toString()
                    numericInputTarget = "Blur"
                },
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
                enabled = !isProcessing,
                testTag = "motion_blur_blend_slider",
                onTapNumericValue = {
                    numericInputText = blendPercent.toString()
                    numericInputTarget = "Blend"
                },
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

            // 3. Compact Dropdowns: Direction (Forward, Backward, Both) & Times (1 Time, 2 Times, 4 Times, 6 Times)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CompactSettingDropdown(
                    label = "Direction",
                    selectedLabel = resolvedDirection.label,
                    options = MotionBlurTemporalDirection.selectableOptions,
                    optionLabel = { it.label },
                    enabled = !isProcessing,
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
                    selectedLabel = resolvedPasses.label,
                    options = MotionBlurPasses.selectableOptions,
                    optionLabel = { it.label },
                    enabled = !isProcessing,
                    onSelect = { passes ->
                        haptic(AurisHaptics.TICK)
                        updateConfig(recordUndo = true) { cfg ->
                            cfg.copy(
                                passes = passes,
                                times = passes.count,
                                sampling = when {
                                    passes.count <= 1 -> MotionSamplingQuality.MEDIUM
                                    passes.count <= 2 -> MotionSamplingQuality.HIGH
                                    else -> MotionSamplingQuality.ULTRA
                                }
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "motion_blur_times_dropdown"
                )
            }

            // 4. Before / After Comparison Controls (Split Screen Wipe + Hold for Original)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val splitActive = uiState.showMotionBlurBeforeAfter
                val comparingOrig = uiState.isComparingOriginal

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (splitActive) colors.accent.copy(alpha = 0.16f) else colors.surfaceElevated)
                        .border(
                            1.dp,
                            if (splitActive) colors.accent else colors.borderSubtle,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable(enabled = !isProcessing) {
                            haptic(AurisHaptics.TICK)
                            viewModel.toggleMotionBlurBeforeAfter()
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("motion_blur_before_after_split_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = if (splitActive) "Before / After Split: ON" else "Before / After Split",
                        style = typography.labelMedium.copy(
                            fontWeight = if (splitActive) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (splitActive) colors.accent else colors.textPrimary
                    )
                }

                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (comparingOrig) colors.accent.copy(alpha = 0.16f) else colors.surfaceElevated)
                        .border(
                            1.dp,
                            if (comparingOrig) colors.accent else colors.borderSubtle,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable(enabled = !isProcessing) {
                            haptic(AurisHaptics.TICK)
                            viewModel.setComparingOriginal(!comparingOrig)
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("motion_blur_compare_original_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = if (comparingOrig) "Showing Before" else "Compare Before",
                        style = typography.labelMedium.copy(
                            fontWeight = if (comparingOrig) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (comparingOrig) colors.accent else colors.textPrimary
                    )
                }
            }

            // Clear notice when Times > 1 that multi-pass layering is approximated in live preview
            if (resolvedPasses.count > 1 && blurPercent > 0) {
                Text(
                    text = if (resolvedPasses.count > 2) {
                        "${resolvedPasses.label} uses a 2-pass real-time preview approximation. Full ${resolvedPasses.count}-pass frame blending is processed on Confirm and Export."
                    } else {
                        "${resolvedPasses.label} layered frame motion blur active (${resolvedDirection.label} transition)."
                    },
                    style = typography.caption.copy(fontSize = 11.sp),
                    color = colors.textSecondary
                )
            }

            // Remove Motion Blur action when effect is active on the clip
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
                        enabled = !isProcessing,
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
    enabled: Boolean,
    testTag: String,
    onTapNumericValue: () -> Unit,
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
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = enabled, onClick = onTapNumericValue)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "$displayValue",
                    style = typography.mono.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = if (displayValue > 0) colors.accent else colors.textSecondary
                )
            }
        }
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            enabled = enabled,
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
    enabled: Boolean,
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
                    .clickable(enabled = enabled) { expanded = true }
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
