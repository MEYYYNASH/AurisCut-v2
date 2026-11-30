package com.auriscut.app.ui.screens.export

import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.auriscut.app.data.model.VideoCodec
import com.auriscut.app.engine.ExportFileManager
import com.auriscut.app.engine.ExportedVideoInfo
import com.auriscut.app.ui.components.AurisApplyCancelSheet
import com.auriscut.app.ui.components.AurisHaptics
import com.auriscut.app.ui.components.rememberAurisHaptics
import com.auriscut.app.ui.theme.AURIScutTheme
import kotlinx.coroutines.delay
import java.io.File

enum class CompressPreset(
    val title: String,
    val subtitle: String,
    val targetHeight: Int,
    val sizeFactor: Float
) {
    SMALL("Small · 480p", "Best for fast messaging & small storage", 480, 0.35f),
    BALANCED("Balanced · 720p", "Sharp HD playback at lower file size", 720, 0.58f),
    HIGH("High · 1080p", "Re-encoded Full HD H.264", 1080, 0.82f)
}

enum class SupportedConvertProfile(
    val title: String,
    val subtitle: String,
    val codec: VideoCodec,
    val isDefault: Boolean
) {
    MP4_H264(
        title = "MP4 · H.264 (Default)",
        subtitle = "Universal playback across Android, iOS, web & social apps",
        codec = VideoCodec.H264,
        isDefault = true
    ),
    MP4_H265(
        title = "MP4 · H.265 (HEVC)",
        subtitle = "High efficiency encoding with smaller file footprint",
        codec = VideoCodec.H265,
        isDefault = false
    )
}

/**
 * Interactive built-in video preview modal with Play/Pause, Seek timeline, Fullscreen toggle, and leak-free ExoPlayer disposal.
 */
