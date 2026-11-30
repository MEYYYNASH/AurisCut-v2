package com.auriscut.app.ui.screens.editor.preview

import android.view.ViewGroup
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.auriscut.app.data.model.*
import com.auriscut.app.engine.KeyframeEngine
import com.auriscut.app.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun VideoPreviewView(
    project: Project?,
    playheadMs: Long,
    isPlaying: Boolean,
    isMuted: Boolean,
    showSafeZones: Boolean,
    isFullscreen: Boolean,
    isComparing: Boolean,
    onPlayPause: () -> Unit,
    onPlaybackTick: (Long) -> Unit,
    onPlaybackEnded: () -> Unit,
    onStepBack: () -> Unit,
    onStepForward: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleSafeZones: () -> Unit,
    onCompareStart: () -> Unit,
    onCompareEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val context = LocalContext.current

    val activeVideoClip = remember(project, playheadMs) {
        project?.tracks
            ?.filter { !it.isHidden && (it.type == TrackType.VIDEO || it.type == TrackType.OVERLAY) }
            ?.flatMap { it.clips }
            ?.firstOrNull { playheadMs in it.startTimeMs..(it.startTimeMs + it.durationMs) }
    }

    val activeTextClips = remember(project, playheadMs) {
        project?.tracks
            ?.filter { !it.isHidden && (it.type == TrackType.TEXT || it.type == TrackType.SUBTITLE) }
            ?.flatMap { it.clips }
            ?.filter { playheadMs in it.startTimeMs..(it.startTimeMs + it.durationMs) }
            ?: emptyList()
    }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = false
            repeatMode = Player.REPEAT_MODE_OFF
        }
    }

    LaunchedEffect(activeVideoClip?.id, activeVideoClip?.mediaUri) {
        val clip = activeVideoClip
        if (clip != null && clip.type == ClipType.VIDEO && clip.mediaUri.isNotBlank()) {
            val currentUri = exoPlayer.currentMediaItem?.localConfiguration?.uri?.toString()
            if (currentUri != clip.mediaUri) {
                exoPlayer.setMediaItem(ExoMediaItem.fromUri(clip.mediaUri))
                exoPlayer.prepare()
            }
            val clipLocalMs = ((playheadMs - clip.startTimeMs).coerceAtLeast(0L) * clip.speed).toLong() + clip.trimStartMs
            if (kotlin.math.abs(exoPlayer.currentPosition - clipLocalMs) > 180L) {
                exoPlayer.seekTo(clipLocalMs)
            }
        } else {
            exoPlayer.pause()
        }
    }

    LaunchedEffect(playheadMs, isPlaying) {
        val clip = activeVideoClip
        if (!isPlaying && clip != null && clip.type == ClipType.VIDEO && clip.mediaUri.isNotBlank()) {
            val targetMs = ((playheadMs - clip.startTimeMs).coerceAtLeast(0L) * clip.speed).toLong() + clip.trimStartMs
            if (kotlin.math.abs(exoPlayer.currentPosition - targetMs) > 90L) {
                exoPlayer.seekTo(targetMs)
            }
        }
    }

    LaunchedEffect(isMuted, activeVideoClip?.volume, activeVideoClip?.isMuted, activeVideoClip?.speed) {
        val clip = activeVideoClip
        val effectiveVol = if (isMuted || clip == null || clip.isMuted) 0f else clip.volume.coerceIn(0f, 1f)
        exoPlayer.volume = effectiveVol
        if (clip != null) {
            exoPlayer.setPlaybackSpeed(clip.speed.coerceIn(0.25f, 4f))
        }
    }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            if (activeVideoClip?.type == ClipType.VIDEO) {
                exoPlayer.play()
            }
            val totalDuration = (project?.duration ?: 0L).coerceAtLeast(3000L)
            var currentPos = playheadMs
            var lastTime = System.currentTimeMillis()
            while (isPlaying) {
                delay(33L)
                val now = System.currentTimeMillis()
                val delta = (now - lastTime).coerceIn(16L, 120L)
                lastTime = now
                currentPos += delta
                if (currentPos >= totalDuration) {
                    onPlaybackTick(totalDuration)
                    onPlaybackEnded()
                    break
                } else {
                    onPlaybackTick(currentPos)
                }
            }
        } else {
            exoPlayer.pause()
        }
    }

    DisposableEffect(Unit) {
        onDispose { exoPlayer.release() }
    }

    val aspect = project?.aspectRatio ?: AspectRatio.VERTICAL_9_16
    val ratioFloat = (aspect.w.toFloat() / aspect.h.toFloat()).coerceIn(0.4f, 2.5f)
    val evaluated = remember(activeVideoClip, playheadMs, isComparing) {
        if (activeVideoClip != null && !isComparing) {
            KeyframeEngine.evaluateClip(activeVideoClip, playheadMs)
        } else null
    }

    Box(
        modifier = modifier
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        // Aspect-ratio constrained preview viewport
        Box(
            modifier = Modifier
                .padding(vertical = 10.dp, horizontal = 12.dp)
                .aspectRatio(ratioFloat, matchHeightConstraintsFirst = true)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF060609))
                .border(0.5.dp, colors.borderSubtle, RoundedCornerShape(6.dp))
                .clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            if (activeVideoClip != null) {
                val transformMod = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (evaluated != null && !isComparing) {
                            translationX = evaluated.positionX * 180f
                            translationY = evaluated.positionY * 180f
                            scaleX = evaluated.scaleX * if (activeVideoClip.transform.flipHorizontal) -1f else 1f
                            scaleY = evaluated.scaleY * if (activeVideoClip.transform.flipVertical) -1f else 1f
                            rotationZ = evaluated.rotation
                            alpha = evaluated.opacity
                        }
                    }

                if (activeVideoClip.type == ClipType.IMAGE) {
                    val grade = activeVideoClip.colorGrade
                    val colorFilter = if (!isComparing && !grade.isDefault()) {
                        val cm = ColorMatrix().apply {
                            setToSaturation((1f + grade.saturation).coerceIn(0f, 2f))
                        }
                        ColorFilter.colorMatrix(cm)
                    } else null

                    AsyncImage(
                        model = activeVideoClip.mediaUri,
                        contentDescription = activeVideoClip.label,
                        contentScale = ContentScale.Crop,
                        colorFilter = colorFilter,
                        modifier = transformMod
                    )
                } else {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                player = exoPlayer
                                useController = false
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                        },
                        modifier = transformMod
                    )
                }

                // Live visual tint approximation for color adjustments when not comparing
                if (!isComparing && !activeVideoClip.colorGrade.isDefault()) {
                    val g = activeVideoClip.colorGrade
                    if (g.brightness > 0.02f) {
                        Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = (g.brightness * 0.35f).coerceIn(0f, 0.4f))))
                    } else if (g.brightness < -0.02f) {
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (-g.brightness * 0.45f).coerceIn(0f, 0.5f))))
                    }
                    if (g.temperature > 0.04f) {
                        Box(Modifier.fillMaxSize().background(Color(0xFFFF9800).copy(alpha = (g.temperature * 0.16f).coerceIn(0f, 0.25f))))
                    } else if (g.temperature < -0.04f) {
                        Box(Modifier.fillMaxSize().background(Color(0xFF2196F3).copy(alpha = (-g.temperature * 0.16f).coerceIn(0f, 0.25f))))
                    }
                    if (g.vignette > 0.05f) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = (g.vignette * 0.7f).coerceIn(0f, 0.8f)))
                                    )
                                )
                        )
                    }
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Outlined.Movie,
                        contentDescription = null,
                        tint = colors.textTertiary,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Import media to begin",
                        style = typography.bodySmall,
                        color = colors.textTertiary
                    )
                }
            }

            // Text & Subtitle overlays rendered live
            activeTextClips.forEach { textClip ->
                val td = textClip.textData ?: return@forEach
                val evalText = KeyframeEngine.evaluateClip(textClip, playheadMs)
                Box(
                    modifier = Modifier
                        .align(if (textClip.label.startsWith("Sub") || td.fontSize <= 20f) Alignment.BottomCenter else Alignment.Center)
                        .padding(horizontal = 16.dp, vertical = 20.dp)
                        .graphicsLayer {
                            translationX = evalText.positionX * 150f
                            translationY = evalText.positionY * 150f
                            scaleX = evalText.scaleX
                            scaleY = evalText.scaleY
                            rotationZ = evalText.rotation
                            alpha = evalText.opacity
                        }
                        .background(
                            Color(td.backgroundColor),
                            RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = td.text,
                        color = Color(td.color),
                        fontSize = (td.fontSize * 0.6f).sp,
                        fontWeight = if (td.fontWeight >= 700) FontWeight.Bold else FontWeight.Medium,
                        textAlign = when (td.alignment) {
                            TextAlignment.LEFT -> TextAlign.Start
                            TextAlignment.CENTER -> TextAlign.Center
                            TextAlignment.RIGHT -> TextAlign.End
                        }
                    )
                }
            }

            // Safe zone guides (90% action safe, 80% title safe)
            if (showSafeZones) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    drawRect(
                        color = Color(0x8800D4AA),
                        topLeft = Offset(size.width * 0.05f, size.height * 0.05f),
                        size = Size(size.width * 0.90f, size.height * 0.90f),
                        style = Stroke(width = 1.5f, pathEffect = dash)
                    )
                    drawRect(
                        color = Color(0x88FFB930),
                        topLeft = Offset(size.width * 0.10f, size.height * 0.10f),
                        size = Size(size.width * 0.80f, size.height * 0.80f),
                        style = Stroke(width = 1.5f, pathEffect = dash)
                    )
                }
            }

            if (isComparing) {
                Text(
                    text = "ORIGINAL",
                    style = typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        // Top-right preview utility controls (Mute, Safe Zones, Compare, Fullscreen)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (activeVideoClip != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isComparing) colors.accent else Color.Black.copy(alpha = 0.55f))
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    onCompareStart()
                                    tryAwaitRelease()
                                    onCompareEnd()
                                }
                            )
                        }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Icon(
                        Icons.Outlined.Compare,
                        contentDescription = "Hold to Compare",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            PreviewIconPill(
                icon = if (isMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                active = isMuted,
                activeColor = colors.warning,
                onClick = onToggleMute
            )
            PreviewIconPill(
                icon = Icons.Outlined.CropFree,
                active = showSafeZones,
                activeColor = colors.teal,
                onClick = onToggleSafeZones
            )
            PreviewIconPill(
                icon = if (isFullscreen) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                active = isFullscreen,
                activeColor = colors.accent,
                onClick = onToggleFullscreen
            )
        }

        // Bottom transport bar (timecode + play/step controls)
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatTimecode(playheadMs),
                style = typography.mono,
                color = Color.White,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onStepBack, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Filled.SkipPrevious, "Step Back", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
                }
                IconButton(
                    onClick = onPlayPause,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.18f))
                ) {
                    Icon(
                        if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                IconButton(onClick = onStepForward, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Filled.SkipNext, "Step Forward", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
                }
            }

            Text(
                text = formatTimecode(project?.duration ?: 0L),
                style = typography.mono,
                color = Color.White.copy(alpha = 0.65f),
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun PreviewIconPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) activeColor.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.55f))
            .clickable(onClick = onClick)
            .padding(6.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (active) activeColor else Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(16.dp)
        )
    }
}

fun formatTimecode(ms: Long): String {
    val safeMs = ms.coerceAtLeast(0L)
    val totalSeconds = safeMs / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val frames = (safeMs % 1000) / 33
    return String.format("%02d:%02d.%02d", minutes, seconds, frames)
}
