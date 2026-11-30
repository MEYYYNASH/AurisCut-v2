package com.auriscut.app.ui.screens.export

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.auriscut.app.engine.ExportFileManager
import com.auriscut.app.engine.ExportedVideoInfo
import com.auriscut.app.ui.components.*
import com.auriscut.app.ui.theme.AURIScutTheme
import java.io.File
import kotlin.math.roundToInt

private data class QuickShareTarget(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val tint: Color,
    val packages: List<String>
)

@Composable
fun ExportCompleteScreen(
    uiState: ExportUiState,
    onSaveToDevice: () -> Unit,
    onSaveToCustomUri: (android.net.Uri) -> Unit,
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

    // SAF "Choose Save Location" launcher (zero permissions, works on all API levels)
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
        ExportDeletedEmptyState(onExportAgain = onExportAgain)
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Export Success Header
        ExportSuccessHeader()

        // Active Compression / Conversion Progress Banner
        if (uiState.isTransforming) {
            AurisGlassCard(
                cornerRadius = 20.dp,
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
                        color = colors.teal
                    )
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { uiState.transformProgress.coerceIn(0.02f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                    color = colors.teal,
                    trackColor = colors.surfaceHighest
                )
            }
        }

        // Inline error alert if any operation failed
        uiState.error?.let { err ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.error.copy(alpha = 0.14f))
                    .border(1.dp, colors.error.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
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

        // 2. Exported Video Card
        ExportedVideoCard(
            info = info,
            onPreview = {
                haptic(AurisHaptics.CLICK)
                if (info.isPlayableVideo) {
                    showPreviewDialog = true
                } else {
                    onShowMessage("Add a video clip to timeline for playable preview")
                }
            }
        )

        // 3. Primary Action: Save to Device (or Saved to Device + Open Video)
        SaveToDeviceActionBlock(
            isSaving = uiState.isSavingToDevice,
            saveProgress = uiState.saveProgress,
            isSaved = uiState.savedMediaUri != null,
            onSave = { triggerSaveToDevice() },
            onOpenVideo = { openVideo(info) },
            onChooseLocation = {
                haptic(AurisHaptics.TICK)
                createDocumentLauncher.launch(info.fileName)
            }
        )

        // 4. Secondary Action: Share Video (Native Share Sheet)
        AurisGlassButton(
            text = "Share Video",
            leadingIcon = Icons.Outlined.Share,
            onClick = { shareVideo(info) },
            modifier = Modifier.fillMaxWidth().testTag("export_share_video_button"),
            height = 50.dp
        )

        // 5. Quick Share Row
        QuickShareSection(
            onTargetClick = { target ->
                if (target.packages.isEmpty()) {
                    shareVideo(info)
                } else {
                    shareVideo(info, packages = target.packages, title = "Share to ${target.label}")
                }
            }
        )

        // 6. More Features Compact Tool Cards
        MoreFeaturesGrid(
            onOpenVideo = { openVideo(info) },
            onCopyPath = {
                haptic(AurisHaptics.TICK)
                clipboard.setText(AnnotatedString(info.filePath))
                onShowMessage("File path copied to clipboard")
            },
            onRename = {
                haptic(AurisHaptics.TICK)
                showRenameSheet = true
            },
            onCompress = {
                haptic(AurisHaptics.TICK)
                showCompressSheet = true
            },
            onConvert = {
                haptic(AurisHaptics.TICK)
                showConvertSheet = true
            },
            onDetails = {
                haptic(AurisHaptics.TICK)
                showDetailsSheet = true
            },
            onDelete = {
                haptic(AurisHaptics.TICK)
                showDeleteDialog = true
            }
        )

        // 7. Export Again
        OutlinedButton(
            onClick = {
                haptic(AurisHaptics.TICK)
                onExportAgain()
            },
            border = BorderStroke(1.dp, colors.border),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("export_again_button")
        ) {
            Icon(Icons.Outlined.Replay, null, tint = colors.textPrimary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Export Again", style = typography.titleSmall, color = colors.textPrimary)
        }

        Spacer(Modifier.height(14.dp))
    }

    // Interactive Dialogs & Sheets
    if (showPreviewDialog && info.isPlayableVideo) {
        ExportVideoPlayerDialog(
            info = info,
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
private fun ExportSuccessHeader() {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val reducedMotion = AURIScutTheme.reducedMotion

    val drawProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            drawProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            colors.teal.copy(alpha = 0.24f),
                            colors.accent.copy(alpha = 0.10f)
                        )
                    )
                )
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(listOf(colors.accent, colors.teal)),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(30.dp)) {
                val p = Path().apply {
                    moveTo(size.width * 0.16f, size.height * 0.52f)
                    lineTo(size.width * 0.42f, size.height * 0.78f)
                    lineTo(size.width * 0.86f, size.height * 0.24f)
                }
                val outPath = Path()
                val measure = PathMeasure()
                measure.setPath(p, false)
                measure.getSegment(0f, measure.length * drawProgress.value, outPath, true)
                drawPath(
                    path = outPath,
                    brush = Brush.linearGradient(listOf(colors.accentLight, colors.teal)),
                    style = Stroke(width = 3.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Export Complete",
            style = typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.textPrimary
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Your video is ready!",
            style = typography.bodyMedium,
            color = colors.textSecondary
        )
    }
}

@Composable
private fun ExportedVideoCard(
    info: ExportedVideoInfo,
    onPreview: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    AurisGlassCard(
        cornerRadius = 22.dp,
        borderColor = colors.accent.copy(alpha = 0.35f),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Thumbnail with Play overlay & duration pill
            Box(
                modifier = Modifier
                    .size(width = 104.dp, height = 128.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF141226), Color(0xFF0B1C24))
                        )
                    )
                    .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                    .clickable(onClick = onPreview)
                    .testTag("export_video_thumbnail"),
                contentAlignment = Alignment.Center
            ) {
                if (!info.thumbnailPath.isNullOrBlank()) {
                    AsyncImage(
                        model = File(info.thumbnailPath),
                        contentDescription = info.fileName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f))
                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = "Play exported video",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Text(
                    text = ExportFileManager.formatDurationShort(info.durationMs),
                    style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }

            // Video info + Preview CTA
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = info.fileName,
                    style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Metadata badges row 1
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MetaChip(info.resolutionLabel, colors.accentLight, colors.accentContainer)
                    MetaChip("${info.fps} FPS", colors.teal, colors.teal.copy(alpha = 0.14f))
                    MetaChip(info.format, colors.textSecondary, colors.surfaceHighest)
                }

                Text(
                    text = "${ExportFileManager.formatFileSize(info.sizeBytes)} · ${ExportFileManager.formatDurationShort(info.durationMs)}",
                    style = typography.mono.copy(fontSize = 11.sp),
                    color = colors.textSecondary
                )

                Spacer(Modifier.height(2.dp))

                OutlinedButton(
                    onClick = onPreview,
                    border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colors.accentContainer.copy(alpha = 0.55f),
                        contentColor = colors.accentLight
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("export_preview_button")
                ) {
                    Icon(Icons.Outlined.PlayCircle, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Preview", style = typography.labelLarge)
                }
            }
        }
    }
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