@Composable
fun ExportVideoPlayerDialog(
    info: ExportedVideoInfo,
    onDismiss: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val context = LocalContext.current
    val haptic = rememberAurisHaptics()

    var isFullscreen by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(info.durationMs.coerceAtLeast(1L)) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableStateOf(0f) }
    var attachedView by remember { mutableStateOf<TextureView?>(null) }

    val exoPlayer = remember(info.filePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(ExoMediaItem.fromUri(android.net.Uri.fromFile(File(info.filePath))))
            repeatMode = Player.REPEAT_MODE_OFF
            playWhenReady = true
            prepare()
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                val dur = exoPlayer.duration
                if (dur > 0L) durationMs = dur
                if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            attachedView?.let { exoPlayer.clearVideoTextureView(it) }
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            if (!isScrubbing) {
                val dur = exoPlayer.duration
                if (dur > 0L) durationMs = dur
                positionMs = exoPlayer.currentPosition.coerceIn(0L, durationMs)
            }
            delay(100L)
        }
    }

    val aspectRatio = remember(info.width, info.height) {
        if (info.width > 0 && info.height > 0) {
            (info.width.toFloat() / info.height.toFloat()).coerceIn(0.45f, 2.2f)
        } else 9f / 16f
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF205050A))
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(if (isFullscreen) 0.dp else 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(if (isFullscreen) 0.dp else 24.dp))
                    .background(Color(0xFF0A0912))
                    .border(
                        width = if (isFullscreen) 0.dp else 1.dp,
                        color = colors.border,
                        shape = RoundedCornerShape(if (isFullscreen) 0.dp else 24.dp)
                    )
            ) {
                // Top Player Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = info.fileName,
                            style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${info.resolutionLabel} · ${info.fps} FPS · ${info.format}",
                            style = typography.mono.copy(fontSize = 10.sp),
                            color = Color.White.copy(alpha = 0.62f)
                        )
                    }
                    IconButton(
                        onClick = {
                            haptic(AurisHaptics.TICK)
                            isFullscreen = !isFullscreen
                        },
                        modifier = Modifier.testTag("export_preview_fullscreen_button")
                    ) {
                        Icon(
                            if (isFullscreen) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                            contentDescription = if (isFullscreen) "Exit Fullscreen" else "Fullscreen",
                            tint = Color.White
                        )
                    }
                    IconButton(
                        onClick = {
                            haptic(AurisHaptics.TICK)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("export_preview_close_button")
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close Preview", tint = Color.White)
                    }
                }

                // Video Stage
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                exoPlayer.setVideoTextureView(this)
                                attachedView = this
                            }
                        },
                        update = { tv ->
                            if (attachedView !== tv) {
                                exoPlayer.setVideoTextureView(tv)
                                attachedView = tv
                            }
                        },
                        modifier = Modifier
                            .aspectRatio(aspectRatio, matchHeightConstraintsFirst = true)
                            .clickable {
                                haptic(AurisHaptics.TICK)
                                if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                } else {
                                    if (exoPlayer.playbackState == Player.STATE_ENDED) exoPlayer.seekTo(0L)
                                    exoPlayer.play()
                                }
                            }
                    )
                }

                // Controls Bar (Play/Pause + Seekbar)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0E0D18))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val displayedPos = if (isScrubbing) (scrubValue * durationMs).toLong() else positionMs
                    Slider(
                        value = if (isScrubbing) scrubValue else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { frac ->
                            isScrubbing = true
                            scrubValue = frac
                        },
                        onValueChangeFinished = {
                            val target = (scrubValue * durationMs).toLong().coerceIn(0L, durationMs)
                            exoPlayer.seekTo(target)
                            positionMs = target
                            isScrubbing = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFF2FD4C4),
                            activeTrackColor = Color(0xFF7C5CFF),
                            inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("export_preview_seek_slider")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = ExportFileManager.formatDurationShort(displayedPos),
                            style = typography.mono.copy(fontSize = 11.sp),
                            color = Color.White.copy(alpha = 0.78f)
                        )

                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(colors.accent, colors.teal)))
                                .clickable {
                                    haptic(AurisHaptics.CLICK)
                                    if (exoPlayer.isPlaying) {
                                        exoPlayer.pause()
                                    } else {
                                        if (exoPlayer.playbackState == Player.STATE_ENDED) exoPlayer.seekTo(0L)
                                        exoPlayer.play()
                                    }
                                }
                                .testTag("export_preview_play_pause_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        Text(
                            text = ExportFileManager.formatDurationShort(durationMs),
                            style = typography.mono.copy(fontSize = 11.sp),
                            color = Color.White.copy(alpha = 0.58f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RenameExportSheet(
    currentFileName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val ext = currentFileName.substringAfterLast('.', "mp4")
    val initialBase = currentFileName.removeSuffix(".$ext")
    var input by remember(currentFileName) { mutableStateOf(initialBase) }
    val invalidChars = charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')
    val validationError = when {
        input.trim().isEmpty() -> "Filename cannot be empty"
        input.any { it in invalidChars } -> "Avoid characters: / \\ : * ? \" < > |"
        else -> null
    }

    AurisApplyCancelSheet(
        title = "Rename Video",
        subtitle = "Extension .$ext will be preserved automatically",
        applyLabel = "Rename",
        applyEnabled = validationError == null,
        onDismiss = onDismiss,
        onApply = { onConfirm(input.trim()) }
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            singleLine = true,
            label = { Text("Video Filename") },
            suffix = { Text(".$ext", color = AURIScutTheme.colors.textTertiary) },
            isError = validationError != null,
            supportingText = validationError?.let { msg -> { Text(msg) } },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("export_rename_input")
        )
    }
}

@Composable
fun CompressVideoSheet(
    info: ExportedVideoInfo,
    onDismiss: () -> Unit,
    onSelectPreset: (CompressPreset) -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    var selected by remember { mutableStateOf(CompressPreset.BALANCED) }

    AurisApplyCancelSheet(
        title = "Compress Video",
        subtitle = "Current size: ${ExportFileManager.formatFileSize(info.sizeBytes)} · Real Media3 transcoding",
        applyLabel = "Compress",
        applyEnabled = info.isPlayableVideo,
        onDismiss = onDismiss,
        onApply = { onSelectPreset(selected) }
    ) {
        if (!info.isPlayableVideo) {
            Text(
                "Add at least one video clip to the timeline before compressing an exported MP4.",
                style = typography.bodySmall,
                color = colors.textSecondary
            )
        } else {
            CompressPreset.entries.forEach { preset ->
                val isSelected = selected == preset
                val estBytes = (info.sizeBytes * preset.sizeFactor).toLong().coerceAtLeast(1024L)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) colors.accentContainer else colors.surface)
                        .border(
                            1.dp,
                            if (isSelected) colors.accent else colors.borderSubtle,
                            RoundedCornerShape(16.dp)
                        )
                        .clickable { selected = preset }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(preset.title, style = typography.titleSmall, color = colors.textPrimary)
                        Text(preset.subtitle, style = typography.caption, color = colors.textSecondary)
                    }
                    Text(
                        text = "~${ExportFileManager.formatFileSize(estBytes)}",
                        style = typography.mono,
                        color = if (isSelected) colors.accentLight else colors.teal
                    )
                }
            }
        }
    }
}

