package com.auriscut.app.ui.screens.editor

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auriscut.app.data.model.*
import com.auriscut.app.engine.GeminiAiEngine
import com.auriscut.app.ui.components.*
import com.auriscut.app.ui.screens.editor.panels.MotionBlurStudioControls
import com.auriscut.app.ui.screens.editor.panels.MotionBlurTopBar
import com.auriscut.app.ui.screens.editor.panels.ToolPanelBody
import com.auriscut.app.ui.screens.editor.panels.toolPanelTitle
import com.auriscut.app.ui.screens.editor.preview.VideoPreviewView
import com.auriscut.app.ui.screens.editor.sheets.*
import com.auriscut.app.ui.screens.editor.timeline.TimelineView
import com.auriscut.app.ui.theme.*
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

private data class StudioToolButton(
    val label: String,
    val icon: ImageVector,
    val selected: Boolean = false,
    val enabled: Boolean = true,
    val isDanger: Boolean = false,
    val tag: String,
    val onClick: () -> Unit
)

@Composable
fun EditorScreen(
    projectId: String,
    onNavigateToExport: () -> Unit,
    onExportCompleted: (filePath: String) -> Unit = {},
    onBack: () -> Unit,
    viewModel: EditorViewModel = viewModel()
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val spacing = AURIScutTheme.spacing
    val reducedMotion = AURIScutTheme.reducedMotion
    val haptic = rememberAurisHaptics()
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val bg = colors.background
    val accent = colors.accent

    LaunchedEffect(projectId) { viewModel.loadProject(projectId) }

    // Automatically open the dedicated Export Completion & Share screen when background rendering finishes
    LaunchedEffect(uiState.completedExportFile) {
        val completed = uiState.completedExportFile
        if (completed != null && completed.exists()) {
            viewModel.consumeCompletedExportFile()
            viewModel.closeSheet()
            onExportCompleted(completed.absolutePath)
        }
    }

    // Peek mode: dragging an Effects/Filters/Adjust/Transform/Crop/Mask slider fades the sheet
    var isPeekingPreview by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.activeSheet) {
        isPeekingPreview = false
    }

    // Form sheet draft state for Captions (commits on Apply)
    var captionLinesDraft by remember { mutableStateOf("") }
    var captionStyleDraft by remember { mutableStateOf(CaptionStyle.CLEAN) }
    var captionWordHighlightDraft by remember { mutableStateOf(true) }

    LaunchedEffect(uiState.activeSheet) {
        if (uiState.activeSheet is EditorSheet.Captions) {
            val subClips = uiState.project?.tracks
                ?.filter { it.type == TrackType.SUBTITLE }
                ?.flatMap { it.clips }
                ?.sortedBy { it.startTimeMs }
                .orEmpty()
            if (subClips.isNotEmpty()) {
                captionLinesDraft = subClips.mapNotNull { it.textData?.text }.joinToString("\n")
                val sample = uiState.selectedClip?.textData ?: subClips.first().textData
                if (sample != null) {
                    captionStyleDraft = sample.captionStyle
                    captionWordHighlightDraft = sample.wordHighlightEnabled
                }
            }
        }
    }

    // Form sheet draft state for Rename Project (commits on Apply)
    var renameDraft by remember { mutableStateOf("") }
    LaunchedEffect(uiState.activeSheet, uiState.project?.name) {
        if (uiState.activeSheet is EditorSheet.RenameProject) {
            renameDraft = uiState.project?.name.orEmpty()
        }
    }

    // Media Pickers
    val pickVideoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { viewModel.importMediaToTimeline(it, isImage = false, isAudio = false, asOverlay = false) }
    }
    val pickOverlayLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { viewModel.importMediaToTimeline(it, isImage = false, isAudio = false, asOverlay = true) }
    }
    val pickPhotoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { viewModel.importMediaToTimeline(it, isImage = true, isAudio = false, asOverlay = false) }
    }
    val pickAudioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { viewModel.importMediaToTimeline(it, isImage = false, isAudio = true, asOverlay = false) }
    }
    val pickSrtLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            val content = context.contentResolver.openInputStream(it)?.bufferedReader()?.use { r -> r.readText() }
            if (!content.isNullOrBlank()) viewModel.importSubtitles(content)
        }
    }

    // Voiceover Recorder state
    var isRecordingVoiceover by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var voiceoverFile by remember { mutableStateOf<File?>(null) }
    var voiceoverStartMs by remember { mutableStateOf(0L) }

    fun toggleVoiceover() {
        if (!isRecordingVoiceover) {
            val outDir = File(context.filesDir, "media/$projectId").apply { mkdirs() }
            val outFile = File(outDir, "vo_${UUID.randomUUID()}.m4a")
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            try {
                r.setAudioSource(MediaRecorder.AudioSource.MIC)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setOutputFile(outFile.absolutePath)
                r.prepare()
                r.start()
                recorder = r
                voiceoverFile = outFile
                voiceoverStartMs = System.currentTimeMillis()
                isRecordingVoiceover = true
            } catch (_: Exception) {
                try { r.release() } catch (_: Exception) {}
            }
        } else {
            try {
                recorder?.stop()
                recorder?.release()
            } catch (_: Exception) {}
            recorder = null
            isRecordingVoiceover = false
            val file = voiceoverFile
            val dur = (System.currentTimeMillis() - voiceoverStartMs).coerceAtLeast(500L)
            if (file != null && file.exists()) {
                viewModel.addRecordedVoiceover(file.absolutePath, dur)
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) toggleVoiceover()
    }

    // Android 13+ notification permission for Background Export Foreground Service progress bar
    var pendingExportSettings by remember { mutableStateOf<ExportSettings?>(null) }
    val notifPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        val settings = pendingExportSettings
        pendingExportSettings = null
        if (settings != null) {
            viewModel.startQuickExport(settings)
        }
    }

    fun launchBackgroundExport(settings: ExportSettings) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingExportSettings = settings
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.startQuickExport(settings)
        }
    }

    fun handleVoiceoverClick() {
        if (isRecordingVoiceover) {
            toggleVoiceover()
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            toggleVoiceover()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try { recorder?.release() } catch (_: Exception) {}
        }
    }

    if (uiState.isLoading) {
        Box(
            modifier = Modifier.fillMaxSize().background(bg),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = accent, strokeWidth = 3.dp)
                Spacer(Modifier.height(14.dp))
                Text("Opening studio…", color = StudioTokens.Muted, style = typography.bodyMedium)
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .statusBarsPadding()
    ) {
        val isMotionBlurStudio = uiState.activeToolPanel == ToolPanel.MOTION_BLUR

        // ── One-Column Editor Layout (Preview NEVER jumps or shrinks when a sheet opens) ──
        Column(modifier = Modifier.fillMaxSize()) {
            if (!uiState.isFullscreenPreview) {
                if (isMotionBlurStudio) {
                    MotionBlurTopBar(
                        onBack = { viewModel.cancelToolPanel() },
                        onReset = {
                            uiState.selectedClip?.let { viewModel.resetMotionBlur(it.id) }
                        }
                    )
                } else {
                    EditorTopBar(
                        resolutionLabel = uiState.project?.resolution?.label ?: "1080p",
                        exportProgress = uiState.exportProgress,
                        isQuickExporting = uiState.isQuickExporting,
                        onBack = { haptic(AurisHaptics.TICK); onBack() },
                        onResolutionClick = {
                            haptic(AurisHaptics.TICK)
                            viewModel.openSheet(EditorSheet.ResolutionPicker)
                        },
                        onSettingsClick = {
                            haptic(AurisHaptics.TICK)
                            viewModel.openSheet(EditorSheet.ProjectSettings)
                        },
                        onExportClick = {
                            haptic(AurisHaptics.CLICK)
                            viewModel.openSheet(EditorSheet.Export)
                        },
                        colors = colors,
                        typography = typography
                    )
                }
            }

            if (uiState.isImportingMedia) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = accent,
                    trackColor = colors.surface
                )
            }

            // Fixed-weight 9:16 Preview + Transport (never resizes when sheets open!)
            VideoPreviewView(
                project = uiState.project,
                playheadMs = uiState.timelineState.playheadMs,
                isPlaying = uiState.timelineState.isPlaying,
                isMuted = uiState.timelineState.isPreviewMuted,
                showSafeZones = uiState.timelineState.showSafeZones,
                isFullscreen = uiState.isFullscreenPreview,
                isComparing = uiState.isComparingOriginal,
                previewQuality = uiState.previewQuality,
                showBeforeAfterSplit = uiState.showMotionBlurBeforeAfter,
                activeToolPanel = uiState.activeToolPanel,
                selectedClip = uiState.selectedClip,
                canUndo = uiState.canUndo,
                canRedo = uiState.canRedo,
                onPlayPause = { viewModel.togglePlayback() },
                onPlaybackTick = { viewModel.seekTo(it) },
                onPlaybackEnded = { viewModel.pausePlayback() },
                onStepBack = { viewModel.stepFrame(-1) },
                onStepForward = { viewModel.stepFrame(1) },
                onUndo = { viewModel.undo() },
                onRedo = { viewModel.redo() },
                onToggleMute = { viewModel.togglePreviewMute() },
                onToggleFullscreen = { viewModel.toggleFullscreenPreview() },
                onToggleSafeZones = { viewModel.toggleSafeZones() },
                onToggleBeforeAfterSplit = { viewModel.toggleMotionBlurBeforeAfter() },
                onCompareStart = { viewModel.setComparingOriginal(true) },
                onCompareEnd = { viewModel.setComparingOriginal(false) },
                onImportTap = { pickVideoLauncher.launch("video/*") },
                onTransformGesture = { clipId, dx, dy, zoom, rot ->
                    viewModel.applyTransformDelta(clipId, dx, dy, zoom, rot)
                },
                onCropGesture = { clipId, l, t, r, b ->
                    viewModel.updateClipCrop(clipId, l, t, r, b)
                },
                onMaskGesture = { clipId, cx, cy, sc, feath, rot ->
                    viewModel.updateClipMaskParams(clipId, cx, cy, sc, feath, rot)
                },
                onSelectTextClip = { clipId ->
                    viewModel.selectClip(clipId)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (uiState.isFullscreenPreview) 1f else 0.52f)
            )

            if (!uiState.isFullscreenPreview) {
                if (isMotionBlurStudio) {
                    MotionBlurStudioControls(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { viewModel.cancelToolPanel() },
                        onApplyDone = { viewModel.applyToolPanel() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.48f)
                    )
                } else {
                    // Timeline (fixed weight — sheets slide OVER the timeline and tool bar)
                    TimelineView(
                        project = uiState.project,
                        timelineState = uiState.timelineState,
                        selectedClipId = uiState.selectedClip?.id,
                        selectedClipMuted = uiState.selectedClip?.isMuted == true,
                        canUndo = uiState.canUndo,
                        canRedo = uiState.canRedo,
                        onPlayheadMove = { viewModel.seekTo(it) },
                        onClipSelect = { viewModel.selectClip(it) },
                        onCaptionClipTap = { clipId ->
                            viewModel.selectClip(clipId)
                            viewModel.openSheet(EditorSheet.Captions)
                        },
                        onClipMove = { clipId, newTime, commit -> viewModel.moveClipWithSnapping(clipId, newTime, commit) },
                        onClearSnapGuide = { viewModel.clearSnapGuide() },
                        onClipTrim = { clipId, start, dur, trimStart, trimEnd, commit ->
                            viewModel.trimClipEdges(clipId, start, dur, trimStart, trimEnd, commit)
                        },
                        onZoomChange = { viewModel.setTimelineZoom(it) },
                        onToggleSnapping = { viewModel.toggleSnapping() },
                        onToggleExpanded = { viewModel.toggleTimelineExpanded() },
                        onAddMarker = { viewModel.addMarkerAtPlayhead() },
                        onAddClip = { pickVideoLauncher.launch("video/*") },
                        onAddAudio = { pickAudioLauncher.launch("audio/*") },
                        onSplitClip = { viewModel.splitClipAtPlayhead() },
                        onOpenTrim = { viewModel.openToolPanel(ToolPanel.TRIM) },
                        onDuplicateClip = { viewModel.duplicateSelectedClip() },
                        onDeleteClip = { viewModel.deleteSelectedClip(ripple = false) },
                        onToggleClipMute = { uiState.selectedClip?.let { viewModel.toggleClipMute(it.id) } },
                        onUndo = { viewModel.undo() },
                        onRedo = { viewModel.redo() },
                        onTrackMute = { viewModel.toggleTrackMute(it) },
                        onTrackLock = { viewModel.toggleTrackLock(it) },
                        onTrackHide = { viewModel.toggleTrackHide(it) },
                        onAddTrack = { viewModel.addTrack(it) },
                        onRequestAddTrack = { viewModel.openSheet(EditorSheet.AddTrackPicker) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.48f)
                    )

                    // 68dp Sideways-Scrolling Tool Bar with Right-Edge Fade
                    EditorToolBar(
                        selectedClip = uiState.selectedClip,
                        activeToolPanel = uiState.activeToolPanel,
                        activeSheet = uiState.activeSheet,
                        hasGeminiApiKey = uiState.hasGeminiApiKey,
                        onOpenTool = { viewModel.openToolPanel(it) },
                        onOpenCaptions = { viewModel.openSheet(EditorSheet.Captions) },
                        onOpenRatio = { viewModel.openSheet(EditorSheet.AspectRatioPicker) },
                        onOpenMore = { viewModel.openSheet(EditorSheet.MoreTools) },
                        onRemoveClip = { viewModel.deleteSelectedClip(ripple = false) },
                        colors = colors,
                        typography = typography,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    )
                }
            }
        }

        // ── Unified Bottom Sheet System (Capped strictly at Timeline height — never covers preview) ──
        val sheet = uiState.activeSheet
        val sheetMeta = remember(sheet) {
            when (sheet) {
                is EditorSheet.Tool -> Triple(
                    toolPanelTitle(sheet.panel),
                    StudioSheetType.TOOL,
                    if (sheet.panel == ToolPanel.TEXT ||
                        sheet.panel == ToolPanel.KEYFRAMES ||
                        sheet.panel == ToolPanel.EFFECTS ||
                        sheet.panel == ToolPanel.AI_STUDIO ||
                        sheet.panel == ToolPanel.SPEED ||
                        sheet.panel == ToolPanel.ADJUST
                    ) {
                        StudioSheetHeight.FULL
                    } else StudioSheetHeight.HALF
                )
                EditorSheet.Captions -> Triple("Captions", StudioSheetType.FORM, StudioSheetHeight.FULL)
                EditorSheet.Export -> Triple("Export", StudioSheetType.TOOL, StudioSheetHeight.FULL)
                EditorSheet.ProjectSettings -> Triple("Project settings", StudioSheetType.TOOL, StudioSheetHeight.FULL)
                EditorSheet.RenameProject -> Triple("Rename project", StudioSheetType.FORM, StudioSheetHeight.COMPACT)
                EditorSheet.MoreTools -> Triple("More tools", StudioSheetType.PICKER, StudioSheetHeight.HALF)
                EditorSheet.ResolutionPicker -> Triple("Resolution", StudioSheetType.PICKER, StudioSheetHeight.COMPACT)
                EditorSheet.FrameRatePicker -> Triple("Frame rate", StudioSheetType.PICKER, StudioSheetHeight.COMPACT)
                EditorSheet.AspectRatioPicker -> Triple("Aspect ratio", StudioSheetType.PICKER, StudioSheetHeight.HALF)
                EditorSheet.LanguagePicker -> Triple("Caption language", StudioSheetType.PICKER, StudioSheetHeight.HALF)
                EditorSheet.AddTrackPicker -> Triple("Add track", StudioSheetType.PICKER, StudioSheetHeight.HALF)
                EditorSheet.YouTubeAudioSearch -> Triple("YouTube Search & Link Music", StudioSheetType.TOOL, StudioSheetHeight.FULL)
                EditorSheet.ThemePicker -> Triple("Studio theme", StudioSheetType.PICKER, StudioSheetHeight.FULL)
                is EditorSheet.Confirm -> Triple(sheet.title, StudioSheetType.CONFIRM, StudioSheetHeight.COMPACT)
                null -> Triple("", StudioSheetType.TOOL, StudioSheetHeight.HALF)
            }
        }

        val leftLabelOverride = when (sheet) {
            EditorSheet.Export, EditorSheet.ProjectSettings, EditorSheet.YouTubeAudioSearch -> "Close"
            else -> null
        }
        val rightLabelOverride = when (sheet) {
            EditorSheet.Export, EditorSheet.YouTubeAudioSearch -> ""
            else -> null
        }

        StudioBottomSheetHost(
            visible = sheet != null,
            title = sheetMeta.first,
            type = sheetMeta.second,
            initialHeight = sheetMeta.third,
            leftLabel = leftLabelOverride,
            rightLabel = if (rightLabelOverride == "") null else rightLabelOverride,
            rightEnabled = when (sheet) {
                EditorSheet.RenameProject -> renameDraft.isNotBlank()
                else -> true
            },
            isPeeking = isPeekingPreview,
            onLeftAction = {
                when (sheet) {
                    is EditorSheet.Tool -> viewModel.resetActiveTool()
                    EditorSheet.Captions,
                    EditorSheet.RenameProject -> viewModel.closeSheet()
                    EditorSheet.LanguagePicker -> viewModel.openSheet(EditorSheet.Captions)
                    else -> viewModel.closeSheet()
                }
            },
            onRightAction = {
                when (sheet) {
                    is EditorSheet.Tool -> viewModel.closeSheet()
                    EditorSheet.Captions -> {
                        if (captionLinesDraft.isNotBlank()) {
                            viewModel.generateAutoCaptions(
                                scriptInput = captionLinesDraft,
                                style = captionStyleDraft,
                                wordHighlight = captionWordHighlightDraft
                            )
                        } else {
                            viewModel.applyCaptionStyleToAll(
                                style = captionStyleDraft,
                                wordHighlight = captionWordHighlightDraft
                            )
                        }
                        viewModel.closeSheet()
                    }
                    EditorSheet.RenameProject -> {
                        viewModel.renameProject(renameDraft)
                        viewModel.closeSheet()
                    }
                    else -> viewModel.closeSheet()
                }
            },
            onDismiss = {
                if (sheet is EditorSheet.LanguagePicker) {
                    viewModel.openSheet(EditorSheet.Captions)
                } else {
                    viewModel.closeSheet()
                }
            }
        ) {
            when (sheet) {
                is EditorSheet.Tool -> {
                    ToolPanelBody(
                        panel = sheet.panel,
                        selectedClip = uiState.selectedClip,
                        playheadMs = uiState.timelineState.playheadMs,
                        hasCopiedKeyframes = uiState.hasCopiedKeyframes,
                        isComparingOriginal = uiState.isComparingOriginal,
                        isRecordingVoiceover = isRecordingVoiceover,
                        onPeekChange = { isPeekingPreview = it },
                        onPickVideo = { pickVideoLauncher.launch("video/*") },
                        onPickOverlayVideo = { pickOverlayLauncher.launch("video/*") },
                        onPickPhoto = { pickPhotoLauncher.launch("image/*") },
                        onPickAudio = { pickAudioLauncher.launch("audio/*") },
                        onOpenAudioSearch = { viewModel.openSheet(EditorSheet.YouTubeAudioSearch) },
                        onToggleVoiceoverRecord = { handleVoiceoverClick() },
                        viewModel = viewModel,
                        colors = colors,
                        typography = typography,
                        spacing = spacing
                    )
                }

                EditorSheet.Captions -> {
                    val activeModel = remember(uiState.selectedGeminiModelId, uiState.geminiProPlanEnabled) {
                        GeminiAiEngine.resolveActiveModel(uiState.selectedGeminiModelId, uiState.geminiProPlanEnabled)
                    }
                    CaptionsFormSheetBody(
                        linesText = captionLinesDraft,
                        onLinesChange = { captionLinesDraft = it },
                        selectedStyle = captionStyleDraft,
                        onStyleSelect = {
                            captionStyleDraft = it
                            viewModel.applyCaptionStyleToAll(it, captionWordHighlightDraft)
                        },
                        wordHighlight = captionWordHighlightDraft,
                        onWordHighlightChange = {
                            captionWordHighlightDraft = it
                            viewModel.applyCaptionStyleToAll(captionStyleDraft, it)
                        },
                        captionLanguage = uiState.captionLanguage,
                        savedPresets = uiState.savedCaptionPresets,
                        onOpenLanguagePicker = { viewModel.openSheet(EditorSheet.LanguagePicker) },
                        onAutoCaptions = {
                            if (captionLinesDraft.isBlank()) {
                                captionLinesDraft = listOf(
                                    "Welcome back to the studio",
                                    "Every cut feels effortless in AURIScut",
                                    "Watch each word highlight right on beat"
                                ).joinToString("\n")
                            }
                            viewModel.generateAutoCaptions(
                                scriptInput = captionLinesDraft,
                                style = captionStyleDraft,
                                wordHighlight = captionWordHighlightDraft
                            )
                        },
                        onSaveStylePreset = { name ->
                            viewModel.saveCaptionStylePreset(name, captionStyleDraft, captionWordHighlightDraft)
                        },
                        onApplySavedPreset = { preset ->
                            captionStyleDraft = preset.style
                            captionWordHighlightDraft = preset.wordHighlightEnabled
                            viewModel.applyCaptionStyleToAll(preset.style, preset.wordHighlightEnabled)
                        },
                        onDeleteSavedPreset = { viewModel.deleteCaptionStylePreset(it) },
                        onImportSrt = { pickSrtLauncher.launch(arrayOf("*/*")) },
                        onCopySrt = {
                            val srt = viewModel.exportSubtitlesSrt()
                            if (srt.isNotBlank()) {
                                clipboard.setText(AnnotatedString(srt))
                            }
                        },
                        onExportSubtitleFormat = { format ->
                            val out = viewModel.exportSubtitles(format)
                            if (out.isNotBlank()) {
                                clipboard.setText(AnnotatedString(out))
                            }
                        },
                        hasGeminiApiKey = uiState.hasGeminiApiKey,
                        activeGeminiModelName = activeModel.displayName,
                        autoSwitchEnabled = uiState.autoSwitchGeminiModel,
                        onGenerateAiVideoCaptions = { trendMode, audioSource ->
                            viewModel.generateAiTimedCaptionsFromVideo(
                                style = captionStyleDraft,
                                wordHighlight = captionWordHighlightDraft,
                                trendMode = trendMode,
                                audioSource = audioSource
                            )
                        },
                        onGenerateAiVideoCaptionsPro = { trendMode, audioSource, wordByWord, removeFillers, detectSpeakers, silenceDetect, autoPunct, anim ->
                            viewModel.generateAiTimedCaptionsFromVideo(
                                style = captionStyleDraft,
                                wordHighlight = captionWordHighlightDraft,
                                trendMode = trendMode,
                                audioSource = audioSource,
                                wordByWord = wordByWord,
                                removeFillerWords = removeFillers,
                                detectSpeakers = detectSpeakers,
                                silenceDetection = silenceDetect,
                                autoPunctuation = autoPunct,
                                animation = anim
                            )
                        },
                        onAnimationSelect = { anim ->
                            viewModel.applyCaptionAnimationToAll(anim, captionWordHighlightDraft)
                        },
                        onTranslateAiCaptions = {
                            viewModel.translateExistingCaptionsWithAi(uiState.captionLanguage)
                        },
                        onTranslateKhmerEnglish = {
                            viewModel.toggleKhmerEnglishTranslation()
                        },
                        onSwitchNextGeminiModel = {
                            viewModel.switchToNextGeminiModel()
                        }
                    )
                }

                EditorSheet.Export -> {
                    ExportSheetBody(
                        project = uiState.project,
                        isExporting = uiState.isQuickExporting,
                        exportProgress = uiState.exportProgress,
                        lastExportedFile = uiState.lastExportedFile,
                        onStartExport = { settings -> launchBackgroundExport(settings) },
                        onCancelExport = { viewModel.cancelQuickExport() },
                        onOpenExportComplete = { file ->
                            viewModel.closeSheet()
                            onExportCompleted(file.absolutePath)
                        },
                        onDone = { viewModel.closeSheet() }
                    )
                }

                EditorSheet.ProjectSettings -> {
                    ProjectSettingsSheetBody(
                        uiState = uiState,
                        viewModel = viewModel
                    )
                }

                EditorSheet.RenameProject -> {
                    StudioTextField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it },
                        label = "Project name",
                        placeholder = "Untitled project",
                        modifier = Modifier.testTag("rename_project_input")
                    )
                    StudioHintLine("Tap Apply to save the new project name.")
                }

                EditorSheet.MoreTools -> {
                    MoreToolsSheetBody(
                        hasSelection = uiState.selectedClip != null,
                        hasGeminiApiKey = uiState.hasGeminiApiKey,
                        onSelectPanel = { viewModel.openToolPanel(it) },
                        onOpenCaptions = { viewModel.openSheet(EditorSheet.Captions) },
                        onOpenAudioSearch = { viewModel.openSheet(EditorSheet.YouTubeAudioSearch) },
                        onOpenProjectSettings = { viewModel.openSheet(EditorSheet.ProjectSettings) },
                        onPickVideo = {
                            viewModel.closeSheet()
                            pickVideoLauncher.launch("video/*")
                        },
                        onPickPhoto = {
                            viewModel.closeSheet()
                            pickPhotoLauncher.launch("image/*")
                        },
                        onPickAudio = {
                            viewModel.closeSheet()
                            pickAudioLauncher.launch("audio/*")
                        }
                    )
                }

                EditorSheet.ResolutionPicker -> {
                    val current = uiState.project?.resolution ?: Resolution.HD_1080
                    Resolution.entries.forEach { res ->
                        StudioPickerOptionRow(
                            title = res.label,
                            subtitle = "${res.width} × ${res.height}",
                            selected = res == current,
                            onClick = {
                                viewModel.setProjectResolution(res)
                                viewModel.closeSheet()
                            }
                        )
                    }
                }

                EditorSheet.FrameRatePicker -> {
                    val current = uiState.project?.frameRate ?: FrameRate.FPS_30
                    listOf(FrameRate.FPS_24, FrameRate.FPS_30, FrameRate.FPS_60).forEach { fps ->
                        StudioPickerOptionRow(
                            title = "${fps.fps} fps",
                            subtitle = when (fps) {
                                FrameRate.FPS_24 -> "Cinematic motion"
                                FrameRate.FPS_30 -> "Standard social video"
                                else -> "Smooth high frame rate"
                            },
                            selected = fps == current,
                            onClick = {
                                viewModel.setProjectFrameRate(fps)
                                viewModel.closeSheet()
                            }
                        )
                    }
                }

                EditorSheet.AspectRatioPicker -> {
                    val current = uiState.project?.aspectRatio ?: AspectRatio.VERTICAL_9_16
                    AspectRatio.entries.forEach { ratio ->
                        StudioPickerOptionRow(
                            title = ratio.label,
                            subtitle = when (ratio) {
                                AspectRatio.VERTICAL_9_16 -> "Portrait reels, TikTok, Shorts"
                                AspectRatio.PORTRAIT_4_5 -> "Tall portrait feed"
                                AspectRatio.SQUARE_1_1 -> "Square social feed"
                                AspectRatio.HORIZONTAL_16_9 -> "Widescreen YouTube & cinema"
                                AspectRatio.HORIZONTAL_4_3 -> "Classic 4:3 frame"
                                AspectRatio.WIDESCREEN_21_9 -> "Ultrawide cinema frame"
                            },
                            selected = ratio == current,
                            onClick = {
                                viewModel.setAspectRatio(ratio)
                                viewModel.closeSheet()
                            }
                        )
                    }
                }

                EditorSheet.LanguagePicker -> {
                    CAPTION_LANGUAGES.forEach { lang ->
                        StudioPickerOptionRow(
                            title = lang,
                            selected = lang == uiState.captionLanguage,
                            onClick = {
                                viewModel.setCaptionLanguage(lang)
                                viewModel.openSheet(EditorSheet.Captions)
                            }
                        )
                    }
                }

                EditorSheet.AddTrackPicker -> {
                    val trackOptions = listOf(
                        Triple(TrackType.VIDEO, "Video track", Icons.Outlined.Videocam),
                        Triple(TrackType.OVERLAY, "Overlay track", Icons.Outlined.Layers),
                        Triple(TrackType.TEXT, "Text track", Icons.Outlined.Title),
                        Triple(TrackType.SUBTITLE, "Captions track", Icons.Outlined.ClosedCaption),
                        Triple(TrackType.AUDIO, "Music track", Icons.Outlined.MusicNote),
                        Triple(TrackType.SFX, "Sound effects track", Icons.Outlined.GraphicEq),
                        Triple(TrackType.VOICEOVER, "Voiceover track", Icons.Outlined.Mic)
                    )
                    trackOptions.forEach { (type, label, icon) ->
                        StudioPickerOptionRow(
                            title = label,
                            selected = false,
                            icon = icon,
                            onClick = {
                                viewModel.addTrack(type)
                                viewModel.closeSheet()
                            }
                        )
                    }
                }

                EditorSheet.YouTubeAudioSearch -> {
                    YouTubeAudioSearchSheetBody(
                        projectId = projectId,
                        onImportAudioUri = { uri ->
                            viewModel.importMediaToTimeline(uri, isImage = false, isAudio = true, asOverlay = false)
                        },
                        onImportNamedAudioUri = { uri, label ->
                            viewModel.importMediaToTimeline(
                                uri = uri,
                                isImage = false,
                                isAudio = true,
                                asOverlay = false,
                                customLabel = label
                            )
                        },
                        onImportTrimmedAudioUri = { uri, label, trimStartMs, trimEndOffsetMs, fadeInMs, fadeOutMs ->
                            viewModel.importMediaToTimeline(
                                uri = uri,
                                isImage = false,
                                isAudio = true,
                                asOverlay = false,
                                customLabel = label,
                                initialTrimStartMs = trimStartMs,
                                initialTrimEndOffsetMs = trimEndOffsetMs,
                                initialFadeInMs = fadeInMs,
                                initialFadeOutMs = fadeOutMs
                            )
                        },
                        onPickLocalAudioFile = {
                            viewModel.closeSheet()
                            pickAudioLauncher.launch("audio/*")
                        },
                        onDone = { viewModel.closeSheet() }
                    )
                }

                EditorSheet.ThemePicker -> {
                    AppTheme.entries.forEach { theme ->
                        StudioPickerOptionRow(
                            title = theme.label,
                            subtitle = theme.subtitle,
                            selected = theme == uiState.appTheme,
                            icon = Icons.Outlined.Palette,
                            onClick = {
                                viewModel.setAppTheme(theme)
                                viewModel.closeSheet()
                            }
                        )
                    }
                }

                is EditorSheet.Confirm -> {
                    ConfirmSheetBody(
                        title = sheet.title,
                        message = sheet.message,
                        confirmLabel = sheet.confirmLabel,
                        isDanger = sheet.isDanger,
                        onConfirm = {
                            if (sheet.actionId == "remove_clip") {
                                viewModel.deleteSelectedClip(ripple = false)
                            } else if (sheet.actionId == "discard_changes") {
                                viewModel.cancelToolPanel()
                            }
                            viewModel.closeSheet()
                        },
                        onCancel = { viewModel.closeSheet() }
                    )
                }

                null -> Unit
            }
        }

        // ── Floating Mini Task Monitor View (Render / AI Generate Task Progress) ──
        StudioMiniTaskOverlay(
            task = uiState.activeBackgroundTask,
            onCancelTask = { viewModel.cancelActiveBackgroundTask() },
            onDismissTask = { viewModel.dismissBackgroundTask() },
            onSwitchModelNow = if (uiState.hasGeminiApiKey) {
                { viewModel.switchToNextGeminiModel() }
            } else null,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = StudioTokens.TopBarHeight + 6.dp)
        )

        // ── 200ms Toast Pill (e.g. "Clip removed · Undo") ─────────────────────
        val toast = uiState.toast
        StudioToast(
            visible = toast != null,
            message = toast?.message.orEmpty(),
            actionLabel = toast?.actionLabel,
            onAction = if (toast?.actionLabel != null) {
                {
                    if (toast.isUndoAction) viewModel.undo()
                    viewModel.dismissToast()
                }
            } else null,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 80.dp)
                .testTag("editor_studio_toast")
        )
    }
}

