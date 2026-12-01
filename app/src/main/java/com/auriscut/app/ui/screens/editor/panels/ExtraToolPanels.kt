package com.auriscut.app.ui.screens.editor.panels

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auriscut.app.data.model.*
import com.auriscut.app.engine.ProColorAndLutEngine
import com.auriscut.app.ui.components.AurisHaptics
import com.auriscut.app.ui.components.SlidingSegmentedControl
import com.auriscut.app.ui.components.StudioActionButton
import com.auriscut.app.ui.components.StudioButtonVariant
import com.auriscut.app.ui.components.StudioChipGroup
import com.auriscut.app.ui.components.StudioHintLine
import com.auriscut.app.ui.components.StudioSliderRow
import com.auriscut.app.ui.components.StudioSwitchRow
import com.auriscut.app.ui.components.rememberAurisHaptics
import com.auriscut.app.ui.screens.editor.EditorViewModel
import com.auriscut.app.ui.theme.AURISColorScheme
import com.auriscut.app.ui.theme.AURISSpacing
import com.auriscut.app.ui.theme.AURISTypography
import com.auriscut.app.ui.theme.StudioTokens
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// ── Adjust Panel (Basic | 8-Channel HSL | .cube 3D LUT with Peek Mode) ────────
private enum class AdjustSubTab(val label: String) {
    BASIC("Basic"),
    HSL("HSL (8-Ch)"),
    LUT("LUT (.cube)")
}

