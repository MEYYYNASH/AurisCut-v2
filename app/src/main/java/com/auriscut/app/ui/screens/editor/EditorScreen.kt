package com.auriscut.app.ui.screens.editor

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auriscut.app.data.model.*
import com.auriscut.app.ui.components.AurisApplyCancelSheet
import com.auriscut.app.ui.components.AurisBouncySwitch
import com.auriscut.app.ui.components.AurisGlassButton
import com.auriscut.app.ui.components.AurisHaptics
import com.auriscut.app.ui.components.SlidingSegmentedControl
import com.auriscut.app.ui.components.rememberAurisHaptics
import com.auriscut.app.ui.screens.editor.panels.*
import com.auriscut.app.ui.screens.editor.preview.VideoPreviewView
import com.auriscut.app.ui.screens.editor.timeline.TimelineView
import com.auriscut.app.ui.theme.*
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

private data class ContextualToolItem(
    val label: String,
    val icon: ImageVector,
    val panel: ToolPanel? = null,
    val active: Boolean = false,
    val tag: String,
    val onDirectAction: (() -> Unit)? = null
)

@Composable
fun EditorScreen(
    projectId: String,
    onNavigateToExport: () -> Unit,
    onBack: () -> Unit,
    viewModel: EditorViewModel = viewModel()
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val spacing = AURIScutTheme.spacing
    val reducedMotion = AURIScutTheme.reducedMotion
    val accentController = AURIScutTheme.accentController
    val haptic = rememberAurisHaptics()
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(projectId) { viewModel.loadProject(projectId) }

    // Smooth accent hue shift whenever switching editor tools
    LaunchedEffect(uiState.activeToolPanel, reducedMotion) {
        val targetHue = when (uiState.activeToolPanel) {
            ToolPanel.NONE        -> 0f
            ToolPanel.TRIM        -> 10f
            ToolPanel.SPEED       -> 28f
            ToolPanel.FILTERS     -> -26f
            ToolPanel.ADJUST      -> -14f
            ToolPanel.CROP        -> 18f
            ToolPanel.ANIMATION   -> 42f
            ToolPanel.STABILIZE   -> -44f
            ToolPanel.MASK        -> -60f
            ToolPanel.OVERLAY     -> 22f
            ToolPanel.TEXT        -> 46f
            ToolPanel.AUDIO       -> -54f
            ToolPanel.CAPTIONS    -> 62f
            ToolPanel.MEDIA       -> 16f
            ToolPanel.EFFECTS     -> -38f
            ToolPanel.TRANSITIONS -> 34f
            ToolPanel.TRANSFORM   -> -16f
            ToolPanel.KEYFRAMES   -> 52f
            ToolPanel.STICKERS    -> -68f
            ToolPanel.AI_STUDIO   -> -20f
        }
        accentController.shiftTo(targetHue, reducedMotion)
    }

    var showProjectSettingsSheet by remember { mutableStateOf(false) }
    var showSearchSheet by remember { mutableStateOf(false) }
    var showExportChoiceSheet by remember { mutableStateOf(false) }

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
            modifier = Modifier.fillMaxSize().background(colors.background),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = colors.accent, strokeWidth = 3.dp)
                Spacer(Modifier.height(14.dp))
                Text("Opening studio…", color = colors.textSecondary, style = typography.bodyMedium)
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ── Clean Top Toolbar: Back, Name, Fullscreen, Search, Settings, Export ──
            if (!uiState.isFullscreenPreview) {
                EditorTopBar(
                    projectName = uiState.project?.name ?: "Untitled",
                    aspectRatio = uiState.project?.aspectRatio ?: AspectRatio.VERTICAL_9_16,
                    saveStatus = uiState.saveStatus,
                    exportProgress = uiState.exportProgress,
                    isQuickExporting = uiState.isQuickExporting,
                    onBack = { haptic(AurisHaptics.TICK); onBack() },
                    onFullscreenClick = { haptic(AurisHaptics.TICK); viewModel.toggleFullscreenPreview() },
                    onSearchClick = { haptic(AurisHaptics.TICK); showSearchSheet = true },
                    onSettingsClick = { haptic(AurisHaptics.TICK); showProjectSettingsSheet = true },
                    onExportClick = {
                        haptic(AurisHaptics.CLICK)
                        if (uiState.isQuickExporting) {
                            viewModel.cancelQuickExport()
                        } else {
                            showExportChoiceSheet = true
                        }
                    },
                    colors = colors,
                    typography = typography,
                    spacing = spacing
                )
            }

            if (uiState.isImportingMedia) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = colors.accent,
                    trackColor = colors.surface
                )
            }

            // ── Large Centered Video Preview with Direct Hand Manipulation ────
            VideoPreviewView(
                project = uiState.project,
                playheadMs = uiState.timelineState.playheadMs,
                isPlaying = uiState.timelineState.isPlaying,
                isMuted = uiState.timelineState.isPreviewMuted,
                showSafeZones = uiState.timelineState.showSafeZones,
                isFullscreen = uiState.isFullscreenPreview,
                isComparing = uiState.isComparingOriginal,
                activeToolPanel = uiState.activeToolPanel,
                selectedClip = uiState.selectedClip,
                onPlayPause = { viewModel.togglePlayback() },
                onPlaybackTick = { viewModel.seekTo(it) },
                onPlaybackEnded = { viewModel.pausePlayback() },
                onStepBack = { viewModel.stepFrame(-1) },
                onStepForward = { viewModel.stepFrame(1) },
                onToggleMute = { viewModel.togglePreviewMute() },
                onToggleFullscreen = { viewModel.toggleFullscreenPreview() },
                onToggleSafeZones = { viewModel.toggleSafeZones() },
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
                    .weight(if (uiState.isFullscreenPreview) 1f else if (uiState.activeToolPanel != ToolPanel.NONE) 0.36f else 0.45f)
            )

            if (!uiState.isFullscreenPreview) {
                // ── Focused Slide-Up Tool Sub-Panel (Apply / Cancel) ──────────
                AnimatedVisibility(
                    visible = uiState.activeToolPanel != ToolPanel.NONE,
                    enter = expandVertically(
                        animationSpec = if (reducedMotion) tween(0) else spring(
                            dampingRatio = 0.88f,
                            stiffness = Spring.StiffnessMedium
                        ),
                        expandFrom = Alignment.Bottom
                    ) + fadeIn(tween(if (reducedMotion) 0 else 160)),
                    exit = shrinkVertically(
                        animationSpec = tween(if (reducedMotion) 0 else 180),
                        shrinkTowards = Alignment.Bottom
                    ) + fadeOut(tween(if (reducedMotion) 0 else 120))
                ) {
                    ToolPanelContent(
                        panel = uiState.activeToolPanel,
                        selectedClip = uiState.selectedClip,
                        hasCopiedKeyframes = uiState.hasCopiedKeyframes,
                        isComparingOriginal = uiState.isComparingOriginal,
                        isRecordingVoiceover = isRecordingVoiceover,
                        onApply = { viewModel.applyToolPanel() },
                        onCancel = { viewModel.cancelToolPanel() },
                        onPickVideo = { pickVideoLauncher.launch("video/*") },
                        onPickOverlayVideo = { pickOverlayLauncher.launch("video/*") },
                        onPickPhoto = { pickPhotoLauncher.launch("image/*") },
                        onPickAudio = { pickAudioLauncher.launch("audio/*") },
                        onPickSrtFile = { pickSrtLauncher.launch(arrayOf("*/*")) },
                        onToggleVoiceoverRecord = { handleVoiceoverClick() },
                        viewModel = viewModel,
                        colors = colors,
                        typography = typography,
                        spacing = spacing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(236.dp)
                    )
                }

                // ── Timeline with Thumbnail Strips & Inline Controls ──────────
                TimelineView(
                    project = uiState.project,
                    timelineState = uiState.timelineState,
                    selectedClipId = uiState.selectedClip?.id,
                    selectedClipMuted = uiState.selectedClip?.isMuted == true,
                    canUndo = uiState.canUndo,
                    canRedo = uiState.canRedo,
                    onPlayheadMove = { viewModel.seekTo(it) },
                    onClipSelect = { viewModel.selectClip(it) },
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(if (uiState.activeToolPanel != ToolPanel.NONE) 0.28f else 0.36f)
                )

                // ── Contextual One-Handed Bottom Tool Panel ───────────────────
                ContextualEditorToolDock(
                    selectedClip = uiState.selectedClip,
                    activePanel = uiState.activeToolPanel,
                    onPanelSelect = { viewModel.openToolPanel(it) },
                    onExtractAudio = { haptic(AurisHaptics.CLICK); viewModel.extractAudioFromSelectedClip() },
                    onReverseToggle = {
                        haptic(AurisHaptics.TICK)
                        uiState.selectedClip?.let { viewModel.toggleClipReverse(it.id) }
                    },
                    onClearSelection = { haptic(AurisHaptics.TICK); viewModel.selectClip(null) },
                    colors = colors,
                    typography = typography,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                )
            }
        }

        // Floating glass status banner
        AnimatedVisibility(
            visible = uiState.statusBanner != null,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 60.dp)
        ) {
            Surface(
                color = colors.surfaceHighest,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.55f)),
                shadowElevation = 8.dp
            ) {
                Text(
                    text = uiState.statusBanner.orEmpty(),
                    style = typography.labelLarge,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }

    // Search Clips & Tools Sheet
    if (showSearchSheet) {
        EditorSearchSheet(
            project = uiState.project,
            onDismiss = { showSearchSheet = false },
            onSelectClip = { clip ->
                viewModel.selectClip(clip.id)
                viewModel.seekTo(clip.startTimeMs)
                showSearchSheet = false
            },
            onSelectTool = { panel ->
                viewModel.openToolPanel(panel)
                showSearchSheet = false
            }
        )
    }

    // Project Settings Sheet (Name, Aspect Ratio, Resolution, Frame Rate, Safe Zones)
    if (showProjectSettingsSheet) {
        val proj = uiState.project
        var nameInput by remember(proj?.name) { mutableStateOf(proj?.name ?: "") }
        AurisApplyCancelSheet(
            title = "Project Settings",
            subtitle = "Canvas ratio, output resolution, and guides",
            applyLabel = "Save",
            applyEnabled = nameInput.isNotBlank(),
            onDismiss = { showProjectSettingsSheet = false },
            onApply = {
                if (nameInput.trim() != proj?.name) viewModel.renameProject(nameInput)
                showProjectSettingsSheet = false
            }
        ) {
            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                singleLine = true,
                label = { Text("Project Name") },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Text("Aspect Ratio", style = typography.labelMedium, color = colors.textSecondary)
            SlidingSegmentedControl(
                items = AspectRatio.entries,
                selectedItem = proj?.aspectRatio ?: AspectRatio.VERTICAL_9_16,
                labelOf = { it.label },
                onSelect = { viewModel.setAspectRatio(it) }
            )
            Text("Resolution", style = typography.labelMedium, color = colors.textSecondary)
            SlidingSegmentedControl(
                items = Resolution.entries,
                selectedItem = proj?.resolution ?: Resolution.HD_1080,
                labelOf = { it.label },
                onSelect = { viewModel.setProjectResolution(it) }
            )
            Text("Frame Rate", style = typography.labelMedium, color = colors.textSecondary)
            SlidingSegmentedControl(
                items = listOf(FrameRate.FPS_24, FrameRate.FPS_30, FrameRate.FPS_60),
                selectedItem = proj?.frameRate?.takeIf { it in listOf(FrameRate.FPS_24, FrameRate.FPS_30, FrameRate.FPS_60) } ?: FrameRate.FPS_30,
                labelOf = { "${it.fps} fps" },
                onSelect = { viewModel.setProjectFrameRate(it) }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Safe Area Guides", style = typography.titleSmall, color = colors.textPrimary)
                AurisBouncySwitch(
                    checked = uiState.timelineState.showSafeZones,
                    onCheckedChange = { viewModel.toggleSafeZones() }
                )
            }
        }
    }

    // Export Choice slide-up sheet
    if (showExportChoiceSheet) {
        val proj = uiState.project
        AurisApplyCancelSheet(
            title = "Export Video",
            subtitle = "${proj?.aspectRatio?.label ?: "9:16"} · ${proj?.resolution?.label ?: "1080p"} · ${proj?.frameRate?.label ?: "30fps"}",
            applyLabel = "Full Export Screen",
            cancelLabel = "Cancel",
            onDismiss = { showExportChoiceSheet = false },
            onApply = {
                showExportChoiceSheet = false
                onNavigateToExport()
            }
        ) {
            Text(
                "Open the full Export workflow to configure quality, preview, save to device, share, compress, or inspect codec details.",
                style = typography.bodySmall,
                color = colors.textSecondary
            )
            AurisGlassButton(
                text = "Quick Export in Background",
                leadingIcon = Icons.Outlined.Bolt,
                onClick = {
                    showExportChoiceSheet = false
                    viewModel.startQuickExport()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_quick_export_button")
            )
        }
    }
}

@Composable
private fun EditorTopBar(
    projectName: String,
    aspectRatio: AspectRatio,
    saveStatus: SaveStatus,
    exportProgress: Float?,
    isQuickExporting: Boolean,
    onBack: () -> Unit,
    onFullscreenClick: () -> Unit,
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onExportClick: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    val reducedMotion = AURIScutTheme.reducedMotion
    val animatedProgress by animateFloatAsState(
        targetValue = (exportProgress ?: 0f).coerceIn(0f, 1f),
        animationSpec = tween(if (reducedMotion) 0 else 200),
        label = "exportFillProgress"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.background)
            .padding(horizontal = spacing.sm, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(colors.surfaceElevated)
                .border(1.dp, colors.borderSubtle, CircleShape)
                .testTag("editor_back_button")
        ) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
        }

        Spacer(Modifier.width(8.dp))

        // Compact project title + ratio pill
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onSettingsClick)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = projectName,
                    style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = aspectRatio.label,
                    style = typography.mono.copy(fontSize = 9.sp),
                    color = colors.accentLight,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(colors.accentContainer)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(
                            when (saveStatus) {
                                SaveStatus.SAVED -> colors.success
                                SaveStatus.SAVING -> colors.warning
                                SaveStatus.UNSAVED -> colors.textTertiary
                            }
                        )
                )
                Text(
                    text = when (saveStatus) {
                        SaveStatus.SAVED -> "Saved"
                        SaveStatus.SAVING -> "Saving…"
                        SaveStatus.UNSAVED -> "Unsaved"
                    },
                    style = typography.caption.copy(fontSize = 10.sp),
                    color = colors.textTertiary
                )
            }
        }

        // Top Toolbar Utility Icons: Fullscreen, Search, Project Settings
        IconButton(onClick = onFullscreenClick, modifier = Modifier.size(34.dp).testTag("editor_fullscreen_button")) {
            Icon(Icons.Outlined.Fullscreen, "Fullscreen Preview", tint = colors.textSecondary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onSearchClick, modifier = Modifier.size(34.dp).testTag("editor_search_button")) {
            Icon(Icons.Outlined.Search, "Search Clips & Tools", tint = colors.textSecondary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onSettingsClick, modifier = Modifier.size(34.dp).testTag("editor_settings_button")) {
            Icon(Icons.Outlined.Settings, "Project Settings", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
        }

        Spacer(Modifier.width(4.dp))

        // Export Button with animated left-to-right progress fill
        val exportShape = RoundedCornerShape(13.dp)
        Box(
            modifier = Modifier
                .height(36.dp)
                .widthIn(min = 84.dp)
                .clip(exportShape)
                .background(if (isQuickExporting) colors.surfaceHighest else Color.Transparent)
                .then(
                    if (!isQuickExporting) {
                        Modifier.background(Brush.horizontalGradient(listOf(colors.accent, colors.teal)))
                    } else Modifier
                )
                .border(1.dp, Color.White.copy(alpha = 0.22f), exportShape)
                .clickable(onClick = onExportClick)
                .testTag("editor_export_button"),
            contentAlignment = Alignment.Center
        ) {
            if (isQuickExporting) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(animatedProgress.coerceAtLeast(0.05f))
                        .align(Alignment.CenterStart)
                        .background(Brush.horizontalGradient(listOf(colors.accent, colors.teal)))
                )
            }

            Row(
                modifier = Modifier.padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    if (isQuickExporting) Icons.Outlined.StopCircle else Icons.Outlined.FileUpload,
                    contentDescription = "Export",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (isQuickExporting) "${(animatedProgress * 100).roundToInt()}%" else "Export",
                    style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun ContextualEditorToolDock(
    selectedClip: Clip?,
    activePanel: ToolPanel,
    onPanelSelect: (ToolPanel) -> Unit,
    onExtractAudio: () -> Unit,
    onReverseToggle: () -> Unit,
    onClearSelection: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    modifier: Modifier = Modifier
) {
    val haptic = rememberAurisHaptics()

    val tools = remember(selectedClip?.id, selectedClip?.type, selectedClip?.isReversed) {
        when (selectedClip?.type) {
            ClipType.VIDEO, ClipType.IMAGE -> listOf(
                ContextualToolItem("Filters", Icons.Outlined.AutoAwesome, ToolPanel.FILTERS, tag = "tool_filters"),
                ContextualToolItem("Adjust", Icons.Outlined.Tune, ToolPanel.ADJUST, tag = "tool_adjust"),
                ContextualToolItem("Crop", Icons.Outlined.Crop, ToolPanel.CROP, tag = "tool_crop"),
                ContextualToolItem("Transform", Icons.Outlined.Transform, ToolPanel.TRANSFORM, tag = "tool_transform"),
                ContextualToolItem("Speed", Icons.Outlined.Speed, ToolPanel.SPEED, tag = "tool_speed"),
                ContextualToolItem("Animation", Icons.Outlined.Animation, ToolPanel.ANIMATION, tag = "tool_animation"),
                ContextualToolItem("Volume", Icons.Outlined.VolumeUp, ToolPanel.AUDIO, tag = "tool_volume"),
                ContextualToolItem("Extract Audio", Icons.Outlined.MusicNote, null, tag = "tool_extract_audio", onDirectAction = onExtractAudio),
                ContextualToolItem("Stabilize", Icons.Outlined.CenterFocusStrong, ToolPanel.STABILIZE, tag = "tool_stabilize"),
                ContextualToolItem("Effects", Icons.Outlined.AutoFixHigh, ToolPanel.EFFECTS, tag = "tool_effects"),
                ContextualToolItem("Overlay", Icons.Outlined.Layers, ToolPanel.OVERLAY, tag = "tool_overlay"),
                ContextualToolItem("Mask", Icons.Outlined.FilterTiltShift, ToolPanel.MASK, tag = "tool_mask"),
                ContextualToolItem("Reverse", Icons.Outlined.Replay, null, active = selectedClip.isReversed, tag = "tool_reverse", onDirectAction = onReverseToggle),
                ContextualToolItem("Trim", Icons.Outlined.ContentCut, ToolPanel.TRIM, tag = "tool_trim"),
                ContextualToolItem("Keyframes", Icons.Outlined.Diamond, ToolPanel.KEYFRAMES, tag = "tool_keyframes"),
                ContextualToolItem("Trans.", Icons.Outlined.AutoAwesomeMotion, ToolPanel.TRANSITIONS, tag = "tool_transitions")
            )
            ClipType.AUDIO -> listOf(
                ContextualToolItem("Volume", Icons.Outlined.VolumeUp, ToolPanel.AUDIO, tag = "tool_audio"),
                ContextualToolItem("Speed", Icons.Outlined.Speed, ToolPanel.SPEED, tag = "tool_speed"),
                ContextualToolItem("Trim", Icons.Outlined.ContentCut, ToolPanel.TRIM, tag = "tool_trim"),
                ContextualToolItem("Keyframes", Icons.Outlined.Diamond, ToolPanel.KEYFRAMES, tag = "tool_keyframes")
            )
            ClipType.TEXT, ClipType.STICKER -> listOf(
                ContextualToolItem("Text", Icons.Outlined.Title, ToolPanel.TEXT, tag = "tool_text"),
                ContextualToolItem("Captions", Icons.Outlined.ClosedCaption, ToolPanel.CAPTIONS, tag = "tool_captions"),
                ContextualToolItem("Transform", Icons.Outlined.Transform, ToolPanel.TRANSFORM, tag = "tool_transform"),
                ContextualToolItem("Animation", Icons.Outlined.Animation, ToolPanel.ANIMATION, tag = "tool_animation"),
                ContextualToolItem("Keyframes", Icons.Outlined.Diamond, ToolPanel.KEYFRAMES, tag = "tool_keyframes")
            )
            null -> listOf(
                ContextualToolItem("Media", Icons.Outlined.PermMedia, ToolPanel.MEDIA, tag = "tool_media"),
                ContextualToolItem("Audio", Icons.Outlined.MusicNote, ToolPanel.AUDIO, tag = "tool_audio"),
                ContextualToolItem("Text", Icons.Outlined.Title, ToolPanel.TEXT, tag = "tool_text"),
                ContextualToolItem("Captions", Icons.Outlined.ClosedCaption, ToolPanel.CAPTIONS, tag = "tool_captions"),
                ContextualToolItem("Overlay", Icons.Outlined.Layers, ToolPanel.OVERLAY, tag = "tool_overlay"),
                ContextualToolItem("Filters", Icons.Outlined.AutoAwesome, ToolPanel.FILTERS, tag = "tool_filters"),
                ContextualToolItem("Effects", Icons.Outlined.AutoFixHigh, ToolPanel.EFFECTS, tag = "tool_effects"),
                ContextualToolItem("Stickers", Icons.Outlined.EmojiEmotions, ToolPanel.STICKERS, tag = "tool_stickers"),
                ContextualToolItem("AI", Icons.Outlined.AutoFixNormal, ToolPanel.AI_STUDIO, tag = "tool_ai")
            )
        }
    }

    Column(modifier = modifier.background(colors.surface)) {
        HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)

        // Subtle selection context indicator
        if (selectedClip != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colors.teal)
                    )
                    Text(
                        text = "${selectedClip.type.name.lowercase().replaceFirstChar { it.uppercase() }} · ${selectedClip.label.ifBlank { "Clip" }.take(24)}",
                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "All Tools",
                    style = typography.labelSmall,
                    color = colors.accentLight,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onClearSelection)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }

        // One-handed horizontally scrollable contextual tool strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tools.forEach { item ->
                val isSelected = (item.panel != null && item.panel == activePanel) || item.active
                val bg by animateColorAsState(
                    targetValue = if (isSelected) colors.accentContainer else Color.Transparent,
                    animationSpec = tween(180),
                    label = "ctxToolBg"
                )
                val tint by animateColorAsState(
                    targetValue = if (isSelected) colors.accentLight else colors.textSecondary,
                    animationSpec = tween(180),
                    label = "ctxToolTint"
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(bg)
                        .border(
                            width = if (isSelected) 1.dp else 0.dp,
                            color = if (isSelected) colors.accent.copy(alpha = 0.45f) else Color.Transparent,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            if (item.onDirectAction != null) {
                                item.onDirectAction.invoke()
                            } else if (item.panel != null) {
                                onPanelSelect(item.panel)
                            }
                        }
                        .padding(horizontal = 11.dp, vertical = 7.dp)
                        .testTag(item.tag)
                ) {
                    Icon(item.icon, contentDescription = item.label, tint = tint, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = item.label,
                        style = typography.labelSmall.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium),
                        color = tint,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorSearchSheet(
    project: Project?,
    onDismiss: () -> Unit,
    onSelectClip: (Clip) -> Unit,
    onSelectTool: (ToolPanel) -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    var query by remember { mutableStateOf("") }

    val searchableTools = remember {
        listOf(
            ToolPanel.FILTERS to "Filters",
            ToolPanel.ADJUST to "Adjust (Brightness, Contrast, Saturation)",
            ToolPanel.CROP to "Crop",
            ToolPanel.TRANSFORM to "Transform & Blend",
            ToolPanel.SPEED to "Speed & Reverse",
            ToolPanel.ANIMATION to "Animation",
            ToolPanel.AUDIO to "Audio & Beat Sync",
            ToolPanel.STABILIZE to "Stabilize",
            ToolPanel.EFFECTS to "Effects",
            ToolPanel.OVERLAY to "Overlay",
            ToolPanel.MASK to "Mask",
            ToolPanel.TEXT to "Text",
            ToolPanel.CAPTIONS to "Auto Captions",
            ToolPanel.TRIM to "Trim",
            ToolPanel.KEYFRAMES to "Keyframes",
            ToolPanel.TRANSITIONS to "Transitions"
        )
    }

    val matchingTools = remember(query) {
        if (query.isBlank()) searchableTools.take(6)
        else searchableTools.filter { it.second.contains(query, ignoreCase = true) }
    }
    val matchingClips = remember(project, query) {
        val allClips = project?.tracks?.flatMap { it.clips } ?: emptyList()
        if (query.isBlank()) allClips.take(4)
        else allClips.filter {
            it.label.contains(query, ignoreCase = true) ||
                (it.textData?.text?.contains(query, ignoreCase = true) == true)
        }
    }

    AurisApplyCancelSheet(
        title = "Search Editor",
        subtitle = "Jump directly to a tool or timeline clip",
        applyLabel = "Done",
        cancelLabel = "Close",
        onDismiss = onDismiss,
        onApply = onDismiss
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            leadingIcon = { Icon(Icons.Outlined.Search, null, tint = colors.textSecondary) },
            placeholder = { Text("Search tools or clips…") },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("editor_search_input")
        )

        if (matchingTools.isNotEmpty()) {
            Text("Tools", style = typography.labelMedium, color = colors.textSecondary)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                matchingTools.take(6).forEach { (panel, title) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                            .clickable { onSelectTool(panel) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(title, style = typography.bodySmall, color = colors.textPrimary)
                        Icon(Icons.Outlined.ChevronRight, null, tint = colors.textTertiary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        if (matchingClips.isNotEmpty()) {
            Text("Timeline Clips", style = typography.labelMedium, color = colors.textSecondary)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                matchingClips.take(5).forEach { clip ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                            .clickable { onSelectClip(clip) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            clip.textData?.text ?: clip.label.ifBlank { clip.type.name },
                            style = typography.bodySmall,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(clip.type.name, style = typography.mono.copy(fontSize = 10.sp), color = colors.teal)
                    }
                }
            }
        }
    }
}
