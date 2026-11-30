package com.auriscut.app.ui.screens.editor.preview

import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import com.auriscut.app.data.model.*
import com.auriscut.app.engine.KeyframeEngine
import com.auriscut.app.ui.components.AurisHaptics
import com.auriscut.app.ui.components.rememberAurisHaptics
import com.auriscut.app.ui.theme.*
import kotlinx.coroutines.delay
import kotlin.math.abs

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
    onImportTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val reducedMotion = AURIScutTheme.reducedMotion
    val haptic = rememberAurisHaptics()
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
    var attachedTextureView by remember { mutableStateOf<TextureView?>(null) }

    LaunchedEffect(activeVideoClip?.id, activeVideoClip?.mediaUri) {
        val clip = activeVideoClip
        if (clip != null && clip.type == ClipType.VIDEO && clip.mediaUri.isNotBlank()) {
            val currentUri = exoPlayer.currentMediaItem?.localConfiguration?.uri?.toString()
            if (currentUri != clip.mediaUri) {
                exoPlayer.setMediaItem(ExoMediaItem.fromUri(clip.mediaUri))
                exoPlayer.prepare()
            }
            val clipLocalMs = ((playheadMs - clip.startTimeMs).coerceAtLeast(0L) * clip.speed).toLong() + clip.trimStartMs
            if (abs(exoPlayer.currentPosition - clipLocalMs) > 180L) {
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
            if (abs(exoPlayer.currentPosition - targetMs) > 90L) {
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
        onDispose {
            attachedTextureView?.let { exoPlayer.clearVideoTextureView(it) }
            exoPlayer.release()
        }
    }

    val aspect = project?.aspectRatio ?: AspectRatio.VERTICAL_9_16
    val ratioFloat = (aspect.w.toFloat() / aspect.h.toFloat()).coerceIn(0.4f, 2.5f)
    val evaluated = remember(activeVideoClip, playheadMs, isComparing) {
        if (activeVideoClip != null && !isComparing) {
            KeyframeEngine.evaluateClip(activeVideoClip, playheadMs)
        } else null
    }

    var showUtilityControls by remember { mutableStateOf(false) }
    var previewZoom by remember { mutableStateOf(1f) }
    var previewPan by remember { mutableStateOf(Offset.Zero) }

    Column(
        modifier = modifier.background(colors.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ── Preview Stage ──────────────────────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            // Subtle themed glow behind preview viewport
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                colors.accent.copy(alpha = if (colors.isLight) 0.08f else 0.14f),
                                Color.Transparent
                            )
                        )
                    )
            )

            // Aspect-ratio matched preview card with pinch-to-zoom
            val stageShape = RoundedCornerShape(18.dp)
            Box(
                modifier = Modifier
                    .aspectRatio(ratioFloat, matchHeightConstraintsFirst = true)
                    .clip(stageShape)
                    .background(Color(0xFF07060C))
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                colors.accent.copy(alpha = 0.45f),
                                colors.borderSubtle,
                                colors.teal.copy(alpha = 0.35f)
                            )
                        ),
                        shape = stageShape
                    )
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoomChange, _ ->
                            val nextZoom = (previewZoom * zoomChange).coerceIn(1f, 3f)
                            previewZoom = nextZoom
                            previewPan = if (nextZoom <= 1.02f) {
                                Offset.Zero
                            } else {
                                Offset(
                                    (previewPan.x + pan.x).coerceIn(-220f, 220f),
                                    (previewPan.y + pan.y).coerceIn(-220f, 220f)
                                )
                            }
                        }
                    }
                    .clipToBounds(),
                contentAlignment = Alignment.Center
            ) {
                if (activeVideoClip != null) {
                    val clipLocalMs = (playheadMs - activeVideoClip.startTimeMs).coerceAtLeast(0L)
                    val animProgress = (clipLocalMs.toFloat() / 600f).coerceIn(0f, 1f)
                    val animEase = 1f - (1f - animProgress) * (1f - animProgress)

                    val cropScale = remember(activeVideoClip.transform) {
                        val tr = activeVideoClip.transform
                        val visibleW = (1f - tr.cropLeft - tr.cropRight).coerceAtLeast(0.15f)
                        val visibleH = (1f - tr.cropTop - tr.cropBottom).coerceAtLeast(0.15f)
                        maxOf(1f / visibleW, 1f / visibleH).coerceAtMost(3f)
                    }
                    val cropOffsetX = (activeVideoClip.transform.cropRight - activeVideoClip.transform.cropLeft) * 140f
                    val cropOffsetY = (activeVideoClip.transform.cropBottom - activeVideoClip.transform.cropTop) * 140f
                    val stabFactor = if (isComparing) 1f else activeVideoClip.stabilizeLevel.cropFactor

                    val maskClipShape = when {
                        isComparing -> RectangleShape
                        activeVideoClip.maskShape == MaskShape.CIRCLE -> CircleShape
                        activeVideoClip.maskShape == MaskShape.ROUNDED -> RoundedCornerShape(36.dp)
                        else -> RectangleShape
                    }

                    val transformMod = Modifier
                        .fillMaxSize()
                        .clip(maskClipShape)
                        .graphicsLayer {
                            var sX = previewZoom
                            var sY = previewZoom
                            var tX = previewPan.x
                            var tY = previewPan.y
                            var rot = 0f
                            var a = 1f

                            if (evaluated != null && !isComparing) {
                                tX += evaluated.positionX * 180f + cropOffsetX
                                tY += evaluated.positionY * 180f + cropOffsetY
                                sX *= evaluated.scaleX * cropScale * stabFactor * if (activeVideoClip.transform.flipHorizontal) -1f else 1f
                                sY *= evaluated.scaleY * cropScale * stabFactor * if (activeVideoClip.transform.flipVertical) -1f else 1f
                                rot += evaluated.rotation
                                a *= evaluated.opacity

                                when (activeVideoClip.clipAnimation) {
                                    ClipAnimation.NONE -> Unit
                                    ClipAnimation.FADE_IN -> a *= animEase
                                    ClipAnimation.ZOOM_IN -> {
                                        val z = 0.72f + 0.28f * animEase
                                        sX *= z; sY *= z
                                    }
                                    ClipAnimation.ZOOM_OUT -> {
                                        val z = 1.28f - 0.28f * animEase
                                        sX *= z; sY *= z
                                    }
                                    ClipAnimation.SLIDE_UP -> tY += (1f - animEase) * 140f
                                    ClipAnimation.SLIDE_LEFT -> tX += (1f - animEase) * 140f
                                    ClipAnimation.SWING -> rot += kotlin.math.sin(animEase * Math.PI).toFloat() * 6f
                                }
                            }
                            translationX = tX
                            translationY = tY
                            scaleX = sX
                            scaleY = sY
                            rotationZ = rot
                            alpha = a.coerceIn(0f, 1f)
                        }

                    if (activeVideoClip.type == ClipType.IMAGE) {
                        val colorFilter = remember(activeVideoClip.colorGrade, activeVideoClip.colorPreset, isComparing) {
                            if (!isComparing && (!activeVideoClip.colorGrade.isDefault() || activeVideoClip.colorPreset != ColorPreset.NONE)) {
                                buildLiveColorFilter(activeVideoClip.colorGrade, activeVideoClip.colorPreset)
                            } else null
                        }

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
                                TextureView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    exoPlayer.setVideoTextureView(this)
                                    attachedTextureView = this
                                }
                            },
                            update = { tv ->
                                if (attachedTextureView !== tv) {
                                    exoPlayer.setVideoTextureView(tv)
                                    attachedTextureView = tv
                                }
                            },
                            modifier = transformMod
                        )
                    }

                    // Live Mask Overlays (Cinema 2.39 letterbox, Split H, Vignette)
                    if (!isComparing) {
                        when (activeVideoClip.maskShape) {
                            MaskShape.CINEMA_BAR -> {
                                Canvas(Modifier.fillMaxSize()) {
                                    val barH = size.height * 0.14f
                                    drawRect(Color.Black, topLeft = Offset.Zero, size = Size(size.width, barH))
                                    drawRect(Color.Black, topLeft = Offset(0f, size.height - barH), size = Size(size.width, barH))
                                }
                            }
                            MaskShape.SPLIT_H -> {
                                Canvas(Modifier.fillMaxSize()) {
                                    drawRect(Color.Black, topLeft = Offset(0f, size.height * 0.5f), size = Size(size.width, size.height * 0.5f))
                                }
                            }
                            MaskShape.HEART_VIGNETTE -> {
                                Box(
                                    Modifier.fillMaxSize().background(
                                        Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))
                                    )
                                )
                            }
                            else -> Unit
                        }
                    }

                    // Live Filter Look & Color Grade Overlay (renders visibly live on video & image clips)
                    if (!isComparing && (!activeVideoClip.colorGrade.isDefault() || activeVideoClip.colorPreset != ColorPreset.NONE)) {
                        LiveFilterLookOverlay(
                            preset = activeVideoClip.colorPreset,
                            grade = activeVideoClip.colorGrade,
                            isImageClip = activeVideoClip.type == ClipType.IMAGE,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    // Calm studio empty preview canvas
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (onImportTap != null) Modifier.clickable { onImportTap() } else Modifier)
                            .padding(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.accent.copy(alpha = 0.16f))
                                .border(1.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.VideoLibrary,
                                contentDescription = null,
                                tint = colors.accentLight,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Tap to import media",
                            style = typography.labelLarge,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${aspect.label} · ${project?.resolution?.label ?: "1080p"}",
                            style = typography.mono.copy(fontSize = 10.sp),
                            color = Color.White.copy(alpha = 0.45f)
                        )
                    }
                }

                // Live Text & Word-by-Word Highlighted Caption overlays
                activeTextClips.forEach { textClip ->
                    val td = textClip.textData ?: return@forEach
                    val evalText = KeyframeEngine.evaluateClip(textClip, playheadMs)
                    val isCaption = textClip.label.startsWith("Sub") || td.wordHighlightEnabled || td.fontSize <= 20f

                    val styledText = remember(td, playheadMs, textClip.startTimeMs, textClip.durationMs, colors.accent, colors.teal) {
                        if (td.wordHighlightEnabled) {
                            val words = td.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                            if (words.isNotEmpty()) {
                                val elapsed = (playheadMs - textClip.startTimeMs).coerceAtLeast(0L)
                                val frac = (elapsed.toFloat() / textClip.durationMs.coerceAtLeast(1L)).coerceIn(0f, 0.999f)
                                val activeWordIdx = (frac * words.size).toInt().coerceIn(0, words.lastIndex)
                                buildAnnotatedString {
                                    words.forEachIndexed { idx, word ->
                                        if (idx > 0) append(" ")
                                        when {
                                            idx == activeWordIdx -> {
                                                withStyle(
                                                    SpanStyle(
                                                        color = Color.White,
                                                        background = colors.accent.copy(alpha = 0.92f),
                                                        fontWeight = FontWeight.ExtraBold
                                                    )
                                                ) {
                                                    append(" $word ")
                                                }
                                            }
                                            idx < activeWordIdx -> {
                                                withStyle(
                                                    SpanStyle(
                                                        color = Color(td.color),
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                ) {
                                                    append(word)
                                                }
                                            }
                                            else -> {
                                                withStyle(
                                                    SpanStyle(
                                                        color = Color(td.color).copy(alpha = 0.58f),
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                ) {
                                                    append(word)
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                buildAnnotatedString { append(td.text) }
                            }
                        } else {
                            buildAnnotatedString { append(td.text) }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(if (isCaption) Alignment.BottomCenter else Alignment.Center)
                            .padding(horizontal = 14.dp, vertical = 16.dp)
                            .graphicsLayer {
                                translationX = evalText.positionX * 150f
                                translationY = evalText.positionY * 150f
                                scaleX = evalText.scaleX
                                scaleY = evalText.scaleY
                                rotationZ = evalText.rotation
                                alpha = evalText.opacity
                            }
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(td.backgroundColor))
                            .border(
                                width = if (td.wordHighlightEnabled) 1.dp else 0.dp,
                                color = if (td.wordHighlightEnabled) colors.accent.copy(alpha = 0.45f) else Color.Transparent,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = styledText,
                            color = Color(td.color),
                            fontSize = (td.fontSize * 0.62f).sp,
                            lineHeight = (td.fontSize * 0.85f).sp,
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
                            color = colors.teal.copy(alpha = 0.62f),
                            topLeft = Offset(size.width * 0.05f, size.height * 0.05f),
                            size = Size(size.width * 0.90f, size.height * 0.90f),
                            style = Stroke(width = 1.5f, pathEffect = dash)
                        )
                        drawRect(
                            color = colors.warning.copy(alpha = 0.62f),
                            topLeft = Offset(size.width * 0.10f, size.height * 0.10f),
                            size = Size(size.width * 0.80f, size.height * 0.80f),
                            style = Stroke(width = 1.5f, pathEffect = dash)
                        )
                    }
                }

                // Active Look / Compare Pill in Top-Left
                if (isComparing) {
                    Text(
                        text = "ORIGINAL",
                        style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                } else if (activeVideoClip != null && activeVideoClip.colorPreset != ColorPreset.NONE) {
                    Text(
                        text = activeVideoClip.colorPreset.label.uppercase(),
                        style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.accent.copy(alpha = 0.78f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }

                // Preview Zoom Reset Pill when pinched > 1.02x
                if (previewZoom > 1.02f) {
                    Text(
                        text = "${String.format("%.1f", previewZoom)}x · Reset",
                        style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .border(1.dp, colors.teal.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                            .clickable {
                                haptic(AurisHaptics.TICK)
                                previewZoom = 1f
                                previewPan = Offset.Zero
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("preview_zoom_reset_pill")
                    )
                }
            }

            // Calm collapsible top-right preview utility controls (secondary controls hidden until opened)
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showUtilityControls) {
                    if (activeVideoClip != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isComparing) colors.accent else colors.surfaceElevated.copy(alpha = 0.82f))
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            haptic(AurisHaptics.TICK)
                                            onCompareStart()
                                            tryAwaitRelease()
                                            onCompareEnd()
                                        }
                                    )
                                }
                                .padding(7.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Compare,
                                contentDescription = "Hold to Compare",
                                tint = if (isComparing) Color.White else colors.textPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    PreviewGlassPill(
                        icon = if (isMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                        contentDescription = "Mute Preview",
                        active = isMuted,
                        activeColor = colors.warning,
                        onClick = { haptic(AurisHaptics.TICK); onToggleMute() }
                    )
                    PreviewGlassPill(
                        icon = Icons.Outlined.CropFree,
                        contentDescription = "Safe Area Guides",
                        active = showSafeZones,
                        activeColor = colors.teal,
                        onClick = { haptic(AurisHaptics.TICK); onToggleSafeZones() }
                    )
                    PreviewGlassPill(
                        icon = if (isFullscreen) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                        contentDescription = "Fullscreen Preview",
                        active = isFullscreen,
                        activeColor = colors.accent,
                        onClick = { haptic(AurisHaptics.TICK); onToggleFullscreen() }
                    )
                }

                PreviewGlassPill(
                    icon = if (showUtilityControls) Icons.Outlined.Close else Icons.Outlined.Tune,
                    contentDescription = "Preview Options",
                    active = showUtilityControls || isMuted || showSafeZones || isFullscreen,
                    activeColor = colors.accent,
                    onClick = { haptic(AurisHaptics.TICK); showUtilityControls = !showUtilityControls }
                )
            }
        }

        // ── Calm Glass Transport Bar (Timecode + Play Button) ──────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Current timecode
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceElevated.copy(alpha = 0.85f))
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Text(
                    text = formatTimecode(playheadMs),
                    style = typography.mono.copy(fontSize = 11.sp),
                    color = colors.textPrimary
                )
            }

            // Center transport cluster
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = { haptic(AurisHaptics.TICK); onStepBack() },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Filled.SkipPrevious,
                        contentDescription = "Step Back",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                val playInteraction = remember { MutableInteractionSource() }
                val playPressed by playInteraction.collectIsPressedAsState()
                val playScale by animateFloatAsState(
                    targetValue = if (playPressed && !reducedMotion) 0.90f else 1f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessHigh),
                    label = "playBtnScale"
                )
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .scale(playScale)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(colors.accent, colors.teal)
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                        .clickable(
                            interactionSource = playInteraction,
                            indication = ripple(color = Color.White.copy(alpha = 0.3f))
                        ) {
                            haptic(AurisHaptics.CLICK)
                            onPlayPause()
                        }
                        .testTag("preview_play_pause_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }

                IconButton(
                    onClick = { haptic(AurisHaptics.TICK); onStepForward() },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Filled.SkipNext,
                        contentDescription = "Step Forward",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Total duration
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface.copy(alpha = 0.75f))
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Text(
                    text = formatTimecode(project?.duration ?: 0L),
                    style = typography.mono.copy(fontSize = 11.sp),
                    color = colors.textTertiary
                )
            }
        }
    }
}

