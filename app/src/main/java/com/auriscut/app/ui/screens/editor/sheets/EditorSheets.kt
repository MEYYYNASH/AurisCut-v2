package com.auriscut.app.ui.screens.editor.sheets

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.auriscut.app.BuildConfig
import com.auriscut.app.data.model.*
import com.auriscut.app.data.repository.AudioSearchRepository
import com.auriscut.app.data.repository.CustomFontRepository
import com.auriscut.app.data.repository.MusicSourcePlatform
import com.auriscut.app.data.repository.OnlineAudioTrack
import com.auriscut.app.data.repository.ResolvedMusicLinkResult
import com.auriscut.app.engine.ExportFileManager
import com.auriscut.app.engine.GeminiAiEngine
import com.auriscut.app.ui.components.*
import com.auriscut.app.ui.screens.editor.EditorSheet
import com.auriscut.app.ui.screens.editor.EditorUiState
import com.auriscut.app.ui.screens.editor.EditorViewModel
import com.auriscut.app.ui.theme.AURIScutTheme
import com.auriscut.app.ui.theme.StudioTokens
import com.auriscut.app.ui.theme.VideoFontCatalog
import kotlinx.coroutines.delay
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

private enum class CaptionsFeatureTab(
    val label: String,
    val khmerHint: String,
    val icon: ImageVector
) {
    AUTO_AI("Auto / AI", "អក្សររត់ AI", Icons.Outlined.AutoAwesome),
    STYLE("Style", "ម៉ូតអក្សរ", Icons.Outlined.Palette),
    ANIMATION("Anim", "ចលនាអក្សរ", Icons.Outlined.Animation),
    SRT_TEXT("SRT & Text", "កែ · បកប្រែ", Icons.Outlined.Translate)
}

