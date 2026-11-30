package com.auriscut.app.ui.screens.editor.panels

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.*
import com.auriscut.app.data.model.*
import com.auriscut.app.ui.screens.editor.EditorViewModel
import com.auriscut.app.ui.theme.*

@Composable
fun ToolPanelContent(
    panel: ToolPanel,
    selectedClip: Clip?,
    hasCopiedKeyframes: Boolean,
    isComparingOriginal: Boolean,
    isRecordingVoiceover: Boolean,
    onClose: () -> Unit,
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
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .background(colors.surfaceElevated)
    ) {
        // Header bar with drag handle & close button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = panel.name.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() },
                style = typography.labelLarge,
                color = colors.textSecondary
            )
            Box(
                modifier = Modifier
                    .size(34.dp, 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.border)
            )
            IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Outlined.Close, "Close Panel", tint = colors.textTertiary, modifier = Modifier.size(16.dp))
            }
        }

        HorizontalDivider(color = colors.borderSubtle)

        when (panel) {
            ToolPanel.FILTERS     -> ColorAdjustPanel(selectedClip, isComparingOriginal, viewModel, colors, typography, spacing)
            ToolPanel.EFFECTS     -> EffectsPanel(selectedClip, viewModel, colors, typography, spacing)
            ToolPanel.TEXT        -> TextPanel(selectedClip, viewModel, colors, typography, spacing)
            ToolPanel.AUDIO       -> AudioPanel(selectedClip, isRecordingVoiceover, onPickAudio, onToggleVoiceoverRecord, viewModel, colors, typography, spacing)
            ToolPanel.TRANSITIONS -> TransitionsPanel(selectedClip, viewModel, colors, typography, spacing)
            ToolPanel.TRANSFORM   -> TransformPanel(selectedClip, viewModel, colors, typography, spacing)
            ToolPanel.KEYFRAMES   -> KeyframesPanel(selectedClip, hasCopiedKeyframes, viewModel, colors, typography, spacing)
            ToolPanel.AI_STUDIO   -> AIStudioPanel(colors, typography, spacing)
            ToolPanel.MEDIA       -> MediaPanel(onPickVideo, onPickOverlayVideo, onPickPhoto, onPickAudio, colors, typography, spacing)
            ToolPanel.CAPTIONS    -> CaptionsPanel(onPickSrtFile, viewModel, colors, typography, spacing)
            ToolPanel.STICKERS    -> StickersPanel(viewModel, colors, typography, spacing)
            ToolPanel.NONE        -> {}
        }
    }
}

