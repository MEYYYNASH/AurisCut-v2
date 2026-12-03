package com.auriscut.app.ui.screens.editor.preview

import android.graphics.Bitmap
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.os.Build
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import com.auriscut.app.data.model.*
import com.auriscut.app.engine.KeyframeEngine
import com.auriscut.app.engine.MotionBlurFrameEngine
import com.auriscut.app.engine.ProColorAndLutEngine
import com.auriscut.app.engine.SpeedCurveEngine
import com.auriscut.app.engine.SubtitleParser
import com.auriscut.app.ui.components.AurisHaptics
import com.auriscut.app.ui.components.rememberAurisHaptics
import com.auriscut.app.ui.theme.*
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.pow

private fun computeEffectiveClipVolume(
    clip: Clip,
    track: Track,
    playheadMs: Long,
    masterMuted: Boolean
): Float {
    if (masterMuted || track.isMuted || clip.isMuted) return 0f
    val baseVol = (clip.volume * track.volume).coerceIn(0f, 1f)
    if (baseVol <= 0f) return 0f
    val elapsed = (playheadMs - clip.startTimeMs).coerceAtLeast(0L)
    val remaining = ((clip.startTimeMs + clip.durationMs) - playheadMs).coerceAtLeast(0L)
    val fadeIn = if (clip.fadeInMs > 0L && elapsed < clip.fadeInMs) {
        (elapsed.toFloat() / clip.fadeInMs.toFloat()).coerceIn(0f, 1f)
    } else 1f
    val fadeOut = if (clip.fadeOutMs > 0L && remaining < clip.fadeOutMs) {
        (remaining.toFloat() / clip.fadeOutMs.toFloat()).coerceIn(0f, 1f)
    } else 1f
    return (baseVol * fadeIn * fadeOut).coerceIn(0f, 1f)
}