// ── 1. Pro AI Captions Studio Sheet Body (Fixed 4-Tab Segmented Bar · Single Source of Truth) ─────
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
    onCopySrt: () -> Unit,
    onExportSubtitleFormat: ((com.auriscut.app.engine.SubtitleExportFormat) -> Unit)? = null,
    hasGeminiApiKey: Boolean = false,
    activeGeminiModelName: String = "",
    autoSwitchEnabled: Boolean = true,
    onGenerateAiVideoCaptions: ((com.auriscut.app.engine.AiCaptionTrendMode, com.auriscut.app.engine.AiCaptionAudioSource) -> Unit)? = null,
    onGenerateAiVideoCaptionsPro: ((
        trendMode: com.auriscut.app.engine.AiCaptionTrendMode,
        audioSource: com.auriscut.app.engine.AiCaptionAudioSource,
        wordByWord: Boolean,
        removeFillerWords: Boolean,
        detectSpeakers: Boolean,
        silenceDetection: Boolean,
        autoPunctuation: Boolean,
        animation: TextAnimation
    ) -> Unit)? = null,
    onAnimationSelect: ((TextAnimation) -> Unit)? = null,
    onTranslateAiCaptions: (() -> Unit)? = null,
    onTranslateKhmerEnglish: (() -> Unit)? = null,
    onSwitchNextGeminiModel: (() -> Unit)? = null
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()
    val accent = colors.accent
    val accentSoft = colors.accentContainer
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val muted = colors.textSecondary

    val hasAiGenerator = hasGeminiApiKey && (onGenerateAiVideoCaptions != null || onGenerateAiVideoCaptionsPro != null)

    var activeTab by remember {
        mutableStateOf(CaptionsFeatureTab.AUTO_AI)
    }

    var showSaveStyleInput by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }
    var sheetTrendMode by remember { mutableStateOf(com.auriscut.app.engine.AiCaptionTrendMode.VIRAL_TREND) }
    var sheetAudioSource by remember { mutableStateOf(com.auriscut.app.engine.AiCaptionAudioSource.AUTO) }
    var showSmartOptions by remember { mutableStateOf(false) }
    var wordByWordMode by remember { mutableStateOf(false) }
    var removeFillerWords by remember { mutableStateOf(true) }
    var detectSpeakers by remember { mutableStateOf(false) }
    var silenceDetection by remember { mutableStateOf(true) }
    var autoPunctuation by remember { mutableStateOf(true) }
    var selectedCaptionAnim by remember { mutableStateOf(TextAnimation.WORD_SYNC) }

    // ── Fixed 4-Tab Segmented Bar (All 4 Buttons Fit on Screen Simultaneously · Zero Horizontal Scroll) ──
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("captions_feature_tabs_bar"),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CaptionsFeatureTab.entries.forEach { tab ->
            val isSelected = activeTab == tab
            Column(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) accent else raised)
                    .border(
                        width = 1.dp,
                        color = if (isSelected) accent else line,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable {
                        haptic(AurisHaptics.TICK)
                        activeTab = tab
                    }
                    .padding(horizontal = 6.dp, vertical = 7.dp)
                    .testTag("captions_tab_${tab.name.lowercase()}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (isSelected) colors.onAccent else accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = tab.label,
                        style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isSelected) colors.onAccent else textCol,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = tab.khmerHint,
                    style = typography.caption.copy(fontSize = 8.5.sp),
                    color = if (isSelected) colors.onAccent.copy(alpha = 0.88f) else muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    // ── Focused Feature Body (Shows ONLY the selected Feature Button's view) ──
    when (activeTab) {
        CaptionsFeatureTab.AUTO_AI -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(StudioTokens.CardRadius))
                    .background(raised)
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(StudioTokens.CardRadius))
                    .padding(12.dp)
                    .testTag("ai_video_captions_card"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Sleek Top Header: Language Button + Model Switch Button (or Offline Auto Captions)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(accentSoft)
                            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .clickable { onOpenLanguagePicker() }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("captions_language_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Outlined.Language, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                        Text(
                            text = if (captionLanguage == "Khmer") "Khmer 🇰🇭" else captionLanguage,
                            style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = accent
                        )
                        Icon(Icons.Outlined.ExpandMore, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                    }

                    if (hasAiGenerator) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = activeGeminiModelName.ifBlank { "Gemini Flash" },
                                style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (onSwitchNextGeminiModel != null) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(colors.surface)
                                        .border(1.dp, line, RoundedCornerShape(999.dp))
                                        .clickable { onSwitchNextGeminiModel() }
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                        .testTag("captions_switch_ai_model_chip"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Outlined.Autorenew, contentDescription = "Switch Model", tint = accent, modifier = Modifier.size(13.dp))
                                    Text("Switch", style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = accent)
                                }
                            }
                        }
                    } else {
                        StudioActionButton(
                            text = "Auto captions",
                            icon = Icons.Outlined.ClosedCaption,
                            variant = StudioButtonVariant.PRIMARY,
                            onClick = onAutoCaptions,
                            modifier = Modifier.testTag("captions_auto_button")
                        )
                    }
                }

                if (hasAiGenerator) {
                    // 1. Single horizontal row for Caption Mode
                    Text("1. Caption Mode", style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = muted)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        com.auriscut.app.engine.AiCaptionTrendMode.entries.forEach { mode ->
                            val active = sheetTrendMode == mode
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) accent else colors.surface)
                                    .border(1.dp, if (active) accent else line, RoundedCornerShape(10.dp))
                                    .clickable {
                                        haptic(AurisHaptics.TICK)
                                        sheetTrendMode = mode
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

                    // 2. Single horizontal row for Audio Source
                    Text("2. Sound Source", style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = muted)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        com.auriscut.app.engine.AiCaptionAudioSource.entries.forEach { src ->
                            val active = sheetAudioSource == src
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) accentSoft else colors.surface)
                                    .border(1.dp, if (active) accent else line, RoundedCornerShape(10.dp))
                                    .clickable {
                                        haptic(AurisHaptics.TICK)
                                        sheetAudioSource = src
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

                    // Collapsible Smart Options pill (keeps default view super clean!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface)
                            .border(1.dp, line, RoundedCornerShape(10.dp))
                            .clickable {
                                haptic(AurisHaptics.TICK)
                                showSmartOptions = !showSmartOptions
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.Tune, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                            Text(
                                text = "Smart Options (${if (wordByWordMode) "Word-by-Word" else "Sentence"} · ${selectedCaptionAnim.label})",
                                style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = textCol
                            )
                        }
                        Icon(
                            imageVector = if (showSmartOptions) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null,
                            tint = muted,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    if (showSmartOptions) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                Triple("Word-by-Word", wordByWordMode) { wordByWordMode = !wordByWordMode },
                                Triple("Speaker Colors", detectSpeakers) { detectSpeakers = !detectSpeakers },
                                Triple("Strip Fillers", removeFillerWords) { removeFillerWords = !removeFillerWords },
                                Triple("Silence Detect", silenceDetection) { silenceDetection = !silenceDetection },
                                Triple("Auto Punctuation", autoPunctuation) { autoPunctuation = !autoPunctuation }
                            ).forEach { (label, active, toggle) ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) accentSoft else colors.surface)
                                        .border(1.dp, if (active) accent else line, RoundedCornerShape(8.dp))
                                        .clickable {
                                            haptic(AurisHaptics.TICK)
                                            toggle()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = if (active) "$label ✓" else label,
                                        style = typography.labelSmall.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                                        color = if (active) accent else textCol
                                    )
                                }
                            }
                        }
                    }

                    // Primary Generate CTA + Local Auto Captions button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StudioActionButton(
                            text = "Generate ${sheetTrendMode.label} ($captionLanguage)",
                            icon = Icons.Outlined.AutoAwesome,
                            variant = StudioButtonVariant.PRIMARY,
                            onClick = {
                                if (onGenerateAiVideoCaptionsPro != null) {
                                    onGenerateAiVideoCaptionsPro(
                                        sheetTrendMode,
                                        sheetAudioSource,
                                        wordByWordMode,
                                        removeFillerWords,
                                        detectSpeakers,
                                        silenceDetection,
                                        autoPunctuation,
                                        selectedCaptionAnim
                                    )
                                } else {
                                    onGenerateAiVideoCaptions?.invoke(sheetTrendMode, sheetAudioSource)
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("captions_ai_generate_video_button")
                        )
                        StudioActionButton(
                            text = "Auto",
                            icon = Icons.Outlined.ClosedCaption,
                            variant = StudioButtonVariant.SECONDARY,
                            onClick = onAutoCaptions,
                            modifier = Modifier.testTag("captions_auto_button")
                        )
                    }
                } else {
                    StudioTextField(
                        value = linesText,
                        onValueChange = onLinesChange,
                        label = "Caption lines (Khmer & English — one cue per line)",
                        placeholder = "Paste or type lines — each line becomes a timed caption pill",
                        singleLine = false,
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.testTag("captions_lines_input")
                    )
                }
            }
        }

        CaptionsFeatureTab.STYLE -> {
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Caption Style Templates",
                        style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = textCol
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (showSaveStyleInput) accentSoft else colors.surface)
                            .border(1.dp, if (showSaveStyleInput) accent else line, RoundedCornerShape(8.dp))
                            .clickable { showSaveStyleInput = !showSaveStyleInput }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("captions_save_style_chip"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Outlined.BookmarkBorder, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                        Text("Save style", style = typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = accent)
                    }
                }

                // Clean 2-column grid for CaptionStyle templates
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CaptionStyle.entries.chunked(2).forEach { rowStyles ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowStyles.forEach { styleItem ->
                                val isSelected = selectedStyle == styleItem
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(if (isSelected) accentSoft else colors.surface)
                                        .border(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) accent else line,
                                            shape = RoundedCornerShape(11.dp)
                                        )
                                        .clickable {
                                            haptic(AurisHaptics.CLICK)
                                            onStyleSelect(styleItem)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = styleItem.label,
                                        style = typography.labelLarge.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium),
                                        color = if (isSelected) accent else textCol
                                    )
                                    if (isSelected) {
                                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                            if (rowStyles.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (showSaveStyleInput) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StudioTextField(
                            value = presetNameInput,
                            onValueChange = { presetNameInput = it },
                            placeholder = "Preset name (e.g. Hormozi Khmer)",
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        savedPresets.forEach { preset ->
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                                    .background(colors.surface)
                                    .border(1.dp, line, RoundedCornerShape(StudioTokens.ChipRadius))
                                    .clickable { onApplySavedPreset(preset) }
                                    .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(preset.name, style = typography.labelMedium, color = textCol)
                                IconButton(
                                    onClick = { onDeleteSavedPreset(preset.id) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Outlined.Close, "Remove style", tint = muted, modifier = Modifier.size(13.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        CaptionsFeatureTab.ANIMATION -> {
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
                    text = "Text-Following-Voice Animations (ចលនាអក្សររត់តាមសំឡេង)",
                    style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = textCol
                )

                StudioSwitchRow(
                    title = "Word-by-word highlight & voice sync",
                    subtitle = "Active word highlights and animates in sync with speech",
                    checked = wordHighlight,
                    onCheckedChange = onWordHighlightChange,
                    modifier = Modifier.testTag("captions_word_highlight_switch")
                )

                val animItems = remember {
                    listOf(
                        Triple(TextAnimation.WORD_SYNC, "Highlight word as spoken", Icons.Outlined.GraphicEq),
                        Triple(TextAnimation.KARAOKE, "Fill color with voice timing", Icons.Outlined.MusicNote),
                        Triple(TextAnimation.POP_UP_WORDS, "Each word pops when spoken", Icons.Outlined.ChatBubbleOutline),
                        Triple(TextAnimation.BOUNCING_BALL, "Ball jumps across words", Icons.Outlined.SportsBasketball),
                        Triple(TextAnimation.BOUNCE, "Word bounces on speech", Icons.Outlined.TrendingUp),
                        Triple(TextAnimation.SHAKE, "Text shakes with voice energy", Icons.Outlined.Vibration),
                        Triple(TextAnimation.ZOOM, "Words zoom into view", Icons.Outlined.ZoomIn),
                        Triple(TextAnimation.TYPEWRITER, "Letters appear progressively", Icons.Outlined.Keyboard),
                        Triple(TextAnimation.FOLLOW_VOICE, "Pulse scale with voice beat", Icons.Outlined.RecordVoiceOver),
                        Triple(TextAnimation.DYNAMIC_POS, "Auto-shift caption position", Icons.Outlined.OpenWith),
                        Triple(TextAnimation.EMPHASIS, "Make key words bigger", Icons.Outlined.FormatSize),
                        Triple(TextAnimation.ROLLING_3D, "3D flip in on beat", Icons.Outlined.ViewInAr)
                    )
                }

                // Clean 2-column grid of dedicated animation feature buttons
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    animItems.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { (anim, desc, icon) ->
                                val isSelected = selectedCaptionAnim == anim
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(if (isSelected) accentSoft else colors.surface)
                                        .border(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) accent else line,
                                            shape = RoundedCornerShape(11.dp)
                                        )
                                        .clickable {
                                            haptic(AurisHaptics.CLICK)
                                            selectedCaptionAnim = anim
                                            onAnimationSelect?.invoke(anim)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 9.dp)
                                        .testTag("caption_anim_btn_${anim.name.lowercase()}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = anim.label,
                                        tint = if (isSelected) accent else muted,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = anim.label,
                                            style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = if (isSelected) accent else textCol,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = desc,
                                            style = typography.caption.copy(fontSize = 9.sp),
                                            color = muted,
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

        CaptionsFeatureTab.SRT_TEXT -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(StudioTokens.CardRadius))
                    .background(raised)
                    .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (hasGeminiApiKey && (onTranslateKhmerEnglish != null || onTranslateAiCaptions != null)) {
                    Text(
                        text = "AI Subtitle Translation (បកប្រែអក្សររត់)",
                        style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = textCol
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (onTranslateKhmerEnglish != null) {
                            StudioActionButton(
                                text = "Khmer 🇰🇭 ↔ English",
                                icon = Icons.Outlined.SwapHoriz,
                                variant = StudioButtonVariant.PRIMARY,
                                onClick = onTranslateKhmerEnglish,
                                modifier = Modifier.weight(1f).testTag("captions_khmer_english_translate_button")
                            )
                        }
                        if (onTranslateAiCaptions != null) {
                            StudioActionButton(
                                text = "Translate → $captionLanguage",
                                icon = Icons.Outlined.Translate,
                                variant = StudioButtonVariant.SECONDARY,
                                onClick = onTranslateAiCaptions,
                                modifier = Modifier.weight(1f).testTag("captions_ai_translate_button")
                            )
                        }
                    }
                    HorizontalDivider(color = line)
                }

                StudioTextField(
                    value = linesText,
                    onValueChange = onLinesChange,
                    label = "Caption lines (Khmer & English — one cue per line)",
                    placeholder = "Paste or type lines — each line becomes a timed caption pill",
                    singleLine = false,
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.testTag("captions_lines_input")
                )

                Text(
                    text = "Import & Export Subtitles (SRT · ASS · TXT)",
                    style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = textCol
                )

                StudioActionButton(
                    text = "Import SRT / ASS / TXT File",
                    icon = Icons.Outlined.UploadFile,
                    variant = StudioButtonVariant.PRIMARY,
                    onClick = onImportSrt,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioActionButton(
                        text = "Export SRT",
                        icon = Icons.Outlined.ContentCopy,
                        variant = StudioButtonVariant.SECONDARY,
                        onClick = {
                            if (onExportSubtitleFormat != null) {
                                onExportSubtitleFormat(com.auriscut.app.engine.SubtitleExportFormat.SRT)
                            } else {
                                onCopySrt()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    if (onExportSubtitleFormat != null) {
                        StudioActionButton(
                            text = "Export ASS",
                            icon = Icons.Outlined.Subtitles,
                            variant = StudioButtonVariant.SECONDARY,
                            onClick = { onExportSubtitleFormat(com.auriscut.app.engine.SubtitleExportFormat.ASS) },
                            modifier = Modifier.weight(1f)
                        )
                        StudioActionButton(
                            text = "Export TXT",
                            icon = Icons.Outlined.Description,
                            variant = StudioButtonVariant.SECONDARY,
                            onClick = { onExportSubtitleFormat(com.auriscut.app.engine.SubtitleExportFormat.TXT) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    StudioHintLine("Select a feature button above · Tap Apply to save caption changes.")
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
    onOpenExportComplete: (File) -> Unit = {},
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val accent = colors.accent
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val muted = colors.textSecondary

    var resolution by remember(project?.resolution) { mutableStateOf(project?.resolution ?: Resolution.HD_1080) }
    var frameRate by remember(project?.frameRate) {
        mutableStateOf(
            project?.frameRate?.takeIf { it in listOf(FrameRate.FPS_24, FrameRate.FPS_30, FrameRate.FPS_60) }
                ?: FrameRate.FPS_30
        )
    }
    var format by remember { mutableStateOf(ExportFormat.MP4) }
    var quality by remember { mutableStateOf(ExportQuality.HIGH) }
    var fileName by remember(project?.id) {
        mutableStateOf(ExportFileManager.defaultExportFileName("mp4").substringBeforeLast('.'))
    }

    val hasClips = project?.tracks?.any { it.clips.isNotEmpty() } == true

    StudioTextField(
        value = fileName,
        onValueChange = { fileName = it },
        label = "File name",
        placeholder = "Video_YYYY-MM-DD_HH-MM",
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
            Text("Ready: ${lastExportedFile.name}", style = typography.bodySmall, color = textCol)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioActionButton(
                    text = "Save & Share",
                    icon = Icons.Outlined.CheckCircle,
                    variant = StudioButtonVariant.PRIMARY,
                    onClick = { onOpenExportComplete(lastExportedFile) },
                    modifier = Modifier.weight(1f).testTag("export_sheet_open_complete_button")
                )
                StudioActionButton(
                    text = "Quick Share",
                    icon = Icons.Outlined.Share,
                    variant = StudioButtonVariant.SECONDARY,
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
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val muted = colors.textSecondary
    val accent = colors.accent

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

    var keyDraft by remember(uiState.geminiApiKey) { mutableStateOf(uiState.geminiApiKey) }
    var showKeyText by remember { mutableStateOf(false) }

    // ── AI Feature Key (Gemini API) inline card inside Editor Settings Sheet ──
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(StudioTokens.CardRadius))
            .background(raised)
            .border(
                1.dp,
                if (uiState.hasGeminiApiKey) accent.copy(alpha = 0.55f) else line,
                RoundedCornerShape(StudioTokens.CardRadius)
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Key, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Column {
                    Text(
                        text = "AI Feature Key (Gemini API)",
                        style = typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = textCol
                    )
                    Text(
                        text = if (uiState.hasGeminiApiKey) "AI Studio & AI Timed Captions unlocked" else "Enter Gemini API Key to unlock AI features",
                        style = typography.caption,
                        color = muted
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (uiState.hasGeminiApiKey) colors.accentContainer else colors.surface)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (uiState.hasGeminiApiKey) "ACTIVE" else "NO KEY",
                    style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (uiState.hasGeminiApiKey) accent else muted
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioTextField(
                value = if (showKeyText) keyDraft else keyDraft.map { '•' }.joinToString(""),
                onValueChange = { newVal ->
                    if (showKeyText || keyDraft.isEmpty()) keyDraft = newVal
                },
                placeholder = "Paste Gemini API Key (AIzaSy...)",
                modifier = Modifier.weight(1f).testTag("project_settings_gemini_key_input")
            )
            IconButton(
                onClick = { showKeyText = !showKeyText },
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .border(1.dp, line, RoundedCornerShape(10.dp))
            ) {
                Icon(
                    imageVector = if (showKeyText) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = "Toggle key visibility",
                    tint = textCol,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioActionButton(
                text = "Paste",
                icon = Icons.Outlined.ContentPaste,
                variant = StudioButtonVariant.SECONDARY,
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                    if (clip.isNotBlank()) {
                        keyDraft = clip
                        viewModel.setGeminiApiKey(clip)
                    }
                },
                modifier = Modifier.weight(1f)
            )
            StudioActionButton(
                text = if (uiState.isVerifyingGeminiKey) "Verifying…" else "Verify & Unlock",
                icon = Icons.Outlined.VerifiedUser,
                variant = StudioButtonVariant.PRIMARY,
                enabled = keyDraft.trim().isNotBlank() && !uiState.isVerifyingGeminiKey,
                onClick = { viewModel.setGeminiApiKey(keyDraft.trim()) },
                modifier = Modifier.weight(1.2f).testTag("project_settings_save_gemini_key")
            )
            if (uiState.geminiApiKey.isNotEmpty() || keyDraft.isNotEmpty()) {
                StudioActionButton(
                    text = "Clear",
                    icon = Icons.Outlined.DeleteOutline,
                    variant = StudioButtonVariant.DANGER,
                    onClick = {
                        keyDraft = ""
                        viewModel.setGeminiApiKey("")
                    }
                )
            }
        }

        if (!uiState.geminiVerifyMessage.isNullOrBlank()) {
            Text(
                text = uiState.geminiVerifyMessage,
                style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                color = if (uiState.hasGeminiApiKey) colors.success else accent
            )
        }

        // ── STRICT VERIFIED KEY-GATE: Show Auto-Detected Tier, Token Tracker, Auto-Switch (អស់ token), and Models ONLY when token is VERIFIED true ──
        if (uiState.hasGeminiApiKey) {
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
            val exhaustedCount = availableModels.count { it.id in tokenState.exhaustedModelIds }

            HorizontalDivider(color = line)

            val budget = uiState.tokenBudget
            val budgetColor = when {
                budget.isLimitReached -> colors.error
                budget.isLowBalance -> colors.warning
                else -> colors.success
            }
            // Read-Only Auto-Detected Tier & Persistent DataStore Token Balance Tracker
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .border(1.dp, if (budget.isLimitReached) colors.error.copy(alpha = 0.55f) else line, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (uiState.geminiProPlanEnabled) "Pro Plan (Auto-Detected)" else "Free Tier (Auto-Detected)",
                            style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = textCol
                        )
                        Text(
                            text = "Remaining: ${com.auriscut.app.data.repository.GeminiTokenBudgetStore.formatTokenCount(budget.remainingTokens)} / ${com.auriscut.app.data.repository.GeminiTokenBudgetStore.formatTokenCount(budget.tokenLimit)} tok · Used: ${com.auriscut.app.data.repository.GeminiTokenBudgetStore.formatTokenCount(budget.usedTokens)}",
                            style = typography.caption,
                            color = muted
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(budgetColor.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = when {
                                budget.isLimitReached -> "Limit Reached"
                                exhaustedCount > 0 -> "$exhaustedCount 429"
                                else -> "${budget.remainingPercent}% Left"
                            },
                            style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = budgetColor
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.surfaceElevated)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(budget.usageFraction.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(budgetColor)
                    )
                }
                if (budget.usedTokens > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (budget.isLimitReached) "AI calls blocked to protect token limit" else "${budget.requestCount} requests saved in DataStore",
                            style = typography.caption,
                            color = if (budget.isLimitReached) colors.error else muted
                        )
                        Text(
                            text = "Reset Usage",
                            style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.accentContainer)
                                .clickable { viewModel.resetGeminiTokenUsage() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("editor_sheet_reset_token_usage_btn")
                        )
                    }
                }
            }

            StudioSwitchRow(
                title = "Block Calls at Token Limit",
                subtitle = "Prevent Gemini API requests when remaining balance reaches 0",
                checked = budget.enforceLimitGuard,
                onCheckedChange = { viewModel.setGeminiTokenLimitGuard(it) }
            )

            StudioSwitchRow(
                title = "Auto-Switch Model (អស់ Token)",
                subtitle = "Automatically switch to next ready AI model on quota limit",
                checked = uiState.autoSwitchGeminiModel,
                onCheckedChange = { viewModel.setAutoSwitchGeminiModel(it) }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Verified Models (${availableModels.size})",
                    style = typography.labelMedium,
                    color = muted
                )
                StudioActionButton(
                    text = "Switch Model",
                    icon = Icons.Outlined.Autorenew,
                    variant = StudioButtonVariant.SECONDARY,
                    onClick = { viewModel.switchToNextGeminiModel() }
                )
            }
            StudioChipGroup(
                items = availableModels,
                selectedItem = activeModel,
                labelOf = { m ->
                    val proSuffix = if (m.isProPlanOnly) " [PRO]" else ""
                    val statusSuffix = when {
                        m.id in tokenState.unavailableModelIds -> " (N/A)"
                        m.id in tokenState.exhaustedModelIds -> " (429)"
                        else -> ""
                    }
                    "${m.displayName}$proSuffix$statusSuffix"
                },
                onSelect = { viewModel.setSelectedGeminiModelId(it.id) }
            )
        }
    }

    SettingsNavRow("Theme", uiState.appTheme.label, Icons.Outlined.Palette) {
        viewModel.openSheet(EditorSheet.ThemePicker)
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
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val muted = colors.textSecondary
    val accent = colors.accent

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
    hasGeminiApiKey: Boolean = false,
    onSelectPanel: (ToolPanel) -> Unit,
    onOpenCaptions: () -> Unit,
    onOpenAudioSearch: () -> Unit,
    onOpenProjectSettings: () -> Unit,
    onPickVideo: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickAudio: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val accent = colors.accent
    val muted = colors.textSecondary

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
    val tools = buildList {
        // STRICT KEY-GATE: Show AI Studio tool chip ONLY when user has input Gemini API Key
        if (hasGeminiApiKey) {
            add(Triple("AI Studio", Icons.Outlined.AutoAwesome) { onSelectPanel(ToolPanel.AI_STUDIO) })
        }
        add(Triple("Motion Blur", Icons.Outlined.BlurOn) { onSelectPanel(ToolPanel.MOTION_BLUR) })
        add(Triple("Song search", Icons.Outlined.Search) { onOpenAudioSearch() })
        add(Triple("Captions", Icons.Outlined.ClosedCaption) { onOpenCaptions() })
        add(Triple("Filters", Icons.Outlined.AutoAwesome) { onSelectPanel(ToolPanel.FILTERS) })
        add(Triple("Adjust", Icons.Outlined.Tune) { onSelectPanel(ToolPanel.ADJUST) })
        add(Triple("Crop", Icons.Outlined.Crop) { onSelectPanel(ToolPanel.CROP) })
        add(Triple("Transform", Icons.Outlined.Transform) { onSelectPanel(ToolPanel.TRANSFORM) })
        add(Triple("Speed", Icons.Outlined.Speed) { onSelectPanel(ToolPanel.SPEED) })
        add(Triple("Animation", Icons.Outlined.Animation) { onSelectPanel(ToolPanel.ANIMATION) })
        add(Triple("Keyframes", Icons.Outlined.Diamond) { onSelectPanel(ToolPanel.KEYFRAMES) })
        add(Triple("Transitions", Icons.Outlined.AutoAwesomeMotion) { onSelectPanel(ToolPanel.TRANSITIONS) })
        add(Triple("Mask", Icons.Outlined.FilterTiltShift) { onSelectPanel(ToolPanel.MASK) })
        add(Triple("Chroma Key", Icons.Outlined.FilterBAndW) { onSelectPanel(ToolPanel.CHROMA_KEY) })
        add(Triple("Stabilize", Icons.Outlined.CenterFocusStrong) { onSelectPanel(ToolPanel.STABILIZE) })
        add(Triple("Stickers", Icons.Outlined.EmojiEmotions) { onSelectPanel(ToolPanel.STICKERS) })
        add(Triple("Settings", Icons.Outlined.Settings) { onOpenProjectSettings() })
    }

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

// ── 5. YouTube Popular Song Search & TikTok / YouTube Link Music Importer ─────
private enum class AudioSheetTab(val label: String) {
    POPULAR_SEARCH("YouTube Popular"),
    LINK_IMPORT("TikTok / YT Link")
}

@Composable
fun YouTubeAudioSearchSheetBody(
    projectId: String,
    onImportAudioUri: (Uri) -> Unit,
    onImportNamedAudioUri: ((Uri, String) -> Unit)? = null,
    onImportTrimmedAudioUri: ((Uri, String, Long, Long?, Long, Long) -> Unit)? = null,
    onPickLocalAudioFile: () -> Unit,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()

    var activeTab by remember { mutableStateOf(AudioSheetTab.POPULAR_SEARCH) }
    var query by remember { mutableStateOf("") }
    var popularFirst by remember { mutableStateOf(true) }
    var selectedCategory by remember { mutableStateOf("Popular Hits") }
    var isSearching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<OnlineAudioTrack>>(emptyList()) }

    // TikTok / YouTube Link Import state
    var linkInput by remember { mutableStateOf("") }
    var isResolvingLink by remember { mutableStateOf(false) }
    var linkError by remember { mutableStateOf<String?>(null) }
    var resolvedLink by remember { mutableStateOf<ResolvedMusicLinkResult?>(null) }

    // Audio Preview & Add state
    var playingTrackId by remember { mutableStateOf<String?>(null) }
    var loadingPreviewTrackId by remember { mutableStateOf<String?>(null) }
    var previewProgress by remember { mutableFloatStateOf(0f) }
    var previewElapsedSec by remember { mutableIntStateOf(0) }
    var previewTotalSec by remember { mutableIntStateOf(30) }
    var downloadingTrackId by remember { mutableStateOf<String?>(null) }
    var addedTrackIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val mediaPlayerRef = remember { mutableStateOf<MediaPlayer?>(null) }

    fun stopPreview() {
        runCatching {
            mediaPlayerRef.value?.stop()
            mediaPlayerRef.value?.release()
        }
        mediaPlayerRef.value = null
        playingTrackId = null
        loadingPreviewTrackId = null
        previewProgress = 0f
        previewElapsedSec = 0
    }

    fun togglePreview(track: OnlineAudioTrack, startAtMs: Long = 0L) {
        if (playingTrackId == track.id || loadingPreviewTrackId == track.id) {
            stopPreview()
            return
        }
        stopPreview()
        loadingPreviewTrackId = track.id
        scope.launch {
            runCatching {
                val playableSource = AudioSearchRepository.ensurePlayablePreviewUrl(context, track)
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    setDataSource(playableSource)
                    setOnPreparedListener { player ->
                        loadingPreviewTrackId = null
                        playingTrackId = track.id
                        val durSec = (player.duration / 1000).coerceIn(5, 600)
                        previewTotalSec = durSec
                        if (startAtMs > 0L && startAtMs < player.duration) {
                            runCatching { player.seekTo(startAtMs.toInt()) }
                        }
                        player.start()
                    }
                    setOnCompletionListener {
                        playingTrackId = null
                        loadingPreviewTrackId = null
                        previewProgress = 0f
                        previewElapsedSec = 0
                    }
                    setOnErrorListener { _, _, _ ->
                        playingTrackId = null
                        loadingPreviewTrackId = null
                        previewProgress = 0f
                        true
                    }
                    prepareAsync()
                }
                mediaPlayerRef.value = mp
            }.onFailure { err ->
                loadingPreviewTrackId = null
                playingTrackId = null
                val msg = err.message ?: "Could not load audio preview"
                if (activeTab == AudioSheetTab.LINK_IMPORT) linkError = msg else searchError = msg
            }
        }
    }

    // Poll live preview progress while playing
    LaunchedEffect(playingTrackId) {
        val currentId = playingTrackId ?: return@LaunchedEffect
        while (playingTrackId == currentId) {
            val mp = mediaPlayerRef.value
            if (mp != null) {
                runCatching {
                    if (mp.isPlaying) {
                        val posMs = mp.currentPosition.coerceAtLeast(0)
                        val durMs = mp.duration.takeIf { it > 0 } ?: 30_000
                        previewElapsedSec = (posMs / 1000).coerceAtLeast(0)
                        previewTotalSec = (durMs / 1000).coerceAtLeast(1)
                        previewProgress = (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                    }
                }
            }
            delay(150L)
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopPreview() }
    }

    fun addTrackToProject(
        track: OnlineAudioTrack,
        trimStartMs: Long = 0L,
        trimEndOffsetMs: Long? = null,
        fadeInMs: Long = 0L,
        fadeOutMs: Long = 0L,
        closeAfterAdd: Boolean = false
    ) {
        haptic(AurisHaptics.CLICK)
        stopPreview()
        scope.launch {
            downloadingTrackId = track.id
            statusMessage = "Adding \"${track.title.take(24)}\" to project…"
            searchError = null
            linkError = null
            AudioSearchRepository.downloadPreviewToProject(context, projectId, track)
                .onSuccess { uri ->
                    val cleanLabel = "${track.title} · ${track.artist}"
                    when {
                        onImportTrimmedAudioUri != null -> {
                            onImportTrimmedAudioUri(
                                uri,
                                cleanLabel,
                                trimStartMs,
                                trimEndOffsetMs,
                                fadeInMs,
                                fadeOutMs
                            )
                        }
                        onImportNamedAudioUri != null -> {
                            onImportNamedAudioUri(uri, cleanLabel)
                        }
                        else -> {
                            onImportAudioUri(uri)
                        }
                    }
                    addedTrackIds = addedTrackIds + track.id
                    val trimSummary = if (trimStartMs > 0L || trimEndOffsetMs != null) {
                        val endSec = ((trimEndOffsetMs ?: track.durationMs) / 1000f)
                        " (${String.format("%.1fs..%.1fs", trimStartMs / 1000f, endSec)})"
                    } else ""
                    statusMessage = "Added \"${track.title.take(20)}\"$trimSummary to audio track"
                    if (closeAfterAdd) {
                        onDone()
                    }
                }
                .onFailure { err ->
                    statusMessage = null
                    val msg = err.message ?: "Could not add song"
                    if (activeTab == AudioSheetTab.LINK_IMPORT) linkError = msg else searchError = msg
                }
            downloadingTrackId = null
        }
    }

    fun resolveLinkInput(rawLink: String) {
        val trimmed = rawLink.trim()
        if (trimmed.isEmpty()) {
            linkError = "Paste a TikTok or YouTube music link first"
            return
        }
        stopPreview()
        scope.launch {
            isResolvingLink = true
            linkError = null
            statusMessage = "Extracting exact audio from link…"
            AudioSearchRepository.resolveMusicFromLink(trimmed)
                .onSuccess { resolved ->
                    resolvedLink = resolved
                    statusMessage = "Downloading exact ${resolved.platform.label} audio stream…"
                    runCatching {
                        AudioSearchRepository.ensurePlayablePreviewUrl(context, resolved.primaryTrack)
                    }.onSuccess {
                        statusMessage = "Exact ${resolved.platform.label} audio ready — playing preview"
                        togglePreview(resolved.primaryTrack)
                    }.onFailure { dlErr ->
                        statusMessage = null
                        linkError = dlErr.message ?: "Resolved metadata, but could not download audio stream"
                    }
                }
                .onFailure { err ->
                    statusMessage = null
                    linkError = err.message ?: "Could not resolve music link"
                }
            isResolvingLink = false
        }
    }

    fun runSearch(term: String, sortPopularFirst: Boolean = popularFirst) {
        val trimmed = term.trim()
        if (trimmed.isEmpty()) return
        // If user pasted a TikTok or YouTube link into the search box, auto-resolve it!
        if (AudioSearchRepository.detectPlatformFromInput(trimmed) != null) {
            linkInput = trimmed
            activeTab = AudioSheetTab.LINK_IMPORT
            resolveLinkInput(trimmed)
            return
        }
        stopPreview()
        scope.launch {
            isSearching = true
            searchError = null
            statusMessage = null
            AudioSearchRepository.searchSongs(trimmed, popularFirst = sortPopularFirst)
                .onSuccess { list ->
                    results = list
                    if (list.isEmpty()) searchError = "No songs found for \"$trimmed\""
                }
                .onFailure { err ->
                    searchError = err.message ?: "Search failed. Check internet connection."
                }
            isSearching = false
        }
    }

    // Automatically load popular songs on initial open so popular results are shown immediately
    LaunchedEffect(Unit) {
        if (results.isEmpty() && !isSearching) {
            runSearch("Popular hits 2025", sortPopularFirst = true)
        }
    }

    // ── Top Mode Switcher: YouTube Popular Search vs TikTok / YouTube Link Import ──
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceElevated)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AudioSheetTab.entries.forEach { tab ->
            val selected = activeTab == tab
            val tabIcon = if (tab == AudioSheetTab.POPULAR_SEARCH) Icons.Outlined.Whatshot else Icons.Outlined.Link
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) colors.accent else Color.Transparent)
                    .clickable {
                        haptic(AurisHaptics.TICK)
                        activeTab = tab
                    }
                    .padding(vertical = 10.dp, horizontal = 10.dp)
                    .testTag(if (tab == AudioSheetTab.POPULAR_SEARCH) "tab_youtube_popular_search" else "tab_link_music_import"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = tabIcon,
                    contentDescription = null,
                    tint = if (selected) colors.onAccent else colors.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = tab.label,
                    style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (selected) colors.onAccent else colors.textPrimary,
                    maxLines = 1
                )
            }
        }
    }

    if (activeTab == AudioSheetTab.POPULAR_SEARCH) {
        // ── TAB 1: YouTube Song Search (Popular Results First) ────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search song, artist, or paste YT/TikTok link…",
                modifier = Modifier.weight(1f).testTag("youtube_audio_search_input")
            )
            StudioActionButton(
                text = "Search",
                icon = Icons.Outlined.Search,
                variant = StudioButtonVariant.PRIMARY,
                enabled = query.isNotBlank() && !isSearching,
                onClick = {
                    haptic(AurisHaptics.CLICK)
                    runSearch(query, popularFirst)
                },
                modifier = Modifier.testTag("youtube_audio_search_submit")
            )
        }

        // Popular First filter pill + Category tags
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Popular Results First Toggle Pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                    .background(if (popularFirst) colors.accentContainer else colors.surfaceElevated)
                    .border(
                        1.dp,
                        if (popularFirst) colors.accent else colors.borderSubtle,
                        RoundedCornerShape(StudioTokens.ChipRadius)
                    )
                    .clickable {
                        haptic(AurisHaptics.TICK)
                        popularFirst = !popularFirst
                        val term = query.ifBlank { selectedCategory }
                        runSearch(term, sortPopularFirst = popularFirst)
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("popular_results_first_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Whatshot,
                    contentDescription = null,
                    tint = if (popularFirst) colors.accent else colors.textSecondary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (popularFirst) "Popular First ✓" else "Popular First",
                    style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (popularFirst) colors.accent else colors.textSecondary
                )
            }

            val categories = listOf(
                "Popular Hits" to "Popular hits 2025",
                "TikTok Viral" to "TikTok viral hits",
                "Phonk Slowed" to "Phonk slowed",
                "Lo-Fi Chill" to "Lo-fi chill beats",
                "Cinematic" to "Cinematic soundtrack",
                "Vlog Upbeat" to "Vlog upbeat music",
                "Khmer Popular" to "Khmer popular song"
            )
            categories.forEach { (label, searchTerm) ->
                val isSelectedCat = selectedCategory == label && query.isBlank()
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                        .background(if (isSelectedCat) colors.accentContainer else colors.surfaceElevated)
                        .border(
                            1.dp,
                            if (isSelectedCat) colors.accent else colors.borderSubtle,
                            RoundedCornerShape(StudioTokens.ChipRadius)
                        )
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            selectedCategory = label
                            query = label
                            runSearch(searchTerm, popularFirst)
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = label,
                        style = typography.labelSmall,
                        color = if (isSelectedCat) colors.accent else colors.textSecondary
                    )
                }
            }
        }

        // Quick action row: Paste Link from TikTok/YouTube, Open YouTube, or Import Local Audio File
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioActionButton(
                text = "Import Link",
                icon = Icons.Outlined.Link,
                variant = StudioButtonVariant.SECONDARY,
                onClick = {
                    haptic(AurisHaptics.TICK)
                    activeTab = AudioSheetTab.LINK_IMPORT
                },
                modifier = Modifier.weight(1f).testTag("switch_to_link_import_button")
            )
            StudioActionButton(
                text = "Open YouTube",
                icon = Icons.Outlined.PlayCircleOutline,
                variant = StudioButtonVariant.SECONDARY,
                onClick = {
                    haptic(AurisHaptics.TICK)
                    AudioSearchRepository.openYouTubeSearch(context, query)
                },
                modifier = Modifier.weight(1f).testTag("open_youtube_search_button")
            )
            StudioActionButton(
                text = "Local File",
                icon = Icons.Outlined.LibraryMusic,
                variant = StudioButtonVariant.SECONDARY,
                onClick = {
                    stopPreview()
                    onPickLocalAudioFile()
                },
                modifier = Modifier.weight(1f).testTag("import_downloaded_audio_button")
            )
        }
    } else {
        // ── TAB 2: Import Link Music from TikTok or YouTube ───────────────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(StudioTokens.CardRadius))
                .background(colors.surfaceElevated)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(StudioTokens.CardRadius))
                .padding(12.dp),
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
                    Icon(
                        imageVector = Icons.Outlined.Link,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Import Music Link (TikTok or YouTube)",
                        style = typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                }

                // Paste from Clipboard pill
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.accentContainer)
                        .border(1.dp, colors.accent, RoundedCornerShape(8.dp))
                        .clickable {
                            haptic(AurisHaptics.CLICK)
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clipText = clipboard?.primaryClip
                                ?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)
                                ?.coerceToText(context)
                                ?.toString()
                                ?.trim()
                                .orEmpty()
                            if (clipText.isNotBlank()) {
                                linkInput = clipText
                                resolveLinkInput(clipText)
                            } else {
                                linkError = "Clipboard is empty — paste or tap a sample link below"
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("paste_music_link_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentPaste,
                        contentDescription = "Paste link",
                        tint = colors.accent,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Paste Link",
                        style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.accent
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StudioTextField(
                    value = linkInput,
                    onValueChange = { linkInput = it },
                    placeholder = "https://www.tiktok.com/… or https://youtu.be/…",
                    modifier = Modifier.weight(1f).testTag("music_link_input_field")
                )
                StudioActionButton(
                    text = if (isResolvingLink) "…" else "Fetch",
                    icon = Icons.Outlined.Download,
                    variant = StudioButtonVariant.PRIMARY,
                    enabled = linkInput.isNotBlank() && !isResolvingLink,
                    onClick = {
                        haptic(AurisHaptics.CLICK)
                        resolveLinkInput(linkInput)
                    },
                    modifier = Modifier.testTag("resolve_music_link_button")
                )
            }

            // Quick try links & Open TikTok / Open YouTube launchers
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val sampleLinks = listOf(
                    "NCS On & On (YT)" to "https://youtu.be/K4DyBUG242c",
                    "Alan Walker Fade (YT)" to "https://youtu.be/bM7SZ5SBzyY",
                    "NCS Invincible (YT)" to "https://youtu.be/J2X5mJ3HDYE"
                )
                sampleLinks.forEach { (label, sampleUrl) ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                            .background(colors.surface)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(StudioTokens.ChipRadius))
                            .clickable {
                                haptic(AurisHaptics.TICK)
                                linkInput = sampleUrl
                                resolveLinkInput(sampleUrl)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(label, style = typography.labelSmall, color = colors.textSecondary)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioActionButton(
                    text = "Open TikTok",
                    icon = Icons.Outlined.MusicNote,
                    variant = StudioButtonVariant.SECONDARY,
                    onClick = {
                        haptic(AurisHaptics.TICK)
                        AudioSearchRepository.openTikTokSearch(context, query)
                    },
                    modifier = Modifier.weight(1f).testTag("open_tiktok_app_button")
                )
                StudioActionButton(
                    text = "Open YouTube",
                    icon = Icons.Outlined.PlayCircleOutline,
                    variant = StudioButtonVariant.SECONDARY,
                    onClick = {
                        haptic(AurisHaptics.TICK)
                        AudioSearchRepository.openYouTubeSearch(context, query)
                    },
                    modifier = Modifier.weight(1f).testTag("open_youtube_from_link_tab")
                )
            }
        }
    }

    if (statusMessage != null) {
        Text(statusMessage!!, style = typography.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.accent)
    }
    if (searchError != null && activeTab == AudioSheetTab.POPULAR_SEARCH) {
        Text(searchError!!, style = typography.caption, color = StudioTokens.DangerText)
    }
    if (linkError != null && activeTab == AudioSheetTab.LINK_IMPORT) {
        Text(linkError!!, style = typography.caption, color = StudioTokens.DangerText)
    }

    if (isSearching || isResolvingLink) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            com.auriscut.app.ui.components.PlayCutLoader(
                text = if (isResolvingLink) "Importing Music Link" else "Searching YouTube",
                surfaceBackgroundColor = colors.surface
            )
        }
    }

    if (activeTab == AudioSheetTab.LINK_IMPORT) {
        val currentResolved = resolvedLink
        if (currentResolved != null && !isResolvingLink) {
            Text(
                text = "Imported from ${currentResolved.platform.label} · Ready to Preview, Trim & Add",
                style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.accent
            )
            OnlineAudioTrackCard(
                track = currentResolved.primaryTrack,
                isPlaying = playingTrackId == currentResolved.primaryTrack.id,
                isLoadingPreview = loadingPreviewTrackId == currentResolved.primaryTrack.id,
                previewProgress = if (playingTrackId == currentResolved.primaryTrack.id) previewProgress else 0f,
                previewElapsedSec = if (playingTrackId == currentResolved.primaryTrack.id) previewElapsedSec else 0,
                previewTotalSec = if (playingTrackId == currentResolved.primaryTrack.id) previewTotalSec else ((currentResolved.primaryTrack.durationMs / 1000L).toInt().coerceIn(15, 600)),
                isDownloading = downloadingTrackId == currentResolved.primaryTrack.id,
                isAdded = currentResolved.primaryTrack.id in addedTrackIds,
                isBusy = downloadingTrackId != null,
                highlighted = true,
                initialExpandTrimmer = true,
                onTogglePreview = { startMs -> togglePreview(currentResolved.primaryTrack, startMs) },
                onAddTrack = { trimStart, trimEndOffset, fadeIn, fadeOut ->
                    addTrackToProject(
                        track = currentResolved.primaryTrack,
                        trimStartMs = trimStart,
                        trimEndOffsetMs = trimEndOffset,
                        fadeInMs = fadeIn,
                        fadeOutMs = fadeOut,
                        closeAfterAdd = false
                    )
                },
                onOpenYouTube = {
                    AudioSearchRepository.openYouTubeSearch(context, currentResolved.primaryTrack.youtubeSearchQuery)
                }
            )

            if (currentResolved.relatedTracks.isNotEmpty()) {
                Text(
                    text = "Popular matching versions",
                    style = typography.labelMedium,
                    color = colors.textSecondary
                )
                currentResolved.relatedTracks.forEach { relTrack ->
                    OnlineAudioTrackCard(
                        track = relTrack,
                        isPlaying = playingTrackId == relTrack.id,
                        isLoadingPreview = loadingPreviewTrackId == relTrack.id,
                        previewProgress = if (playingTrackId == relTrack.id) previewProgress else 0f,
                        previewElapsedSec = if (playingTrackId == relTrack.id) previewElapsedSec else 0,
                        previewTotalSec = if (playingTrackId == relTrack.id) previewTotalSec else ((relTrack.durationMs / 1000L).toInt().coerceIn(15, 600)),
                        isDownloading = downloadingTrackId == relTrack.id,
                        isAdded = relTrack.id in addedTrackIds,
                        isBusy = downloadingTrackId != null,
                        highlighted = false,
                        onTogglePreview = { startMs -> togglePreview(relTrack, startMs) },
                        onAddTrack = { trimStart, trimEndOffset, fadeIn, fadeOut ->
                            addTrackToProject(
                                track = relTrack,
                                trimStartMs = trimStart,
                                trimEndOffsetMs = trimEndOffset,
                                fadeInMs = fadeIn,
                                fadeOutMs = fadeOut,
                                closeAfterAdd = false
                            )
                        },
                        onOpenYouTube = {
                            AudioSearchRepository.openYouTubeSearch(context, relTrack.youtubeSearchQuery)
                        }
                    )
                }
            }
        } else if (!isResolvingLink) {
            StudioHintLine("Copy any video or music link from TikTok or YouTube, tap Paste Link (or Fetch), select a start/end segment and fade-in/out if desired, and tap + Add to place it on your project timeline.")
        }
    } else {
        // ── Popular Search Results List ───────────────────────────────────────
        if (results.isNotEmpty() && !isSearching) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (popularFirst) "Popular results first (${results.size})" else "Search results (${results.size})",
                    style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textSecondary
                )
                Text(
                    text = "Preview · Trim & Fade · + Add",
                    style = typography.caption,
                    color = colors.accent
                )
            }

            results.forEachIndexed { index, track ->
                val isPlayingThis = playingTrackId == track.id
                OnlineAudioTrackCard(
                    track = track,
                    isPlaying = isPlayingThis,
                    isLoadingPreview = loadingPreviewTrackId == track.id,
                    previewProgress = if (isPlayingThis) previewProgress else 0f,
                    previewElapsedSec = if (isPlayingThis) previewElapsedSec else 0,
                    previewTotalSec = if (isPlayingThis) previewTotalSec else ((track.durationMs / 1000L).toInt().coerceIn(15, 600)),
                    isDownloading = downloadingTrackId == track.id,
                    isAdded = track.id in addedTrackIds,
                    isBusy = downloadingTrackId != null,
                    highlighted = index == 0 && popularFirst,
                    onTogglePreview = { startMs -> togglePreview(track, startMs) },
                    onAddTrack = { trimStart, trimEndOffset, fadeIn, fadeOut ->
                        addTrackToProject(
                            track = track,
                            trimStartMs = trimStart,
                            trimEndOffsetMs = trimEndOffset,
                            fadeInMs = fadeIn,
                            fadeOutMs = fadeOut,
                            closeAfterAdd = false
                        )
                    },
                    onOpenYouTube = { AudioSearchRepository.openYouTubeSearch(context, track.youtubeSearchQuery) }
                )
            }
        } else if (!isSearching && searchError == null) {
            StudioHintLine("Search any song or artist to see the most popular results first, or switch to TikTok / YT Link to import music directly from a link.")
        }
    }
}