// ── 60dp Calm Top Bar (Close, 1080p Chip, Settings, Export) ───────────────────
@Composable
private fun EditorTopBar(
    resolutionLabel: String,
    exportProgress: Float?,
    isQuickExporting: Boolean,
    onBack: () -> Unit,
    onResolutionClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onExportClick: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val bg = colors.background
    val raised = colors.surfaceElevated
    val line = colors.borderSubtle
    val textCol = colors.textPrimary
    val muted = colors.textSecondary
    val accent = colors.accent
    val ink = colors.onAccent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(StudioTokens.TopBarHeight)
            .background(bg)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .size(StudioTokens.MinTouchTarget)
                .testTag("editor_back_button")
        ) {
            Icon(Icons.Outlined.Close, contentDescription = "Close editor", tint = textCol, modifier = Modifier.size(22.dp))
        }

        Spacer(Modifier.width(4.dp))

        // 1080p chip -> opens Resolution Picker Sheet
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
                .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                .background(raised)
                .border(1.dp, line, RoundedCornerShape(StudioTokens.ChipRadius))
                .clickable(onClick = onResolutionClick)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("editor_resolution_chip"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = resolutionLabel,
                style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = textCol
            )
            Icon(
                Icons.Outlined.KeyboardArrowDown,
                contentDescription = "Choose resolution",
                tint = muted,
                modifier = Modifier.size(16.dp)
            )
        }

        Spacer(Modifier.weight(1f))

        IconButton(
            onClick = onSettingsClick,
            modifier = Modifier
                .size(StudioTokens.MinTouchTarget)
                .testTag("editor_settings_button")
        ) {
            Icon(Icons.Outlined.Settings, contentDescription = "Project settings", tint = textCol, modifier = Modifier.size(21.dp))
        }

        Spacer(Modifier.width(6.dp))

        // Solid soft blue primary Export pill — fixed width so background progress never stretches it
        val reducedMotion = AURIScutTheme.reducedMotion
        val animatedProgress by androidx.compose.animation.core.animateFloatAsState(
            targetValue = (exportProgress ?: 0f).coerceIn(0f, 1f),
            animationSpec = tween(if (reducedMotion) 0 else 200),
            label = "topBarExportProgress"
        )
        val pillShape = RoundedCornerShape(StudioTokens.PillRadius)
        Box(
            modifier = Modifier
                .width(96.dp)
                .height(StudioTokens.MinTouchTarget)
                .clip(pillShape)
                .background(if (isQuickExporting) raised else accent)
                .then(
                    if (isQuickExporting) {
                        Modifier
                            .border(1.dp, line, pillShape)
                            .drawBehind {
                                val fillWidth = size.width * animatedProgress.coerceAtLeast(0.06f)
                                drawRect(
                                    color = accent,
                                    size = androidx.compose.ui.geometry.Size(fillWidth, size.height)
                                )
                            }
                    } else {
                        Modifier
                    }
                )
                .clickable(onClick = onExportClick)
                .testTag("editor_export_button"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 10.dp)
            ) {
                Icon(
                    imageVector = if (isQuickExporting) Icons.Outlined.StopCircle else Icons.Outlined.ArrowUpward,
                    contentDescription = if (isQuickExporting) "Exporting" else "Export",
                    tint = if (isQuickExporting) textCol else ink,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isQuickExporting) "${(animatedProgress * 100f).roundToInt()}%" else "Export",
                    style = (if (isQuickExporting) typography.mono else typography.labelLarge).copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (isQuickExporting) textCol else ink,
                    maxLines = 1
                )
            }
        }
    }
}

