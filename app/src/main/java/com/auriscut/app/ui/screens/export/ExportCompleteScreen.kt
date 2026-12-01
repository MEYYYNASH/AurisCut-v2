package com.auriscut.app.ui.screens.export

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.auriscut.app.R
import com.auriscut.app.engine.ExportFileManager
import com.auriscut.app.engine.ExportedVideoInfo
import com.auriscut.app.ui.components.*
import com.auriscut.app.ui.theme.AURIScutTheme
import com.auriscut.app.ui.theme.StudioTokens
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class ExportCompareMode(val label: String) {
    AFTER("After"),
    SPLIT("Before / After"),
    BEFORE("Before")
}

private data class QuickShareTarget(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val tint: Color,
    val packages: List<String>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportCompleteScreen(
    uiState: ExportUiState,
    onBackToEditor: () -> Unit,
    onSaveToDevice: () -> Unit,
    onSaveToCustomUri: (android.net.Uri) -> Unit,
    onCopyFile: () -> Unit,
    onRenameVideo: (String) -> Unit,
    onCompressVideo: (CompressPreset) -> Unit,
    onConvertFormat: (SupportedConvertProfile) -> Unit,
    onDeleteVideo: () -> Unit,
    onExportAgain: () -> Unit,
    onShowMessage: (String) -> Unit,
    onClearError: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val spacing = AURIScutTheme.spacing
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptic = rememberAurisHaptics()

    val info = uiState.exportedInfo
    var showPreviewDialog by remember { mutableStateOf(false) }
    var showSaveAsNameSheet by remember { mutableStateOf(false) }
    var saveAsFileName by remember(info?.fileName) {
        mutableStateOf(info?.fileName ?: ExportFileManager.defaultExportFileName("mp4"))
    }
    var showMoreActionsSheet by remember { mutableStateOf(false) }
    var showRenameSheet by remember { mutableStateOf(false) }
    var showCompressSheet by remember { mutableStateOf(false) }
    var showConvertSheet by remember { mutableStateOf(false) }
    var showDetailsSheet by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    // Legacy storage permission launcher only for Android 8–9 (API 26–28)
    val legacyWritePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onSaveToDevice()
        } else {
            onShowMessage("Storage permission needed to save into Movies")
        }
    }

    // SAF "Save As" folder & filename picker (zero permissions, works on all API levels)
    val createDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        if (uri != null) {
            onSaveToCustomUri(uri)
        }
    }

    fun triggerSaveToDevice() {
        haptic(AurisHaptics.CLICK)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                legacyWritePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                return
            }
        }
        onSaveToDevice()
    }

    fun openVideo(target: ExportedVideoInfo) {
        haptic(AurisHaptics.TICK)
        val file = File(target.filePath)
        val openedExternally = ExportFileManager.openVideoExternally(
            context = context,
            file = file,
            savedUri = uiState.savedMediaUri,
            mimeType = target.mimeType
        )
        if (!openedExternally) {
            if (target.isPlayableVideo) {
                showPreviewDialog = true
            } else {
                onShowMessage("No external video player found on this device")
            }
        }
    }

    fun shareVideo(target: ExportedVideoInfo, packages: List<String> = emptyList(), title: String = "Share Video") {
        haptic(AurisHaptics.CLICK)
        val result = ExportFileManager.shareVideo(
            context = context,
            file = File(target.filePath),
            savedUri = uiState.savedMediaUri,
            mimeType = target.mimeType,
            targetPackages = packages,
            chooserTitle = title
        )
        result.onSuccess { note -> if (note != null) onShowMessage(note) }
        result.onFailure { err -> onShowMessage(err.message ?: "Unable to share video") }
    }

    if (uiState.isDeleted || info == null) {
        ExportDeletedEmptyState(
            onBackToEditor = onBackToEditor,
            onExportAgain = onExportAgain
        )
        return
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.lg, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ── 1. Top Navigation & Export Success Header ──────────────────────
            ExportSuccessTopSection(
                onBackToEditor = {
                    haptic(AurisHaptics.TICK)
                    onBackToEditor()
                }
            )

            // Active Compression / Conversion Progress Banner
            if (uiState.isTransforming) {
                AurisGlassCard(
                    cornerRadius = 18.dp,
                    borderColor = colors.accent.copy(alpha = 0.5f),
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            uiState.transformLabel ?: "Processing video…",
                            style = typography.titleSmall,
                            color = colors.textPrimary
                        )
                        Text(
                            "${(uiState.transformProgress * 100).roundToInt()}%",
                            style = typography.mono,
                            color = colors.accent
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { uiState.transformProgress.coerceIn(0.02f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                        color = colors.accent,
                        trackColor = colors.surfaceHighest
                    )
                }
            }

            // Inline error alert with recovery CTA if any operation failed
            uiState.error?.let { err ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.error.copy(alpha = 0.14f))
                        .border(1.dp, colors.error.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.ErrorOutline, null, tint = colors.error, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(err, style = typography.bodySmall, color = colors.error, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClearError, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Outlined.Close, "Dismiss", tint = colors.error, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // ── 2. Large Embedded Playable Video Preview & Compact Details ────
            EmbeddedExportVideoPreviewCard(
                info = info,
                originalMediaUri = uiState.originalMediaUri,
                originalClipTrimStartMs = uiState.originalClipTrimStartMs,
                originalMediaIsImage = uiState.originalMediaIsImage,
                onFullscreen = {
                    haptic(AurisHaptics.TICK)
                    if (info.isPlayableVideo) {
                        showPreviewDialog = true
                    } else {
                        openVideo(info)
                    }
                }
            )

            // ── 3. Primary Actions: [ Save to Device ] & [ Share ] ─────────────
            PrimarySaveAndShareSection(
                isSaving = uiState.isSavingToDevice,
                saveProgress = uiState.saveProgress,
                isSaved = uiState.savedMediaUri != null,
                onSaveToDevice = { triggerSaveToDevice() },
                onShare = { shareVideo(info) }
            )

            // ── 4. Quick Share Platform Shortcuts ──────────────────────────────
            QuickShareSection(
                onTargetClick = { target ->
                    if (target.packages.isEmpty()) {
                        shareVideo(info)
                    } else {
                        shareVideo(info, packages = target.packages, title = "Share to ${target.label}")
                    }
                }
            )

            // ── 5. Secondary Action Row: Save As · Open Video · Copy File · More ──
            SecondaryActionRow(
                onSaveAs = {
                    haptic(AurisHaptics.TICK)
                    saveAsFileName = info.fileName
                    showSaveAsNameSheet = true
                },
                onOpenVideo = { openVideo(info) },
                onCopyFile = {
                    haptic(AurisHaptics.TICK)
                    onCopyFile()
                },
                onMore = {
                    haptic(AurisHaptics.TICK)
                    showMoreActionsSheet = true
                }
            )

            // ── 6. Bottom Navigation: Edit Again & Export Again ────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        haptic(AurisHaptics.TICK)
                        onBackToEditor()
                    },
                    border = BorderStroke(1.dp, colors.border),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_edit_again_button")
                ) {
                    Icon(Icons.Outlined.Edit, null, tint = colors.textPrimary, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Edit Again", style = typography.titleSmall, color = colors.textPrimary)
                }

                OutlinedButton(
                    onClick = {
                        haptic(AurisHaptics.TICK)
                        onExportAgain()
                    },
                    border = BorderStroke(1.dp, colors.border),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_again_button")
                ) {
                    Icon(Icons.Outlined.Replay, null, tint = colors.textPrimary, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Export Again", style = typography.titleSmall, color = colors.textPrimary)
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }

    // ── Save As Custom Filename + Folder Picker Sheet ──────────────────────────
    if (showSaveAsNameSheet) {
        val ext = info.format.lowercase().ifBlank { "mp4" }
        var draftBase by remember(info.fileName) {
            mutableStateOf(info.fileName.substringBeforeLast('.'))
        }
        AurisApplyCancelSheet(
            title = "Save As",
            subtitle = "Set a custom filename and choose destination folder on your device",
            applyLabel = "Choose Folder",
            cancelLabel = "Cancel",
            onDismiss = { showSaveAsNameSheet = false },
            onApply = {
                val cleanBase = draftBase.trim().ifBlank {
                    ExportFileManager.defaultExportFileName(ext).substringBeforeLast('.')
                }.replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
                val targetName = "$cleanBase.$ext"
                showSaveAsNameSheet = false
                if (targetName != info.fileName) {
                    onRenameVideo(cleanBase)
                }
                createDocumentLauncher.launch(targetName)
            }
        ) {
            OutlinedTextField(
                value = draftBase,
                onValueChange = { draftBase = it },
                label = { Text("File name") },
                suffix = { Text(".$ext", style = typography.mono, color = colors.textSecondary) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("export_save_as_filename_input")
            )
        }
    }

    // ── More Actions Bottom Sheet (Clean, No Clutter, No Fake Link/QR Controls) ──
    if (showMoreActionsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showMoreActionsSheet = false },
            containerColor = colors.surfaceElevated,
            contentColor = colors.textPrimary,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "More Options",
                    style = typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    modifier = Modifier.padding(bottom = 4.dp)
                )

                MoreSheetOptionRow(
                    title = "Rename Video",
                    subtitle = info.fileName,
                    icon = Icons.Outlined.DriveFileRenameOutline,
                    tint = colors.accent
                ) {
                    showMoreActionsSheet = false
                    showRenameSheet = true
                }

                MoreSheetOptionRow(
                    title = "Duplicate Export File",
                    subtitle = "Create a timestamped copy in exported videos",
                    icon = Icons.Outlined.FileCopy,
                    tint = colors.teal
                ) {
                    showMoreActionsSheet = false
                    onCopyFile()
                }

                MoreSheetOptionRow(
                    title = "Copy File Path",
                    subtitle = info.filePath,
                    icon = Icons.Outlined.ContentCopy,
                    tint = colors.accentLight
                ) {
                    showMoreActionsSheet = false
                    clipboard.setText(AnnotatedString(info.filePath))
                    onShowMessage("File path copied to clipboard")
                }

                MoreSheetOptionRow(
                    title = "Compress Video",
                    subtitle = "Transcode smaller 480p / 720p / 1080p copy",
                    icon = Icons.Outlined.Compress,
                    tint = Color(0xFF4FC3F7)
                ) {
                    showMoreActionsSheet = false
                    showCompressSheet = true
                }

                MoreSheetOptionRow(
                    title = "Convert Format / Codec",
                    subtitle = "Switch between H.264 and H.265 (HEVC)",
                    icon = Icons.Outlined.Transform,
                    tint = Color(0xFFA78BFA)
                ) {
                    showMoreActionsSheet = false
                    showConvertSheet = true
                }

                MoreSheetOptionRow(
                    title = "Export Details",
                    subtitle = "${info.resolutionLabel} · ${info.fps} FPS · ${ExportFileManager.formatExportDate(info.exportedAtMs)}",
                    icon = Icons.Outlined.Info,
                    tint = colors.textSecondary
                ) {
                    showMoreActionsSheet = false
                    showDetailsSheet = true
                }

                HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(vertical = 4.dp))

                MoreSheetOptionRow(
                    title = "Delete Export",
                    subtitle = "Deletes exported video file only — keeps project safe",
                    icon = Icons.Outlined.DeleteOutline,
                    tint = colors.error,
                    isDanger = true
                ) {
                    showMoreActionsSheet = false
                    showDeleteDialog = true
                }

                Spacer(Modifier.height(8.dp))
            }
        }
    }

    // Fullscreen Video Player Dialog
    if (showPreviewDialog && info.isPlayableVideo) {
        ExportVideoPlayerDialog(
            info = info,
            originalMediaUri = uiState.originalMediaUri,
            originalClipTrimStartMs = uiState.originalClipTrimStartMs,
            originalMediaIsImage = uiState.originalMediaIsImage,
            onDismiss = { showPreviewDialog = false }
        )
    }

    if (showRenameSheet) {
        RenameExportSheet(
            currentFileName = info.fileName,
            onDismiss = { showRenameSheet = false },
            onConfirm = { newBase ->
                showRenameSheet = false
                onRenameVideo(newBase)
            }
        )
    }

    if (showCompressSheet) {
        CompressVideoSheet(
            info = info,
            onDismiss = { showCompressSheet = false },
            onSelectPreset = { preset ->
                showCompressSheet = false
                onCompressVideo(preset)
            }
        )
    }

    if (showConvertSheet) {
        ConvertFormatSheet(
            info = info,
            onDismiss = { showConvertSheet = false },
            onSelectProfile = { profile ->
                showConvertSheet = false
                onConvertFormat(profile)
            }
        )
    }

    if (showDetailsSheet) {
        ExportDetailsSheet(
            info = info,
            savedToDevice = uiState.savedMediaUri != null,
            onDismiss = { showDetailsSheet = false }
        )
    }

    if (showDeleteDialog) {
        DeleteExportConfirmDialog(
            fileName = info.fileName,
            onDismiss = { showDeleteDialog = false },
            onConfirmDelete = {
                showDeleteDialog = false
                onDeleteVideo()
            }
        )
    }
}