@Composable
private fun OnlineAudioTrackCard(
    track: OnlineAudioTrack,
    isPlaying: Boolean,
    isLoadingPreview: Boolean = false,
    previewProgress: Float,
    previewElapsedSec: Int,
    previewTotalSec: Int,
    isDownloading: Boolean,
    isAdded: Boolean,
    isBusy: Boolean,
    highlighted: Boolean,
    initialExpandTrimmer: Boolean = false,
    onTogglePreview: (startAtMs: Long) -> Unit,
    onAddTrack: (trimStartMs: Long, trimEndOffsetMs: Long?, fadeInMs: Long, fadeOutMs: Long) -> Unit,
    onOpenYouTube: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()

    val totalDurationMs = remember(track.durationMs, previewTotalSec) {
        val fromPreview = previewTotalSec * 1000L
        if (isPlaying && fromPreview > 2000L) fromPreview else track.durationMs.coerceIn(15_000L, 600_000L)
    }

    var showTrimAndFade by remember(track.id) { mutableStateOf(initialExpandTrimmer) }
    var trimStartMs by remember(track.id) { mutableLongStateOf(0L) }
    var trimEndMs by remember(track.id, totalDurationMs) { mutableLongStateOf(totalDurationMs) }
    var fadeInMs by remember(track.id) { mutableLongStateOf(0L) }
    var fadeOutMs by remember(track.id) { mutableLongStateOf(0L) }

    val safeStartMs = trimStartMs.coerceIn(0L, (totalDurationMs - 1000L).coerceAtLeast(0L))
    val safeEndMs = trimEndMs.coerceIn((safeStartMs + 1000L).coerceAtMost(totalDurationMs), totalDurationMs)
    val selectedSegmentMs = (safeEndMs - safeStartMs).coerceAtLeast(1000L)
    val maxFadeForSegment = (selectedSegmentMs / 2L).coerceIn(500L, 10_000L)
    val hasCustomTrimOrFade = safeStartMs > 0L || safeEndMs < totalDurationMs || fadeInMs > 0L || fadeOutMs > 0L

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(StudioTokens.CardRadius))
            .background(colors.surfaceElevated)
            .border(
                width = if (isPlaying || highlighted) 1.5.dp else 1.dp,
                color = when {
                    isPlaying -> colors.accent
                    highlighted -> colors.accent.copy(alpha = 0.65f)
                    else -> colors.borderSubtle
                },
                shape = RoundedCornerShape(StudioTokens.CardRadius)
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Album / Video Artwork with Play/Stop button
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .clickable { onTogglePreview(safeStartMs) }
                    .testTag("track_artwork_preview_${track.id}"),
                contentAlignment = Alignment.Center
            ) {
                if (track.artworkUrl.isNotBlank()) {
                    AsyncImage(
                        model = track.artworkUrl,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(colors.background.copy(alpha = 0.82f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying || isLoadingPreview) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                        contentDescription = if (isPlaying) "Stop preview" else "Play preview",
                        tint = colors.accent,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            // Title, Popularity Badge, Artist & View Count
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                if (track.sourcePlatform == MusicSourcePlatform.TIKTOK) {
                                    colors.accent.copy(alpha = 0.18f)
                                } else {
                                    colors.accentContainer
                                }
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = track.popularityBadge,
                            style = typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = colors.accent
                        )
                    }
                    if (track.viewsLabel.isNotBlank()) {
                        Text(
                            text = track.viewsLabel,
                            style = typography.caption.copy(fontSize = 10.sp),
                            color = colors.textSecondary,
                            maxLines = 1
                        )
                    }
                }

                Text(
                    text = track.title,
                    style = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = when {
                        isLoadingPreview -> "${track.artist} · Loading exact audio…"
                        isPlaying -> "${track.artist} · Playing 0:${previewElapsedSec.toString().padStart(2, '0')} / 0:${previewTotalSec.toString().padStart(2, '0')}"
                        hasCustomTrimOrFade -> "${track.artist} · Cut ${String.format("%.1fs..%.1fs", safeStartMs / 1000f, safeEndMs / 1000f)}"
                        else -> "${track.artist} · ${(totalDurationMs / 1000).coerceAtLeast(15)}s"
                    },
                    style = typography.caption.copy(fontSize = 11.sp),
                    color = if (isPlaying || isLoadingPreview || hasCustomTrimOrFade) colors.accent else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Trim & Fade Toggle Button
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (showTrimAndFade || hasCustomTrimOrFade) colors.accentContainer else colors.surface)
                    .border(
                        1.dp,
                        if (showTrimAndFade || hasCustomTrimOrFade) colors.accent else colors.borderSubtle,
                        RoundedCornerShape(9.dp)
                    )
                    .clickable {
                        haptic(AurisHaptics.TICK)
                        showTrimAndFade = !showTrimAndFade
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("track_trim_fade_toggle_${track.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCut,
                    contentDescription = "Trim and Fade Audio",
                    tint = if (showTrimAndFade || hasCustomTrimOrFade) colors.accent else colors.textPrimary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "Trim",
                    style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (showTrimAndFade || hasCustomTrimOrFade) colors.accent else colors.textPrimary
                )
            }

            // Explicit Preview button
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isPlaying || isLoadingPreview) colors.accentContainer else colors.surface)
                    .border(
                        1.dp,
                        if (isPlaying || isLoadingPreview) colors.accent else colors.borderSubtle,
                        RoundedCornerShape(9.dp)
                    )
                    .clickable { onTogglePreview(safeStartMs) }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("track_preview_button_${track.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (isPlaying || isLoadingPreview) Icons.Outlined.Stop else Icons.Outlined.Headphones,
                    contentDescription = if (isPlaying) "Stop preview" else "Preview song",
                    tint = if (isPlaying || isLoadingPreview) colors.accent else colors.textPrimary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = when {
                        isLoadingPreview -> "…"
                        isPlaying -> "Stop"
                        else -> "Play"
                    },
                    style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isPlaying || isLoadingPreview) colors.accent else colors.textPrimary
                )
            }

            // Explicit + Add to Project button
            StudioActionButton(
                text = when {
                    isDownloading -> "…"
                    isAdded -> "Added ✓"
                    else -> "+ Add"
                },
                variant = StudioButtonVariant.PRIMARY,
                enabled = !isBusy,
                onClick = {
                    val endOffset = if (safeEndMs < totalDurationMs) safeEndMs else null
                    onAddTrack(
                        safeStartMs,
                        endOffset,
                        fadeInMs.coerceAtMost(maxFadeForSegment),
                        fadeOutMs.coerceAtMost(maxFadeForSegment)
                    )
                },
                modifier = Modifier.testTag("track_add_button_${track.id}")
            )
        }

        // Expandable Inline Audio Segment Trimmer & Fade-In/Out Picker before adding
        if (showTrimAndFade) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Segment: ${String.format("%.1fs", safeStartMs / 1000f)} – ${String.format("%.1fs", safeEndMs / 1000f)} (${String.format("%.1fs", selectedSegmentMs / 1000f)})",
                        style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.accent
                    )
                    if (hasCustomTrimOrFade) {
                        Text(
                            text = "Reset",
                            style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textSecondary,
                            modifier = Modifier.clickable {
                                haptic(AurisHaptics.TICK)
                                trimStartMs = 0L
                                trimEndMs = totalDurationMs
                                fadeInMs = 0L
                                fadeOutMs = 0L
                            }
                        )
                    }
                }

                StudioSliderRow(
                    label = "Start time",
                    value = safeStartMs.toFloat(),
                    valueRange = 0f..(safeEndMs - 1000L).coerceAtLeast(100L).toFloat(),
                    valueLabel = String.format("%.1fs", safeStartMs / 1000f),
                    onValueChange = { trimStartMs = it.toLong() }
                )

                StudioSliderRow(
                    label = "End time",
                    value = safeEndMs.toFloat(),
                    valueRange = (safeStartMs + 1000L).coerceAtMost(totalDurationMs).toFloat()..totalDurationMs.coerceAtLeast(2000L).toFloat(),
                    valueLabel = String.format("%.1fs", safeEndMs / 1000f),
                    onValueChange = { trimEndMs = it.toLong() }
                )

                StudioSliderRow(
                    label = "Fade in",
                    value = fadeInMs.coerceAtMost(maxFadeForSegment).toFloat(),
                    valueRange = 0f..maxFadeForSegment.toFloat(),
                    valueLabel = String.format("%.1fs", fadeInMs.coerceAtMost(maxFadeForSegment) / 1000f),
                    onValueChange = { fadeInMs = it.toLong() }
                )

                StudioSliderRow(
                    label = "Fade out",
                    value = fadeOutMs.coerceAtMost(maxFadeForSegment).toFloat(),
                    valueRange = 0f..maxFadeForSegment.toFloat(),
                    valueLabel = String.format("%.1fs", fadeOutMs.coerceAtMost(maxFadeForSegment) / 1000f),
                    onValueChange = { fadeOutMs = it.toLong() }
                )
            }
        }

        // Live audio preview progress bar when playing
        if (isPlaying) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LinearProgressIndicator(
                    progress = { previewProgress.coerceIn(0f, 1f) },
                    color = colors.accent,
                    trackColor = colors.borderSubtle,
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
                IconButton(
                    onClick = onOpenYouTube,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.OpenInNew,
                        contentDescription = "Open in YouTube",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

// ── 6. Confirm Sheet Body (Replaces every native alert) ───────────────────────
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
    val textCol = colors.textPrimary
    val muted = colors.textSecondary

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