@Composable
private fun LiveFilterLookOverlay(
    preset: ColorPreset,
    grade: ColorGrade,
    isImageClip: Boolean,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        // Curated preset look washes so all 6 looks transform video previews visibly in real time
        when (preset) {
            ColorPreset.VIVID -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0x28FF3D9A),
                                    Color(0x1E00E5FF)
                                )
                            )
                        )
                )
            }
            ColorPreset.CINEMATIC -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0x360C3E4A), // Teal shadows
                                    Color(0x26FF8C2E)  // Orange highlights
                                )
                            )
                        )
                )
            }
            ColorPreset.WARM -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0x36FF9E2C))
                )
            }
            ColorPreset.COOL -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0x362490FF))
                )
            }
            ColorPreset.VINTAGE -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0x38D6A56B),
                                    Color(0x2A4E3359)
                                )
                            )
                        )
                )
            }
            ColorPreset.BW -> {
                if (!isImageClip) {
                    // Desaturated silvery monochrome cinema sheen over TextureView
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color(0x661C1C22))
                    )
                }
            }
            ColorPreset.MOODY -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0x40161428))
                )
            }
            ColorPreset.CRISP -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0x14E8F4FF))
                )
            }
            ColorPreset.NONE -> Unit
        }

        // Custom slider fine-grade overlays
        val bright = (grade.brightness + grade.exposure * 0.5f).coerceIn(-1f, 1f)
        if (bright > 0.02f) {
            Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = (bright * 0.34f).coerceIn(0f, 0.42f))))
        } else if (bright < -0.02f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (-bright * 0.45f).coerceIn(0f, 0.52f))))
        }

        if (preset == ColorPreset.NONE) {
            if (grade.temperature > 0.04f) {
                Box(Modifier.fillMaxSize().background(Color(0xFFFF9800).copy(alpha = (grade.temperature * 0.22f).coerceIn(0f, 0.32f))))
            } else if (grade.temperature < -0.04f) {
                Box(Modifier.fillMaxSize().background(Color(0xFF2196F3).copy(alpha = (-grade.temperature * 0.22f).coerceIn(0f, 0.32f))))
            }
            if (grade.saturation < -0.5f && !isImageClip) {
                Box(Modifier.fillMaxSize().background(Color(0xFF222228).copy(alpha = (-grade.saturation * 0.45f).coerceIn(0f, 0.55f))))
            }
        }

        if (grade.fade > 0.04f) {
            Box(Modifier.fillMaxSize().background(Color(0xFF2B2838).copy(alpha = (grade.fade * 0.35f).coerceIn(0f, 0.38f))))
        }

        if (grade.vignette > 0.05f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = (grade.vignette * 0.72f).coerceIn(0f, 0.82f))
                            )
                        )
                    )
            )
        }
    }
}