@Composable
fun VideoPreviewView(
    project: Project?,
    playheadMs: Long,
    isPlaying: Boolean,
    isMuted: Boolean,
    showSafeZones: Boolean,
    isFullscreen: Boolean,
    isComparing: Boolean,
    previewQuality: PreviewQuality = PreviewQuality.BALANCED,
    showBeforeAfterSplit: Boolean = false,
    activeToolPanel: ToolPanel = ToolPanel.NONE,
    selectedClip: Clip? = null,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onPlayPause: () -> Unit,
    onPlaybackTick: (Long) -> Unit,
    onPlaybackEnded: () -> Unit,
    onStepBack: () -> Unit,
    onStepForward: () -> Unit,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onToggleMute: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleSafeZones: () -> Unit,
    onToggleBeforeAfterSplit: () -> Unit = {},
    onCompareStart: () -> Unit,
    onCompareEnd: () -> Unit,
    onImportTap: (() -> Unit)? = null,
    onTransformGesture: ((clipId: String, deltaPosX: Float, deltaPosY: Float, zoomFactor: Float, deltaRotDeg: Float) -> Unit)? = null,
    onCropGesture: ((clipId: String, left: Float, top: Float, right: Float, bottom: Float) -> Unit)? = null,
    onMaskGesture: ((clipId: String, centerX: Float, centerY: Float, scale: Float, feather: Float, rotation: Float) -> Unit)? = null,
    onSelectTextClip: ((clipId: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val reducedMotion = AURIScutTheme.reducedMotion
    val haptic = rememberAurisHaptics()
    val context = LocalContext.current

    val activeVideoPair = remember(project, playheadMs) {
        project?.tracks
            ?.asSequence()
            ?.filter { !it.isHidden && (it.type == TrackType.VIDEO || it.type == TrackType.OVERLAY) }
            ?.flatMap { track -> track.clips.asSequence().map { clip -> track to clip } }
            ?.firstOrNull { (_, clip) -> playheadMs in clip.startTimeMs..(clip.startTimeMs + clip.durationMs) }
    }
    val activeVideoTrack = activeVideoPair?.first
    val activeVideoClip = activeVideoPair?.second

    // Active audio clips across Music (AUDIO), SFX, and VOICEOVER tracks
    val activeAudioPairs = remember(project, playheadMs) {
        project?.tracks
            ?.filter {
                it.type == TrackType.AUDIO || it.type == TrackType.SFX || it.type == TrackType.VOICEOVER
            }
            ?.mapNotNull { track ->
                val clip = track.clips.firstOrNull { c ->
                    c.mediaUri.isNotBlank() &&
                        playheadMs >= c.startTimeMs &&
                        playheadMs < (c.startTimeMs + c.durationMs)
                }
                clip?.let { track to it }
            }
            ?: emptyList()
    }

    val activeTextClips = remember(project, playheadMs) {
        project?.tracks
            ?.filter { !it.isHidden && (it.type == TrackType.TEXT || it.type == TrackType.SUBTITLE) }
            ?.flatMap { it.clips }
            ?.filter { playheadMs in it.startTimeMs..(it.startTimeMs + it.durationMs) }
            ?: emptyList()
    }

    val exoPlayer = remember {
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.CONTENT_TYPE_MOVIE)
            .build()
        ExoPlayer.Builder(context)
            .setAudioAttributes(attrs, /* handleAudioFocus = */ false)
            .build().apply {
                playWhenReady = false
                repeatMode = Player.REPEAT_MODE_OFF
            }
    }

    // Dedicated audio-only ExoPlayer pool (one per audio/sfx/voiceover track) so music, SFX, voiceover,
    // and video audio mix cleanly together without fighting for audio focus.
    val audioTrackPlayers = remember { mutableMapOf<String, ExoPlayer>() }

    var attachedTextureView by remember { mutableStateOf<TextureView?>(null) }

    LaunchedEffect(activeVideoClip?.id, activeVideoClip?.mediaUri, isPlaying) {
        val clip = activeVideoClip
        if (clip != null && clip.type == ClipType.VIDEO && clip.mediaUri.isNotBlank()) {
            val currentUri = exoPlayer.currentMediaItem?.localConfiguration?.uri?.toString()
            val clipLocalMs = SpeedCurveEngine.mapTimelineMsToSourceMs(
                clip,
                (playheadMs - clip.startTimeMs).coerceAtLeast(0L)
            )
            if (currentUri != clip.mediaUri) {
                exoPlayer.setMediaItem(ExoMediaItem.fromUri(clip.mediaUri), clipLocalMs)
                exoPlayer.prepare()
            } else if (abs(exoPlayer.currentPosition - clipLocalMs) > 220L) {
                exoPlayer.seekTo(clipLocalMs)
            }
            if (isPlaying) {
                if (!exoPlayer.playWhenReady) exoPlayer.play()
            } else {
                if (exoPlayer.playWhenReady || exoPlayer.isPlaying) exoPlayer.pause()
            }
        } else {
            if (exoPlayer.playWhenReady || exoPlayer.isPlaying) exoPlayer.pause()
        }
    }

    LaunchedEffect(playheadMs, isPlaying) {
        val clip = activeVideoClip
        if (!isPlaying && clip != null && clip.type == ClipType.VIDEO && clip.mediaUri.isNotBlank()) {
            val targetMs = SpeedCurveEngine.mapTimelineMsToSourceMs(
                clip,
                (playheadMs - clip.startTimeMs).coerceAtLeast(0L)
            )
            if (abs(exoPlayer.currentPosition - targetMs) > 90L) {
                exoPlayer.seekTo(targetMs)
            }
        }
    }

    LaunchedEffect(
        isMuted,
        playheadMs,
        activeVideoTrack?.isMuted,
        activeVideoTrack?.volume,
        activeVideoClip?.volume,
        activeVideoClip?.isMuted,
        activeVideoClip?.fadeInMs,
        activeVideoClip?.fadeOutMs,
        activeVideoClip?.speed,
        activeVideoClip?.speedCurve,
        activeVideoClip?.pitchSemitones
    ) {
        val clip = activeVideoClip
        val track = activeVideoTrack
        val effectiveVol = if (clip != null && track != null) {
            computeEffectiveClipVolume(clip, track, playheadMs, isMuted)
        } else 0f
        if (abs(exoPlayer.volume - effectiveVol) > 0.005f) {
            exoPlayer.volume = effectiveVol
        }
        if (clip != null) {
            val localMs = (playheadMs - clip.startTimeMs).coerceAtLeast(0L)
            val targetSpeed = SpeedCurveEngine.evaluateClipSpeedAt(clip, localMs).coerceIn(0.25f, 4f)
            val targetPitch = 2.0.pow((clip.pitchSemitones / 12f).toDouble()).toFloat().coerceIn(0.5f, 2f)
            val currentParams = exoPlayer.playbackParameters
            if (abs(currentParams.speed - targetSpeed) > 0.005f || abs(currentParams.pitch - targetPitch) > 0.005f) {
                exoPlayer.playbackParameters = PlaybackParameters(targetSpeed, targetPitch)
            }
        }
    }

    // Synchronized multi-track audio mixer (Music, Extracted Audio, SFX, Voiceover)
    LaunchedEffect(activeAudioPairs, playheadMs, isPlaying, isMuted) {
        val activeTrackIds = activeAudioPairs.mapTo(mutableSetOf()) { it.first.id }

        // Pause any audio track player whose playhead is currently outside all clips on that track
        audioTrackPlayers.forEach { (trackId, player) ->
            if (trackId !in activeTrackIds) {
                if (player.playWhenReady || player.isPlaying) {
                    player.pause()
                }
            }
        }

        // Clean up players for deleted tracks
        val validTrackIds = project?.tracks?.mapTo(mutableSetOf()) { it.id } ?: emptySet()
        val staleIds = audioTrackPlayers.keys.filter { it !in validTrackIds }
        staleIds.forEach { staleId ->
            audioTrackPlayers.remove(staleId)?.release()
        }

        // Sync every active audio clip with the current playhead
        activeAudioPairs.forEach { (track, clip) ->
            val player = audioTrackPlayers.getOrPut(track.id) {
                val musicAttrs = AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.CONTENT_TYPE_MUSIC)
                    .build()
                ExoPlayer.Builder(context)
                    .setAudioAttributes(musicAttrs, /* handleAudioFocus = */ false)
                    .build().apply {
                        playWhenReady = false
                        repeatMode = Player.REPEAT_MODE_OFF
                        trackSelectionParameters = TrackSelectionParameters.Builder(context)
                            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                            .build()
                    }
            }

            val targetMs = ((playheadMs - clip.startTimeMs).coerceAtLeast(0L) * clip.speed).toLong() + clip.trimStartMs
            val currentUri = player.currentMediaItem?.localConfiguration?.uri?.toString()
            if (currentUri != clip.mediaUri) {
                player.setMediaItem(ExoMediaItem.fromUri(clip.mediaUri), targetMs)
                player.prepare()
            } else {
                val maxDrift = if (isPlaying) 280L else 90L
                if (abs(player.currentPosition - targetMs) > maxDrift) {
                    player.seekTo(targetMs)
                }
            }

            val effectiveVol = computeEffectiveClipVolume(clip, track, playheadMs, isMuted)
            if (abs(player.volume - effectiveVol) > 0.005f) {
                player.volume = effectiveVol
            }

            val targetSpeed = clip.speed.coerceIn(0.25f, 4f)
            val targetPitch = 2.0.pow((clip.pitchSemitones / 12f).toDouble()).toFloat().coerceIn(0.5f, 2f)
            val currentParams = player.playbackParameters
            if (abs(currentParams.speed - targetSpeed) > 0.005f || abs(currentParams.pitch - targetPitch) > 0.005f) {
                player.playbackParameters = PlaybackParameters(targetSpeed, targetPitch)
            }

            if (isPlaying) {
                if (!player.playWhenReady) player.play()
            } else {
                if (player.playWhenReady || player.isPlaying) player.pause()
            }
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
            audioTrackPlayers.values.forEach { it.pause() }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            attachedTextureView?.let { exoPlayer.clearVideoTextureView(it) }
            exoPlayer.release()
            audioTrackPlayers.values.forEach { it.release() }
            audioTrackPlayers.clear()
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
    var splitFraction by remember { mutableFloatStateOf(0.5f) }

    Column(
        modifier = modifier.background(colors.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ── Preview Stage (Zero glow, zero gradients, fixed layout never shrinks) ──
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            // Aspect-ratio matched preview card with mode-aware hand gestures
            val stageShape = RoundedCornerShape(StudioTokens.CardRadius)
            val stageLine = colors.borderSubtle
            var stageSize by remember { mutableStateOf(IntSize(1, 1)) }
            val latestSelectedClip by rememberUpdatedState(selectedClip)
            val latestActiveVideoClip by rememberUpdatedState(activeVideoClip)
            val latestToolPanel by rememberUpdatedState(activeToolPanel)
            val latestTransformGesture by rememberUpdatedState(onTransformGesture)
            val latestMaskGesture by rememberUpdatedState(onMaskGesture)

            val rightSplitClipModifier = if (showBeforeAfterSplit && !isComparing) {
                Modifier.drawWithContent {
                    val splitX = size.width * splitFraction.coerceIn(0.05f, 0.95f)
                    clipRect(left = splitX, top = 0f, right = size.width, bottom = size.height) {
                        this@drawWithContent.drawContent()
                    }
                }
            } else {
                Modifier
            }

            Box(
                modifier = Modifier
                    .aspectRatio(ratioFloat, matchHeightConstraintsFirst = true)
                    .onSizeChanged { stageSize = it }
                    .clip(stageShape)
                    .background(colors.surface)
                    .border(
                        width = 1.dp,
                        color = stageLine,
                        shape = stageShape
                    )
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoomChange, rotationChange ->
                            val panel = latestToolPanel
                            val targetClip = latestSelectedClip ?: latestActiveVideoClip
                            val w = stageSize.width.coerceAtLeast(1).toFloat()
                            val h = stageSize.height.coerceAtLeast(1).toFloat()

                            when {
                                // In Crop mode, dedicated handle overlay handles single-finger edge drags
                                panel == ToolPanel.CROP -> Unit

                                // In Mask mode, drag moves mask center, pinch scales mask, twist rotates mask
                                panel == ToolPanel.MASK && targetClip != null && targetClip.maskShape != MaskShape.NONE -> {
                                    val nextCx = (targetClip.maskCenterX + pan.x / w).coerceIn(0.05f, 0.95f)
                                    val nextCy = (targetClip.maskCenterY + pan.y / h).coerceIn(0.05f, 0.95f)
                                    val nextScale = (targetClip.maskScale * zoomChange).coerceIn(0.2f, 1.5f)
                                    val nextRot = (targetClip.maskRotation + rotationChange).coerceIn(-180f, 180f)
                                    latestMaskGesture?.invoke(
                                        targetClip.id,
                                        nextCx,
                                        nextCy,
                                        nextScale,
                                        targetClip.maskFeather,
                                        nextRot
                                    )
                                }

                                // In Transform / Overlay / Keyframes mode, gestures directly manipulate the clip
                                (panel == ToolPanel.TRANSFORM || panel == ToolPanel.OVERLAY || panel == ToolPanel.KEYFRAMES) && targetClip != null -> {
                                    latestTransformGesture?.invoke(
                                        targetClip.id,
                                        pan.x / 180f,
                                        pan.y / 180f,
                                        zoomChange,
                                        rotationChange
                                    )
                                }

                                // Default mode: viewport pinch-to-zoom without accidentally moving clips
                                else -> {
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
                        }
                    }
                    .clipToBounds(),
                contentAlignment = Alignment.Center
            ) {
                if (activeVideoClip != null) {
                    val clipLocalMs = (playheadMs - activeVideoClip.startTimeMs).coerceAtLeast(0L)
                    val animDurMs = activeVideoClip.clipAnimationDurationMs.coerceIn(150L, 3000L).toFloat()
                    val animProgress = (clipLocalMs.toFloat() / animDurMs).coerceIn(0f, 1f)
                    val animEase = 1f - (1f - animProgress) * (1f - animProgress)
                    val animAmp = activeVideoClip.clipAnimationIntensity.coerceIn(0.1f, 2.0f)

                    val cropScale = remember(activeVideoClip.transform, activeToolPanel) {
                        if (activeToolPanel == ToolPanel.CROP) {
                            1f
                        } else {
                            val tr = activeVideoClip.transform
                            val visibleW = (1f - tr.cropLeft - tr.cropRight).coerceAtLeast(0.15f)
                            val visibleH = (1f - tr.cropTop - tr.cropBottom).coerceAtLeast(0.15f)
                            maxOf(1f / visibleW, 1f / visibleH).coerceAtMost(3f)
                        }
                    }
                    val cropOffsetX = if (activeToolPanel == ToolPanel.CROP) 0f else (activeVideoClip.transform.cropRight - activeVideoClip.transform.cropLeft) * 140f
                    val cropOffsetY = if (activeToolPanel == ToolPanel.CROP) 0f else (activeVideoClip.transform.cropBottom - activeVideoClip.transform.cropTop) * 140f
                    val stabFactor = if (isComparing) {
                        1f
                    } else if (activeVideoClip.stabilizeStrength > 0.01f) {
                        1f + activeVideoClip.stabilizeStrength * 0.25f
                    } else {
                        activeVideoClip.stabilizeLevel.cropFactor
                    }

                    val maskClipShape = when {
                        isComparing -> RectangleShape
                        activeVideoClip.maskShape == MaskShape.ROUNDED -> RoundedCornerShape((12f + activeVideoClip.maskFeather * 64f).dp)
                        else -> RectangleShape
                    }

                    val shakeIntensity = if (isComparing) 0f else {
                        activeVideoClip.effects.firstOrNull { it.effectType == EffectType.SHAKE }?.intensity ?: 0f
                    }
                    val mbCfg = activeVideoClip.effectiveMotionBlur()
                    // Generic full-frame blur is strictly reserved for standard BLUR/RADIAL/ZOOM VFX —
                    // never used to fake Motion Blur.
                    val blurDp = if (isComparing) 0.dp else {
                        val fxBlur = activeVideoClip.effects
                            .filter {
                                it.effectType == EffectType.BLUR ||
                                    it.effectType == EffectType.RADIAL_BLUR ||
                                    it.effectType == EffectType.ZOOM_BLUR
                            }
                            .maxOfOrNull { it.intensity } ?: 0f
                        val combined = fxBlur * previewQuality.blurScale
                        if (combined > 0.015f) (combined * 11f).dp else 0.dp
                    }

                    val transformMod = Modifier
                        .fillMaxSize()
                        .clip(maskClipShape)
                        .then(
                            if (blurDp > 0.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Modifier.blur(blurDp)
                            } else Modifier
                        )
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
                                    ClipAnimation.FADE_IN -> a *= (1f - (1f - animEase) * animAmp.coerceAtMost(1f))
                                    ClipAnimation.ZOOM_IN -> {
                                        val delta = 0.28f * animAmp
                                        val z = (1f - delta) + delta * animEase
                                        sX *= z.coerceAtLeast(0.15f); sY *= z.coerceAtLeast(0.15f)
                                    }
                                    ClipAnimation.ZOOM_OUT -> {
                                        val delta = 0.28f * animAmp
                                        val z = (1f + delta) - delta * animEase
                                        sX *= z; sY *= z
                                    }
                                    ClipAnimation.SLIDE_UP -> tY += (1f - animEase) * 140f * animAmp
                                    ClipAnimation.SLIDE_LEFT -> tX += (1f - animEase) * 140f * animAmp
                                    ClipAnimation.SWING -> rot += kotlin.math.sin(animEase * Math.PI).toFloat() * 8f * animAmp
                                }
                                if (shakeIntensity > 0.02f) {
                                    val phase = playheadMs * 0.045
                                    tX += (kotlin.math.sin(phase * 1.7) * 14f * shakeIntensity).toFloat()
                                    tY += (kotlin.math.cos(phase * 2.3) * 11f * shakeIntensity).toFloat()
                                    rot += (kotlin.math.sin(phase * 1.1) * 2.5f * shakeIntensity).toFloat()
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
                        val colorFilter = remember(activeVideoClip.colorGrade, activeVideoClip.colorPreset, activeVideoClip.filterIntensity, isComparing) {
                            if (!isComparing && (!activeVideoClip.colorGrade.isDefault() || activeVideoClip.colorPreset != ColorPreset.NONE)) {
                                buildLiveColorFilter(activeVideoClip.colorGrade, activeVideoClip.colorPreset, activeVideoClip.filterIntensity)
                            } else null
                        }

                        if (showBeforeAfterSplit && !isComparing && colorFilter != null) {
                            // Left side: Original ungraded image
                            AsyncImage(
                                model = activeVideoClip.mediaUri,
                                contentDescription = activeVideoClip.label,
                                contentScale = ContentScale.Crop,
                                colorFilter = null,
                                modifier = transformMod
                            )
                            // Right side (clipped to splitFraction..1f): Graded image
                            AsyncImage(
                                model = activeVideoClip.mediaUri,
                                contentDescription = activeVideoClip.label,
                                contentScale = ContentScale.Crop,
                                colorFilter = colorFilter,
                                modifier = rightSplitClipModifier.then(transformMod)
                            )
                        } else {
                            AsyncImage(
                                model = activeVideoClip.mediaUri,
                                contentDescription = activeVideoClip.label,
                                contentScale = ContentScale.Crop,
                                colorFilter = colorFilter,
                                modifier = transformMod
                            )
                        }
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

                        // Real Neighboring-Frame Motion Blur Composite (reads neighboring video frames,
                        // protects stationary objects, and blends directional pixel shifts in real time)
                        if (!isComparing && activeVideoClip.type == ClipType.VIDEO && mbCfg.isActive) {
                            val frameBucket = playheadMs / 66L
                            val synthesizedMbFrame by produceState<Bitmap?>(
                                initialValue = null,
                                activeVideoClip.id,
                                frameBucket,
                                (mbCfg.effectiveBlur * 50f).toInt(),
                                (mbCfg.blend * 50f).toInt(),
                                mbCfg.resolvedDirection,
                                mbCfg.resolvedPasses,
                                isPlaying
                            ) {
                                if (!isPlaying) {
                                    value = MotionBlurFrameEngine.synthesizePreviewFrame(
                                        context = context,
                                        clip = activeVideoClip,
                                        playheadMs = playheadMs,
                                        maxPassesInPreview = 2
                                    )
                                }
                            }

                            val bmp = synthesizedMbFrame
                            if (bmp != null && !bmp.isRecycled && !isPlaying) {
                                val compositeAlpha = ((0.38f + mbCfg.blend.coerceIn(0f, 1f) * 0.58f) *
                                    (mbCfg.effectiveBlur * 1.25f).coerceIn(0.25f, 1f)).coerceIn(0.18f, 0.96f)
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Motion blur frame preview",
                                    contentScale = ContentScale.Crop,
                                    alpha = compositeAlpha,
                                    modifier = rightSplitClipModifier.then(transformMod)
                                )
                            }
                        }
                    }

                    // Live Custom Mask Overlays (responds to manual X/Y, Scale, Feather & Rotation!)
                    if (!isComparing && activeVideoClip.maskShape != MaskShape.NONE) {
                        LiveCustomMaskOverlay(
                            clip = activeVideoClip,
                            showGuide = activeToolPanel == ToolPanel.MASK,
                            accentColor = colors.teal,
                            modifier = Modifier.fillMaxSize().then(rightSplitClipModifier)
                        )
                    }

                    // Live Filter Look & Color Grade Overlay (scaled by custom filterIntensity!)
                    if (!isComparing && (!activeVideoClip.colorGrade.isDefault() || activeVideoClip.colorPreset != ColorPreset.NONE)) {
                        LiveFilterLookOverlay(
                            preset = activeVideoClip.colorPreset,
                            grade = activeVideoClip.colorGrade,
                            intensity = activeVideoClip.filterIntensity,
                            isImageClip = activeVideoClip.type == ClipType.IMAGE,
                            modifier = Modifier.fillMaxSize().then(rightSplitClipModifier)
                        )
                    }

                    // Live Studio VFX & Directional Motion Vector Preview Overlay
                    val hasActiveMb = activeVideoClip.type == ClipType.VIDEO && activeVideoClip.effectiveMotionBlur().isActive
                    if (!isComparing && (activeVideoClip.effects.isNotEmpty() || hasActiveMb)) {
                        LiveVfxEffectsOverlay(
                            clip = activeVideoClip,
                            playheadMs = playheadMs,
                            evaluated = evaluated,
                            previewQuality = previewQuality,
                            splitHalfOnly = false,
                            modifier = Modifier.fillMaxSize().then(rightSplitClipModifier)
                        )
                    }

                    // Live Chroma Key active matte indicator & preview status pill
                    if (!isComparing && activeVideoClip.chromaKey.enabled) {
                        val ck = activeVideoClip.chromaKey
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 8.dp, start = 8.dp, end = 8.dp),
                            contentAlignment = Alignment.TopStart
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.72f))
                                    .border(1.dp, Color(ck.keyColor).copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(ck.keyColor))
                                        .border(1.dp, Color.White, CircleShape)
                                )
                                Text(
                                    text = "CHROMA KEY · ${(ck.strength * 100).toInt()}% · GPU Export",
                                    style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        }
                    }

                    // Live Velocity Speed Curve readout badge when curve is active
                    if (!isComparing && activeVideoClip.hasSpeedCurve && (isPlaying || activeToolPanel == ToolPanel.SPEED)) {
                        val curSpd = SpeedCurveEngine.evaluateClipSpeedAt(
                            activeVideoClip,
                            (playheadMs - activeVideoClip.startTimeMs).coerceAtLeast(0L)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = 8.dp, end = 8.dp),
                            contentAlignment = Alignment.BottomEnd
                        ) {
                            Text(
                                text = String.format("VELOCITY %.2fx · %s", curSpd, activeVideoClip.speedCurvePreset),
                                style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                color = colors.accent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.74f))
                                    .border(1.dp, colors.accent.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    // Clear indication when Times > 2 (4 Times / 6 Times) uses real-time preview approximation
                    if (!isComparing && activeToolPanel == ToolPanel.MOTION_BLUR && hasActiveMb &&
                        mbCfg.resolvedPasses.count > 2
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 8.dp, start = 8.dp, end = 8.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Text(
                                text = "Preview approx (2x) · Full ${mbCfg.resolvedPasses.label} applied on Confirm & Export",
                                style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Medium),
                                color = colors.accent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.72f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    // Interactive Draggable Before / After Split Wipe & Hold-to-Compare Overlay
                    if (showBeforeAfterSplit || isComparing) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (showBeforeAfterSplit && !isComparing) {
                                        Modifier.pointerInput(Unit) {
                                            detectDragGestures { change, dragAmount ->
                                                change.consume()
                                                val w = size.width.coerceAtLeast(1).toFloat()
                                                splitFraction = (splitFraction + dragAmount.x / w).coerceIn(0.08f, 0.92f)
                                            }
                                        }
                                    } else Modifier
                                )
                        ) {
                            if (showBeforeAfterSplit && !isComparing) {
                                // Vertical split divider line & center drag handle drawn via Canvas
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val splitX = size.width * splitFraction.coerceIn(0.08f, 0.92f)
                                    val centerY = size.height / 2f

                                    // Subtle dark outer line for contrast
                                    drawLine(
                                        color = Color.Black.copy(alpha = 0.55f),
                                        start = Offset(splitX, 0f),
                                        end = Offset(splitX, size.height),
                                        strokeWidth = 3.5.dp.toPx()
                                    )
                                    // Crisp white split line
                                    drawLine(
                                        color = Color.White.copy(alpha = 0.95f),
                                        start = Offset(splitX, 0f),
                                        end = Offset(splitX, size.height),
                                        strokeWidth = 1.8.dp.toPx()
                                    )

                                    // Circular draggable split handle in the middle
                                    val handleR = 15.dp.toPx()
                                    drawCircle(
                                        color = Color.Black.copy(alpha = 0.78f),
                                        radius = handleR,
                                        center = Offset(splitX, centerY)
                                    )
                                    drawCircle(
                                        color = Color.White,
                                        radius = handleR,
                                        center = Offset(splitX, centerY),
                                        style = Stroke(width = 1.8.dp.toPx())
                                    )

                                    // Left & right arrows inside the handle
                                    val arrowOffset = 5.dp.toPx()
                                    val arrowSize = 3.5.dp.toPx()
                                    // Left chevron (<)
                                    drawLine(
                                        color = Color.White,
                                        start = Offset(splitX - arrowOffset, centerY),
                                        end = Offset(splitX - arrowOffset + arrowSize, centerY - arrowSize),
                                        strokeWidth = 1.6.dp.toPx(),
                                        cap = StrokeCap.Round
                                    )
                                    drawLine(
                                        color = Color.White,
                                        start = Offset(splitX - arrowOffset, centerY),
                                        end = Offset(splitX - arrowOffset + arrowSize, centerY + arrowSize),
                                        strokeWidth = 1.6.dp.toPx(),
                                        cap = StrokeCap.Round
                                    )
                                    // Right chevron (>)
                                    drawLine(
                                        color = Color(0xFFFFB020),
                                        start = Offset(splitX + arrowOffset, centerY),
                                        end = Offset(splitX + arrowOffset - arrowSize, centerY - arrowSize),
                                        strokeWidth = 1.6.dp.toPx(),
                                        cap = StrokeCap.Round
                                    )
                                    drawLine(
                                        color = Color(0xFFFFB020),
                                        start = Offset(splitX + arrowOffset, centerY),
                                        end = Offset(splitX + arrowOffset - arrowSize, centerY + arrowSize),
                                        strokeWidth = 1.6.dp.toPx(),
                                        cap = StrokeCap.Round
                                    )
                                }

                                Text(
                                    text = "BEFORE",
                                    style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(10.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.Black.copy(alpha = 0.72f))
                                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                                Text(
                                    text = "AFTER",
                                    style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                    color = Color(0xFFFFB020),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 10.dp, end = 42.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.Black.copy(alpha = 0.72f))
                                        .border(1.dp, Color(0xFFFFB020).copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            } else if (isComparing) {
                                Text(
                                    text = "BEFORE (ORIGINAL)",
                                    style = typography.mono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 10.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black.copy(alpha = 0.76f))
                                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                } else {
                    // Calm empty preview: single "Import video" button in upper-center so lower-third caption pill never overlaps
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 58.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
                                    .clip(RoundedCornerShape(StudioTokens.PillRadius))
                                    .background(colors.accent)
                                    .then(if (onImportTap != null) Modifier.clickable { onImportTap() } else Modifier)
                                    .padding(horizontal = 18.dp, vertical = 10.dp)
                                    .testTag("preview_import_video_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.VideoLibrary,
                                    contentDescription = null,
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Import video",
                                    style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = colors.onAccent
                                )
                            }
                            Text(
                                text = "${aspect.label} · ${project?.resolution?.label ?: "1080p"}",
                                style = typography.mono.copy(fontSize = 11.sp),
                                color = colors.textSecondary
                            )
                        }
                    }
                }

                // Pro Text & AI Captions Studio Renderer (Speech-synced animations, 3D depth, Glow, Gradient, Reflection & Curve)
                activeTextClips.forEach { textClip ->
                    val td = textClip.textData ?: return@forEach
                    val evalText = KeyframeEngine.evaluateClip(textClip, playheadMs)
                    val isCaption = textClip.label.startsWith("Sub") || td.wordHighlightEnabled || td.fontSize <= 22f
                    val isOutlineCaption = isCaption && (td.captionStyle == CaptionStyle.OUTLINE || td.captionStyle == CaptionStyle.HORMOZI)
                    val isBoldCaption = isCaption && (td.captionStyle == CaptionStyle.BOLD || td.captionStyle == CaptionStyle.HORMOZI)
                    val isHormozi = isCaption && td.captionStyle == CaptionStyle.HORMOZI
                    val isKaraokeStyle = isCaption && (td.captionStyle == CaptionStyle.KARAOKE || td.animation == TextAnimation.KARAOKE)
                    val isNeonStyle = isCaption && td.captionStyle == CaptionStyle.NEON_GLOW
                    val displayRawText = if (td.isAllCaps || isBoldCaption || isHormozi) td.text.uppercase() else td.text
                    val resolvedFontFamily = remember(td.fontFamily, td.customFontPath) {
                        VideoFontCatalog.resolveComposeFontFamily(td)
                    }

                    val speakerAccent = when (td.speakerId) {
                        2 -> Color(0xFF2EEEDB)
                        3 -> Color(0xFFFFD56B)
                        4 -> Color(0xFFFF6EC7)
                        else -> StudioTokens.Accent
                    }
                    val captionAccent = when {
                        isHormozi -> Color(0xFFFFDF38)
                        isKaraokeStyle -> Color(0xFF2EEEDB)
                        isNeonStyle -> Color(td.glowColor)
                        td.speakerId > 1 -> speakerAccent
                        else -> StudioTokens.Accent
                    }
                    val captionBaseTextColor = when {
                        isHormozi || isOutlineCaption || isKaraokeStyle || isNeonStyle -> Color.White
                        isCaption && td.captionStyle == CaptionStyle.CLEAN -> StudioTokens.Bg
                        else -> Color(td.color)
                    }
                    val captionPillBg = when {
                        isOutlineCaption || isHormozi || isNeonStyle -> Color.Transparent
                        isKaraokeStyle || td.captionStyle == CaptionStyle.SPEAKER_TAG -> Color(0xCC0B0E17)
                        isCaption && td.captionStyle == CaptionStyle.CLEAN -> Color(0xF7FFFFFF)
                        td.fillMode == TextFillMode.VIDEO_MASK -> Color(0xD90A0D14)
                        else -> Color(td.backgroundColor)
                    }

                    val clipDurMs = textClip.durationMs.coerceAtLeast(1L)
                    val textElapsedMs = (playheadMs - textClip.startTimeMs).coerceAtLeast(0L)
                    val clipFrac = (textElapsedMs.toFloat() / clipDurMs.toFloat()).coerceIn(0f, 0.999f)
                    val textAnimDurMs = 520f
                    val textAnimRaw = when (td.animLoopMode) {
                        TextAnimLoopMode.OUT -> {
                            val rem = (clipDurMs - textElapsedMs).coerceAtLeast(0L)
                            (rem.toFloat() / textAnimDurMs).coerceIn(0f, 1f)
                        }
                        TextAnimLoopMode.LOOP, TextAnimLoopMode.FOLLOW_VOICE -> {
                            ((textElapsedMs % 900L).toFloat() / 900f).coerceIn(0f, 1f)
                        }
                        TextAnimLoopMode.IN -> (textElapsedMs.toFloat() / textAnimDurMs).coerceIn(0f, 1f)
                    }
                    val textAnimEaseOut = 1f - (1f - textAnimRaw) * (1f - textAnimRaw)

                    val allWords = remember(displayRawText) {
                        displayRawText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                    }
                    val activeWordIdx = if (allWords.isNotEmpty()) {
                        (clipFrac * allWords.size).toInt().coerceIn(0, allWords.lastIndex)
                    } else 0
                    val wordLocalPhase = if (allWords.isNotEmpty()) {
                        ((clipFrac * allWords.size) - activeWordIdx).coerceIn(0f, 1f)
                    } else 0f

                    val visibleRawText = remember(displayRawText, td.animation, textElapsedMs, activeWordIdx) {
                        when {
                            td.animation == TextAnimation.TYPEWRITER && displayRawText.isNotEmpty() -> {
                                val typeProgress = (textElapsedMs.toFloat() / (clipDurMs * 0.82f).coerceAtLeast(450f)).coerceIn(0f, 1f)
                                val count = (displayRawText.length * typeProgress).toInt().coerceIn(1, displayRawText.length)
                                displayRawText.substring(0, count)
                            }
                            td.animation == TextAnimation.POP_UP_WORDS && allWords.isNotEmpty() -> {
                                allWords.take(activeWordIdx + 1).joinToString(" ")
                            }
                            else -> displayRawText
                        }
                    }

                    var textAnimAlpha = 1f
                    var textAnimScale = 1f
                    var textAnimOffsetX = 0f
                    var textAnimOffsetY = 0f
                    var textAnimRotX = 0f
                    var textAnimRotZ = 0f

                    when (td.animation) {
                        TextAnimation.NONE, TextAnimation.TYPEWRITER -> Unit
                        TextAnimation.WORD_SYNC, TextAnimation.KARAOKE -> {
                            val wordPulse = kotlin.math.sin(wordLocalPhase * Math.PI).toFloat()
                            textAnimScale = 1f + 0.04f * wordPulse
                        }
                        TextAnimation.POP_UP_WORDS -> {
                            val popBounce = kotlin.math.sin(wordLocalPhase * Math.PI).toFloat()
                            textAnimScale = 0.94f + 0.14f * popBounce
                            textAnimOffsetY = -8f * popBounce
                        }
                        TextAnimation.FADE_IN -> {
                            textAnimAlpha = textAnimEaseOut
                        }
                        TextAnimation.SLIDE_UP -> {
                            textAnimAlpha = textAnimEaseOut
                            textAnimOffsetY = (1f - textAnimEaseOut) * 56f
                        }
                        TextAnimation.SLIDE_DOWN -> {
                            textAnimAlpha = textAnimEaseOut
                            textAnimOffsetY = -(1f - textAnimEaseOut) * 56f
                        }
                        TextAnimation.ZOOM -> {
                            textAnimAlpha = (textAnimRaw * 2.2f).coerceIn(0f, 1f)
                            val p = textAnimRaw - 1f
                            val overshoot = 2.1f
                            textAnimScale = (p * p * ((overshoot + 1f) * p + overshoot) + 1f).coerceAtLeast(0.2f)
                        }
                        TextAnimation.BOUNCE, TextAnimation.BOUNCING_BALL -> {
                            val beatBounce = abs(kotlin.math.sin(wordLocalPhase * Math.PI)).toFloat()
                            textAnimOffsetY = -14f * beatBounce
                            textAnimScale = 1f + 0.05f * beatBounce
                        }
                        TextAnimation.SHAKE -> {
                            val shakeEnv = kotlin.math.sin(wordLocalPhase * Math.PI).toFloat()
                            textAnimOffsetX = kotlin.math.sin(textElapsedMs * 0.09f) * 7f * shakeEnv
                            textAnimOffsetY = kotlin.math.cos(textElapsedMs * 0.11f) * 4f * shakeEnv
                            textAnimRotZ = kotlin.math.sin(textElapsedMs * 0.07f) * 1.8f * shakeEnv
                        }
                        TextAnimation.FOLLOW_VOICE -> {
                            val syllableWave = abs(kotlin.math.sin(wordLocalPhase * Math.PI)).toFloat()
                            textAnimScale = 0.96f + 0.14f * syllableWave
                            textAnimOffsetY = -10f * syllableWave
                        }
                        TextAnimation.DYNAMIC_POS -> {
                            val slot = ((textClip.startTimeMs / 900L) % 3L).toInt()
                            textAnimOffsetY = when (slot) {
                                0 -> 0f
                                1 -> -36f
                                else -> -18f
                            }
                            textAnimOffsetX = when (slot) {
                                0 -> 0f
                                1 -> -14f
                                else -> 14f
                            }
                        }
                        TextAnimation.EMPHASIS -> {
                            val curWord = allWords.getOrNull(activeWordIdx)?.trim(',', '.', '!', '?').orEmpty()
                            val isEmph = td.emphasisWords.any { it.equals(curWord, ignoreCase = true) } ||
                                curWord.length >= 5
                            val pulse = kotlin.math.sin(wordLocalPhase * Math.PI).toFloat()
                            textAnimScale = if (isEmph) 1f + 0.16f * pulse else 1f + 0.04f * pulse
                        }
                        TextAnimation.ROLLING_3D -> {
                            val rollAngle = (1f - textAnimEaseOut) * 68f
                            textAnimRotX = rollAngle
                            textAnimOffsetY = (1f - textAnimEaseOut) * 24f
                        }
                    }

                    if (td.dynamicPositionEnabled && td.animation != TextAnimation.DYNAMIC_POS) {
                        val slot = ((textClip.startTimeMs / 1000L) % 3L).toInt()
                        textAnimOffsetY += if (slot == 1) -28f else if (slot == 2) -14f else 0f
                    }
                    if (td.followObjectTracking) {
                        textAnimOffsetX += kotlin.math.sin(playheadMs * 0.0018f) * 18f
                        textAnimOffsetY += kotlin.math.cos(playheadMs * 0.0014f) * 10f
                    }

                    val baseFontSizeSp = (td.fontSize * 0.64f).coerceAtLeast(10f)
                    val styledText = remember(
                        td, visibleRawText, playheadMs, textClip.startTimeMs, textClip.durationMs,
                        isCaption, isOutlineCaption, isHormozi, isKaraokeStyle, captionBaseTextColor, captionAccent
                    ) {
                        val useWordSync = td.wordHighlightEnabled ||
                            td.animation == TextAnimation.WORD_SYNC ||
                            td.animation == TextAnimation.KARAOKE ||
                            td.animation == TextAnimation.POP_UP_WORDS ||
                            td.animation == TextAnimation.EMPHASIS ||
                            td.animation == TextAnimation.BOUNCING_BALL ||
                            td.animation == TextAnimation.FOLLOW_VOICE ||
                            isKaraokeStyle || isHormozi

                        if (useWordSync) {
                            val words = visibleRawText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                            if (words.isNotEmpty()) {
                                val activeClamped = activeWordIdx.coerceIn(0, words.lastIndex)
                                buildAnnotatedString {
                                    words.forEachIndexed { idx, word ->
                                        if (idx > 0) append(" ")
                                        val cleanWord = word.trim(',', '.', '!', '?')
                                        val isEmphasisWord = (td.animation == TextAnimation.EMPHASIS || isHormozi) &&
                                            (td.emphasisWords.any { it.equals(cleanWord, ignoreCase = true) } ||
                                                (td.emphasisWords.isEmpty() && cleanWord.length >= 5))

                                        val emphSize = if (isEmphasisWord) (baseFontSizeSp * 1.24f).sp else TextUnit.Unspecified
                                        when {
                                            idx == activeClamped -> {
                                                if (isKaraokeStyle && word.length > 1) {
                                                    val filledChars = (word.length * wordLocalPhase).toInt().coerceIn(1, word.length)
                                                    withStyle(
                                                        SpanStyle(
                                                            color = captionAccent,
                                                            fontSize = emphSize,
                                                            fontWeight = FontWeight.Black
                                                        )
                                                    ) {
                                                        append(word.substring(0, filledChars))
                                                    }
                                                    if (filledChars < word.length) {
                                                        withStyle(
                                                            SpanStyle(
                                                                color = captionBaseTextColor.copy(alpha = 0.72f),
                                                                fontSize = emphSize,
                                                                fontWeight = FontWeight.ExtraBold
                                                            )
                                                        ) {
                                                            append(word.substring(filledChars))
                                                        }
                                                    }
                                                } else {
                                                    withStyle(
                                                        SpanStyle(
                                                            color = if (isHormozi && isEmphasisWord) Color(0xFF00E676) else captionAccent,
                                                            fontSize = emphSize,
                                                            fontWeight = FontWeight.Black
                                                        )
                                                    ) {
                                                        append(word)
                                                    }
                                                }
                                            }
                                            idx < activeClamped -> {
                                                withStyle(
                                                    SpanStyle(
                                                        color = if (isKaraokeStyle) captionAccent.copy(alpha = 0.92f) else captionBaseTextColor,
                                                        fontSize = emphSize,
                                                        fontWeight = if (isBoldCaption || isEmphasisWord) FontWeight.ExtraBold else FontWeight.SemiBold
                                                    )
                                                ) {
                                                    append(word)
                                                }
                                            }
                                            else -> {
                                                withStyle(
                                                    SpanStyle(
                                                        color = captionBaseTextColor.copy(alpha = 0.62f),
                                                        fontSize = emphSize,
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
                                buildAnnotatedString { append(visibleRawText) }
                            }
                        } else {
                            buildAnnotatedString { append(visibleRawText) }
                        }
                    }

                    val isThisTextSelected = selectedClip?.id == textClip.id
                    val pillRadius = if (isCaption) StudioTokens.PillRadius else 10.dp
                    val curveRotation = if (td.isCurved || abs(td.curveAngle) > 1f) {
                        (td.curveAngle.takeIf { abs(it) > 1f } ?: 14f) * 0.08f
                    } else 0f

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(if (isCaption) Alignment.BottomCenter else Alignment.Center)
                            .padding(horizontal = 14.dp, vertical = if (isCaption) 14.dp else 16.dp)
                            .graphicsLayer {
                                translationX = evalText.positionX * 150f + textAnimOffsetX
                                translationY = evalText.positionY * 150f + textAnimOffsetY
                                scaleX = evalText.scaleX * textAnimScale
                                scaleY = evalText.scaleY * textAnimScale
                                rotationX = textAnimRotX
                                rotationZ = evalText.rotation + textAnimRotZ + curveRotation
                                alpha = (evalText.opacity * textAnimAlpha * td.textOpacity).coerceIn(0f, 1f)
                                transformOrigin = TransformOrigin.Center
                            }
                            .pointerInput(textClip.id) {
                                detectTransformGestures { _, pan, zoom, rotation ->
                                    onSelectTextClip?.invoke(textClip.id)
                                    onTransformGesture?.invoke(
                                        textClip.id,
                                        pan.x / 150f,
                                        pan.y / 150f,
                                        zoom,
                                        rotation
                                    )
                                }
                            }
                            .clip(RoundedCornerShape(pillRadius))
                            .background(captionPillBg)
                            .border(
                                width = when {
                                    isThisTextSelected -> 1.5.dp
                                    td.fillMode == TextFillMode.VIDEO_MASK -> 1.dp
                                    else -> 0.dp
                                },
                                color = when {
                                    isThisTextSelected -> captionAccent
                                    td.fillMode == TextFillMode.VIDEO_MASK -> Color.White.copy(alpha = 0.35f)
                                    else -> Color.Transparent
                                },
                                shape = RoundedCornerShape(pillRadius)
                            )
                            .padding(
                                horizontal = if (isCaption) 14.dp else 10.dp,
                                vertical = if (isCaption) 7.dp else 6.dp
                            )
                    ) {
                        val effectiveShadow = when {
                            td.glowIntensity > 0.05f || isNeonStyle -> Shadow(
                                color = Color(td.glowColor).copy(alpha = td.glowIntensity.coerceIn(0.45f, 1f)),
                                offset = Offset.Zero,
                                blurRadius = (12f + td.glowIntensity * 18f)
                            )
                            isOutlineCaption || isHormozi || td.outlineWidth > 0.5f -> Shadow(
                                color = Color(td.outlineColor),
                                offset = Offset(1.5f, 2f),
                                blurRadius = (td.outlineWidth * 1.8f).coerceIn(4f, 12f)
                            )
                            td.shadowRadius > 0.1f -> Shadow(
                                color = Color(td.shadowColor),
                                offset = Offset(td.shadowDx, td.shadowDy),
                                blurRadius = td.shadowRadius
                            )
                            else -> null
                        }

                        val fillBrush = remember(td.fillMode, td.color, td.secondaryColor) {
                            if (td.fillMode == TextFillMode.GRADIENT) {
                                Brush.linearGradient(
                                    colors = listOf(Color(td.color), Color(td.secondaryColor))
                                )
                            } else null
                        }

                        val baseTextStyle = TextStyle(
                            color = captionBaseTextColor,
                            fontFamily = if (isCaption && td.fontStyleId.isBlank() && td.customFontPath.isNullOrBlank() && !SubtitleParser.containsKhmerScript(td.text)) FigtreeFamily else resolvedFontFamily,
                            fontSize = baseFontSizeSp.sp,
                            letterSpacing = td.letterSpacing.sp,
                            lineHeight = (td.fontSize * 0.86f * td.lineSpacing.coerceIn(0.75f, 2.0f)).sp,
                            fontWeight = FontWeight(if (isBoldCaption || isHormozi) 900 else td.fontWeight.coerceIn(100, 900)),
                            fontStyle = if (td.isItalic) FontStyle.Italic else FontStyle.Normal,
                            shadow = effectiveShadow,
                            textAlign = when (td.alignment) {
                                TextAlignment.LEFT -> TextAlign.Start
                                TextAlignment.CENTER -> TextAlign.Center
                                TextAlignment.RIGHT -> TextAlign.End
                            }
                        )
                        val coreTextStyle = if (fillBrush != null) {
                            baseTextStyle.copy(brush = fillBrush)
                        } else {
                            baseTextStyle
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            // Speaker Detection Badge
                            if (td.speakerLabel.isNotBlank() || td.captionStyle == CaptionStyle.SPEAKER_TAG) {
                                val badgeText = td.speakerLabel.ifBlank { "Speaker ${td.speakerId}" }
                                Text(
                                    text = badgeText.uppercase(),
                                    style = typography.mono.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                                    color = speakerAccent,
                                    modifier = Modifier
                                        .padding(bottom = 3.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(speakerAccent.copy(alpha = 0.16f))
                                        .padding(horizontal = 6.dp, vertical = 1.5.dp)
                                )
                            }

                            // Bouncing Ball Karaoke Indicator above active word
                            if (td.animation == TextAnimation.BOUNCING_BALL && allWords.isNotEmpty()) {
                                val ballProgress = ((activeWordIdx + wordLocalPhase) / allWords.size.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                                val ballBounceY = abs(kotlin.math.sin(wordLocalPhase * Math.PI)).toFloat()
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth(0.72f)
                                        .height(14.dp)
                                ) {
                                    val x = size.width * (0.1f + 0.8f * ballProgress)
                                    val y = size.height - (ballBounceY * (size.height - 4.dp.toPx())) - 2.dp.toPx()
                                    drawCircle(
                                        color = captionAccent,
                                        radius = 4.dp.toPx(),
                                        center = Offset(x, y)
                                    )
                                }
                            }

                            Box(contentAlignment = Alignment.Center) {
                                // 3D Text Extrusion Depth Stack
                                if (td.depth3d > 0.5f) {
                                    val layers = (td.depth3d.toInt()).coerceIn(2, 6)
                                    for (layer in layers downTo 1) {
                                        Text(
                                            text = visibleRawText,
                                            style = baseTextStyle.copy(
                                                color = Color(td.depth3dColor).copy(alpha = 0.85f),
                                                shadow = null
                                            ),
                                            modifier = Modifier.offset(
                                                x = (layer * 0.9f).dp,
                                                y = (layer * 0.9f).dp
                                            )
                                        )
                                    }
                                }

                                // Outline / Stroke layer when outlineWidth > 0
                                if (td.outlineWidth > 0.4f || isOutlineCaption || isHormozi) {
                                    val strokeCol = Color(td.outlineColor)
                                    val off = (td.outlineWidth * 0.35f).coerceIn(0.8f, 2.2f).dp
                                    Text(
                                        text = visibleRawText,
                                        style = baseTextStyle.copy(color = strokeCol, shadow = null),
                                        modifier = Modifier.offset(x = -off, y = -off)
                                    )
                                    Text(
                                        text = visibleRawText,
                                        style = baseTextStyle.copy(color = strokeCol, shadow = null),
                                        modifier = Modifier.offset(x = off, y = off)
                                    )
                                }

                                // Primary Foreground Text
                                Text(
                                    text = styledText,
                                    style = coreTextStyle
                                )
                            }

                            // Text Reflection (Mirrored vertical reflection below text)
                            if (td.reflectionEnabled) {
                                Text(
                                    text = styledText,
                                    style = coreTextStyle.copy(shadow = null),
                                    modifier = Modifier
                                        .padding(top = 1.dp)
                                        .graphicsLayer {
                                            scaleY = -0.68f
                                            alpha = td.reflectionAlpha.coerceIn(0.1f, 0.7f)
                                        }
                                )
                            }
                        }
                    }
                }

                // Interactive On-Canvas Crop Box Overlay (drag corners/edges directly by hand!)
                if (activeToolPanel == ToolPanel.CROP && activeVideoClip != null && onCropGesture != null) {
                    InteractiveCropOverlay(
                        clip = activeVideoClip,
                        accentColor = colors.teal,
                        onCropChange = { l, t, r, b -> onCropGesture(activeVideoClip.id, l, t, r, b) },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Subtle center-snap crosshairs when directly transforming a clip on canvas
                if ((activeToolPanel == ToolPanel.TRANSFORM || activeToolPanel == ToolPanel.OVERLAY) && selectedClip != null) {
                    val isCenteredX = abs(selectedClip.transform.positionX) < 0.015f
                    val isCenteredY = abs(selectedClip.transform.positionY) < 0.015f
                    if (isCenteredX || isCenteredY) {
                        Canvas(Modifier.fillMaxSize()) {
                            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                            if (isCenteredX) {
                                drawLine(
                                    color = colors.teal.copy(alpha = 0.7f),
                                    start = Offset(size.width / 2f, 0f),
                                    end = Offset(size.width / 2f, size.height),
                                    strokeWidth = 1.5f,
                                    pathEffect = dash
                                )
                            }
                            if (isCenteredY) {
                                drawLine(
                                    color = colors.teal.copy(alpha = 0.7f),
                                    start = Offset(0f, size.height / 2f),
                                    end = Offset(size.width, size.height / 2f),
                                    strokeWidth = 1.5f,
                                    pathEffect = dash
                                )
                            }
                        }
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

                // Active Mode / Look / Compare Pill in Top-Left
                val activeGestureHint = when (activeToolPanel) {
                    ToolPanel.CROP -> "DRAG CROP HANDLES"
                    ToolPanel.MASK -> "DRAG · PINCH MASK"
                    ToolPanel.TRANSFORM, ToolPanel.OVERLAY -> "DRAG · PINCH · ROTATE"
                    ToolPanel.TEXT, ToolPanel.CAPTIONS -> "DRAG TEXT ON STAGE"
                    else -> null
                }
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
                } else if (activeGestureHint != null && activeVideoClip != null) {
                    Text(
                        text = activeGestureHint,
                        style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.teal.copy(alpha = 0.82f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                } else if (activeVideoClip != null && activeVideoClip.colorPreset != ColorPreset.NONE) {
                    Text(
                        text = "${activeVideoClip.colorPreset.label.uppercase()} ${(activeVideoClip.filterIntensity * 100).toInt()}%",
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

                // Subtle centered translucent Play overlay when paused (matches clean studio mockup)
                if (!isPlaying && activeVideoClip != null && activeToolPanel == ToolPanel.NONE) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.42f))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                            .clickable {
                                haptic(AurisHaptics.CLICK)
                                onPlayPause()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }

            // Top-right preview controls: Before/After Split & Hold-to-Compare are always accessible when a clip is active
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (activeVideoClip != null) {
                    // 1. Tap to toggle interactive Before/After Split Screen wipe
                    PreviewGlassPill(
                        icon = Icons.Outlined.VerticalSplit,
                        contentDescription = "Toggle Before / After Split",
                        active = showBeforeAfterSplit,
                        activeColor = Color(0xFFFFB020),
                        onClick = {
                            haptic(AurisHaptics.TICK)
                            onToggleBeforeAfterSplit()
                        }
                    )

                    // 2. Hold to compare full-frame Before (Original) vs After (Edited)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isComparing) colors.accent else colors.surfaceElevated.copy(alpha = 0.82f))
                            .border(
                                1.dp,
                                if (isComparing) colors.accent else colors.borderSubtle,
                                RoundedCornerShape(10.dp)
                            )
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
                            .testTag("preview_hold_to_compare_button")
                    ) {
                        Icon(
                            Icons.Outlined.Compare,
                            contentDescription = "Hold to Compare Before / After",
                            tint = if (isComparing) Color.White else colors.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (showUtilityControls) {
                    PreviewGlassPill(
                        icon = if (isMuted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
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

        // ── Calm Studio Transport Bar (Tabular Timecode · 52dp Play · Undo/Redo/Fullscreen) ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Crisp tabular timecode
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = formatTimecode(playheadMs),
                    style = typography.mono.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1
                )
                Text(
                    text = formatTimecode(project?.duration ?: 0L),
                    style = typography.mono.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                    color = colors.textSecondary,
                    maxLines = 1
                )
            }

            // Center: Transport cluster with 52dp Play button & 44dp step targets
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = { haptic(AurisHaptics.TICK); onStepBack() },
                    modifier = Modifier.size(StudioTokens.MinTouchTarget)
                ) {
                    Icon(
                        Icons.Filled.SkipPrevious,
                        contentDescription = "Step back",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                val playInteraction = remember { MutableInteractionSource() }
                val playPressed by playInteraction.collectIsPressedAsState()
                val playScale by animateFloatAsState(
                    targetValue = if (playPressed && !reducedMotion) 0.92f else 1f,
                    animationSpec = tween(if (reducedMotion) 0 else 160),
                    label = "playBtnScale"
                )
                Box(
                    modifier = Modifier
                        .size(StudioTokens.PlayBtnSize)
                        .scale(playScale)
                        .clip(CircleShape)
                        .background(if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised)
                        .border(1.dp, if (colors.isLight) colors.borderSubtle else StudioTokens.Line, CircleShape)
                        .clickable(
                            interactionSource = playInteraction,
                            indication = ripple(color = StudioTokens.Accent.copy(alpha = 0.25f))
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
                        tint = colors.textPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                IconButton(
                    onClick = { haptic(AurisHaptics.TICK); onStepForward() },
                    modifier = Modifier.size(StudioTokens.MinTouchTarget)
                ) {
                    Icon(
                        Icons.Filled.SkipNext,
                        contentDescription = "Step forward",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Right: Undo, Redo, Fullscreen (all 44dp min targets)
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { haptic(AurisHaptics.TICK); onUndo() },
                    enabled = canUndo,
                    modifier = Modifier.size(40.dp).testTag("preview_undo_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Undo,
                        contentDescription = "Undo",
                        tint = if (canUndo) colors.textPrimary else colors.textDisabled,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = { haptic(AurisHaptics.TICK); onRedo() },
                    enabled = canRedo,
                    modifier = Modifier.size(40.dp).testTag("preview_redo_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Redo,
                        contentDescription = "Redo",
                        tint = if (canRedo) colors.textPrimary else colors.textDisabled,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = { haptic(AurisHaptics.TICK); onToggleFullscreen() },
                    modifier = Modifier.size(40.dp).testTag("preview_fullscreen_button")
                ) {
                    Icon(
                        if (isFullscreen) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                        contentDescription = "Fullscreen preview",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun InteractiveCropOverlay(
    clip: Clip,
    accentColor: Color,
    onCropChange: (left: Float, top: Float, right: Float, bottom: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestClip by rememberUpdatedState(clip)
    val latestCallback by rememberUpdatedState(onCropChange)
    var activeEdge by remember { mutableStateOf<String?>(null) }

    Canvas(
        modifier = modifier.pointerInput(clip.id) {
            detectDragGestures(
                onDragStart = { start ->
                    val w = size.width.coerceAtLeast(1).toFloat()
                    val h = size.height.coerceAtLeast(1).toFloat()
                    val tr = latestClip.transform
                    val lPx = tr.cropLeft * w
                    val rPx = (1f - tr.cropRight) * w
                    val tPx = tr.cropTop * h
                    val bPx = (1f - tr.cropBottom) * h
                    val nearL = abs(start.x - lPx) < 60f
                    val nearR = abs(start.x - rPx) < 60f
                    val nearT = abs(start.y - tPx) < 60f
                    val nearB = abs(start.y - bPx) < 60f
                    activeEdge = when {
                        nearL && nearT -> "TL"
                        nearR && nearT -> "TR"
                        nearL && nearB -> "BL"
                        nearR && nearB -> "BR"
                        nearL -> "L"
                        nearR -> "R"
                        nearT -> "T"
                        nearB -> "B"
                        else -> "MOVE"
                    }
                },
                onDragEnd = { activeEdge = null },
                onDragCancel = { activeEdge = null },
                onDrag = { change, dragAmount ->
                    change.consume()
                    val w = size.width.coerceAtLeast(1).toFloat()
                    val h = size.height.coerceAtLeast(1).toFloat()
                    val dx = dragAmount.x / w
                    val dy = dragAmount.y / h
                    val tr = latestClip.transform
                    var l = tr.cropLeft
                    var r = tr.cropRight
                    var t = tr.cropTop
                    var b = tr.cropBottom

                    when (activeEdge) {
                        "L" -> l = (l + dx).coerceIn(0f, (0.85f - r).coerceAtMost(0.45f))
                        "R" -> r = (r - dx).coerceIn(0f, (0.85f - l).coerceAtMost(0.45f))
                        "T" -> t = (t + dy).coerceIn(0f, (0.85f - b).coerceAtMost(0.45f))
                        "B" -> b = (b - dy).coerceIn(0f, (0.85f - t).coerceAtMost(0.45f))
                        "TL" -> {
                            l = (l + dx).coerceIn(0f, (0.85f - r).coerceAtMost(0.45f))
                            t = (t + dy).coerceIn(0f, (0.85f - b).coerceAtMost(0.45f))
                        }
                        "TR" -> {
                            r = (r - dx).coerceIn(0f, (0.85f - l).coerceAtMost(0.45f))
                            t = (t + dy).coerceIn(0f, (0.85f - b).coerceAtMost(0.45f))
                        }
                        "BL" -> {
                            l = (l + dx).coerceIn(0f, (0.85f - r).coerceAtMost(0.45f))
                            b = (b - dy).coerceIn(0f, (0.85f - t).coerceAtMost(0.45f))
                        }
                        "BR" -> {
                            r = (r - dx).coerceIn(0f, (0.85f - l).coerceAtMost(0.45f))
                            b = (b - dy).coerceIn(0f, (0.85f - t).coerceAtMost(0.45f))
                        }
                        "MOVE" -> {
                            val clampedDx = dx.coerceIn(-l, r)
                            val clampedDy = dy.coerceIn(-t, b)
                            l = (l + clampedDx).coerceIn(0f, 0.45f)
                            r = (r - clampedDx).coerceIn(0f, 0.45f)
                            t = (t + clampedDy).coerceIn(0f, 0.45f)
                            b = (b - clampedDy).coerceIn(0f, 0.45f)
                        }
                    }
                    latestCallback(l, t, r, b)
                }
            )
        }
    ) {
        val tr = clip.transform
        val left = tr.cropLeft * size.width
        val right = (1f - tr.cropRight) * size.width
        val top = tr.cropTop * size.height
        val bottom = (1f - tr.cropBottom) * size.height
        val cropW = (right - left).coerceAtLeast(10f)
        val cropH = (bottom - top).coerceAtLeast(10f)
        val scrim = Color.Black.copy(alpha = 0.58f)

        // Dimmed outside regions
        drawRect(scrim, Offset.Zero, Size(size.width, top))
        drawRect(scrim, Offset(0f, bottom), Size(size.width, size.height - bottom))
        drawRect(scrim, Offset(0f, top), Size(left, cropH))
        drawRect(scrim, Offset(right, top), Size(size.width - right, cropH))

        // Rule of thirds grid
        val gridColor = Color.White.copy(alpha = 0.35f)
        for (i in 1..2) {
            val gx = left + cropW * (i / 3f)
            val gy = top + cropH * (i / 3f)
            drawLine(gridColor, Offset(gx, top), Offset(gx, bottom), strokeWidth = 1f)
            drawLine(gridColor, Offset(left, gy), Offset(right, gy), strokeWidth = 1f)
        }

        // Crop frame border
        drawRect(
            color = accentColor,
            topLeft = Offset(left, top),
            size = Size(cropW, cropH),
            style = Stroke(width = 2.dp.toPx())
        )

        // Tactile L-corner handles
        val len = 18.dp.toPx()
        val stroke = 3.5.dp.toPx()
        // TL
        drawLine(Color.White, Offset(left, top), Offset(left + len, top), strokeWidth = stroke)
        drawLine(Color.White, Offset(left, top), Offset(left, top + len), strokeWidth = stroke)
        // TR
        drawLine(Color.White, Offset(right, top), Offset(right - len, top), strokeWidth = stroke)
        drawLine(Color.White, Offset(right, top), Offset(right, top + len), strokeWidth = stroke)
        // BL
        drawLine(Color.White, Offset(left, bottom), Offset(left + len, bottom), strokeWidth = stroke)
        drawLine(Color.White, Offset(left, bottom), Offset(left, bottom - len), strokeWidth = stroke)
        // BR
        drawLine(Color.White, Offset(right, bottom), Offset(right - len, bottom), strokeWidth = stroke)
        drawLine(Color.White, Offset(right, bottom), Offset(right, bottom - len), strokeWidth = stroke)
    }
}

@Composable
private fun LiveCustomMaskOverlay(
    clip: Clip,
    showGuide: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val cx = clip.maskCenterX.coerceIn(0.05f, 0.95f)
    val cy = clip.maskCenterY.coerceIn(0.05f, 0.95f)
    val sc = clip.maskScale.coerceIn(0.2f, 1.5f)
    val feath = clip.maskFeather.coerceIn(0f, 1f)
    val rot = clip.maskRotation

    Canvas(modifier = modifier.graphicsLayer { rotationZ = rot }) {
        val center = Offset(size.width * cx, size.height * cy)
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)

        when (clip.maskShape) {
            MaskShape.CIRCLE -> {
                val radius = (size.minDimension * 0.45f * sc).coerceAtLeast(16f)
                val outerRadius = radius + (size.minDimension * 0.25f * feath)
                val maskBrush = Brush.radialGradient(
                    0.0f to Color.Transparent,
                    (radius / outerRadius.coerceAtLeast(radius + 1f)).coerceIn(0.05f, 0.98f) to Color.Transparent,
                    1.0f to Color.Black.copy(alpha = 0.92f),
                    center = center,
                    radius = outerRadius.coerceAtLeast(radius + 1f)
                )
                drawRect(brush = maskBrush)
                if (showGuide) {
                    drawCircle(accentColor, radius = radius, center = center, style = Stroke(2.dp.toPx(), pathEffect = dash))
                    drawCircle(accentColor, radius = 5.dp.toPx(), center = center)
                }
            }
            MaskShape.CINEMA_BAR -> {
                val openHeight = (size.height * 0.72f * sc).coerceIn(size.height * 0.2f, size.height * 0.96f)
                val topH = (center.y - openHeight / 2f).coerceIn(0f, size.height)
                val botY = (center.y + openHeight / 2f).coerceIn(0f, size.height)
                drawRect(Color.Black, topLeft = Offset.Zero, size = Size(size.width, topH))
                drawRect(Color.Black, topLeft = Offset(0f, botY), size = Size(size.width, (size.height - botY).coerceAtLeast(0f)))
                if (showGuide) {
                    drawLine(accentColor, Offset(0f, topH), Offset(size.width, topH), strokeWidth = 2.dp.toPx(), pathEffect = dash)
                    drawLine(accentColor, Offset(0f, botY), Offset(size.width, botY), strokeWidth = 2.dp.toPx(), pathEffect = dash)
                }
            }
            MaskShape.SPLIT_H -> {
                val splitY = center.y.coerceIn(0f, size.height)
                val featherPx = size.height * 0.25f * feath
                if (featherPx > 2f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black),
                            startY = (splitY - featherPx).coerceAtLeast(0f),
                            endY = (splitY + featherPx).coerceAtMost(size.height)
                        ),
                        topLeft = Offset(0f, (splitY - featherPx).coerceAtLeast(0f)),
                        size = Size(size.width, size.height)
                    )
                } else {
                    drawRect(Color.Black, topLeft = Offset(0f, splitY), size = Size(size.width, (size.height - splitY).coerceAtLeast(0f)))
                }
                if (showGuide) {
                    drawLine(accentColor, Offset(0f, splitY), Offset(size.width, splitY), strokeWidth = 2.dp.toPx(), pathEffect = dash)
                    drawCircle(accentColor, radius = 5.dp.toPx(), center = Offset(size.width / 2f, splitY))
                }
            }
            MaskShape.HEART_VIGNETTE -> {
                val r = (size.maxDimension * 0.65f * sc).coerceAtLeast(40f)
                drawRect(
                    brush = Brush.radialGradient(
                        0f to Color.Transparent,
                        (0.35f * (1f - feath * 0.5f)).coerceIn(0.1f, 0.7f) to Color.Transparent,
                        1f to Color.Black.copy(alpha = (0.72f + feath * 0.24f).coerceAtMost(0.95f)),
                        center = center,
                        radius = r
                    )
                )
                if (showGuide) {
                    drawCircle(accentColor, radius = r * 0.55f, center = center, style = Stroke(2.dp.toPx(), pathEffect = dash))
                }
            }
            MaskShape.ROUNDED -> {
                if (showGuide) {
                    drawRect(accentColor, style = Stroke(2.dp.toPx(), pathEffect = dash))
                }
            }
            MaskShape.NONE -> Unit
        }
    }
}

@Composable
private fun LiveFilterLookOverlay(
    preset: ColorPreset,
    grade: ColorGrade,
    intensity: Float = 1f,
    isImageClip: Boolean,
    modifier: Modifier = Modifier
) {
    val k = intensity.coerceIn(0f, 1f)
    val effGrade = remember(grade) { ProColorAndLutEngine.estimatePreviewColorAdjustment(grade) }
    Box(modifier = modifier) {
        // Curated preset look washes scaled by user's custom Filter Intensity
        if (k > 0.01f) {
            when (preset) {
                ColorPreset.VIVID -> {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        Color(0xFFFF3D9A).copy(alpha = 0.16f * k),
                                        Color(0xFF00E5FF).copy(alpha = 0.12f * k)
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
                                        Color(0xFF0C3E4A).copy(alpha = 0.22f * k),
                                        Color(0xFFFF8C2E).copy(alpha = 0.15f * k)
                                    )
                                )
                            )
                    )
                }
                ColorPreset.WARM -> {
                    Box(Modifier.fillMaxSize().background(Color(0xFFFF9E2C).copy(alpha = 0.22f * k)))
                }
                ColorPreset.COOL -> {
                    Box(Modifier.fillMaxSize().background(Color(0xFF2490FF).copy(alpha = 0.22f * k)))
                }
                ColorPreset.VINTAGE -> {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0xFFD6A56B).copy(alpha = 0.22f * k),
                                        Color(0xFF4E3359).copy(alpha = 0.17f * k)
                                    )
                                )
                            )
                    )
                }
                ColorPreset.BW -> {
                    if (!isImageClip) {
                        Box(Modifier.fillMaxSize().background(Color(0xFF1C1C22).copy(alpha = 0.40f * k)))
                    }
                }
                ColorPreset.MOODY -> {
                    Box(Modifier.fillMaxSize().background(Color(0xFF161428).copy(alpha = 0.25f * k)))
                }
                ColorPreset.CRISP -> {
                    Box(Modifier.fillMaxSize().background(Color(0xFFE8F4FF).copy(alpha = 0.08f * k)))
                }
                ColorPreset.NONE -> Unit
            }
        }

        // Custom slider, 8-channel HSL, and .cube 3D LUT live preview wash
        val bright = ((effGrade.brightness + effGrade.exposure * 0.5f) * k).coerceIn(-1f, 1f)
        if (bright > 0.02f) {
            Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = (bright * 0.34f).coerceIn(0f, 0.42f))))
        } else if (bright < -0.02f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (-bright * 0.45f).coerceIn(0f, 0.52f))))
        }

        if (preset == ColorPreset.NONE || grade.hasLut() || grade.hasHslAdjustments()) {
            if (effGrade.temperature > 0.04f) {
                Box(Modifier.fillMaxSize().background(Color(0xFFFF9800).copy(alpha = (effGrade.temperature * 0.22f).coerceIn(0f, 0.32f))))
            } else if (effGrade.temperature < -0.04f) {
                Box(Modifier.fillMaxSize().background(Color(0xFF2196F3).copy(alpha = (-effGrade.temperature * 0.22f).coerceIn(0f, 0.32f))))
            }
            if (effGrade.tint > 0.04f) {
                Box(Modifier.fillMaxSize().background(Color(0xFF4CAF50).copy(alpha = (effGrade.tint * 0.16f).coerceIn(0f, 0.24f))))
            } else if (effGrade.tint < -0.04f) {
                Box(Modifier.fillMaxSize().background(Color(0xFFE040FB).copy(alpha = (-effGrade.tint * 0.16f).coerceIn(0f, 0.24f))))
            }
            if (effGrade.saturation < -0.5f && !isImageClip) {
                Box(Modifier.fillMaxSize().background(Color(0xFF222228).copy(alpha = (-effGrade.saturation * 0.45f).coerceIn(0f, 0.55f))))
            }
        }

        if (effGrade.fade > 0.04f) {
            Box(Modifier.fillMaxSize().background(Color(0xFF2B2838).copy(alpha = (effGrade.fade * 0.35f * k).coerceIn(0f, 0.38f))))
        }

        if (effGrade.vignette > 0.05f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = (effGrade.vignette * 0.72f * k).coerceIn(0f, 0.82f))
                            )
                        )
                    )
            )
        }
    }
}

