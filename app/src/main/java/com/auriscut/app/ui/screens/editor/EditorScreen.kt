package com.auriscut.app.ui.screens.editor

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auriscut.app.data.model.*
import com.auriscut.app.ui.screens.editor.panels.*
import com.auriscut.app.ui.screens.editor.preview.VideoPreviewView
import com.auriscut.app.ui.screens.editor.timeline.TimelineView
import com.auriscut.app.ui.theme.*
import java.io.File
import java.util.UUID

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
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(projectId) { viewModel.loadProject(projectId) }

    var showRenameDialog by remember { mutableStateOf(false) }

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
                CircularProgressIndicator(color = colors.accent)
                Spacer(Modifier.height(16.dp))
                Text("Loading project…", color = colors.textSecondary, style = typography.bodyMedium)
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
                    onBack = onBack,
                    onRenameClick = { showRenameDialog = true },
                    onAspectRatioSelect = { viewModel.setAspectRatio(it) },
                    onUndo = { viewModel.undo() },
                    onRedo = { viewModel.redo() },
                    onExport = onNavigateToExport,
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
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (uiState.isFullscreenPreview) 1f else 0.42f)
            )

            if (!uiState.isFullscreenPreview) {
                // ── Tool Panel ─────────────────────────────────────────────────
                AnimatedVisibility(
                    visible = uiState.activeToolPanel != ToolPanel.NONE,
                    enter = slideInVertically(
                        animationSpec = androidx.compose.animation.core.spring(
                            dampingRatio = 0.82f,
                            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow
                        )
                    ) { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut()
                ) {
                    ToolPanelContent(
                        panel = uiState.activeToolPanel,
                        selectedClip = uiState.selectedClip,
                        hasCopiedKeyframes = uiState.hasCopiedKeyframes,
                        isComparingOriginal = uiState.isComparingOriginal,
                        isRecordingVoiceover = isRecordingVoiceover,
                        onClose = { viewModel.closeToolPanel() },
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
                            .height(230.dp)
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
                        .weight(0.38f)
                )

                // ── Bottom Tool Tabs ───────────────────────────────────────────
                EditorBottomToolbar(
                    activePanel = uiState.activeToolPanel,
                    onPanelSelect = { viewModel.openToolPanel(it) },
                    selectedClip = uiState.selectedClip,
                    onSplit = { viewModel.splitClipAtPlayhead() },
                    onDuplicate = { viewModel.duplicateSelectedClip() },
                    onFreeze = { viewModel.freezeFrameAtPlayhead() },
                    onExtractAudio = { viewModel.extractAudioFromSelectedClip() },
                    onReplace = { replaceMediaLauncher.launch("*/*") },
                    onReverse = { uiState.selectedClip?.let { viewModel.toggleClipReverse(it.id) } },
                    onRotate = { uiState.selectedClip?.let { viewModel.rotateClip90(it.id) } },
                    onFlip = { uiState.selectedClip?.let { viewModel.flipClip(it.id, horizontal = true) } },
                    onRemoveGaps = { viewModel.removeGapsOnMainTrack() },
                    onRippleDelete = { viewModel.deleteSelectedClip(ripple = true) },
                    onDelete = { viewModel.deleteSelectedClip(ripple = false) },
                    colors = colors,
                    typography = typography,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                )
            }
        }

        // Status Toast Banner
        AnimatedVisibility(
            visible = uiState.statusBanner != null,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 56.dp)
        ) {
            Surface(
                color = colors.surfaceHighest,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.5f)),
                shadowElevation = 6.dp
            ) {
                Text(
                    text = uiState.statusBanner.orEmpty(),
                    style = typography.labelMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }

    if (showRenameDialog) {
        var nameInput by remember(uiState.project?.name) { mutableStateOf(uiState.project?.name ?: "") }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = colors.surfaceElevated,
            title = { Text("Rename Project", color = colors.textPrimary, style = typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    label = { Text("Project Name") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameProject(nameInput)
                    showRenameDialog = false
                }) { Text("Save", color = colors.accent) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun EditorTopBar(
    projectName: String,
    aspectRatio: AspectRatio,
    saveStatus: SaveStatus,
    canUndo: Boolean,
    canRedo: Boolean,
    onBack: () -> Unit,
    onRenameClick: () -> Unit,
    onAspectRatioSelect: (AspectRatio) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onExport: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    var showRatioMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = spacing.xs, vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = colors.textSecondary)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onRenameClick)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = projectName,
                    style = typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1
                )
                Box {
                    Text(
                        text = aspectRatio.label,
                        style = typography.caption,
                        color = colors.accentLight,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(colors.accentContainer)
                            .clickable { showRatioMenu = true }
                            .padding(horizontal = 5.dp, vertical = 1.dp)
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
            Text(
                text = when (saveStatus) {
                    SaveStatus.SAVED -> "Saved"
                    SaveStatus.SAVING -> "Saving…"
                    SaveStatus.UNSAVED -> "Unsaved changes"
                },
                style = typography.caption,
                color = when (saveStatus) {
                    SaveStatus.SAVED -> colors.success
                    SaveStatus.SAVING -> colors.warning
                    SaveStatus.UNSAVED -> colors.textTertiary
                }
            )
        }

        IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.AutoMirrored.Outlined.Undo,
                "Undo",
                tint = if (canUndo) colors.textSecondary else colors.textDisabled,
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.AutoMirrored.Outlined.Redo,
                "Redo",
                tint = if (canRedo) colors.textSecondary else colors.textDisabled,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(Modifier.width(4.dp))
        Button(
            onClick = onExport,
            colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.height(34.dp)
        ) {
            Icon(Icons.Outlined.FileUpload, null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("Export", style = typography.labelMedium)
        }
        Spacer(Modifier.width(spacing.xs))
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
    Column(
        modifier = modifier.background(colors.surface)
    ) {
        HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)

        // Expanded contextual clip actions row
        AnimatedVisibility(visible = selectedClip != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ClipActionChip("Split", Icons.Outlined.ContentCut, onSplit, colors, typography)
                ClipActionChip("Duplicate", Icons.Outlined.FileCopy, onDuplicate, colors, typography)
                if (selectedClip?.type == ClipType.VIDEO) {
                    ClipActionChip("Freeze", Icons.Outlined.AcUnit, onFreeze, colors, typography)
                    ClipActionChip("Extract Audio", Icons.Outlined.MusicNote, onExtractAudio, colors, typography)
                    ClipActionChip("Reverse", Icons.Outlined.Replay, onReverse, colors, typography)
                }
                ClipActionChip("Replace", Icons.Outlined.SwapHoriz, onReplace, colors, typography)
                ClipActionChip("Rotate", Icons.AutoMirrored.Outlined.RotateRight, onRotate, colors, typography)
                ClipActionChip("Flip", Icons.Outlined.Flip, onFlip, colors, typography)
                ClipActionChip("Close Gaps", Icons.Outlined.CleaningServices, onRemoveGaps, colors, typography)
                ClipActionChip("Speed", Icons.Outlined.Speed, { onPanelSelect(ToolPanel.EFFECTS) }, colors, typography)
                ClipActionChip("Ripple Del", Icons.Outlined.DeleteSweep, onRippleDelete, colors, typography, isDestructive = true)
                ClipActionChip("Delete", Icons.Outlined.Delete, onDelete, colors, typography, isDestructive = true)
            }
        }

        // Main tool tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 4.dp)
        ) {
            ToolTab(ToolPanel.MEDIA, "Media", Icons.Outlined.PermMedia, activePanel, onPanelSelect, colors, typography)
            ToolTab(ToolPanel.AUDIO, "Audio", Icons.Outlined.MusicNote, activePanel, onPanelSelect, colors, typography)
            ToolTab(ToolPanel.TEXT, "Text", Icons.Outlined.Title, activePanel, onPanelSelect, colors, typography)
            ToolTab(ToolPanel.CAPTIONS, "Captions", Icons.Outlined.ClosedCaption, activePanel, onPanelSelect, colors, typography)
            ToolTab(ToolPanel.STICKERS, "Stickers", Icons.Outlined.EmojiEmotions, activePanel, onPanelSelect, colors, typography)
            ToolTab(ToolPanel.EFFECTS, "Effects", Icons.Outlined.AutoFixHigh, activePanel, onPanelSelect, colors, typography)
            ToolTab(ToolPanel.TRANSITIONS, "Trans.", Icons.Outlined.AutoAwesomeMotion, activePanel, onPanelSelect, colors, typography)
            ToolTab(ToolPanel.FILTERS, "Adjust", Icons.Outlined.Tune, activePanel, onPanelSelect, colors, typography)
            ToolTab(ToolPanel.TRANSFORM, "Transform", Icons.Outlined.Transform, activePanel, onPanelSelect, colors, typography)
            ToolTab(ToolPanel.KEYFRAMES, "Keyframes", Icons.Outlined.Diamond, activePanel, onPanelSelect, colors, typography)
            ToolTab(ToolPanel.AI_STUDIO, "AI", Icons.Outlined.AutoAwesome, activePanel, onPanelSelect, colors, typography)
        }
    }
}

@Composable
private fun ToolTab(
    panel: ToolPanel,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    activePanel: ToolPanel,
    onSelect: (ToolPanel) -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val selected = panel == activePanel
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable { onSelect(panel) }
            .padding(horizontal = 9.dp, vertical = 6.dp)
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (selected) colors.accent else colors.textTertiary,
            modifier = Modifier.size(19.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = typography.caption,
            color = if (selected) colors.accent else colors.textTertiary
        )
        if (selected) {
            Spacer(Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(colors.accent)
            )
        }
    }
}

@Composable
private fun ClipActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    isDestructive: Boolean = false
) {
    val color = if (isDestructive) colors.error else colors.textPrimary
    val borderColor = if (isDestructive) colors.error.copy(alpha = 0.5f) else colors.border
    OutlinedButton(
        onClick = onClick,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        border = BorderStroke(1.dp, borderColor),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier.height(32.dp)
    ) {
        Icon(icon, null, modifier = Modifier.size(14.dp), tint = color)
        Spacer(Modifier.width(4.dp))
        Text(label, style = typography.labelSmall, color = color)
    }
}
