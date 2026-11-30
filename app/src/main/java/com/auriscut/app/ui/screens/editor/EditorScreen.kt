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
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.automirrored.outlined.Undo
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
import com.auriscut.app.ui.components.AurisGlassButton
import com.auriscut.app.ui.components.AurisGradientButton
import com.auriscut.app.ui.components.AurisHaptics
import com.auriscut.app.ui.components.rememberAurisHaptics
import com.auriscut.app.ui.screens.editor.panels.*
import com.auriscut.app.ui.screens.editor.preview.VideoPreviewView
import com.auriscut.app.ui.screens.editor.timeline.TimelineView
import com.auriscut.app.ui.theme.*
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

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

    // Smooth 0.9s accent hue shift whenever switching editor tools
    LaunchedEffect(uiState.activeToolPanel, reducedMotion) {
        val targetHue = when (uiState.activeToolPanel) {
            ToolPanel.NONE        -> 0f
            ToolPanel.TRIM        -> 10f
            ToolPanel.SPEED       -> 28f
            ToolPanel.FILTERS     -> -26f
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

    var showRenameSheet by remember { mutableStateOf(false) }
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
    val replaceMediaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val sel = uiState.selectedClip
        if (uri != null && sel != null) {
            val mime = context.contentResolver.getType(uri).orEmpty()
            viewModel.replaceClipMedia(sel.id, uri, isImage = mime.startsWith("image/"))
        }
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
            // ── Top Bar ────────────────────────────────────────────────────────
            if (!uiState.isFullscreenPreview) {
                EditorTopBar(
                    projectName = uiState.project?.name ?: "Untitled",
                    aspectRatio = uiState.project?.aspectRatio ?: AspectRatio.VERTICAL_9_16,
                    saveStatus = uiState.saveStatus,
                    canUndo = uiState.canUndo,
                    canRedo = uiState.canRedo,
                    exportProgress = uiState.exportProgress,
                    isQuickExporting = uiState.isQuickExporting,
                    onBack = { haptic(AurisHaptics.TICK); onBack() },
                    onRenameClick = { haptic(AurisHaptics.TICK); showRenameSheet = true },
                    onAspectRatioSelect = { haptic(AurisHaptics.TICK); viewModel.setAspectRatio(it) },
                    onUndo = { haptic(AurisHaptics.TICK); viewModel.undo() },
                    onRedo = { haptic(AurisHaptics.TICK); viewModel.redo() },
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

            // ── Video Preview ──────────────────────────────────────────────────
            VideoPreviewView(
                project = uiState.project,
                playheadMs = uiState.timelineState.playheadMs,
                isPlaying = uiState.timelineState.isPlaying,
                isMuted = uiState.timelineState.isPreviewMuted,
                showSafeZones = uiState.timelineState.showSafeZones,
                isFullscreen = uiState.isFullscreenPreview,
                isComparing = uiState.isComparingOriginal,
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
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (uiState.isFullscreenPreview) 1f else if (uiState.activeToolPanel != ToolPanel.NONE) 0.36f else 0.44f)
            )

            if (!uiState.isFullscreenPreview) {
                // ── Slide-Up Glass Tool Sheet (Apply / Cancel) ─────────────────
                AnimatedVisibility(
                    visible = uiState.activeToolPanel != ToolPanel.NONE,
                    enter = slideInVertically(
                        animationSpec = if (reducedMotion) tween(0) else spring(
                            dampingRatio = 0.80f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) { it } + fadeIn(tween(if (reducedMotion) 0 else 180)),
                    exit = slideOutVertically(tween(if (reducedMotion) 0 else 200)) { it } + fadeOut(tween(if (reducedMotion) 0 else 150))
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
                            .height(238.dp)
                    )
                }

                // ── Timeline ───────────────────────────────────────────────────
                TimelineView(
                    project = uiState.project,
                    timelineState = uiState.timelineState,
                    selectedClipId = uiState.selectedClip?.id,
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
                    onTrackMute = { viewModel.toggleTrackMute(it) },
                    onTrackLock = { viewModel.toggleTrackLock(it) },
                    onTrackHide = { viewModel.toggleTrackHide(it) },
                    onAddTrack = { viewModel.addTrack(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(if (uiState.activeToolPanel != ToolPanel.NONE) 0.28f else 0.36f)
                )

                // ── Calm Clip Actions & Primary Tool Dock ──────────────────────
                EditorBottomToolbar(
                    activePanel = uiState.activeToolPanel,
                    onPanelSelect = { viewModel.openToolPanel(it) },
                    selectedClip = uiState.selectedClip,
                    onSplit = { haptic(AurisHaptics.CLICK); viewModel.splitClipAtPlayhead() },
                    onDuplicate = { haptic(AurisHaptics.TICK); viewModel.duplicateSelectedClip() },
                    onFreeze = { haptic(AurisHaptics.TICK); viewModel.freezeFrameAtPlayhead() },
                    onExtractAudio = { haptic(AurisHaptics.TICK); viewModel.extractAudioFromSelectedClip() },
                    onReplace = { haptic(AurisHaptics.TICK); replaceMediaLauncher.launch("*/*") },
                    onReverse = { haptic(AurisHaptics.TICK); uiState.selectedClip?.let { viewModel.toggleClipReverse(it.id) } },
                    onRotate = { haptic(AurisHaptics.TICK); uiState.selectedClip?.let { viewModel.rotateClip90(it.id) } },
                    onFlip = { haptic(AurisHaptics.TICK); uiState.selectedClip?.let { viewModel.flipClip(it.id, horizontal = true) } },
                    onRemoveGaps = { haptic(AurisHaptics.TICK); viewModel.removeGapsOnMainTrack() },
                    onRippleDelete = { haptic(AurisHaptics.CLICK); viewModel.deleteSelectedClip(ripple = true) },
                    onDelete = { haptic(AurisHaptics.CLICK); viewModel.deleteSelectedClip(ripple = false) },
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

    // Rename Project slide-up sheet with Apply / Cancel
    if (showRenameSheet) {
        var nameInput by remember(uiState.project?.name) { mutableStateOf(uiState.project?.name ?: "") }
        AurisApplyCancelSheet(
            title = "Rename Project",
            subtitle = "Update how this project appears in your library",
            applyLabel = "Apply",
            applyEnabled = nameInput.isNotBlank(),
            onDismiss = { showRenameSheet = false },
            onApply = {
                viewModel.renameProject(nameInput)
                showRenameSheet = false
            }
        ) {
            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                singleLine = true,
                label = { Text("Project Name") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    // Export Choice slide-up sheet (Quick Export with live top-bar progress fill OR Full Export Screen)
    if (showExportChoiceSheet) {
        val proj = uiState.project
        AurisApplyCancelSheet(
            title = "Export Video",
            subtitle = "${proj?.aspectRatio?.label ?: "9:16"} · ${proj?.resolution?.label ?: "1080p"} · ${proj?.frameRate?.label ?: "30fps"}",
            applyLabel = "Quick Export",
            cancelLabel = "Cancel",
            onDismiss = { showExportChoiceSheet = false },
            onApply = {
                showExportChoiceSheet = false
                viewModel.startQuickExport()
            }
        ) {
            Text(
                "Quick Export renders right away using Media3 and fills the Export button in the top bar as it progresses.",
                style = typography.bodySmall,
                color = colors.textSecondary
            )
            AurisGlassButton(
                text = "Custom Export Settings…",
                leadingIcon = Icons.Outlined.Tune,
                onClick = {
                    showExportChoiceSheet = false
                    onNavigateToExport()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_open_full_export_button")
            )
        }
    }
}

@Composable
private fun EditorTopBar(
    projectName: String,
    aspectRatio: AspectRatio,
    saveStatus: SaveStatus,
    canUndo: Boolean,
    canRedo: Boolean,
    exportProgress: Float?,
    isQuickExporting: Boolean,
    onBack: () -> Unit,
    onRenameClick: () -> Unit,
    onAspectRatioSelect: (AspectRatio) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onExportClick: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    var showRatioMenu by remember { mutableStateOf(false) }
    val reducedMotion = AURIScutTheme.reducedMotion
    val animatedProgress by animateFloatAsState(
        targetValue = (exportProgress ?: 0f).coerceIn(0f, 1f),
        animationSpec = tween(if (reducedMotion) 0 else 220),
        label = "exportFillProgress"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.background)
            .padding(horizontal = spacing.sm, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Back glass icon button
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(colors.surfaceElevated)
                .border(1.dp, colors.borderSubtle, CircleShape)
                .testTag("editor_back_button")
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Back",
                tint = colors.textPrimary,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(Modifier.width(10.dp))

        // Project Name + Aspect Ratio Pill + Subtle Save Dot
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onRenameClick)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = projectName,
                    style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Box {
                    Text(
                        text = aspectRatio.label,
                        style = typography.mono.copy(fontSize = 10.sp),
                        color = colors.accentLight,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.accentContainer)
                            .clickable { showRatioMenu = true }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    DropdownMenu(expanded = showRatioMenu, onDismissRequest = { showRatioMenu = false }) {
                        AspectRatio.entries.forEach { ratio ->
                            DropdownMenuItem(
                                text = { Text(ratio.label, style = typography.bodySmall) },
                                onClick = {
                                    onAspectRatioSelect(ratio)
                                    showRatioMenu = false
                                }
                            )
                        }
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            when (saveStatus) {
                                SaveStatus.SAVED   -> colors.success
                                SaveStatus.SAVING  -> colors.warning
                                SaveStatus.UNSAVED -> colors.textTertiary
                            }
                        )
                )
                Text(
                    text = when (saveStatus) {
                        SaveStatus.SAVED   -> "Saved"
                        SaveStatus.SAVING  -> "Saving…"
                        SaveStatus.UNSAVED -> "Unsaved"
                    },
                    style = typography.caption,
                    color = colors.textTertiary
                )
            }
        }

        // Undo / Redo
        IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(34.dp)) {
            Icon(
                Icons.AutoMirrored.Outlined.Undo,
                contentDescription = "Undo",
                tint = if (canUndo) colors.textSecondary else colors.textDisabled,
                modifier = Modifier.size(19.dp)
            )
        }
        IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(34.dp)) {
            Icon(
                Icons.AutoMirrored.Outlined.Redo,
                contentDescription = "Redo",
                tint = if (canRedo) colors.textSecondary else colors.textDisabled,
                modifier = Modifier.size(19.dp)
            )
        }

        Spacer(Modifier.width(6.dp))

        // Export Button with animated left-to-right progress fill
        val exportShape = RoundedCornerShape(14.dp)
        Box(
            modifier = Modifier
                .height(36.dp)
                .widthIn(min = 92.dp)
                .clip(exportShape)
                .background(
                    if (isQuickExporting) colors.surfaceHighest
                    else Color.Transparent
                )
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
            // Animated progress fill layer during active export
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
                modifier = Modifier.padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    if (isQuickExporting) Icons.Outlined.StopCircle else Icons.Outlined.FileUpload,
                    contentDescription = "Export",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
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
private fun EditorBottomToolbar(
    activePanel: ToolPanel,
    onPanelSelect: (ToolPanel) -> Unit,
    selectedClip: Clip?,
    onSplit: () -> Unit,
    onDuplicate: () -> Unit,
    onFreeze: () -> Unit,
    onExtractAudio: () -> Unit,
    onReplace: () -> Unit,
    onReverse: () -> Unit,
    onRotate: () -> Unit,
    onFlip: () -> Unit,
    onRemoveGaps: () -> Unit,
    onRippleDelete: () -> Unit,
    onDelete: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    modifier: Modifier = Modifier
) {
    val haptic = rememberAurisHaptics()
    var showMoreClipActions by remember { mutableStateOf(false) }
    var showSecondaryTools by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .background(colors.surface)
    ) {
        HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)

        // Contextual clip actions bar — primary Split & Delete upfront; secondary actions tucked behind "More"
        AnimatedVisibility(
            visible = selectedClip != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ClipActionPill(
                    label = "Split",
                    icon = Icons.Outlined.ContentCut,
                    onClick = onSplit,
                    colors = colors,
                    typography = typography,
                    isAccent = true,
                    tag = "clip_action_split"
                )
                ClipActionPill(
                    label = "Delete",
                    icon = Icons.Outlined.Delete,
                    onClick = onDelete,
                    colors = colors,
                    typography = typography,
                    isDestructive = true,
                    tag = "clip_action_delete"
                )

                ClipActionPill(
                    label = if (showMoreClipActions) "Less" else "More",
                    icon = if (showMoreClipActions) Icons.Outlined.ChevronLeft else Icons.Outlined.MoreHoriz,
                    onClick = { haptic(AurisHaptics.TICK); showMoreClipActions = !showMoreClipActions },
                    colors = colors,
                    typography = typography
                )

                if (showMoreClipActions) {
                    ClipActionPill("Duplicate", Icons.Outlined.FileCopy, onDuplicate, colors, typography)
                    if (selectedClip?.type == ClipType.VIDEO) {
                        ClipActionPill("Freeze", Icons.Outlined.AcUnit, onFreeze, colors, typography)
                        ClipActionPill("Extract Audio", Icons.Outlined.MusicNote, onExtractAudio, colors, typography)
                        ClipActionPill("Reverse", Icons.Outlined.Replay, onReverse, colors, typography)
                    }
                    ClipActionPill("Replace", Icons.Outlined.SwapHoriz, onReplace, colors, typography)
                    ClipActionPill("Rotate", Icons.AutoMirrored.Outlined.RotateRight, onRotate, colors, typography)
                    ClipActionPill("Flip", Icons.Outlined.Flip, onFlip, colors, typography)
                    ClipActionPill("Close Gaps", Icons.Outlined.CleaningServices, onRemoveGaps, colors, typography)
                    ClipActionPill("Ripple Del", Icons.Outlined.DeleteSweep, onRippleDelete, colors, typography, isDestructive = true)
                }
            }
        }

        // Secondary tool drawer (hidden until "More" is tapped, preserving every feature cleanly)
        AnimatedVisibility(
            visible = showSecondaryTools,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceElevated.copy(alpha = 0.65f))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                ToolDockTab(ToolPanel.MEDIA, "Media", Icons.Outlined.PermMedia, activePanel, onPanelSelect, colors, typography)
                ToolDockTab(ToolPanel.EFFECTS, "Effects", Icons.Outlined.AutoFixHigh, activePanel, onPanelSelect, colors, typography)
                ToolDockTab(ToolPanel.TRANSITIONS, "Trans.", Icons.Outlined.AutoAwesomeMotion, activePanel, onPanelSelect, colors, typography)
                ToolDockTab(ToolPanel.TRANSFORM, "Transform", Icons.Outlined.Transform, activePanel, onPanelSelect, colors, typography)
                ToolDockTab(ToolPanel.KEYFRAMES, "Keyframes", Icons.Outlined.Diamond, activePanel, onPanelSelect, colors, typography)
                ToolDockTab(ToolPanel.STICKERS, "Stickers", Icons.Outlined.EmojiEmotions, activePanel, onPanelSelect, colors, typography)
                ToolDockTab(ToolPanel.AI_STUDIO, "AI", Icons.Outlined.AutoAwesome, activePanel, onPanelSelect, colors, typography)
            }
        }

        // Primary Calm Tool Dock: Trim, Speed, Filters, Text, Audio, Captions + More
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolDockTab(ToolPanel.TRIM, "Trim", Icons.Outlined.ContentCut, activePanel, onPanelSelect, colors, typography)
            ToolDockTab(ToolPanel.SPEED, "Speed", Icons.Outlined.Speed, activePanel, onPanelSelect, colors, typography)
            ToolDockTab(ToolPanel.FILTERS, "Filters", Icons.Outlined.AutoFixHigh, activePanel, onPanelSelect, colors, typography)
            ToolDockTab(ToolPanel.TEXT, "Text", Icons.Outlined.Title, activePanel, onPanelSelect, colors, typography)
            ToolDockTab(ToolPanel.AUDIO, "Audio", Icons.Outlined.MusicNote, activePanel, onPanelSelect, colors, typography)
            ToolDockTab(ToolPanel.CAPTIONS, "Captions", Icons.Outlined.ClosedCaption, activePanel, onPanelSelect, colors, typography)

            // Secondary Tools toggle pill
            val isSecondaryActive = activePanel in setOf(
                ToolPanel.MEDIA, ToolPanel.EFFECTS, ToolPanel.TRANSITIONS,
                ToolPanel.TRANSFORM, ToolPanel.KEYFRAMES, ToolPanel.STICKERS, ToolPanel.AI_STUDIO
            )
            val moreActive = showSecondaryTools || isSecondaryActive
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (moreActive) colors.accentContainer else Color.Transparent)
                    .clickable {
                        haptic(AurisHaptics.TICK)
                        showSecondaryTools = !showSecondaryTools
                    }
                    .padding(horizontal = 11.dp, vertical = 7.dp)
                    .testTag("tool_dock_more_button")
            ) {
                Icon(
                    if (showSecondaryTools) Icons.Outlined.ExpandMore else Icons.Outlined.Apps,
                    contentDescription = "More Tools",
                    tint = if (moreActive) colors.accentLight else colors.textTertiary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "More",
                    style = typography.labelSmall,
                    color = if (moreActive) colors.accentLight else colors.textTertiary
                )
            }
        }
    }
}