@Composable
private fun LiveVfxEffectsOverlay(
    clip: Clip,
    playheadMs: Long,
    evaluated: com.auriscut.app.engine.EvaluatedClipState? = null,
    previewQuality: PreviewQuality = PreviewQuality.BALANCED,
    splitHalfOnly: Boolean = false,
    modifier: Modifier = Modifier
) {
    val mb = clip.effectiveMotionBlur()
    val localMs = (playheadMs - clip.startTimeMs).coerceAtLeast(0L)
    val motionVector = remember(clip, localMs) {
        if (clip.type == ClipType.VIDEO && mb.isActive) {
            MotionBlurFrameEngine.resolveMotionVectorAt(clip, localMs)
        } else null
    }
    val evalStrength = if (clip.type == ClipType.VIDEO && mb.isActive) {
        evaluated?.motionBlurStrength ?: mb.effectiveBlur
    } else 0f
    val evalAngle = evaluated?.motionBlurAngle ?: mb.angleDeg
    val evalZoom = if (clip.type == ClipType.VIDEO && mb.isActive) {
        evaluated?.motionBlurZoom ?: mb.zoomBlur
    } else 0f

    val shutterScale = (mb.shutterAngle / 180f).coerceIn(0.25f, 2f)
    val passCount = mb.resolvedPasses.count.coerceIn(1, 6)
    val passBoost = 1f + (passCount - 1) * 0.16f
    val velResp = if (motionVector != null) {
        1f + (motionVector.magnitude - 0.5f).coerceIn(-0.4f, 1.8f) * mb.speedSensitivity
    } else 1f
    val blendWeight = mb.effectiveBlendWeight

    val mbStrength = maxOf(
        (evalStrength * mb.amount * blendWeight * velResp * passBoost).coerceIn(0f, 1.6f),
        clip.effects.firstOrNull { it.effectType == EffectType.MOTION_BLUR }?.intensity ?: 0f
    )
    val resolvedAngleDeg = when (mb.direction) {
        MotionBlurDirection.AUTO -> motionVector?.angleDeg ?: evalAngle
        MotionBlurDirection.HORIZONTAL -> 0f
        MotionBlurDirection.VERTICAL -> 90f
        MotionBlurDirection.DIAGONAL -> 45f + evalAngle
        MotionBlurDirection.RADIAL -> evalAngle
    }
    val dirRad = Math.toRadians(resolvedAngleDeg.toDouble())
    val dxDir = kotlin.math.cos(dirRad).toFloat()
    val dyDir = kotlin.math.sin(dirRad).toFloat()
    val resolvedTemporalDir = mb.resolvedDirection
    val startSpan = when (resolvedTemporalDir) {
        MotionBlurTemporalDirection.BOTH -> -1f
        MotionBlurTemporalDirection.FORWARD -> 0f
        MotionBlurTemporalDirection.BACKWARD -> -1.35f
    }
    val endSpan = when (resolvedTemporalDir) {
        MotionBlurTemporalDirection.BOTH -> 1f
        MotionBlurTemporalDirection.FORWARD -> 1.35f
        MotionBlurTemporalDirection.BACKWARD -> 0f
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val minDrawX = if (splitHalfOnly) cx else 0f

        // 1. Live Motion Blur directional / radial streaks preview (skipped completely when Blur == 0)
        if (mbStrength > 0.015f) {
            val qualityMult = previewQuality.blurScale
            if (mb.direction == MotionBlurDirection.RADIAL) {
                val rays = ((12 + passCount * 3) * qualityMult).toInt().coerceIn(10, 32)
                val innerR = minOf(w, h) * 0.18f
                val outerR = maxOf(w, h) * (0.55f + 0.2f * mbStrength)
                for (i in 0 until rays) {
                    val angle = (i.toFloat() / rays) * Math.PI * 2.0 + Math.toRadians(evalAngle.toDouble())
                    val cosA = kotlin.math.cos(angle).toFloat()
                    val sinA = kotlin.math.sin(angle).toFloat()
                    val sx = cx + cosA * innerR
                    val ex = cx + cosA * outerR
                    if (ex < minDrawX && sx < minDrawX) continue
                    drawLine(
                        color = Color.White.copy(alpha = (0.10f * mbStrength * blendWeight).coerceIn(0.02f, 0.22f)),
                        start = Offset(sx.coerceAtLeast(minDrawX), cy + sinA * innerR),
                        end = Offset(ex.coerceAtLeast(minDrawX), cy + sinA * outerR),
                        strokeWidth = (1.5f + mbStrength * 2.5f) * (0.7f + 0.5f * mb.smoothness)
                    )
                }
            } else {
                val streakLen = (w * 0.12f * mbStrength * shutterScale * qualityMult).coerceAtLeast(8f)
                val streakCount = ((8 + passCount * 3) * qualityMult).toInt().coerceIn(8, 28)
                val phaseShift = ((playheadMs % 400L) / 400f) * 0.12f
                for (i in 0 until streakCount) {
                    val t = (i.toFloat() / streakCount + phaseShift) % 1f
                    val sx = ((i * 73) % 100) / 100f * w
                    if (sx < minDrawX) continue
                    val sy = t * h
                    drawLine(
                        color = Color.White.copy(alpha = (0.09f * mbStrength * blendWeight).coerceIn(0.02f, 0.20f)),
                        start = Offset((sx + dxDir * streakLen * startSpan).coerceAtLeast(minDrawX), sy + dyDir * streakLen * startSpan),
                        end = Offset((sx + dxDir * streakLen * endSpan).coerceAtLeast(minDrawX), sy + dyDir * streakLen * endSpan),
                        strokeWidth = (1.4f + mbStrength * 2.8f) * (0.7f + 0.5f * mb.smoothness)
                    )
                }
            }
        }

        // 1b. Optional Zoom Motion Blur streaks
        if (evalZoom > 0.02f) {
            val rays = (16 + mb.sampling.samples / 2).coerceIn(14, 28)
            val innerR = minOf(w, h) * 0.16f
            val outerR = maxOf(w, h) * 0.72f
            for (i in 0 until rays) {
                val angle = (i.toFloat() / rays) * Math.PI * 2.0
                val cosA = kotlin.math.cos(angle).toFloat()
                val sinA = kotlin.math.sin(angle).toFloat()
                val ex = cx + cosA * outerR
                if (ex < minDrawX) continue
                drawLine(
                    color = Color.White.copy(alpha = (0.11f * evalZoom * mb.blend).coerceIn(0.02f, 0.22f)),
                    start = Offset((cx + cosA * innerR).coerceAtLeast(minDrawX), cy + sinA * innerR),
                    end = Offset(ex.coerceAtLeast(minDrawX), cy + sinA * outerR),
                    strokeWidth = (1.6f + evalZoom * 2.6f)
                )
            }
        }

        clip.effects.forEach { fx ->
            val k = fx.intensity.coerceIn(0f, 1f)
            if (k <= 0.02f) return@forEach
            when (fx.effectType) {
                EffectType.RADIAL_BLUR, EffectType.ZOOM_BLUR -> {
                    val rays = 24
                    val innerR = minOf(w, h) * 0.22f
                    val outerR = maxOf(w, h) * 0.72f
                    for (i in 0 until rays) {
                        val angle = (i.toFloat() / rays) * Math.PI * 2.0
                        val cosA = kotlin.math.cos(angle).toFloat()
                        val sinA = kotlin.math.sin(angle).toFloat()
                        drawLine(
                            color = Color.White.copy(alpha = 0.08f * k),
                            start = Offset(cx + cosA * innerR, cy + sinA * innerR),
                            end = Offset(cx + cosA * outerR, cy + sinA * outerR),
                            strokeWidth = 2.5f * k + 1f
                        )
                    }
                }

                EffectType.BLOOM, EffectType.GLOW, EffectType.DREAMY_HAZE -> {
                    val tint = when (fx.effectType) {
                        EffectType.DREAMY_HAZE -> Color(0xFFDCEBFF)
                        else -> Color(0xFFFFF6E5)
                    }
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(tint.copy(alpha = 0.24f * k), Color.Transparent),
                            center = Offset(cx, cy * 0.85f),
                            radius = maxOf(w, h) * 0.75f
                        )
                    )
                }

                EffectType.HALATION -> {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color(0xFFFF4D2E).copy(alpha = 0.22f * k)),
                            center = Offset(cx, cy),
                            radius = maxOf(w, h) * 0.68f
                        )
                    )
                }

                EffectType.LENS_FLARE, EffectType.LIGHT_LEAK -> {
                    val leakColor = if (fx.effectType == EffectType.LIGHT_LEAK) Color(0xFFFF7A2F) else Color(0xFFAAD4FF)
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(leakColor.copy(alpha = 0.34f * k), Color.Transparent),
                            start = Offset(0f, 0f),
                            end = Offset(w * 0.75f, h * 0.65f)
                        )
                    )
                    if (fx.effectType == EffectType.LENS_FLARE) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.22f * k),
                            radius = minOf(w, h) * 0.14f,
                            center = Offset(w * 0.32f, h * 0.28f),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }

                EffectType.CHROMATIC_ABERRATION, EffectType.RGB_SPLIT -> {
                    val edgeW = (6.dp.toPx() * k).coerceAtLeast(2f)
                    drawRect(Color(0xFF00E5FF).copy(alpha = 0.26f * k), Offset.Zero, Size(edgeW, h))
                    drawRect(Color(0xFFFF2E63).copy(alpha = 0.26f * k), Offset(w - edgeW, 0f), Size(edgeW, h))
                }

                EffectType.GLITCH, EffectType.DISTORTION -> {
                    val step = (playheadMs / 110L).toInt()
                    for (b in 0 until 4) {
                        val y = (((step * 37 + b * 89) % 100) / 100f) * h
                        val bh = (4.dp.toPx() + (b * 2).dp.toPx()) * k
                        drawRect(
                            color = if (b % 2 == 0) Color(0xFF00E5FF).copy(alpha = 0.22f * k) else Color(0xFFFF3366).copy(alpha = 0.18f * k),
                            topLeft = Offset(0f, y),
                            size = Size(w, bh)
                        )
                    }
                }

                EffectType.FLASH -> {
                    val pulse = kotlin.math.abs(kotlin.math.sin(playheadMs * 0.012)).toFloat()
                    drawRect(Color.White.copy(alpha = (pulse * pulse * 0.42f * k).coerceIn(0f, 0.45f)))
                }

                EffectType.VHS, EffectType.CRT_SCANLINE -> {
                    val lineGap = 4.dp.toPx()
                    var y = 0f
                    val alpha = (0.20f * k).coerceIn(0.04f, 0.28f)
                    while (y < h) {
                        drawLine(Color.Black.copy(alpha = alpha), Offset(0f, y), Offset(w, y), strokeWidth = 1.2f)
                        y += lineGap
                    }
                    if (fx.effectType == EffectType.VHS) {
                        val trackY = ((playheadMs % 2400L) / 2400f) * h
                        drawRect(Color.White.copy(alpha = 0.14f * k), Offset(0f, trackY), Size(w, 4.dp.toPx()))
                    }
                }

                EffectType.FILM_GRAIN, EffectType.NOISE -> {
                    val seed = (playheadMs / 60L).toInt()
                    val count = (45 * k).toInt().coerceIn(10, 60)
                    for (i in 0 until count) {
                        val gx = (((i * 97 + seed * 31) % 997) / 997f) * w
                        val gy = (((i * 53 + seed * 67) % 991) / 991f) * h
                        drawCircle(
                            color = if (i % 2 == 0) Color.White.copy(alpha = 0.22f * k) else Color.Black.copy(alpha = 0.22f * k),
                            radius = 1.2f,
                            center = Offset(gx, gy)
                        )
                    }
                }

                EffectType.EDGE_GLOW -> {
                    drawRect(
                        color = Color(0xFF6BA6FF).copy(alpha = 0.45f * k),
                        style = Stroke(width = (3.dp.toPx() * k).coerceAtLeast(1.5f))
                    )
                }

                else -> Unit
            }
        }
    }
}

private fun buildLiveColorFilter(grade: ColorGrade, preset: ColorPreset, intensity: Float = 1f): ColorFilter {
    val k = intensity.coerceIn(0f, 1f)
    val eff = ProColorAndLutEngine.estimatePreviewColorAdjustment(grade)
    val sat = if (preset == ColorPreset.BW) (1f - k).coerceIn(0f, 1f) else (1f + eff.saturation * k).coerceIn(0f, 2.2f)
    val cm = ColorMatrix().apply {
        setToSaturation(sat)
    }
    val contrast = (1f + eff.contrast * 0.6f * k).coerceIn(0.4f, 1.8f)
    val translate = (eff.brightness * 60f * k) + ((-0.5f * contrast + 0.5f) * 255f)
    val warmR = (1f + eff.temperature * 0.18f * k).coerceIn(0.75f, 1.25f)
    val tintG = (1f + eff.tint * 0.14f * k).coerceIn(0.78f, 1.25f)
    val coolB = (1f - eff.temperature * 0.18f * k).coerceIn(0.75f, 1.25f)

    val adjust = ColorMatrix(
        floatArrayOf(
            contrast * warmR, 0f, 0f, 0f, translate,
            0f, contrast * tintG, 0f, 0f, translate,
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