// ── Color Adjust & Filter Presets Panel ────────────────────────────────────────
@Composable
private fun ColorAdjustPanel(
    selectedClip: Clip?,
    isComparing: Boolean,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a video or image clip to adjust color", colors, typography)
        return
    }

    var grade by remember(selectedClip.id, selectedClip.colorGrade) { mutableStateOf(selectedClip.colorGrade) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Preset filters row
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ColorPreset.entries) { preset ->
                val active = selectedClip.colorPreset == preset
                FilterChip(
                    selected = active,
                    onClick = { viewModel.applyColorPreset(selectedClip.id, preset) },
                    label = { Text(preset.label, style = typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.accentContainer,
                        selectedLabelColor = colors.accentLight
                    )
                )
            }
        }

        // Quick actions row: Auto Color, Reset, Compare
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallActionPill("Auto Color", Icons.Outlined.AutoFixHigh, colors, typography) {
                viewModel.autoColorClip(selectedClip.id)
            }
            SmallActionPill("Reset", Icons.Outlined.RestartAlt, colors, typography) {
                viewModel.resetColorGrade(selectedClip.id)
            }
            SmallActionPill(
                label = if (isComparing) "Comparing" else "Compare",
                icon = Icons.Outlined.Compare,
                colors = colors,
                typography = typography,
                highlighted = isComparing
            ) {
                viewModel.setComparingOriginal(!isComparing)
            }
        }

        // Color adjustment sliders
        CompactSlider("Brightness", grade.brightness, -1f..1f, colors, typography) {
            grade = grade.copy(brightness = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        CompactSlider("Contrast", grade.contrast, -1f..1f, colors, typography) {
            grade = grade.copy(contrast = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        CompactSlider("Saturation", grade.saturation, -1f..1f, colors, typography) {
            grade = grade.copy(saturation = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        CompactSlider("Exposure", grade.exposure, -1f..1f, colors, typography) {
            grade = grade.copy(exposure = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        CompactSlider("Temp", grade.temperature, -1f..1f, colors, typography) {
            grade = grade.copy(temperature = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        CompactSlider("Tint", grade.tint, -1f..1f, colors, typography) {
            grade = grade.copy(tint = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        CompactSlider("Highlights", grade.highlights, -1f..1f, colors, typography) {
            grade = grade.copy(highlights = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        CompactSlider("Shadows", grade.shadows, -1f..1f, colors, typography) {
            grade = grade.copy(shadows = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        CompactSlider("Sharpen", grade.sharpen, 0f..1f, colors, typography) {
            grade = grade.copy(sharpen = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        CompactSlider("Fade", grade.fade, 0f..1f, colors, typography) {
            grade = grade.copy(fade = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        CompactSlider("Vignette", grade.vignette, 0f..1f, colors, typography) {
            grade = grade.copy(vignette = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
        CompactSlider("Grain", grade.grain, 0f..1f, colors, typography) {
            grade = grade.copy(grain = it); viewModel.updateColorGrade(selectedClip.id, grade)
        }
    }
}

// ── Effects & Speed Panel ──────────────────────────────────────────────────────
@Composable
private fun EffectsPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        EmptySelectionMessage("Select a clip to apply effects or speed", colors, typography)
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Speed quick selector
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Speed", style = typography.labelMedium, color = colors.textSecondary)
            listOf(0.5f, 1f, 1.5f, 2f, 3f).forEach { spd ->
                val active = kotlin.math.abs(selectedClip.speed - spd) < 0.05f
                FilterChip(
                    selected = active,
                    onClick = { viewModel.updateClipSpeed(selectedClip.id, spd) },
                    label = { Text("${spd}x", style = typography.caption) }
                )
            }
        }

        // VFX Effect chips
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(EffectType.entries) { effect ->
                val activeItem = selectedClip.effects.find { it.effectType == effect }
                val isActive = activeItem != null
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isActive) colors.accentContainer else colors.surface)
                        .border(1.dp, if (isActive) colors.accent else colors.border, RoundedCornerShape(10.dp))
                        .clickable { viewModel.toggleOrAddEffect(selectedClip.id, effect) }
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

        // Active effect intensity sliders
        selectedClip.effects.forEach { effectItem ->
            CompactSlider(
                label = effectItem.effectType.label,
                value = effectItem.intensity,
                range = 0f..1f,
                colors = colors,
                typography = typography
            ) { newVal ->
                viewModel.updateEffectIntensity(selectedClip.id, effectItem.id, newVal)
            }
        }
    }
}

// ── Text & Typography Panel ────────────────────────────────────────────────────
@Composable
private fun TextPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallActionPill("Add Text", Icons.Outlined.Title, colors, typography) {
                viewModel.addTextClip(TextClipData(text = "Title Text"), isSubtitle = false)
            }
            SmallActionPill("Add Subtitle", Icons.Outlined.ClosedCaption, colors, typography) {
                viewModel.addTextClip(TextClipData(text = "Subtitle line", fontSize = 18f), isSubtitle = true)
            }
        }

        val td = selectedClip?.textData
        if (selectedClip != null && td != null) {
            var editText by remember(selectedClip.id, td.text) { mutableStateOf(td.text) }
            OutlinedTextField(
                value = editText,
                onValueChange = {
                    editText = it
                    viewModel.updateTextClip(selectedClip.id, td.copy(text = it))
                },
                label = { Text("Text Content", style = typography.caption) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            CompactSlider("Size", td.fontSize, 12f..72f, colors, typography) {
                viewModel.updateTextClip(selectedClip.id, td.copy(fontSize = it))
            }

            // Color swatches
            val palette = listOf(0xFFFFFFFFL, 0xFFFFB930L, 0xFF7C4DFFL, 0xFF00D4AAL, 0xFFFF4757L, 0xFF111111L)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Color", style = typography.caption, color = colors.textSecondary)
                palette.forEach { hex ->
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                if (td.color == hex) 2.dp else 1.dp,
                                if (td.color == hex) colors.accent else colors.border,
                                CircleShape
                            )
                            .clickable { viewModel.updateTextClip(selectedClip.id, td.copy(color = hex)) }
                    )
                }
            }

            // Animation presets
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(TextAnimation.entries) { anim ->
                    FilterChip(
                        selected = td.animation == anim,
                        onClick = { viewModel.updateTextClip(selectedClip.id, td.copy(animation = anim)) },
                        label = { Text(anim.label, style = typography.caption) }
                    )
                }
            }
        }
    }
}

// ── Audio & SFX Panel ──────────────────────────────────────────────────────────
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallActionPill("Import Music", Icons.Outlined.LibraryMusic, colors, typography, onClick = onPickAudio)
            SmallActionPill(
                label = if (isRecordingVoiceover) "Stop Rec" else "Voiceover",
                icon = if (isRecordingVoiceover) Icons.Outlined.Stop else Icons.Outlined.Mic,
                colors = colors,
                typography = typography,
                highlighted = isRecordingVoiceover,
                onClick = onToggleVoiceoverRecord
            )
            if (selectedClip?.type == ClipType.VIDEO) {
                SmallActionPill("Extract Audio", Icons.Outlined.AudioFile, colors, typography) {
                    viewModel.extractAudioFromSelectedClip()
                }
            }
        }

        if (selectedClip != null) {
            var vol by remember(selectedClip.id, selectedClip.volume) { mutableStateOf(selectedClip.volume) }
            var fadeIn by remember(selectedClip.id, selectedClip.fadeInMs) { mutableStateOf(selectedClip.fadeInMs.toFloat()) }
            var fadeOut by remember(selectedClip.id, selectedClip.fadeOutMs) { mutableStateOf(selectedClip.fadeOutMs.toFloat()) }

            CompactSlider("Volume", vol, 0f..2f, colors, typography) {
                vol = it
                viewModel.updateClipAudio(selectedClip.id, it, fadeIn.toLong(), fadeOut.toLong(), selectedClip.isMuted)
            }
            CompactSlider("Fade In (ms)", fadeIn, 0f..3000f, colors, typography) {
                fadeIn = it
                viewModel.updateClipAudio(selectedClip.id, vol, it.toLong(), fadeOut.toLong(), selectedClip.isMuted)
            }
            CompactSlider("Fade Out (ms)", fadeOut, 0f..3000f, colors, typography) {
                fadeOut = it
                viewModel.updateClipAudio(selectedClip.id, vol, fadeIn.toLong(), it.toLong(), selectedClip.isMuted)
            }
        }

        Text("Built-in Sound Effects", style = typography.labelMedium, color = colors.textSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("Pop", "Whoosh", "Chime", "Riser", "Click")) { sfx ->
                SmallActionPill(sfx, Icons.Outlined.GraphicEq, colors, typography) {
                    viewModel.addBuiltInSfx(sfx)
                }
            }
        }
    }
}

// ── Transitions Panel ──────────────────────────────────────────────────────────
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
            .padding(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                label = "Duration (ms)",
                value = currentTransition.durationMs.toFloat(),
                range = 150f..2000f,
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

// ── Transform & Compositing Panel ──────────────────────────────────────────────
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallActionPill("Rotate 90°", Icons.Outlined.RotateRight, colors, typography) {
                viewModel.rotateClip90(selectedClip.id)
            }
            SmallActionPill("Flip H", Icons.Outlined.Flip, colors, typography, highlighted = tr.flipHorizontal) {
                viewModel.flipClip(selectedClip.id, horizontal = true)
            }
            SmallActionPill("Flip V", Icons.Outlined.SwapVert, colors, typography, highlighted = tr.flipVertical) {
                viewModel.flipClip(selectedClip.id, horizontal = false)
            }
            SmallActionPill("Reset", Icons.Outlined.RestartAlt, colors, typography) {
                viewModel.updateTransform(selectedClip.id, Transform())
                viewModel.updateClipOpacity(selectedClip.id, 1f)
            }
        }

        CompactSlider("Scale", tr.scaleX, 0.2f..3f, colors, typography) {
            tr = tr.copy(scaleX = it, scaleY = it)
            viewModel.updateTransform(selectedClip.id, tr)
        }
        CompactSlider("Pos X", tr.positionX, -1f..1f, colors, typography) {
            tr = tr.copy(positionX = it)
            viewModel.updateTransform(selectedClip.id, tr)
        }
        CompactSlider("Pos Y", tr.positionY, -1f..1f, colors, typography) {
            tr = tr.copy(positionY = it)
            viewModel.updateTransform(selectedClip.id, tr)
        }
        CompactSlider("Rotate", tr.rotation, -180f..180f, colors, typography) {
            tr = tr.copy(rotation = it)
            viewModel.updateTransform(selectedClip.id, tr)
        }
        CompactSlider("Opacity", opacity, 0f..1f, colors, typography) {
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

// ── Keyframes Panel ────────────────────────────────────────────────────────────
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
            .padding(spacing.sm),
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

        CompactSlider(prop.label, value, prop.min..prop.max, colors, typography) { value = it }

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
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surface)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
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

// ── AI Studio Panel ────────────────────────────────────────────────────────────
@Composable
private fun AIStudioPanel(colors: AURISColorScheme, typography: AURISTypography, spacing: AURISSpacing) {
    Column(
        modifier = Modifier.fillMaxSize().padding(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "AI tools are planned for a future release (no cloud/model backend connected yet).",
            style = typography.caption,
            color = colors.textTertiary
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val aiFeatures = listOf(
                "AI Captions", "BG Removal", "Upscale", "Noise Removal",
                "Beat Sync", "AI Script", "AI Voice", "Highlights",
                "Auto Reframe", "Object Erase"
            )
            items(aiFeatures) { name ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.AutoAwesome, null, tint = colors.textDisabled, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(name, style = typography.labelSmall, color = colors.textDisabled)
                        Text("Coming Soon", style = typography.caption, color = colors.textDisabled)
                    }
                }
            }
        }
    }
}

// ── Media Import Panel ─────────────────────────────────────────────────────────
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
        modifier = Modifier.fillMaxSize().padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Import Media to Timeline", style = typography.titleSmall, color = colors.textPrimary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SmallActionPill("Video (V1)", Icons.Outlined.Videocam, colors, typography, onClick = onPickVideo) }
            item { SmallActionPill("Overlay (OV1)", Icons.Outlined.Layers, colors, typography, onClick = onPickOverlayVideo) }
            item { SmallActionPill("Photo", Icons.Outlined.Photo, colors, typography, onClick = onPickPhoto) }
            item { SmallActionPill("Audio", Icons.Outlined.AudioFile, colors, typography, onClick = onPickAudio) }
        }
    }
}

// ── Captions Panel ─────────────────────────────────────────────────────────────
@Composable
private fun CaptionsPanel(
    onPickSrtFile: () -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    val clipboard = LocalClipboardManager.current
    var exportedNotice by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Subtitles & Captions", style = typography.titleSmall, color = colors.textPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallActionPill("Add Cue", Icons.Outlined.Subtitles, colors, typography) {
                viewModel.addTextClip(TextClipData(text = "New subtitle", fontSize = 18f), isSubtitle = true)
            }
            SmallActionPill("Import SRT/VTT", Icons.Outlined.FileUpload, colors, typography, onClick = onPickSrtFile)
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
        exportedNotice?.let {
            Text(it, style = typography.caption, color = colors.teal)
        }
        Text(
            "Speech-to-text Auto Captions: Coming Soon",
            style = typography.caption,
            color = colors.textTertiary
        )
    }
}