@Composable
private fun ExportSuccessTopSection(
    onBackToEditor: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val reducedMotion = AURIScutTheme.reducedMotion

    val drawProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            drawProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 480, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top navigation bar with Back to Editor
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onBackToEditor)
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .testTag("export_back_to_editor_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back to Editor",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Back to Editor",
                    style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary
                )
            }

            // Subtle animated success badge
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.success.copy(alpha = 0.14f))
                    .border(1.dp, colors.success.copy(alpha = 0.40f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Canvas(modifier = Modifier.size(14.dp)) {
                    val p = Path().apply {
                        moveTo(size.width * 0.15f, size.height * 0.52f)
                        lineTo(size.width * 0.42f, size.height * 0.78f)
                        lineTo(size.width * 0.86f, size.height * 0.22f)
                    }
                    val outPath = Path()
                    val measure = PathMeasure()
                    measure.setPath(p, false)
                    measure.getSegment(0f, measure.length * drawProgress.value, outPath, true)
                    drawPath(
                        path = outPath,
                        color = colors.success,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                Text(
                    text = "Rendered",
                    style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.success
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        Text(
            text = "Your video is ready!",
            style = typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.textPrimary
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Export completed successfully.",
            style = typography.bodySmall,
            color = colors.textSecondary
        )
    }
}

/**
 * Large embedded playable ExoPlayer preview with Play/Pause, Mute/Unmute, Fullscreen, Scrub bar,
 * Duration badge, Thumbnail fallback, and compact Video Metadata (Filename, Resolution, FPS, Size, Format, Export Date).
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun EmbeddedExportVideoPreviewCard(
    info: ExportedVideoInfo,
    originalMediaUri: String?,
    originalClipTrimStartMs: Long,
    originalMediaIsImage: Boolean,
    onFullscreen: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = rememberAurisHaptics()

    val hasBeforeSource = !originalMediaUri.isNullOrBlank() && info.isPlayableVideo
    var compareMode by remember(info.filePath) { mutableStateOf(ExportCompareMode.AFTER) }
    var splitFraction by remember(info.filePath) { mutableFloatStateOf(0.5f) }
    var previewBoxSize by remember { mutableStateOf(IntSize(1, 1)) }

    var isPlaying by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var hasStartedPlayback by remember { mutableStateOf(false) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember(info.durationMs) { mutableStateOf(info.durationMs.coerceAtLeast(1L)) }
    var attachedPlayerView by remember { mutableStateOf<PlayerView?>(null) }
    var attachedBeforePlayerView by remember { mutableStateOf<PlayerView?>(null) }
    var liveAspectRatio by remember(info.width, info.height) {
        mutableStateOf(
            if (info.width > 0 && info.height > 0) {
                (info.width.toFloat() / info.height.toFloat()).coerceIn(0.45f, 2.2f)
            } else 9f / 16f
        )
    }

    val exoPlayer = remember(info.filePath, info.isPlayableVideo) {
        if (!info.isPlayableVideo) null
        else {
            runCatching {
                ExoPlayer.Builder(context).build().apply {
                    setMediaItem(ExoMediaItem.fromUri(android.net.Uri.fromFile(File(info.filePath))))
                    repeatMode = Player.REPEAT_MODE_ONE
                    playWhenReady = false
                    prepare()
                }
            }.getOrNull()
        }
    }

    val needsBeforePlayer = hasBeforeSource && !originalMediaIsImage && compareMode != ExportCompareMode.AFTER
    val beforeExoPlayer = remember(originalMediaUri, originalClipTrimStartMs, needsBeforePlayer) {
        if (!needsBeforePlayer || originalMediaUri.isNullOrBlank()) null
        else {
            runCatching {
                val clipConfig = ExoMediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(originalClipTrimStartMs.coerceAtLeast(0L))
                    .build()
                val mediaItem = ExoMediaItem.Builder()
                    .setUri(originalMediaUri)
                    .setClippingConfiguration(clipConfig)
                    .build()
                ExoPlayer.Builder(context).build().apply {
                    setMediaItem(mediaItem)
                    volume = 0f // Muted so only exported track audio plays
                    repeatMode = Player.REPEAT_MODE_ONE
                    playWhenReady = false
                    prepare()
                }
            }.getOrNull()
        }
    }

    DisposableEffect(exoPlayer) {
        if (exoPlayer == null) return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) hasStartedPlayback = true
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                val dur = exoPlayer.duration
                if (dur > 0L) durationMs = dur
            }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val rotated = (videoSize.unappliedRotationDegrees % 180) != 0
                    val w = if (rotated) videoSize.height else videoSize.width
                    val h = if (rotated) videoSize.width else videoSize.height
                    val pixelRatio = if (videoSize.pixelWidthHeightRatio > 0f) videoSize.pixelWidthHeightRatio else 1f
                    liveAspectRatio = ((w.toFloat() * pixelRatio) / h.toFloat()).coerceIn(0.45f, 2.2f)
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            attachedPlayerView?.player = null
            exoPlayer.release()
        }
    }

    DisposableEffect(beforeExoPlayer) {
        if (beforeExoPlayer == null) return@DisposableEffect onDispose {}
        onDispose {
            attachedBeforePlayerView?.player = null
            beforeExoPlayer.release()
        }
    }

    // Keep Before (original) player synced with After (exported) player
    LaunchedEffect(beforeExoPlayer, exoPlayer, isPlaying, compareMode) {
        val before = beforeExoPlayer ?: return@LaunchedEffect
        val after = exoPlayer ?: return@LaunchedEffect
        val targetPos = after.currentPosition.coerceAtLeast(0L)
        val beforeDur = before.duration
        val clampedPos = if (beforeDur > 0L) targetPos.coerceIn(0L, beforeDur) else targetPos
        before.seekTo(clampedPos)
        before.playWhenReady = isPlaying
    }

    LaunchedEffect(exoPlayer, beforeExoPlayer, isPlaying) {
        if (exoPlayer == null) return@LaunchedEffect
        while (isPlaying) {
            val dur = exoPlayer.duration
            if (dur > 0L) durationMs = dur
            val pos = exoPlayer.currentPosition.coerceIn(0L, durationMs)
            positionMs = pos
            val before = beforeExoPlayer
            if (before != null) {
                val bDur = before.duration
                val expected = if (bDur > 0L) pos.coerceIn(0L, bDur) else pos
                if (abs(before.currentPosition - expected) > 180L) {
                    before.seekTo(expected)
                }
            }
            delay(80L)
        }
    }

    val previewHeight = remember(liveAspectRatio) {
        when {
            liveAspectRatio < 0.85f -> 280.dp
            liveAspectRatio < 1.2f -> 250.dp
            else -> 215.dp
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (colors.isLight) colors.surface else colors.surfaceElevated)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(20.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Center Video Preview Container
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(previewHeight)
                .onSizeChanged { previewBoxSize = it }
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF090B10))
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                .clickable {
                    haptic(AurisHaptics.TICK)
                    if (exoPlayer != null) {
                        if (exoPlayer.isPlaying) {
                            exoPlayer.pause()
                            beforeExoPlayer?.pause()
                        } else {
                            exoPlayer.play()
                            beforeExoPlayer?.play()
                        }
                    } else {
                        onFullscreen()
                    }
                }
                .then(
                    if (compareMode == ExportCompareMode.SPLIT) {
                        Modifier.pointerInput(Unit) {
                            detectHorizontalDragGestures { change, dragAmount ->
                                change.consume()
                                val w = previewBoxSize.width.coerceAtLeast(1).toFloat()
                                splitFraction = (splitFraction + dragAmount / w).coerceIn(0.06f, 0.94f)
                            }
                        }
                    } else Modifier
                )
                .testTag("export_video_preview_container"),
            contentAlignment = Alignment.Center
        ) {
            // Base layer: After (Exported Video)
            if (exoPlayer != null) {
                AndroidView(
                    factory = { ctx ->
                        (LayoutInflater.from(ctx).inflate(
                            R.layout.auris_texture_player_view,
                            null,
                            false
                        ) as PlayerView).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            player = exoPlayer
                            attachedPlayerView = this
                        }
                    },
                    update = { view ->
                        view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        if (view.player !== exoPlayer) {
                            view.player = exoPlayer
                        }
                        if (attachedPlayerView !== view) {
                            attachedPlayerView = view
                        }
                    },
                    onRelease = { view ->
                        view.player = null
                        if (attachedPlayerView === view) {
                            attachedPlayerView = null
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Thumbnail Poster overlay before first play (only in normal After mode)
            if (!hasStartedPlayback && compareMode == ExportCompareMode.AFTER && !info.thumbnailPath.isNullOrBlank()) {
                AsyncImage(
                    model = File(info.thumbnailPath),
                    contentDescription = info.fileName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Overlay layer: Before (Original Clip) clipped to left side in Split mode or full in Before mode
            if (hasBeforeSource && compareMode != ExportCompareMode.AFTER) {
                val clipFrac = if (compareMode == ExportCompareMode.BEFORE) 1f else splitFraction
                val beforeClipModifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        clipRect(
                            left = 0f,
                            top = 0f,
                            right = size.width * clipFrac,
                            bottom = size.height
                        ) {
                            this@drawWithContent.drawContent()
                        }
                    }

                if (originalMediaIsImage) {
                    AsyncImage(
                        model = originalMediaUri,
                        contentDescription = "Original before export",
                        contentScale = ContentScale.Fit,
                        modifier = beforeClipModifier.background(Color(0xFF090B10))
                    )
                } else if (beforeExoPlayer != null) {
                    AndroidView(
                        factory = { ctx ->
                            (LayoutInflater.from(ctx).inflate(
                                R.layout.auris_texture_player_view,
                                null,
                                false
                            ) as PlayerView).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                player = beforeExoPlayer
                                attachedBeforePlayerView = this
                            }
                        },
                        update = { view ->
                            view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            if (view.player !== beforeExoPlayer) {
                                view.player = beforeExoPlayer
                            }
                            if (attachedBeforePlayerView !== view) {
                                attachedBeforePlayerView = view
                            }
                        },
                        onRelease = { view ->
                            view.player = null
                            if (attachedBeforePlayerView === view) {
                                attachedBeforePlayerView = null
                            }
                        },
                        modifier = beforeClipModifier
                    )
                }
            }

            // Split Wipe Divider Line + Draggable Handle
            if (hasBeforeSource && compareMode == ExportCompareMode.SPLIT && previewBoxSize.width > 1) {
                val dividerX = (previewBoxSize.width * splitFraction).roundToInt()
                val handleRadiusPx = with(density) { 17.dp.roundToPx() }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(dividerX - with(density) { 1.dp.roundToPx() }, 0) }
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(Color.White.copy(alpha = 0.92f))
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(dividerX - handleRadiusPx, 0) }
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.78f))
                        .border(1.5.dp, Color.White, CircleShape)
                        .testTag("export_before_after_divider_handle"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CompareArrows,
                        contentDescription = "Drag to compare Before and After",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Top-left Before / After status badges
            if (hasBeforeSource && compareMode != ExportCompareMode.AFTER) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompareBadge(
                        text = if (compareMode == ExportCompareMode.BEFORE) "ORIGINAL · BEFORE" else "BEFORE",
                        accentColor = Color(0xFFFFB74D)
                    )
                    if (compareMode == ExportCompareMode.SPLIT) {
                        CompareBadge(
                            text = "AFTER",
                            accentColor = colors.teal
                        )
                    }
                }
            }

            // Center Play/Pause overlay button when paused (hidden right over divider handle in split mode)
            if (!isPlaying && compareMode != ExportCompareMode.SPLIT) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = "Play exported video",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // Top-right Mute & Fullscreen controls
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (exoPlayer != null) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.62f))
                            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                            .clickable {
                                haptic(AurisHaptics.TICK)
                                isMuted = !isMuted
                                exoPlayer.volume = if (isMuted) 0f else 1f
                            }
                            .testTag("export_preview_mute_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                            contentDescription = if (isMuted) "Unmute" else "Mute",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                        .clickable {
                            exoPlayer?.pause()
                            beforeExoPlayer?.pause()
                            onFullscreen()
                        }
                        .testTag("export_preview_fullscreen_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Fullscreen,
                        contentDescription = "Fullscreen preview",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Bottom transport bar inside preview (Play/Pause + Timecode / Duration)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                LinearProgressIndicator(
                    progress = {
                        if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                        else 0f
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape),
                    color = colors.accent,
                    trackColor = Color.White.copy(alpha = 0.28f)
                )
                Text(
                    text = "${ExportFileManager.formatDurationShort(positionMs)} / ${ExportFileManager.formatDurationShort(durationMs)}",
                    style = typography.mono.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )
            }
        }

        // Before / After Comparison Mode Switcher
        if (hasBeforeSource) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExportCompareMode.entries.forEach { mode ->
                    val selected = compareMode == mode
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 36.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) colors.accentContainer else Color.Transparent)
                            .border(
                                width = if (selected) 1.dp else 0.dp,
                                color = if (selected) colors.accent.copy(alpha = 0.45f) else Color.Transparent,
                                shape = RoundedCornerShape(9.dp)
                            )
                            .clickable {
                                haptic(AurisHaptics.TICK)
                                compareMode = mode
                                if (mode != ExportCompareMode.AFTER) {
                                    hasStartedPlayback = true
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("export_compare_${mode.name.lowercase()}"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = when (mode) {
                                ExportCompareMode.AFTER -> Icons.Outlined.AutoAwesome
                                ExportCompareMode.SPLIT -> Icons.Outlined.Compare
                                ExportCompareMode.BEFORE -> Icons.Outlined.History
                            },
                            contentDescription = mode.label,
                            tint = if (selected) colors.accent else colors.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = mode.label,
                            style = typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) colors.accent else colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Compact Video Metadata Section
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = info.fileName,
                    style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${ExportFileManager.formatFileSize(info.sizeBytes)} · ${ExportFileManager.formatExportDate(info.exportedAtMs)}",
                    style = typography.mono.copy(fontSize = 11.sp),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                MetaChip(info.resolutionLabel, colors.accent, colors.accentContainer)
                MetaChip("${info.fps} FPS", colors.teal, colors.teal.copy(alpha = 0.14f))
                MetaChip(info.format, colors.textSecondary, colors.surfaceHighest)
            }
        }
    }
}

@Composable
private fun CompareBadge(text: String, accentColor: Color) {
    Text(
        text = text,
        style = AURIScutTheme.typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
        color = Color.White,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.72f))
            .border(1.dp, accentColor.copy(alpha = 0.75f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    )
}

@Composable
private fun MetaChip(text: String, textColor: Color, bgColor: Color) {
    Text(
        text = text,
        style = AURIScutTheme.typography.mono.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
        color = textColor,
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(bgColor)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    )
}

/**
 * Two prominent Primary Action buttons side-by-side: [ Save to Device ] and [ Share ],
 * plus saved-location confirmation banner when saved to Movies/AURIScut.
 */
@Composable
private fun PrimarySaveAndShareSection(
    isSaving: Boolean,
    saveProgress: Float,
    isSaved: Boolean,
    onSaveToDevice: () -> Unit,
    onShare: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Primary Action: Save to Device
            Button(
                onClick = onSaveToDevice,
                enabled = !isSaving && !isSaved,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isSaved) colors.success.copy(alpha = 0.18f) else colors.accent,
                    contentColor = if (isSaved) colors.success else colors.onAccent,
                    disabledContainerColor = if (isSaved) colors.success.copy(alpha = 0.16f) else colors.surfaceHighest,
                    disabledContentColor = if (isSaved) colors.success else colors.textSecondary
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .testTag("export_save_to_device_button")
            ) {
                Icon(
                    imageVector = if (isSaved) Icons.Outlined.CheckCircle else Icons.Outlined.SaveAlt,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        isSaving -> "Saving ${(saveProgress * 100).roundToInt()}%…"
                        isSaved -> "Saved to Device"
                        else -> "Save to Device"
                    },
                    style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }

            // 2. Primary Action: Share
            Button(
                onClick = onShare,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.surfaceElevated,
                    contentColor = colors.textPrimary
                ),
                border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.55f)),
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .testTag("export_share_video_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Share",
                    style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    maxLines = 1
                )
            }
        }

        if (isSaving) {
            LinearProgressIndicator(
                progress = { saveProgress.coerceIn(0.05f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                color = colors.accent,
                trackColor = colors.surfaceHighest
            )
        }

        if (isSaved) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.success.copy(alpha = 0.12f))
                    .border(1.dp, colors.success.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Folder, null, tint = colors.success, modifier = Modifier.size(16.dp))
                Text(
                    text = "Saved in Gallery · Movies/AURIScut",
                    style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.success
                )
            }
        }
    }
}