@Composable
internal fun AdjustPanel(
    selectedClip: Clip?,
    isComparing: Boolean,
    onPeekChange: (Boolean) -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        PanelEmptyMessage("Select a video or photo clip on the timeline to adjust color.", colors, typography)
        return
    }

    val haptic = rememberAurisHaptics()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val accentSoft = if (colors.isLight) colors.accentContainer else StudioTokens.AccentSoft
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted

    var activeTab by remember { mutableStateOf(AdjustSubTab.BASIC) }
    var grade by remember(selectedClip.id, selectedClip.colorGrade) { mutableStateOf(selectedClip.colorGrade) }
    var selectedHslKey by remember { mutableStateOf(ProColorAndLutEngine.hslChannels.first().key) }
    var lutImportStatus by remember { mutableStateOf<String?>(null) }

    val lutFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = ProColorAndLutEngine.importCubeLutFromUri(context, uri)
                res.onSuccess { (path, title) ->
                    lutImportStatus = "Imported 3D LUT: $title"
                    viewModel.applyClipLut(selectedClip.id, path, title, grade.lutIntensity.coerceAtLeast(0.75f))
                }.onFailure { err ->
                    lutImportStatus = err.message ?: "Invalid .cube 3D LUT file"
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SlidingSegmentedControl(
            items = AdjustSubTab.entries,
            selectedItem = activeTab,
            labelOf = { it.label },
            onSelect = { activeTab = it },
            modifier = Modifier.fillMaxWidth().testTag("adjust_subtab_switcher")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PanelPill("Auto", Icons.Outlined.AutoFixHigh, colors, typography) {
                haptic(AurisHaptics.TICK)
                viewModel.autoColorClip(selectedClip.id)
            }
            PanelPill(
                label = if (isComparing) "Before" else "Compare",
                icon = Icons.Outlined.Compare,
                colors = colors,
                typography = typography,
                highlighted = isComparing
            ) {
                haptic(AurisHaptics.TICK)
                viewModel.setComparingOriginal(!isComparing)
            }
            PanelPill(
                label = "Split B/A",
                icon = Icons.Outlined.VerticalSplit,
                colors = colors,
                typography = typography
            ) {
                haptic(AurisHaptics.TICK)
                viewModel.toggleMotionBlurBeforeAfter()
            }
            PanelPill("Reset All", Icons.Outlined.RestartAlt, colors, typography) {
                haptic(AurisHaptics.TICK)
                grade = ColorGrade()
                viewModel.resetColorGrade(selectedClip.id)
            }
        }

        when (activeTab) {
            AdjustSubTab.BASIC -> {
                StudioHintLine("Drag any slider to peek through at the preview.")

                PanelSlider("Brightness", grade.brightness, -1f..1f, "${(grade.brightness * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(brightness = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                PanelSlider("Contrast", grade.contrast, -1f..1f, "${(grade.contrast * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(contrast = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                PanelSlider("Saturation", grade.saturation, -1f..1f, "${(grade.saturation * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(saturation = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                PanelSlider("Exposure", grade.exposure, -1f..1f, "${(grade.exposure * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(exposure = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                PanelSlider("Temperature", grade.temperature, -1f..1f, "${(grade.temperature * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(temperature = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                PanelSlider("Tint", grade.tint, -1f..1f, "${(grade.tint * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(tint = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                PanelSlider("Sharpen", grade.sharpen, 0f..1f, "${(grade.sharpen * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(sharpen = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                PanelSlider("Highlights", grade.highlights, -1f..1f, "${(grade.highlights * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(highlights = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                PanelSlider("Shadows", grade.shadows, -1f..1f, "${(grade.shadows * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(shadows = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                PanelSlider("Fade", grade.fade, 0f..1f, "${(grade.fade * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(fade = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
                PanelSlider("Vignette", grade.vignette, 0f..1f, "${(grade.vignette * 100).roundToInt()}", onPeekChange) {
                    grade = grade.copy(vignette = it); viewModel.updateColorGrade(selectedClip.id, grade)
                }
            }

            AdjustSubTab.HSL -> {
                val activeDef = ProColorAndLutEngine.hslChannels.firstOrNull { it.key == selectedHslKey }
                    ?: ProColorAndLutEngine.hslChannels.first()
                val currentAdj = grade.hslChannels[activeDef.key] ?: HslChannelAdjustment()

                StudioHintLine("Select a color band to shift Hue, Saturation & Luminance (GPU Export).")

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("hsl_channel_row")
                ) {
                    items(ProColorAndLutEngine.hslChannels, key = { it.key }) { ch ->
                        val isSelected = ch.key == selectedHslKey
                        val isModified = grade.hslChannels[ch.key]?.isDefault() == false
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    haptic(AurisHaptics.TICK)
                                    selectedHslKey = ch.key
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                .testTag("hsl_chip_${ch.key.lowercase()}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(ch.swatchArgb))
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) Color.White else line,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isModified) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Color.White)
                                    )
                                }
                            }
                            Text(
                                text = ch.key.lowercase().replaceFirstChar { it.uppercase() },
                                style = typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (isSelected) accent else muted
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${activeDef.label} Channel",
                        style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = textCol
                    )
                    if (!currentAdj.isDefault()) {
                        Text(
                            text = "Reset ${activeDef.key.lowercase()}",
                            style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(accentSoft)
                                .clickable {
                                    haptic(AurisHaptics.TICK)
                                    val cleared = HslChannelAdjustment()
                                    val nextMap = grade.hslChannels.toMutableMap().apply { remove(activeDef.key) }
                                    grade = grade.copy(hslChannels = nextMap)
                                    viewModel.updateClipHslChannel(selectedClip.id, activeDef.key, cleared)
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                PanelSlider(
                    label = "Hue",
                    value = currentAdj.hue,
                    range = -1f..1f,
                    valueText = "${(currentAdj.hue * 100).roundToInt()}",
                    onPeekChange = onPeekChange
                ) { v ->
                    val next = currentAdj.copy(hue = v)
                    val nextMap = grade.hslChannels.toMutableMap().apply { put(activeDef.key, next) }
                    grade = grade.copy(hslChannels = nextMap)
                    viewModel.updateClipHslChannel(selectedClip.id, activeDef.key, next)
                }
                PanelSlider(
                    label = "Saturation",
                    value = currentAdj.saturation,
                    range = -1f..1f,
                    valueText = "${(currentAdj.saturation * 100).roundToInt()}",
                    onPeekChange = onPeekChange
                ) { v ->
                    val next = currentAdj.copy(saturation = v)
                    val nextMap = grade.hslChannels.toMutableMap().apply { put(activeDef.key, next) }
                    grade = grade.copy(hslChannels = nextMap)
                    viewModel.updateClipHslChannel(selectedClip.id, activeDef.key, next)
                }
                PanelSlider(
                    label = "Luminance",
                    value = currentAdj.luminance,
                    range = -1f..1f,
                    valueText = "${(currentAdj.luminance * 100).roundToInt()}",
                    onPeekChange = onPeekChange
                ) { v ->
                    val next = currentAdj.copy(luminance = v)
                    val nextMap = grade.hslChannels.toMutableMap().apply { put(activeDef.key, next) }
                    grade = grade.copy(hslChannels = nextMap)
                    viewModel.updateClipHslChannel(selectedClip.id, activeDef.key, next)
                }
            }

            AdjustSubTab.LUT -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StudioActionButton(
                        text = "Import .cube 3D LUT",
                        icon = Icons.Outlined.UploadFile,
                        variant = StudioButtonVariant.PRIMARY,
                        onClick = {
                            haptic(AurisHaptics.CLICK)
                            lutFilePicker.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.weight(1f).testTag("lut_import_cube_button")
                    )
                    if (grade.hasLut()) {
                        StudioActionButton(
                            text = "Clear LUT",
                            icon = Icons.Outlined.Close,
                            variant = StudioButtonVariant.SECONDARY,
                            onClick = {
                                haptic(AurisHaptics.TICK)
                                grade = grade.copy(lutPath = "", lutName = "")
                                viewModel.clearClipLut(selectedClip.id)
                            },
                            modifier = Modifier.testTag("lut_clear_button")
                        )
                    }
                }

                if (lutImportStatus != null) {
                    Text(
                        text = lutImportStatus!!,
                        style = typography.caption,
                        color = accent
                    )
                }

                if (grade.hasLut()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(accentSoft)
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Active 3D LUT: ${grade.lutName.ifBlank { "Custom .cube" }}",
                            style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = accent
                        )
                        Text(
                            text = "${(grade.lutIntensity * 100).roundToInt()}%",
                            style = typography.mono,
                            color = accent
                        )
                    }

                    PanelSlider(
                        label = "LUT Intensity",
                        value = grade.lutIntensity,
                        range = 0f..1f,
                        valueText = "${(grade.lutIntensity * 100).roundToInt()}%",
                        onPeekChange = onPeekChange
                    ) { v ->
                        grade = grade.copy(lutIntensity = v)
                        viewModel.applyClipLut(selectedClip.id, grade.lutPath, grade.lutName, v)
                    }
                }

                Text("Built-in Cinema 3D LUTs (17×17×17)", style = typography.labelMedium, color = muted)
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("builtin_lut_carousel")
                ) {
                    items(ProColorAndLutEngine.builtInLuts, key = { it.id }) { preset ->
                        val isSelected = grade.lutPath == preset.id
                        Column(
                            modifier = Modifier
                                .width(120.dp)
                                .clip(RoundedCornerShape(StudioTokens.CardRadius))
                                .background(if (isSelected) accentSoft else raised)
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) accent else line,
                                    shape = RoundedCornerShape(StudioTokens.CardRadius)
                                )
                                .clickable {
                                    haptic(AurisHaptics.TICK)
                                    val nextInt = grade.lutIntensity.coerceIn(0.2f, 1f)
                                    grade = grade.copy(
                                        lutPath = preset.id,
                                        lutName = preset.name,
                                        lutIntensity = nextInt
                                    )
                                    viewModel.applyClipLut(selectedClip.id, preset.id, preset.name, nextInt)
                                }
                                .padding(8.dp)
                                .testTag("lut_preset_${preset.id.substringAfter(':')}"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        Brush.linearGradient(preset.previewColors.map { Color(it) })
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                            Text(
                                text = preset.name,
                                style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (isSelected) accent else textCol,
                                maxLines = 1
                            )
                            Text(
                                text = preset.subtitle,
                                style = typography.caption.copy(fontSize = 10.sp),
                                color = muted,
                                maxLines = 2
                            )
                        }
                    }
                }
            }
        }
    }
}

// ── Chroma Key (Green / Blue Screen GPU Shader Keyer) ─────────────────────────
@Composable
internal fun ChromaKeyPanel(
    selectedClip: Clip?,
    onPeekChange: (Boolean) -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    if (selectedClip == null || (selectedClip.type != ClipType.VIDEO && selectedClip.type != ClipType.IMAGE)) {
        PanelEmptyMessage("Select a video or overlay image clip to apply Chroma Key (Green/Blue Screen).", colors, typography)
        return
    }

    val haptic = rememberAurisHaptics()
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted

    var cfg by remember(selectedClip.id, selectedClip.chromaKey) { mutableStateOf(selectedClip.chromaKey) }

    // Derive approximate hue (0..360) for the custom color hue slider
    val initialHue = remember(cfg.keyColor) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(cfg.keyColor.toInt(), hsv)
        hsv[0]
    }
    var customHue by remember(selectedClip.id, cfg.keyColor) { mutableStateOf(initialHue) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StudioSwitchRow(
            title = "Enable Chroma Key",
            subtitle = "Removes green/blue screen backdrop with OpenGL ES GPU shader on export",
            checked = cfg.enabled,
            onCheckedChange = { enabled ->
                cfg = cfg.copy(enabled = enabled)
                viewModel.updateClipChromaKey(selectedClip.id, cfg)
            },
            modifier = Modifier.testTag("chroma_key_enable_switch")
        )

        Text("Key color swatches", style = typography.labelMedium, color = muted)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().testTag("chroma_key_swatch_row")
        ) {
            items(ProColorAndLutEngine.chromaSwatches) { (name, argb) ->
                val isSelected = cfg.keyColor == argb
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
                        .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                        .background(if (isSelected) accent.copy(alpha = 0.16f) else raised)
                        .border(1.dp, if (isSelected) accent else line, RoundedCornerShape(StudioTokens.ChipRadius))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            cfg = cfg.copy(enabled = true, keyColor = argb)
                            viewModel.updateClipChromaKey(selectedClip.id, cfg)
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                    )
                    Text(
                        text = name,
                        style = typography.labelSmall.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium),
                        color = if (isSelected) accent else textCol
                    )
                }
            }
        }

        PanelSlider(
            label = "Custom Key Hue",
            value = customHue,
            range = 0f..360f,
            valueText = "${customHue.roundToInt()}°",
            onPeekChange = onPeekChange
        ) { deg ->
            customHue = deg
            val argbInt = android.graphics.Color.HSVToColor(floatArrayOf(deg, 0.92f, 0.85f))
            val argbLong = argbInt.toLong() and 0xFFFFFFFFL
            cfg = cfg.copy(enabled = true, keyColor = argbLong)
            viewModel.updateClipChromaKey(selectedClip.id, cfg)
        }

        PanelSlider(
            label = "Strength",
            value = cfg.strength,
            range = 0f..1f,
            valueText = "${(cfg.strength * 100).roundToInt()}%",
            onPeekChange = onPeekChange
        ) { v ->
            cfg = cfg.copy(enabled = true, strength = v)
            viewModel.updateClipChromaKey(selectedClip.id, cfg)
        }

        PanelSlider(
            label = "Edge Feather",
            value = cfg.feather,
            range = 0f..1f,
            valueText = "${(cfg.feather * 100).roundToInt()}%",
            onPeekChange = onPeekChange
        ) { v ->
            cfg = cfg.copy(enabled = true, feather = v)
            viewModel.updateClipChromaKey(selectedClip.id, cfg)
        }

        PanelSlider(
            label = "Spill Suppression",
            value = cfg.spillSuppression,
            range = 0f..1f,
            valueText = "${(cfg.spillSuppression * 100).roundToInt()}%",
            onPeekChange = onPeekChange
        ) { v ->
            cfg = cfg.copy(enabled = true, spillSuppression = v)
            viewModel.updateClipChromaKey(selectedClip.id, cfg)
        }
    }
}

// ── Crop Panel (Peek Mode enabled) ────────────────────────────────────────────
@Composable
internal fun CropPanel(
    selectedClip: Clip?,
    onPeekChange: (Boolean) -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        PanelEmptyMessage("Select a video or photo clip on the timeline to crop.", colors, typography)
        return
    }

    val haptic = rememberAurisHaptics()
    var left by remember(selectedClip.id, selectedClip.transform.cropLeft) { mutableStateOf(selectedClip.transform.cropLeft) }
    var right by remember(selectedClip.id, selectedClip.transform.cropRight) { mutableStateOf(selectedClip.transform.cropRight) }
    var top by remember(selectedClip.id, selectedClip.transform.cropTop) { mutableStateOf(selectedClip.transform.cropTop) }
    var bottom by remember(selectedClip.id, selectedClip.transform.cropBottom) { mutableStateOf(selectedClip.transform.cropBottom) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StudioHintLine("Drag handles on preview or fine-tune edges below.")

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

        PanelSlider("Left", left, 0f..0.45f, "${(left * 100).roundToInt()}%", onPeekChange) {
            left = it; viewModel.updateClipCrop(selectedClip.id, left, top, right, bottom)
        }
        PanelSlider("Right", right, 0f..0.45f, "${(right * 100).roundToInt()}%", onPeekChange) {
            right = it; viewModel.updateClipCrop(selectedClip.id, left, top, right, bottom)
        }
        PanelSlider("Top", top, 0f..0.45f, "${(top * 100).roundToInt()}%", onPeekChange) {
            top = it; viewModel.updateClipCrop(selectedClip.id, left, top, right, bottom)
        }
        PanelSlider("Bottom", bottom, 0f..0.45f, "${(bottom * 100).roundToInt()}%", onPeekChange) {
            bottom = it; viewModel.updateClipCrop(selectedClip.id, left, top, right, bottom)
        }
    }
}

// ── Animation Panel ───────────────────────────────────────────────────────────
@Composable
internal fun AnimationPanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        PanelEmptyMessage("Select a clip on the timeline to add an entrance animation.", colors, typography)
        return
    }
    var durationMs by remember(selectedClip.id, selectedClip.clipAnimationDurationMs) {
        mutableStateOf(selectedClip.clipAnimationDurationMs.toFloat().coerceIn(150f, 3000f))
    }
    var intensity by remember(selectedClip.id, selectedClip.clipAnimationIntensity) {
        mutableStateOf(selectedClip.clipAnimationIntensity.coerceIn(0.1f, 2f))
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Entrance animation", style = typography.labelMedium, color = StudioTokens.Muted)
        StudioChipGroup(
            items = ClipAnimation.entries,
            selectedItem = selectedClip.clipAnimation,
            labelOf = { it.label },
            onSelect = { viewModel.updateClipAnimation(selectedClip.id, it) }
        )
        if (selectedClip.clipAnimation != ClipAnimation.NONE) {
            PanelSlider(
                label = "Duration",
                value = durationMs,
                range = 150f..3000f,
                valueText = String.format("%.2fs", durationMs / 1000f)
            ) {
                durationMs = it
                viewModel.updateClipAnimationParams(selectedClip.id, it.toLong(), intensity)
            }
            PanelSlider(
                label = "Intensity",
                value = intensity,
                range = 0.1f..2.0f,
                valueText = "${(intensity * 100).roundToInt()}%"
            ) {
                intensity = it
                viewModel.updateClipAnimationParams(selectedClip.id, durationMs.toLong(), it)
            }
        }
    }
}

// ── Stabilize Panel ───────────────────────────────────────────────────────────
@Composable
internal fun StabilizePanel(
    selectedClip: Clip?,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        PanelEmptyMessage("Select a video clip on the timeline to configure stabilization.", colors, typography)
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
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Electronic stabilization", style = typography.labelMedium, color = StudioTokens.Muted)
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
            valueText = "${(strength * 100).roundToInt()}%"
        ) {
            strength = it
            viewModel.updateClipStabilizeStrength(selectedClip.id, it)
        }
        StudioHintLine("Crop margin: +${(strength * 25f).roundToInt()}% zoom compensation for handheld motion.")
    }
}

// ── Mask Panel (Peek Mode enabled) ────────────────────────────────────────────
@Composable
internal fun MaskPanel(
    selectedClip: Clip?,
    onPeekChange: (Boolean) -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    if (selectedClip == null) {
        PanelEmptyMessage("Select a video or photo clip on the timeline to apply a mask.", colors, typography)
        return
    }
    var cx by remember(selectedClip.id, selectedClip.maskCenterX) { mutableStateOf(selectedClip.maskCenterX) }
    var cy by remember(selectedClip.id, selectedClip.maskCenterY) { mutableStateOf(selectedClip.maskCenterY) }
    var scale by remember(selectedClip.id, selectedClip.maskScale) { mutableStateOf(selectedClip.maskScale) }
    var feather by remember(selectedClip.id, selectedClip.maskFeather) { mutableStateOf(selectedClip.maskFeather) }
    var rotation by remember(selectedClip.id, selectedClip.maskRotation) { mutableStateOf(selectedClip.maskRotation) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StudioHintLine(
            if (selectedClip.maskShape == MaskShape.NONE) "Choose a shape mask for this clip."
            else "Drag sliders to peek at the mask on preview."
        )
        StudioChipGroup(
            items = MaskShape.entries,
            selectedItem = selectedClip.maskShape,
            labelOf = { it.label },
            onSelect = { viewModel.updateClipMask(selectedClip.id, it) }
        )
        if (selectedClip.maskShape != MaskShape.NONE) {
            PanelSlider("Size", scale, 0.2f..1.5f, "${(scale * 100).roundToInt()}%", onPeekChange) {
                scale = it; viewModel.updateClipMaskParams(selectedClip.id, cx, cy, scale, feather, rotation)
            }
            PanelSlider("Feather", feather, 0f..1f, "${(feather * 100).roundToInt()}%", onPeekChange) {
                feather = it; viewModel.updateClipMaskParams(selectedClip.id, cx, cy, scale, feather, rotation)
            }
            PanelSlider("Position X", cx, 0.05f..0.95f, "${((cx - 0.5f) * 200).roundToInt()}%", onPeekChange) {
                cx = it; viewModel.updateClipMaskParams(selectedClip.id, cx, cy, scale, feather, rotation)
            }
            PanelSlider("Position Y", cy, 0.05f..0.95f, "${((cy - 0.5f) * 200).roundToInt()}%", onPeekChange) {
                cy = it; viewModel.updateClipMaskParams(selectedClip.id, cx, cy, scale, feather, rotation)
            }
            PanelSlider("Rotation", rotation, -180f..180f, "${rotation.roundToInt()}°", onPeekChange) {
                rotation = it; viewModel.updateClipMaskParams(selectedClip.id, cx, cy, scale, feather, rotation)
            }
        }
    }
}

// ── Overlay Panel ─────────────────────────────────────────────────────────────
@Composable
internal fun OverlayPanel(
    selectedClip: Clip?,
    onPeekChange: (Boolean) -> Unit,
    onPickOverlayVideo: () -> Unit,
    onPickPhoto: () -> Unit,
    viewModel: EditorViewModel,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    val haptic = rememberAurisHaptics()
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
            PanelPill("Add video overlay", Icons.Outlined.Layers, colors, typography, highlighted = true) {
                haptic(AurisHaptics.CLICK)
                onPickOverlayVideo()
            }
            PanelPill("Add photo", Icons.Outlined.Photo, colors, typography) {
                haptic(AurisHaptics.TICK)
                onPickPhoto()
            }
            if (selectedClip != null) {
                PanelPill(
                    label = if (selectedClip.chromaKey.enabled) "Chroma Key ON" else "Chroma Key",
                    icon = Icons.Outlined.FilterBAndW,
                    colors = colors,
                    typography = typography,
                    highlighted = selectedClip.chromaKey.enabled
                ) {
                    haptic(AurisHaptics.CLICK)
                    viewModel.openToolPanel(ToolPanel.CHROMA_KEY)
                }
            }
        }

        if (selectedClip != null) {
            var opacity by remember(selectedClip.id, selectedClip.opacity) { mutableStateOf(selectedClip.opacity) }
            PanelSlider("Opacity", opacity, 0f..1f, "${(opacity * 100).roundToInt()}%", onPeekChange) {
                opacity = it
                viewModel.updateClipOpacity(selectedClip.id, it)
            }
            Text("Blend mode", style = typography.labelMedium, color = StudioTokens.Muted)
            StudioChipGroup(
                items = BlendMode.entries,
                selectedItem = selectedClip.blendMode,
                labelOf = { it.label },
                onSelect = { viewModel.updateClipBlendMode(selectedClip.id, it) }
            )
        } else {
            StudioHintLine("Import an overlay clip or select an existing clip to adjust opacity and blend mode.")
        }
    }
}

@Composable
private fun PanelSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onPeekChange: (Boolean) -> Unit = {},
    onValueChange: (Float) -> Unit
) {
    StudioSliderRow(
        label = label,
        value = value,
        valueRange = range,
        valueLabel = valueText,
        onValueChange = onValueChange,
        onDragStateChange = onPeekChange
    )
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
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val accentSoft = if (colors.isLight) colors.accentContainer else StudioTokens.AccentSoft
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text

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
        Icon(icon, null, modifier = Modifier.size(16.dp), tint = if (highlighted) accent else StudioTokens.Muted)
        Spacer(Modifier.width(6.dp))
        Text(label, style = typography.labelLarge.copy(fontSize = 12.sp))
    }
}

@Composable
private fun PanelEmptyMessage(message: String, colors: AURISColorScheme, typography: AURISTypography) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = typography.bodySmall,
            color = if (colors.isLight) colors.textSecondary else StudioTokens.Muted
        )
    }
}