@Composable
fun ConvertFormatSheet(
    info: ExportedVideoInfo,
    onDismiss: () -> Unit,
    onSelectProfile: (SupportedConvertProfile) -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    var selected by remember { mutableStateOf(SupportedConvertProfile.MP4_H264) }

    AurisApplyCancelSheet(
        title = "Convert Format",
        subtitle = "Supported on-device Media3 Transformer containers & codecs",
        applyLabel = "Convert",
        applyEnabled = info.isPlayableVideo,
        onDismiss = onDismiss,
        onApply = { onSelectProfile(selected) }
    ) {
        if (!info.isPlayableVideo) {
            Text(
                "Format conversion requires a playable video export.",
                style = typography.bodySmall,
                color = colors.textSecondary
            )
        } else {
            SupportedConvertProfile.entries.forEach { profile ->
                val isSelected = selected == profile
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) colors.accentContainer else colors.surface)
                        .border(
                            1.dp,
                            if (isSelected) colors.accent else colors.borderSubtle,
                            RoundedCornerShape(16.dp)
                        )
                        .clickable { selected = profile }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(profile.title, style = typography.titleSmall, color = colors.textPrimary)
                        Text(profile.subtitle, style = typography.caption, color = colors.textSecondary)
                    }
                    if (isSelected) {
                        Icon(Icons.Outlined.CheckCircle, null, tint = colors.teal, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun ExportDetailsSheet(
    info: ExportedVideoInfo,
    savedToDevice: Boolean,
    onDismiss: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    AurisApplyCancelSheet(
        title = "Export Details",
        subtitle = info.fileName,
        applyLabel = "Done",
        cancelLabel = "Close",
        onDismiss = onDismiss,
        onApply = onDismiss
    ) {
        val rows = buildList {
            add("Resolution" to "${info.width} × ${info.height} (${info.resolutionLabel})")
            add("Frame Rate" to "${info.fps} FPS")
            add("Bitrate" to ExportFileManager.formatBitrate(info.bitrateBps))
            add("Video Codec" to info.videoCodec)
            add("Format" to info.format)
            add("Duration" to ExportFileManager.formatDurationShort(info.durationMs))
            add("File Size" to ExportFileManager.formatFileSize(info.sizeBytes))
            val audioSummary = buildString {
                if (info.audioCodec != null) {
                    append(info.audioCodec)
                    info.audioSampleRateHz?.let { append(" · ${it / 1000.0} kHz") }
                    info.audioChannelCount?.let {
                        append(if (it == 1) " · Mono" else if (it == 2) " · Stereo" else " · ${it}ch")
                    }
                } else {
                    append("No audio track")
                }
            }
            add("Audio" to audioSummary)
            add("Device Gallery" to if (savedToDevice) "Saved in Movies/AURIScut" else "App storage only")
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rows.forEachIndexed { idx, (label, value) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(label, style = typography.bodySmall, color = colors.textTertiary)
                    Text(
                        value,
                        style = typography.mono.copy(fontSize = 11.sp),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (idx < rows.lastIndex) {
                    HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)
                }
            }
        }
    }
}

@Composable
fun DeleteExportConfirmDialog(
    fileName: String,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        shape = RoundedCornerShape(24.dp),
        icon = {
            Icon(Icons.Outlined.DeleteOutline, null, tint = colors.error, modifier = Modifier.size(26.dp))
        },
        title = {
            Text("Delete exported video?", style = typography.titleLarge)
        },
        text = {
            Text(
                "This deletes \"$fileName\" from exported files. Your AURIScut project and original imported clips will not be affected.",
                style = typography.bodySmall
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("export_confirm_delete_button")
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, colors.border),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Cancel", color = colors.textPrimary)
            }
        }
    )
}