/**
 * Clean Secondary Action Row: Save As · Open Video · Copy File · More
 */
@Composable
private fun SecondaryActionRow(
    onSaveAs: () -> Unit,
    onOpenVideo: () -> Unit,
    onCopyFile: () -> Unit,
    onMore: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SecondaryActionPill(
            label = "Save As",
            icon = Icons.Outlined.CreateNewFolder,
            onClick = onSaveAs,
            modifier = Modifier.weight(1f),
            tag = "export_secondary_save_as"
        )
        SecondaryActionPill(
            label = "Open Video",
            icon = Icons.Outlined.PlayCircleOutline,
            onClick = onOpenVideo,
            modifier = Modifier.weight(1f),
            tag = "export_secondary_open_video"
        )
        SecondaryActionPill(
            label = "Copy File",
            icon = Icons.Outlined.FileCopy,
            onClick = onCopyFile,
            modifier = Modifier.weight(1f),
            tag = "export_secondary_copy_file"
        )
        SecondaryActionPill(
            label = "More",
            icon = Icons.Outlined.MoreHoriz,
            onClick = onMore,
            modifier = Modifier.weight(1f),
            tag = "export_secondary_more"
        )
    }
}

@Composable
private fun SecondaryActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .defaultMinSize(minHeight = 58.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (colors.isLight) colors.surface else colors.surfaceElevated)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp)
            .testTag(tag)
    ) {
        Icon(icon, contentDescription = label, tint = colors.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QuickShareSection(
    onTargetClick: (QuickShareTarget) -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    val targets = remember {
        listOf(
            QuickShareTarget("telegram", "Telegram", Icons.AutoMirrored.Outlined.Send, Color(0xFF29B6F6), listOf("org.telegram.messenger", "org.telegram.messenger.web")),
            QuickShareTarget("messenger", "Messenger", Icons.Outlined.ChatBubbleOutline, Color(0xFF00B2FF), listOf("com.facebook.orca")),
            QuickShareTarget("facebook", "Facebook", Icons.Outlined.Public, Color(0xFF4285F4), listOf("com.facebook.katana", "com.facebook.lite")),
            QuickShareTarget("instagram", "Instagram", Icons.Outlined.PhotoCamera, Color(0xFFFF5C8A), listOf("com.instagram.android")),
            QuickShareTarget("tiktok", "TikTok", Icons.Outlined.MusicNote, Color(0xFF2FD4C4), listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")),
            QuickShareTarget("whatsapp", "WhatsApp", Icons.Outlined.Forum, Color(0xFF25D366), listOf("com.whatsapp")),
            QuickShareTarget("nearby", "Quick Share", Icons.Outlined.WifiTethering, Color(0xFF6BA6FF), emptyList()),
            QuickShareTarget("more", "More Apps", Icons.Outlined.MoreHoriz, Color(0xFF9E8CFF), emptyList())
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (colors.isLight) colors.surface else colors.surfaceElevated)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text("Share to Apps", style = typography.labelMedium, color = colors.textSecondary)
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            targets.forEach { target ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onTargetClick(target) }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .testTag("quick_share_${target.id}")
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(target.tint.copy(alpha = 0.15f))
                            .border(1.dp, target.tint.copy(alpha = 0.38f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(target.icon, target.label, tint = target.tint, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(target.label, style = typography.caption.copy(fontSize = 11.sp), color = colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun MoreSheetOptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    isDanger: Boolean = false,
    onClick: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(StudioTokens.CardRadius))
            .background(
                if (isDanger) colors.error.copy(alpha = 0.08f)
                else colors.surface
            )
            .border(
                1.dp,
                if (isDanger) colors.error.copy(alpha = 0.28f) else colors.borderSubtle,
                RoundedCornerShape(StudioTokens.CardRadius)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (isDanger) colors.error else colors.textPrimary
            )
            Text(
                text = subtitle,
                style = typography.caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = if (isDanger) colors.error.copy(alpha = 0.7f) else colors.textTertiary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ExportDeletedEmptyState(
    onBackToEditor: () -> Unit,
    onExportAgain: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        AurisGlassCard(cornerRadius = 26.dp, contentPadding = PaddingValues(26.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceHighest)
                        .border(1.dp, colors.border, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.DeleteSweep, null, tint = colors.textSecondary, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text("Exported Video Deleted", style = typography.headlineSmall, color = colors.textPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Your project and original media clips are still intact.",
                    style = typography.bodySmall,
                    color = colors.textSecondary
                )
                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onBackToEditor,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Edit Again", color = colors.textPrimary)
                    }
                    AurisGradientButton(
                        text = "Export Again",
                        leadingIcon = Icons.Outlined.Replay,
                        onClick = onExportAgain,
                        modifier = Modifier.weight(1f).testTag("export_deleted_again_button"),
                        height = 48.dp
                    )
                }
            }
        }
    }
}