// ── 68dp Sideways-Scrolling Tool Bar with Right-Edge Fade ─────────────────────
@Composable
private fun EditorToolBar(
    selectedClip: Clip?,
    activeToolPanel: ToolPanel,
    activeSheet: EditorSheet?,
    hasGeminiApiKey: Boolean,
    onOpenTool: (ToolPanel) -> Unit,
    onOpenCaptions: () -> Unit,
    onOpenRatio: () -> Unit,
    onOpenMore: () -> Unit,
    onRemoveClip: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    modifier: Modifier = Modifier
) {
    val haptic = rememberAurisHaptics()
    val reducedMotion = AURIScutTheme.reducedMotion
    val bg = colors.background
    val line = colors.borderSubtle
    val accent = colors.accent
    val accentSoft = colors.accentContainer
    val muted = colors.textSecondary

    val activePanel = (activeSheet as? EditorSheet.Tool)?.panel ?: activeToolPanel

    val isVideoSelected = selectedClip != null && selectedClip.type == ClipType.VIDEO
    val isTextSelected = selectedClip != null && (selectedClip.type == ClipType.TEXT || selectedClip.type == ClipType.STICKER)
    val isAudioSelected = selectedClip != null && selectedClip.type == ClipType.AUDIO

    val tools = remember(selectedClip?.id, selectedClip?.type, activeSheet, activeToolPanel, hasGeminiApiKey) {
        when {
            isTextSelected -> {
                // Focused Text / Caption clip tools — zero irrelevant video-only tools
                buildList {
                    add(StudioToolButton("Text", Icons.Outlined.Title, activePanel == ToolPanel.TEXT, tag = "tool_text") { onOpenTool(ToolPanel.TEXT) })
                    add(StudioToolButton("Captions", Icons.Outlined.ClosedCaption, activeSheet is EditorSheet.Captions, tag = "tool_captions") { onOpenCaptions() })
                    add(StudioToolButton("Animation", Icons.Outlined.Animation, activePanel == ToolPanel.ANIMATION, tag = "tool_animation") { onOpenTool(ToolPanel.ANIMATION) })
                    add(StudioToolButton("Transform", Icons.Outlined.Transform, activePanel == ToolPanel.TRANSFORM, tag = "tool_transform") { onOpenTool(ToolPanel.TRANSFORM) })
                    add(StudioToolButton("Keyframes", Icons.Outlined.Diamond, activePanel == ToolPanel.KEYFRAMES, tag = "tool_keyframes") { onOpenTool(ToolPanel.KEYFRAMES) })
                    if (hasGeminiApiKey) {
                        add(
                            StudioToolButton(
                                label = "AI Studio",
                                icon = Icons.Outlined.AutoAwesome,
                                selected = activePanel == ToolPanel.AI_STUDIO,
                                tag = "tool_ai_studio"
                            ) { onOpenTool(ToolPanel.AI_STUDIO) }
                        )
                    }
                    add(StudioToolButton("Edit", Icons.Outlined.ContentCut, activePanel == ToolPanel.TRIM, tag = "tool_edit") { onOpenTool(ToolPanel.TRIM) })
                    add(StudioToolButton("Remove clip", Icons.Outlined.DeleteOutline, isDanger = true, tag = "tool_remove_clip") { onRemoveClip() })
                }
            }

            isAudioSelected -> {
                // Focused Audio / Voiceover clip tools
                buildList {
                    add(StudioToolButton("Audio", Icons.Outlined.MusicNote, activePanel == ToolPanel.AUDIO, tag = "tool_audio") { onOpenTool(ToolPanel.AUDIO) })
                    add(StudioToolButton("Edit", Icons.Outlined.ContentCut, activePanel == ToolPanel.TRIM, tag = "tool_edit") { onOpenTool(ToolPanel.TRIM) })
                    add(StudioToolButton("Speed", Icons.Outlined.Speed, activePanel == ToolPanel.SPEED, tag = "tool_speed") { onOpenTool(ToolPanel.SPEED) })
                    add(StudioToolButton("Captions", Icons.Outlined.ClosedCaption, activeSheet is EditorSheet.Captions, tag = "tool_captions") { onOpenCaptions() })
                    if (hasGeminiApiKey) {
                        add(
                            StudioToolButton(
                                label = "AI Studio",
                                icon = Icons.Outlined.AutoAwesome,
                                selected = activePanel == ToolPanel.AI_STUDIO,
                                tag = "tool_ai_studio"
                            ) { onOpenTool(ToolPanel.AI_STUDIO) }
                        )
                    }
                    add(StudioToolButton("Keyframes", Icons.Outlined.Diamond, activePanel == ToolPanel.KEYFRAMES, tag = "tool_keyframes") { onOpenTool(ToolPanel.KEYFRAMES) })
                    add(StudioToolButton("Remove clip", Icons.Outlined.DeleteOutline, isDanger = true, tag = "tool_remove_clip") { onRemoveClip() })
                }
            }

            selectedClip != null -> {
                // Video / Image clip tools ordered by frequency of use
                buildList {
                    add(StudioToolButton("Edit", Icons.Outlined.ContentCut, activePanel == ToolPanel.TRIM, tag = "tool_edit") { onOpenTool(ToolPanel.TRIM) })
                    add(StudioToolButton("Text", Icons.Outlined.Title, activePanel == ToolPanel.TEXT, tag = "tool_text") { onOpenTool(ToolPanel.TEXT) })
                    add(StudioToolButton("Captions", Icons.Outlined.ClosedCaption, activeSheet is EditorSheet.Captions, tag = "tool_captions") { onOpenCaptions() })
                    if (hasGeminiApiKey) {
                        add(
                            StudioToolButton(
                                label = "AI Studio",
                                icon = Icons.Outlined.AutoAwesome,
                                selected = activePanel == ToolPanel.AI_STUDIO,
                                tag = "tool_ai_studio"
                            ) { onOpenTool(ToolPanel.AI_STUDIO) }
                        )
                    }
                    add(StudioToolButton("Transform", Icons.Outlined.Transform, activePanel == ToolPanel.TRANSFORM, tag = "tool_transform") { onOpenTool(ToolPanel.TRANSFORM) })
                    add(StudioToolButton("Animation", Icons.Outlined.Animation, activePanel == ToolPanel.ANIMATION, tag = "tool_animation") { onOpenTool(ToolPanel.ANIMATION) })
                    if (isVideoSelected) {
                        add(StudioToolButton("Speed", Icons.Outlined.Speed, activePanel == ToolPanel.SPEED, tag = "tool_speed") { onOpenTool(ToolPanel.SPEED) })
                        add(StudioToolButton("Audio", Icons.Outlined.MusicNote, activePanel == ToolPanel.AUDIO, tag = "tool_audio") { onOpenTool(ToolPanel.AUDIO) })
                    }
                    add(StudioToolButton("Filters", Icons.Outlined.AutoAwesome, activePanel == ToolPanel.FILTERS, tag = "tool_filters") { onOpenTool(ToolPanel.FILTERS) })
                    add(StudioToolButton("Adjust", Icons.Outlined.Tune, activePanel == ToolPanel.ADJUST, tag = "tool_adjust") { onOpenTool(ToolPanel.ADJUST) })
                    add(StudioToolButton("Effects", Icons.Outlined.AutoFixHigh, activePanel == ToolPanel.EFFECTS, tag = "tool_effects") { onOpenTool(ToolPanel.EFFECTS) })
                    if (isVideoSelected) {
                        add(
                            StudioToolButton(
                                label = "Motion Blur",
                                icon = Icons.Outlined.BlurOn,
                                selected = activePanel == ToolPanel.MOTION_BLUR,
                                enabled = true,
                                tag = "tool_motion_blur"
                            ) { onOpenTool(ToolPanel.MOTION_BLUR) }
                        )
                    }
                    add(StudioToolButton("Keyframes", Icons.Outlined.Diamond, activePanel == ToolPanel.KEYFRAMES, tag = "tool_keyframes") { onOpenTool(ToolPanel.KEYFRAMES) })
                    add(StudioToolButton("Crop", Icons.Outlined.Crop, activePanel == ToolPanel.CROP, tag = "tool_crop") { onOpenTool(ToolPanel.CROP) })
                    add(StudioToolButton("Mask", Icons.Outlined.FilterTiltShift, activePanel == ToolPanel.MASK, tag = "tool_mask") { onOpenTool(ToolPanel.MASK) })
                    add(StudioToolButton("Chroma Key", Icons.Outlined.FilterBAndW, activePanel == ToolPanel.CHROMA_KEY, tag = "tool_chroma_key") { onOpenTool(ToolPanel.CHROMA_KEY) })
                    add(StudioToolButton("Remove clip", Icons.Outlined.DeleteOutline, isDanger = true, tag = "tool_remove_clip") { onRemoveClip() })
                }
            }

            else -> {
                // Global studio dock when no clip is selected: Captions promoted to primary dock, no dead disabled buttons
                buildList {
                    add(StudioToolButton("Edit", Icons.Outlined.ContentCut, activePanel == ToolPanel.TRIM, tag = "tool_edit") { onOpenTool(ToolPanel.TRIM) })
                    add(StudioToolButton("Audio", Icons.Outlined.MusicNote, activePanel == ToolPanel.AUDIO, tag = "tool_audio") { onOpenTool(ToolPanel.AUDIO) })
                    add(StudioToolButton("Text", Icons.Outlined.Title, activePanel == ToolPanel.TEXT, tag = "tool_text") { onOpenTool(ToolPanel.TEXT) })
                    add(StudioToolButton("Captions", Icons.Outlined.ClosedCaption, activeSheet is EditorSheet.Captions, tag = "tool_captions") { onOpenCaptions() })
                    if (hasGeminiApiKey) {
                        add(
                            StudioToolButton(
                                label = "AI Studio",
                                icon = Icons.Outlined.AutoAwesome,
                                selected = activePanel == ToolPanel.AI_STUDIO,
                                tag = "tool_ai_studio"
                            ) { onOpenTool(ToolPanel.AI_STUDIO) }
                        )
                    }
                    add(StudioToolButton("Overlay", Icons.Outlined.Layers, activePanel == ToolPanel.OVERLAY, tag = "tool_overlay") { onOpenTool(ToolPanel.OVERLAY) })
                    add(StudioToolButton("Effects", Icons.Outlined.AutoFixHigh, activePanel == ToolPanel.EFFECTS, tag = "tool_effects") { onOpenTool(ToolPanel.EFFECTS) })
                    add(StudioToolButton("Ratio", Icons.Outlined.AspectRatio, activeSheet is EditorSheet.AspectRatioPicker, tag = "tool_ratio") { onOpenRatio() })
                    add(StudioToolButton("More", Icons.Outlined.MoreHoriz, activeSheet is EditorSheet.MoreTools, tag = "tool_more") { onOpenMore() })
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(StudioTokens.ToolBarHeight)
            .background(bg)
            .border(width = 0.dp, color = Color.Transparent)
    ) {
        HorizontalDivider(
            color = line,
            thickness = 1.dp,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(rememberScrollState())
                .padding(start = 10.dp, end = 30.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tools.forEach { item ->
                val itemBg by animateColorAsState(
                    targetValue = if (item.selected) accentSoft else Color.Transparent,
                    animationSpec = tween(if (reducedMotion) 0 else 180),
                    label = "toolBarBg"
                )
                val fgColor by animateColorAsState(
                    targetValue = when {
                        !item.enabled -> muted.copy(alpha = 0.42f)
                        item.isDanger -> StudioTokens.DangerText
                        item.selected -> accent
                        else -> muted
                    },
                    animationSpec = tween(if (reducedMotion) 0 else 180),
                    label = "toolBarFg"
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 58.dp, minHeight = 52.dp)
                        .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                        .background(itemBg)
                        .clickable(enabled = item.enabled) {
                            haptic(AurisHaptics.TICK)
                            item.onClick()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag(item.tag)
                ) {
                    Icon(item.icon, contentDescription = item.label, tint = fgColor, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = item.label,
                        style = typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = fgColor,
                        maxLines = 1
                    )
                }
            }
        }

        // Right-edge scroll fade indicator
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(28.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, bg)
                    )
                )
        )
    }
}