private fun buildLiveColorFilter(grade: ColorGrade, preset: ColorPreset): ColorFilter {
    val sat = if (preset == ColorPreset.BW) 0f else (1f + grade.saturation).coerceIn(0f, 2.2f)
    val cm = ColorMatrix().apply {
        setToSaturation(sat)
    }
    val contrast = (1f + grade.contrast * 0.6f).coerceIn(0.4f, 1.8f)
    val translate = (grade.brightness * 60f) + ((-0.5f * contrast + 0.5f) * 255f)
    val warmR = (1f + grade.temperature * 0.18f).coerceIn(0.75f, 1.25f)
    val coolB = (1f - grade.temperature * 0.18f).coerceIn(0.75f, 1.25f)

    val adjust = ColorMatrix(
        floatArrayOf(
            contrast * warmR, 0f, 0f, 0f, translate,
            0f, contrast, 0f, 0f, translate,
            0f, 0f, contrast * coolB, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    )
    cm.timesAssign(adjust)
    return ColorFilter.colorMatrix(cm)
}

@Composable
private fun PreviewGlassPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val reducedMotion = AURIScutTheme.reducedMotion
    val bg by animateColorAsState(
        targetValue = if (active) activeColor.copy(alpha = 0.24f) else colors.surfaceElevated.copy(alpha = 0.82f),
        animationSpec = tween(if (reducedMotion) 0 else 200),
        label = "previewPillBg"
    )
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, if (active) activeColor.copy(alpha = 0.5f) else colors.borderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(7.dp)
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (active) activeColor else colors.textPrimary,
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