@Composable
private fun SaveToDeviceActionBlock(
    isSaving: Boolean,
    saveProgress: Float,
    isSaved: Boolean,
    onSave: () -> Unit,
    onOpenVideo: () -> Unit,
    onChooseLocation: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isSaved) {
            // Already saved — prevent duplicates & offer Open Video directly
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.success.copy(alpha = 0.14f))
                    .border(1.dp, colors.success.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.CheckCircle, null, tint = colors.success, modifier = Modifier.size(20.dp))
                    Column {
                        Text("Saved to Device", style = typography.titleSmall, color = colors.success)
                        Text("Movies/AURIScut", style = typography.caption, color = colors.textSecondary)
                    }
                }
                TextButton(onClick = onChooseLocation) {
                    Text("Save Copy…", style = typography.labelMedium, color = colors.textSecondary)
                }
            }

            AurisGradientButton(
                text = "Open Video",
                leadingIcon = Icons.Outlined.SmartDisplay,
                onClick = onOpenVideo,
                modifier = Modifier.fillMaxWidth().testTag("export_saved_open_video_button"),
                height = 54.dp
            )
        } else {
            AurisGradientButton(
                text = if (isSaving) "Saving… ${(saveProgress * 100).roundToInt()}%" else "Save to Device",
                leadingIcon = if (isSaving) null else Icons.Outlined.SaveAlt,
                enabled = !isSaving,
                onClick = onSave,
                modifier = Modifier.fillMaxWidth().testTag("export_save_to_device_button"),
                height = 54.dp
            )
            if (isSaving) {
                LinearProgressIndicator(
                    progress = { saveProgress.coerceIn(0.05f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                    color = colors.teal,
                    trackColor = colors.surfaceHighest
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onChooseLocation,
                    enabled = !isSaving,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(32.dp).testTag("export_choose_location_button")
                ) {
                    Icon(Icons.Outlined.FolderOpen, null, tint = colors.textSecondary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Choose Save Location", style = typography.labelMedium, color = colors.textSecondary)
                }
            }
        }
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
            QuickShareTarget("facebook", "Facebook", Icons.Outlined.Public, Color(0xFF4285F4), listOf("com.facebook.katana", "com.facebook.lite")),
            QuickShareTarget("tiktok", "TikTok", Icons.Outlined.MusicNote, Color(0xFF2FD4C4), listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")),
            QuickShareTarget("instagram", "Instagram", Icons.Outlined.PhotoCamera, Color(0xFFFF5C8A), listOf("com.instagram.android")),
            QuickShareTarget("more", "More", Icons.Outlined.MoreHoriz, Color(0xFF9E8CFF), emptyList())
        )
    }

    AurisGlassCard(cornerRadius = 20.dp, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        Text("Quick Share", style = typography.labelLarge, color = colors.textSecondary)
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            targets.forEach { target ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onTargetClick(target) }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .testTag("quick_share_${target.id}")
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(target.tint.copy(alpha = 0.16f))
                            .border(1.dp, target.tint.copy(alpha = 0.4f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(target.icon, target.label, tint = target.tint, modifier = Modifier.size(21.dp))
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(target.label, style = typography.caption, color = colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun MoreFeaturesGrid(
    onOpenVideo: () -> Unit,
    onCopyPath: () -> Unit,
    onRename: () -> Unit,
    onCompress: () -> Unit,
    onConvert: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "More Features",
            style = typography.labelLarge,
            color = colors.textSecondary,
            modifier = Modifier.padding(start = 4.dp)
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CompactToolCard("Open Video", "Play in Gallery", Icons.Outlined.PlayCircleOutline, colors.teal, onOpenVideo, Modifier.weight(1f), "export_tool_open")
            CompactToolCard("Copy File Path", "Copy location", Icons.Outlined.ContentCopy, colors.accentLight, onCopyPath, Modifier.weight(1f), "export_tool_copy_path")
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CompactToolCard("Rename Video", "Edit filename", Icons.Outlined.DriveFileRenameOutline, colors.accent, onRename, Modifier.weight(1f), "export_tool_rename")
            CompactToolCard("Compress Video", "Reduce size", Icons.Outlined.Compress, Color(0xFF4FC3F7), onCompress, Modifier.weight(1f), "export_tool_compress")
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CompactToolCard("Convert Format", "MP4 H.264 / HEVC", Icons.Outlined.Transform, Color(0xFFA78BFA), onConvert, Modifier.weight(1f), "export_tool_convert")
            CompactToolCard("Export Details", "Codec & audio", Icons.Outlined.Info, colors.textSecondary, onDetails, Modifier.weight(1f), "export_tool_details")
        }

        // Full-width subtle destructive card for Delete Video
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.error.copy(alpha = 0.08f))
                .border(1.dp, colors.error.copy(alpha = 0.30f), RoundedCornerShape(16.dp))
                .clickable(onClick = onDelete)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("export_tool_delete"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.DeleteOutline, null, tint = colors.error, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Delete Video", style = typography.titleSmall, color = colors.error)
                Text("Deletes exported file only — keeps project safe", style = typography.caption, color = colors.textTertiary)
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = colors.error.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun CompactToolCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (colors.isLight) colors.surface else colors.surfaceElevated)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = typography.labelLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = typography.caption, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ExportDeletedEmptyState(onExportAgain: () -> Unit) {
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
                AurisGradientButton(
                    text = "Export Again",
                    leadingIcon = Icons.Outlined.Replay,
                    onClick = onExportAgain,
                    modifier = Modifier.fillMaxWidth().testTag("export_deleted_again_button"),
                    height = 50.dp
                )
            }
        }
    }
}