// ── Stickers & Callout Badges Panel ────────────────────────────────────────────
@Composable
private fun StickersPanel(
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    val badges = listOf("★", "🔥", "⚡", "▶", "SUBSCRIBE", "NEW", "4K", "100%")
    Column(
        modifier = Modifier.fillMaxSize().padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Tap to insert badge overlay at playhead", style = typography.labelMedium, color = colors.textSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(badges) { badge ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .clickable {
                            viewModel.addTextClip(
                                TextClipData(
                                    text = badge,
                                    fontSize = 36f,
                                    backgroundColor = 0x887C4DFF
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

// ── Shared Helpers ─────────────────────────────────────────────────────────────
@Composable
private fun CompactSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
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
            style = typography.caption,
            color = colors.textSecondary,
            modifier = Modifier.width(86.dp)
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
            text = String.format("%.2f", value),
            style = typography.caption,
            color = colors.textTertiary,
            modifier = Modifier.width(44.dp)
        )
    }
}

@Composable
private fun SmallActionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    colors: AURISColorScheme,
    typography: AURISTypography,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (highlighted) colors.accentContainer else Color.Transparent,
            contentColor = if (highlighted) colors.accentLight else colors.textPrimary
        ),
        border = BorderStroke(1.dp, if (highlighted) colors.accent else colors.border),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        modifier = Modifier.height(34.dp)
    ) {
        Icon(icon, null, modifier = Modifier.size(15.dp), tint = if (highlighted) colors.accentLight else colors.accent)
        Spacer(Modifier.width(4.dp))
        Text(label, style = typography.labelSmall)
    }
}

@Composable
private fun EmptySelectionMessage(message: String, colors: AURISColorScheme, typography: AURISTypography) {
    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Text(message, style = typography.bodySmall, color = colors.textTertiary)
    }
}