@Composable
private fun ToolDockTab(
    panel: ToolPanel,
    label: String,
    icon: ImageVector,
    activePanel: ToolPanel,
    onSelect: (ToolPanel) -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val haptic = rememberAurisHaptics()
    val selected = panel == activePanel
    val bg by animateColorAsState(
        targetValue = if (selected) colors.accentContainer else Color.Transparent,
        animationSpec = tween(220),
        label = "dockTabBg"
    )
    val tint by animateColorAsState(
        targetValue = if (selected) colors.accentLight else colors.textTertiary,
        animationSpec = tween(220),
        label = "dockTabTint"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) colors.accent.copy(alpha = 0.45f) else Color.Transparent,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable {
                haptic(AurisHaptics.TICK)
                onSelect(panel)
            }
            .padding(horizontal = 11.dp, vertical = 7.dp)
            .testTag("tool_tab_${panel.name.lowercase()}")
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            style = typography.labelSmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = tint
        )
    }
}

@Composable
private fun ClipActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    isAccent: Boolean = false,
    isDestructive: Boolean = false,
    tag: String? = null
) {
    val contentColor = when {
        isDestructive -> colors.error
        isAccent      -> colors.accentLight
        else          -> colors.textPrimary
    }
    val containerColor = when {
        isDestructive -> colors.error.copy(alpha = 0.12f)
        isAccent      -> colors.accentContainer
        else          -> colors.surfaceElevated
    }
    val borderColor = when {
        isDestructive -> colors.error.copy(alpha = 0.45f)
        isAccent      -> colors.accent.copy(alpha = 0.55f)
        else          -> colors.borderSubtle
    }

    OutlinedButton(
        onClick = onClick,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        border = BorderStroke(1.dp, borderColor),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp),
        modifier = Modifier
            .height(34.dp)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
    ) {
        Icon(icon, null, modifier = Modifier.size(14.dp), tint = contentColor)
        Spacer(Modifier.width(5.dp))
        Text(label, style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = contentColor)
    }
}
