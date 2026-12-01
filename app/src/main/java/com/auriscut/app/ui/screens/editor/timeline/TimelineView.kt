package com.auriscut.app.ui.screens.editor.timeline

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import com.auriscut.app.data.model.*
import com.auriscut.app.ui.components.AurisHaptics
import com.auriscut.app.ui.components.rememberAurisHaptics
import com.auriscut.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToLong

private object ClipThumbnailStripCache {
    private val cache = ConcurrentHashMap<String, List<ImageBitmap>>()

    fun get(key: String): List<ImageBitmap>? = cache[key]

    suspend fun loadFrames(
        context: android.content.Context,
        uriStr: String,
        durationMs: Long,
        count: Int = 5
    ): List<ImageBitmap> {
        cache[uriStr]?.let { return it }
        return withContext(Dispatchers.IO) {
            val frames = mutableListOf<ImageBitmap>()
            val retriever = MediaMetadataRetriever()
            try {
                val uri = Uri.parse(uriStr)
                if (uri.scheme == "file" && uri.path != null && File(uri.path!!).exists()) {
                    retriever.setDataSource(uri.path!!)
                } else {
                    retriever.setDataSource(context, uri)
                }
                val durUs = (durationMs.coerceAtLeast(1000L)) * 1000L
                val step = durUs / count.coerceAtLeast(1)
                for (i in 0 until count) {
                    val timeUs = (i * step + step / 4L).coerceAtMost(durUs)
                    val bmp = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (bmp != null) {
                        val scaled = Bitmap.createScaledBitmap(bmp, 96, 64, true)
                        if (scaled !== bmp) bmp.recycle()
                        frames.add(scaled.asImageBitmap())
                    }
                }
            } catch (_: Throwable) {
                // Keep empty fallback
            } finally {
                runCatching { retriever.release() }
            }
            if (frames.isNotEmpty()) {
                if (cache.size > 24) cache.clear()
                cache[uriStr] = frames
            }
            frames
        }
    }
}

private const val RULER_HEIGHT_DP = 44
private const val TRACK_LABEL_WIDTH_DP = 68
private const val DEFAULT_PX_PER_SEC = 84f

private val PlayheadCyan = Color(0xFF2EEEDB)
private val TimelineMatteDark = Color(0xFF090B0E)
private val ActionCardDark = Color(0xFF14171E)
private val AudioPillStart = Color(0xFF176B5E)
private val AudioPillMid = Color(0xFF0E3D36)
private val AudioPillEnd = Color(0xFF0A2422)
private val AudioWaveTeal = Color(0xFF28C8B4)
private val TextPillStart = Color(0xFF7D5CE6)
private val TextPillEnd = Color(0xFF5D40BA)
private val OverlayPillStart = Color(0xFF182030)
private val OverlayPillEnd = Color(0xFF111622)

@Composable
fun TimelineView(
    project: Project?,
    timelineState: TimelineState,
    selectedClipId: String?,
    selectedClipMuted: Boolean = false,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onPlayheadMove: (Long) -> Unit,
    onClipSelect: (String?) -> Unit,
    onClipMove: (String, Long, Boolean) -> Unit,
    onClearSnapGuide: () -> Unit,
    onClipTrim: (String, Long, Long, Long, Long, Boolean) -> Unit,
    onZoomChange: (Float) -> Unit,
    onToggleSnapping: () -> Unit,
    onToggleExpanded: () -> Unit,
    onAddMarker: () -> Unit,
    onAddClip: () -> Unit = {},
    onAddAudio: () -> Unit = {},
    onSplitClip: () -> Unit = {},
    onOpenTrim: () -> Unit = {},
    onDuplicateClip: () -> Unit = {},
    onDeleteClip: () -> Unit = {},
    onToggleClipMute: () -> Unit = {},
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onTrackMute: (String) -> Unit,
    onTrackLock: (String) -> Unit,
    onTrackHide: (String) -> Unit,
    onAddTrack: (TrackType) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()
    val density = LocalDensity.current
    val pxPerMs = DEFAULT_PX_PER_SEC * timelineState.zoom / 1000f
    val currentZoom by rememberUpdatedState(timelineState.zoom)

    val canvasBg = if (colors.isLight) colors.surface else TimelineMatteDark
    val cardBg = if (colors.isLight) colors.surfaceElevated else ActionCardDark

    var timelineWidthPx by remember { mutableStateOf(0) }
    var showAddTrackMenu by remember { mutableStateOf(false) }
    var showAllTracks by remember { mutableStateOf(false) }
    var activeTrackControlsId by remember { mutableStateOf<String?>(null) }

    var lastSnapMs by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(timelineState.snapGuideMs) {
        val current = timelineState.snapGuideMs
        if (current != null && current != lastSnapMs) {
            haptic(AurisHaptics.SNAP)
        }
        lastSnapMs = current
    }

    // Calm studio order: Video, Audio, Text, Overlay + any populated tracks
    val visibleTracks = remember(project?.tracks, showAllTracks) {
        val all = project?.tracks ?: emptyList()
        val ordered = all.sortedBy { trackSortPriority(it.type) }
        if (showAllTracks) {
            ordered
        } else {
            val coreTypes = setOf(TrackType.VIDEO, TrackType.AUDIO, TrackType.TEXT, TrackType.OVERLAY)
            val seenCore = mutableSetOf<TrackType>()
            ordered.filter { track ->
                track.clips.isNotEmpty() || (track.type in coreTypes && seenCore.add(track.type))
            }.ifEmpty { ordered }
        }
    }

    Column(
        modifier = modifier
            .background(canvasBg)
            .onSizeChanged { timelineWidthPx = it.width }
    ) {
        // Slim, ultra-clean inline editing utility bar
        TimelineControls(
            hasSelection = selectedClipId != null,
            selectedClipMuted = selectedClipMuted,
            zoom = timelineState.zoom,
            isSnapping = timelineState.isSnapping,
            isExpanded = timelineState.isExpanded,
            showAllTracks = showAllTracks,
            hiddenTrackCount = (project?.tracks?.size ?: 0) - visibleTracks.size,
            onSplitClip = { haptic(AurisHaptics.CLICK); onSplitClip() },
            onOpenTrim = { haptic(AurisHaptics.TICK); onOpenTrim() },
            onDuplicateClip = { haptic(AurisHaptics.TICK); onDuplicateClip() },
            onDeleteClip = { haptic(AurisHaptics.CLICK); onDeleteClip() },
            onToggleClipMute = { haptic(AurisHaptics.TICK); onToggleClipMute() },
            onZoomChange = onZoomChange,
            onToggleSnapping = { haptic(AurisHaptics.TICK); onToggleSnapping() },
            onToggleExpanded = { haptic(AurisHaptics.TICK); onToggleExpanded() },
            onToggleAllTracks = { haptic(AurisHaptics.TICK); showAllTracks = !showAllTracks },
            onAddMarker = { haptic(AurisHaptics.TICK); onAddMarker() },
            colors = colors,
            typography = typography,
            cardBg = cardBg
        )

        val hScrollState = rememberScrollState()
        val vScrollState = rememberScrollState()

        Row(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(vScrollState)
        ) {
            // Left quick-action column (Mute card for Video, Add Audio card for Audio, minimal pills for others)
            Column(
                modifier = Modifier
                    .width(TRACK_LABEL_WIDTH_DP.dp)
                    .background(canvasBg)
                    .padding(horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(RULER_HEIGHT_DP.dp))

                var shownVideoCard = false
                var shownAudioCard = false
                visibleTracks.forEach { track ->
                    val heightDp = trackHeightDp(track.type, timelineState.isExpanded)
                    when {
                        track.type == TrackType.VIDEO && !shownVideoCard -> {
                            shownVideoCard = true
                            LeftQuickActionCard(
                                icon = if (track.isMuted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                                label = if (track.isMuted) "Muted" else "Mute",
                                active = track.isMuted,
                                activeTint = colors.warning,
                                heightDp = heightDp,
                                cardBg = cardBg,
                                onClick = {
                                    haptic(AurisHaptics.TICK)
                                    onTrackMute(track.id)
                                },
                                tag = "timeline_video_mute_card"
                            )
                        }
                        track.type == TrackType.AUDIO && !shownAudioCard -> {
                            shownAudioCard = true
                            LeftQuickActionCard(
                                icon = Icons.Outlined.Add,
                                label = "Add Audio",
                                active = false,
                                activeTint = PlayheadCyan,
                                heightDp = heightDp,
                                cardBg = cardBg,
                                onClick = {
                                    haptic(AurisHaptics.CLICK)
                                    onAddAudio()
                                },
                                tag = "timeline_add_audio_card"
                            )
                        }
                        else -> {
                            CompactTrackPill(
                                track = track,
                                heightDp = heightDp,
                                showControls = activeTrackControlsId == track.id,
                                cardBg = cardBg,
                                onToggleControls = {
                                    haptic(AurisHaptics.TICK)
                                    activeTrackControlsId = if (activeTrackControlsId == track.id) null else track.id
                                },
                                onMute = { haptic(AurisHaptics.TICK); onTrackMute(track.id) },
                                onLock = { haptic(AurisHaptics.TICK); onTrackLock(track.id) },
                                onHide = { haptic(AurisHaptics.TICK); onTrackHide(track.id) },
                                colors = colors,
                                typography = typography
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                // Subtle + Track menu button
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            showAddTrackMenu = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(Icons.Outlined.Add, "Add Track", tint = colors.textTertiary, modifier = Modifier.size(13.dp))
                        Text("Track", style = typography.labelSmall.copy(fontSize = 10.sp), color = colors.textTertiary)
                    }
                    DropdownMenu(
                        expanded = showAddTrackMenu,
                        onDismissRequest = { showAddTrackMenu = false }
                    ) {
                        listOf(
                            TrackType.VIDEO to "Video Track",
                            TrackType.AUDIO to "Audio Track",
                            TrackType.TEXT to "Text Track",
                            TrackType.OVERLAY to "Overlay Track",
                            TrackType.SFX to "SFX Track"
                        ).forEach { (type, title) ->
                            DropdownMenuItem(
                                text = { Text(title, style = typography.bodySmall) },
                                onClick = {
                                    onAddTrack(type)
                                    showAllTracks = true
                                    showAddTrackMenu = false
                                }
                            )
                        }
                    }
                }
            }

            // Scrollable matte timeline canvas with pinch-to-zoom
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, _, zoomChange, _ ->
                            if (kotlin.math.abs(zoomChange - 1f) > 0.01f) {
                                onZoomChange(currentZoom * zoomChange)
                            }
                        }
                    }
                    .horizontalScroll(hScrollState)
            ) {
                val totalDurationMs = (project?.duration ?: 0L).coerceAtLeast(30_000L) + 10_000L
                val contentWidthPx = (totalDurationMs * pxPerMs).toInt().coerceAtLeast(timelineWidthPx)
                val contentWidthDp = with(density) { contentWidthPx.toDp() }
                val totalHeightDp = (RULER_HEIGHT_DP + visibleTracks.sumOf {
                    trackHeightDp(it.type, timelineState.isExpanded) + 6
                } + 24).dp

                Column(modifier = Modifier.width(contentWidthDp)) {
                    // Minimalist Ruler (00:00, 00:05, 00:10...)
                    TimelineRuler(
                        durationMs = totalDurationMs,
                        pxPerMs = pxPerMs,
                        playheadMs = timelineState.playheadMs,
                        markers = project?.markers ?: emptyList(),
                        onPlayheadMove = onPlayheadMove,
                        onScrubHaptic = { haptic(AurisHaptics.TICK) },
                        colors = colors,
                        canvasBg = canvasBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(RULER_HEIGHT_DP.dp)
                    )

                    // Airy Track Lanes (no cluttered horizontal grid dividers)
                    var videoAddButtonShown = false
                    visibleTracks.forEach { track ->
                        val heightDp = trackHeightDp(track.type, timelineState.isExpanded)
                        val showInlineAddVideo = track.type == TrackType.VIDEO && !videoAddButtonShown
                        if (showInlineAddVideo) videoAddButtonShown = true
                        TrackRow(
                            track = track,
                            pxPerMs = pxPerMs,
                            selectedClipId = selectedClipId,
                            showWaveforms = timelineState.showWaveforms,
                            showInlineAddVideo = showInlineAddVideo,
                            onAddClip = {
                                haptic(AurisHaptics.CLICK)
                                onAddClip()
                            },
                            onClipSelect = { id ->
                                haptic(AurisHaptics.TICK)
                                onClipSelect(id)
                            },
                            onClipMove = onClipMove,
                            onClearSnapGuide = onClearSnapGuide,
                            onClipTrim = onClipTrim,
                            colors = colors,
                            typography = typography,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(heightDp.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }

                // Glowing snap guide vertical dashed line
                timelineState.snapGuideMs?.let { snapMs ->
                    val snapX = snapMs * pxPerMs
                    val snapXDp = with(density) { snapX.toDp() }
                    Canvas(
                        modifier = Modifier
                            .offset(x = snapXDp)
                            .width(2.dp)
                            .height(totalHeightDp)
                    ) {
                        drawLine(
                            color = PlayheadCyan,
                            start = Offset(0f, 0f),
                            end = Offset(0f, size.height),
                            strokeWidth = 3f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f)
                        )
                    }
                }

                // Electric Cyan-Teal "Now" Playhead (pill + triangle + razor vertical line)
                val playheadX = timelineState.playheadMs * pxPerMs
                val playheadXDp = with(density) { playheadX.toDp() }
                val latestPlayhead by rememberUpdatedState(timelineState.playheadMs)
                var lastScrubHapticTime by remember { mutableStateOf(0L) }

                // Soft glow around cyan playhead line
                Box(
                    modifier = Modifier
                        .offset(x = (playheadXDp - 4.dp).coerceAtLeast(0.dp), y = 32.dp)
                        .width(10.dp)
                        .height((totalHeightDp - 32.dp).coerceAtLeast(40.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    PlayheadCyan.copy(alpha = 0.22f),
                                    Color.Transparent
                                )
                            )
                        )
                )

                // Crisp 2dp vertical electric cyan-teal playhead line
                Box(
                    modifier = Modifier
                        .offset(x = playheadXDp, y = 31.dp)
                        .width(2.dp)
                        .height((totalHeightDp - 31.dp).coerceAtLeast(40.dp))
                        .background(PlayheadCyan)
                )

                // Draggable "Now" Pill + Tiny Downward Triangle Cap
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .offset(x = (playheadXDp - 21.dp).coerceAtLeast(0.dp), y = 2.dp)
                        .pointerInput(pxPerMs) {
                            detectHorizontalDragGestures { change, dragAmount ->
                                change.consume()
                                val deltaMs = (dragAmount / pxPerMs).roundToLong()
                                onPlayheadMove((latestPlayhead + deltaMs).coerceAtLeast(0L))
                                val now = System.currentTimeMillis()
                                if (now - lastScrubHapticTime >= 150L) {
                                    lastScrubHapticTime = now
                                    haptic(AurisHaptics.TICK)
                                }
                            }
                        }
                        .testTag("timeline_playhead_handle")
                ) {
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(21.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(PlayheadCyan),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Now",
                            style = typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color(0xFF041413),
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Canvas(modifier = Modifier.size(width = 8.dp, height = 5.dp)) {
                        val tri = Path().apply {
                            moveTo(0f, 0f)
                            lineTo(size.width, 0f)
                            lineTo(size.width / 2f, size.height)
                            close()
                        }
                        drawPath(tri, PlayheadCyan)
                    }
                }
            }
        }
    }
}

private fun trackSortPriority(type: TrackType): Int = when (type) {
    TrackType.VIDEO -> 0
    TrackType.AUDIO -> 1
    TrackType.VOICEOVER -> 2
    TrackType.SFX -> 3
    TrackType.TEXT -> 4
    TrackType.SUBTITLE -> 5
    TrackType.OVERLAY -> 6
}

private fun trackHeightDp(type: TrackType, expanded: Boolean): Int {
    if (!expanded) return 44
    return when (type) {
        TrackType.VIDEO -> 62
        TrackType.AUDIO, TrackType.SFX, TrackType.VOICEOVER -> 48
        TrackType.TEXT, TrackType.SUBTITLE -> 42
        TrackType.OVERLAY -> 46
    }
}

private fun formatShortDuration(durationMs: Long): String {
    val totalSec = durationMs / 1000.0
    return if (totalSec >= 60.0) {
        val m = (durationMs / 60_000L)
        val s = (durationMs % 60_000L) / 1000L
        "%d:%02d".format(m, s)
    } else if (totalSec >= 10.0) {
        String.format("%02d:%04.1fs", (durationMs / 60_000L), (durationMs % 60_000L) / 1000.0)
    } else {
        String.format("%.1fs", totalSec)
    }
}

private fun formatRulerTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%02d:%02d".format(min, sec)
}

@Composable
private fun LeftQuickActionCard(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeTint: Color,
    heightDp: Int,
    cardBg: Color,
    onClick: () -> Unit,
    tag: String
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .clip(shape)
            .background(if (active) activeTint.copy(alpha = 0.16f) else cardBg)
            .border(
                width = 1.dp,
                color = if (active) activeTint.copy(alpha = 0.45f) else Color.White.copy(alpha = if (colors.isLight) 0.08f else 0.06f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 4.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) activeTint else colors.textPrimary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Medium),
            color = if (active) activeTint else colors.textSecondary,
            maxLines = 1,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CompactTrackPill(
    track: Track,
    heightDp: Int,
    showControls: Boolean,
    cardBg: Color,
    onToggleControls: () -> Unit,
    onMute: () -> Unit,
    onLock: () -> Unit,
    onHide: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val accentDot = when (track.type) {
        TrackType.VIDEO -> colors.accent
        TrackType.AUDIO, TrackType.SFX, TrackType.VOICEOVER -> PlayheadCyan
        TrackType.TEXT, TrackType.SUBTITLE -> TextPillStart
        TrackType.OVERLAY -> Color(0xFF5DA0FF)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (showControls) cardBg else Color.Transparent)
            .clickable(onClick = onToggleControls)
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(accentDot)
            )
            Text(
                text = track.name.ifBlank { track.type.name.take(3) },
                style = typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                color = colors.textTertiary,
                maxLines = 1
            )
        }
        if (showControls || track.isMuted || track.isLocked || track.isHidden) {
            Spacer(Modifier.height(3.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    if (track.isMuted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                    contentDescription = "Mute Track",
                    tint = if (track.isMuted) colors.error else colors.textTertiary,
                    modifier = Modifier.size(12.dp).clickable(onClick = onMute)
                )
                Icon(
                    if (track.isLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    contentDescription = "Lock Track",
                    tint = if (track.isLocked) colors.warning else colors.textTertiary,
                    modifier = Modifier.size(12.dp).clickable(onClick = onLock)
                )
                Icon(
                    if (track.isHidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = "Hide Track",
                    tint = if (track.isHidden) colors.textDisabled else colors.textTertiary,
                    modifier = Modifier.size(12.dp).clickable(onClick = onHide)
                )
            }
        }
    }
}

@Composable
private fun TimelineControls(
    hasSelection: Boolean,
    selectedClipMuted: Boolean,
    zoom: Float,
    isSnapping: Boolean,
    isExpanded: Boolean,
    showAllTracks: Boolean,
    hiddenTrackCount: Int,
    onSplitClip: () -> Unit,
    onOpenTrim: () -> Unit,
    onDuplicateClip: () -> Unit,
    onDeleteClip: () -> Unit,
    onToggleClipMute: () -> Unit,
    onZoomChange: (Float) -> Unit,
    onToggleSnapping: () -> Unit,
    onToggleExpanded: () -> Unit,
    onToggleAllTracks: () -> Unit,
    onAddMarker: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    cardBg: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        TimelineInlineChip("Split", Icons.Outlined.ContentCut, true, colors.textPrimary, cardBg, onSplitClip, "timeline_split_clip")

        if (hasSelection) {
            TimelineInlineChip("Trim", Icons.Outlined.Tune, true, colors.textPrimary, cardBg, onOpenTrim, "timeline_trim_clip")
            TimelineInlineChip("Dup", Icons.Outlined.ContentCopy, true, colors.textPrimary, cardBg, onDuplicateClip, "timeline_dup_clip")
            TimelineInlineChip(
                label = if (selectedClipMuted) "Unmute" else "Mute",
                icon = if (selectedClipMuted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                enabled = true,
                tint = if (selectedClipMuted) colors.warning else colors.textPrimary,
                bg = if (selectedClipMuted) colors.warning.copy(alpha = 0.16f) else cardBg,
                onClick = onToggleClipMute,
                tag = "timeline_mute_clip"
            )
            TimelineInlineChip("Del", Icons.Outlined.DeleteOutline, true, colors.error, colors.error.copy(alpha = 0.12f), onDeleteClip, "timeline_delete_clip")
        }

        // Minimal Snap toggle
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(if (isSnapping) PlayheadCyan.copy(alpha = 0.14f) else cardBg)
                .border(
                    1.dp,
                    if (isSnapping) PlayheadCyan.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.06f),
                    RoundedCornerShape(9.dp)
                )
                .clickable(onClick = onToggleSnapping)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(
                    Icons.Outlined.GridOn,
                    contentDescription = "Snap",
                    tint = if (isSnapping) PlayheadCyan else colors.textTertiary,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    "Snap",
                    style = typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (isSnapping) PlayheadCyan else colors.textTertiary
                )
            }
        }

        IconButton(onClick = onAddMarker, modifier = Modifier.size(26.dp)) {
            Icon(Icons.Outlined.BookmarkAdd, "Add Marker", tint = colors.textTertiary, modifier = Modifier.size(14.dp))
        }
        IconButton(onClick = onToggleExpanded, modifier = Modifier.size(26.dp)) {
            Icon(
                if (isExpanded) Icons.Outlined.UnfoldLess else Icons.Outlined.UnfoldMore,
                "Toggle Track Height",
                tint = colors.textTertiary,
                modifier = Modifier.size(14.dp)
            )
        }
        if (hiddenTrackCount > 0 || showAllTracks) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (showAllTracks) PlayheadCyan.copy(alpha = 0.14f) else cardBg)
                    .clickable(onClick = onToggleAllTracks)
                    .padding(horizontal = 7.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (showAllTracks) "Focus" else "+$hiddenTrackCount",
                    style = typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (showAllTracks) PlayheadCyan else colors.textSecondary
                )
            }
        }
        IconButton(onClick = { onZoomChange((zoom / 1.4f).coerceAtLeast(0.15f)) }, modifier = Modifier.size(26.dp)) {
            Icon(Icons.Outlined.ZoomOut, "Zoom Out", tint = colors.textTertiary, modifier = Modifier.size(14.dp))
        }
        IconButton(onClick = { onZoomChange((zoom * 1.4f).coerceAtMost(8f)) }, modifier = Modifier.size(26.dp)) {
            Icon(Icons.Outlined.ZoomIn, "Zoom In", tint = colors.textTertiary, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun TimelineInlineChip(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    tint: Color,
    bg: Color,
    onClick: () -> Unit,
    tag: String
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val effectiveTint = if (enabled) tint else colors.textDisabled
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (enabled) bg else Color.Transparent)
            .border(1.dp, Color.White.copy(alpha = if (enabled) 0.07f else 0.03f), RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, label, tint = effectiveTint, modifier = Modifier.size(12.dp))
        Text(label, style = typography.labelSmall.copy(fontSize = 10.sp), color = effectiveTint)
    }
}

@Composable
private fun TimelineRuler(
    durationMs: Long,
    pxPerMs: Float,
    playheadMs: Long,
    markers: List<TimelineMarker>,
    onPlayheadMove: (Long) -> Unit,
    onScrubHaptic: () -> Unit,
    colors: AURISColorScheme,
    canvasBg: Color,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val currentPlayhead by rememberUpdatedState(playheadMs)
    var lastHapticTime by remember { mutableStateOf(0L) }
    val tickColor = colors.textTertiary.copy(alpha = 0.35f)
    val labelArgb = colors.textSecondary.copy(alpha = 0.80f).toArgb()

    Canvas(
        modifier = modifier
            .background(canvasBg)
            .pointerInput(pxPerMs) {
                detectTapGestures { offset ->
                    val ms = (offset.x / pxPerMs).toLong().coerceAtLeast(0)
                    onScrubHaptic()
                    onPlayheadMove(ms)
                }
            }
            .pointerInput(pxPerMs) {
                detectHorizontalDragGestures { _, dragAmount ->
                    val deltaMsFromDrag = (dragAmount / pxPerMs).toLong()
                    onPlayheadMove((currentPlayhead + deltaMsFromDrag).coerceAtLeast(0))
                    val now = System.currentTimeMillis()
                    if (now - lastHapticTime >= 160L) {
                        lastHapticTime = now
                        onScrubHaptic()
                    }
                }
            }
    ) {
        val textPaint = android.graphics.Paint().apply {
            color = labelArgb
            textSize = with(density) { 10.sp.toPx() }
            isAntiAlias = true
        }

        val stepMs = when {
            pxPerMs < 0.02f -> 60_000L
            pxPerMs < 0.05f -> 15_000L
            pxPerMs < 0.14f -> 5_000L
            pxPerMs < 0.45f -> 2_000L
            else            -> 1_000L
        }

        var t = 0L
        while (t <= durationMs + stepMs) {
            val x = t * pxPerMs
            if (x > size.width) break

            // Clean sparse timestamp label (00:00, 00:05, 00:10...)
            drawContext.canvas.nativeCanvas.drawText(
                formatRulerTime(t),
                x + 2f,
                size.height * 0.56f,
                textPaint
            )

            // Subtle short hairline major tick below label
            drawLine(
                color = tickColor,
                start = Offset(x, size.height * 0.72f),
                end = Offset(x, size.height * 0.90f),
                strokeWidth = 1.4f
            )

            // Tiny midpoint dot/tick
            val midX = (t + stepMs / 2L) * pxPerMs
            if (midX <= size.width) {
                drawLine(
                    color = tickColor.copy(alpha = 0.28f),
                    start = Offset(midX, size.height * 0.78f),
                    end = Offset(midX, size.height * 0.88f),
                    strokeWidth = 1.1f
                )
            }
            t += stepMs
        }

        // Diamond milestone markers (amber for Beat Sync, cyan-teal for manual markers)
        markers.forEach { marker ->
            val mx = marker.timeMs * pxPerMs
            val r = 5.5f
            val cy = size.height * 0.84f
            val path = Path().apply {
                moveTo(mx, cy - r)
                lineTo(mx + r, cy)
                lineTo(mx, cy + r)
                lineTo(mx - r, cy)
                close()
            }
            drawPath(
                path = path,
                color = if (marker.isBeatMarker) colors.warning else PlayheadCyan
            )
        }
    }
}

@Composable
private fun TrackRow(
    track: Track,
    pxPerMs: Float,
    selectedClipId: String?,
    showWaveforms: Boolean,
    showInlineAddVideo: Boolean,
    onAddClip: () -> Unit,
    onClipSelect: (String?) -> Unit,
    onClipMove: (String, Long, Boolean) -> Unit,
    onClearSnapGuide: () -> Unit,
    onClipTrim: (String, Long, Long, Long, Long, Boolean) -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val isVideoTrack = track.type == TrackType.VIDEO
    val isAudioTrack = track.type == TrackType.AUDIO || track.type == TrackType.SFX || track.type == TrackType.VOICEOVER
    val isTextTrack = track.type == TrackType.TEXT || track.type == TrackType.SUBTITLE
    val isOverlayTrack = track.type == TrackType.OVERLAY

    val trackColor = when {
        isVideoTrack -> colors.timelineClipVideo
        isAudioTrack -> AudioPillStart
        isTextTrack -> TextPillStart
        else -> OverlayPillStart
    }

    Box(
        modifier = modifier
            .alpha(if (track.isHidden) 0.45f else 1f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClipSelect(null) }
    ) {
        // Subtle ambient trailing lane for populated text/overlay tracks (matching mockup)
        if ((isTextTrack || isOverlayTrack) && track.clips.isNotEmpty()) {
            val firstStart = track.clips.minOf { it.startTimeMs }
            val startDp = with(density) { (firstStart * pxPerMs).toDp() }
            Box(
                modifier = Modifier
                    .offset(x = startDp)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isTextTrack) Color(0xFF221A34).copy(alpha = if (colors.isLight) 0.14f else 0.45f)
                        else Color(0xFF141926).copy(alpha = if (colors.isLight) 0.14f else 0.48f)
                    )
            )
        }

        track.clips.forEach { clip ->
            key(clip.id) {
                val latestClip by rememberUpdatedState(clip)
                val clipStartDp = with(density) { (clip.startTimeMs * pxPerMs).toDp() }
                val clipWidthDp = with(density) { (clip.durationMs * pxPerMs).toDp() }.coerceAtLeast(32.dp)
                val isSelected = clip.id == selectedClipId
                val clipShape = RoundedCornerShape(12.dp)

                val borderColor by animateColorAsState(
                    targetValue = when {
                        isSelected -> Color.White
                        isVideoTrack -> Color.White.copy(alpha = 0.72f)
                        isAudioTrack -> PlayheadCyan.copy(alpha = 0.30f)
                        isTextTrack -> Color.White.copy(alpha = 0.22f)
                        else -> Color.White.copy(alpha = 0.12f)
                    },
                    animationSpec = tween(160),
                    label = "clipBorder"
                )

                val clipBackgroundBrush = when {
                    isVideoTrack -> Brush.verticalGradient(
                        listOf(
                            trackColor.copy(alpha = if (isSelected) 0.96f else 0.78f),
                            trackColor.copy(alpha = if (isSelected) 0.78f else 0.56f)
                        )
                    )
                    isAudioTrack -> Brush.horizontalGradient(
                        listOf(AudioPillStart, AudioPillMid, AudioPillEnd)
                    )
                    isTextTrack -> Brush.horizontalGradient(
                        listOf(TextPillStart, TextPillEnd)
                    )
                    else -> Brush.horizontalGradient(
                        listOf(OverlayPillStart, OverlayPillEnd)
                    )
                }

                Box(
                    modifier = Modifier
                        .offset(x = clipStartDp)
                        .width(clipWidthDp)
                        .fillMaxHeight()
                        .padding(vertical = 2.dp)
                        .clip(clipShape)
                        .background(clipBackgroundBrush)
                        .border(
                            width = if (isSelected) 2.dp else if (isVideoTrack) 1.3.dp else 0.9.dp,
                            color = borderColor,
                            shape = clipShape
                        )
                        .pointerInput(clip.id, pxPerMs, track.isLocked) {
                            if (track.isLocked) return@pointerInput
                            var initialStartMs = 0L
                            var accumDx = 0f
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    onClipSelect(latestClip.id)
                                    initialStartMs = latestClip.startTimeMs
                                    accumDx = 0f
                                },
                                onDragEnd = {
                                    val finalMs = (initialStartMs + (accumDx / pxPerMs).roundToLong()).coerceAtLeast(0L)
                                    onClipMove(latestClip.id, finalMs, true)
                                    onClearSnapGuide()
                                },
                                onDragCancel = { onClearSnapGuide() },
                                onHorizontalDrag = { change, dragAmount ->
                                    change.consume()
                                    accumDx += dragAmount
                                    val candidateMs = (initialStartMs + (accumDx / pxPerMs).roundToLong()).coerceAtLeast(0L)
                                    onClipMove(latestClip.id, candidateMs, false)
                                }
                            )
                        }
                        .clickable { onClipSelect(clip.id) }
                ) {
                    // ── VIDEO TRACK: Preserved Video Filmstrip & Image Rendering ──
                    if (isVideoTrack && clip.mediaUri.isNotBlank()) {
                        if (clip.type == ClipType.IMAGE) {
                            AsyncImage(
                                model = clip.mediaUri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().alpha(0.86f)
                            )
                        } else if (clip.type == ClipType.VIDEO) {
                            val ctx = LocalContext.current
                            var frames by remember(clip.mediaUri) {
                                mutableStateOf(ClipThumbnailStripCache.get(clip.mediaUri) ?: emptyList())
                            }
                            LaunchedEffect(clip.mediaUri) {
                                if (frames.isEmpty()) {
                                    frames = ClipThumbnailStripCache.loadFrames(
                                        context = ctx,
                                        uriStr = clip.mediaUri,
                                        durationMs = clip.sourceDurationMs.coerceAtLeast(clip.durationMs),
                                        count = 5
                                    )
                                }
                            }
                            if (frames.isNotEmpty()) {
                                Row(modifier = Modifier.fillMaxSize()) {
                                    frames.forEach { bmp ->
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.weight(1f).fillMaxHeight()
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Black.copy(alpha = 0.14f), Color.Black.copy(alpha = 0.36f))
                                            )
                                        )
                                )
                            }
                        }
                    }

                    // ── AUDIO / SFX / VOICEOVER: Bottom-anchored Emerald-Teal Waveform ──
                    if (isAudioTrack && showWaveforms) {
                        val peaks = remember(clip.id, clip.waveform) {
                            if (clip.waveform.isNotEmpty()) clip.waveform
                            else List(48) { i ->
                                val progress = i / 47f
                                val base = 0.18f + 0.65f * progress
                                (base * (0.45f + 0.55f * kotlin.math.abs(kotlin.math.sin((i + clip.id.hashCode()) * 0.72)).toFloat())).coerceIn(0.10f, 0.95f)
                            }
                        }
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            val barSlot = (size.width / peaks.size.coerceAtLeast(1)).coerceAtLeast(3f)
                            val barW = (barSlot * 0.56f).coerceAtLeast(1.8f)
                            val maxBarHeight = size.height * 0.68f
                            peaks.forEachIndexed { idx, amp ->
                                val barH = (amp.coerceIn(0.08f, 1f) * maxBarHeight)
                                val x = idx * barSlot
                                val top = size.height - barH
                                drawRoundRect(
                                    color = AudioWaveTeal.copy(alpha = 0.55f),
                                    topLeft = Offset(x, top),
                                    size = Size(barW, barH),
                                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                                )
                            }
                        }
                    }

                    // ── Keyframe diamonds along bottom edge ──
                    if (clip.keyframes.isNotEmpty() && clip.durationMs > 0L) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            clip.keyframes.forEach { kf ->
                                val frac = (kf.timeMs.toFloat() / clip.durationMs.toFloat()).coerceIn(0f, 1f)
                                val kx = frac * size.width
                                val ky = size.height - 6f
                                val path = Path().apply {
                                    moveTo(kx, ky - 4f)
                                    lineTo(kx + 4f, ky)
                                    lineTo(kx, ky + 4f)
                                    lineTo(kx - 4f, ky)
                                    close()
                                }
                                drawPath(path, Color.White)
                            }
                        }
                    }

                    // ── Clip Content per Track Type ──
                    val clipLabel = when {
                        clip.textData != null -> clip.textData.text.take(22)
                        clip.label.isNotBlank() -> clip.label.substringBeforeLast('.').take(22)
                        clip.mediaUri.isNotBlank() -> clip.mediaUri.substringAfterLast("/").substringBeforeLast('.').take(22)
                        else -> track.name
                    }

                    when {
                        isVideoTrack -> {
                            // Crisp bottom-left translucent duration pill matching mockup ([🎥 00:15.0s])
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(start = if (isSelected) 16.dp else 6.dp, bottom = 5.dp, end = 6.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.58f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    if (clip.type == ClipType.IMAGE) Icons.Outlined.Image else Icons.Outlined.Videocam,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = formatShortDuration(clip.durationMs),
                                    style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    maxLines = 1
                                )
                                if (kotlin.math.abs(clip.speed - 1f) > 0.02f) {
                                    Text(
                                        text = "${String.format("%.1f", clip.speed)}x",
                                        style = typography.mono.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                                        color = PlayheadCyan
                                    )
                                }
                                if (clip.transition != null) {
                                    Icon(
                                        Icons.Outlined.AutoAwesomeMotion,
                                        contentDescription = null,
                                        tint = PlayheadCyan,
                                        modifier = Modifier.size(10.dp)
                                    )
                                }
                            }
                        }

                        isAudioTrack -> {
                            // Emerald-teal audio pill: ♪ Background Music + muted badge
                            Row(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = if (isSelected) 16.dp else 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f, fill = false)
                                ) {
                                    Icon(
                                        imageVector = when (track.type) {
                                            TrackType.VOICEOVER -> Icons.Outlined.Mic
                                            TrackType.SFX -> Icons.Outlined.GraphicEq
                                            else -> Icons.Outlined.MusicNote
                                        },
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = clipLabel,
                                        style = typography.labelSmall.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (clipWidthDp >= 120.dp) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (clip.isMuted || track.isMuted) "Muted" else formatShortDuration(clip.durationMs),
                                        style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                                        color = Color(0xFF071B19),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.White.copy(alpha = 0.90f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        isTextTrack -> {
                            // Violet-indigo Text pill: T Text Here
                            Row(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = if (isSelected) 16.dp else 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    if (track.type == TrackType.SUBTITLE) Icons.Outlined.ClosedCaption else Icons.Outlined.Title,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = clipLabel,
                                    style = typography.labelSmall.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        else -> {
                            // Dark obsidian Overlay/Effect pill with square preview thumb + [☆ label] chip
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = if (isSelected) 14.dp else 4.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (clip.mediaUri.isNotBlank()) {
                                    AsyncImage(
                                        model = clip.mediaUri,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black.copy(alpha = 0.42f))
                                        .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 7.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = clipLabel,
                                        style = typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // ── Precision Trim Handles when selected ──
                    if (isSelected && !track.isLocked) {
                        // Left trim handle
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(12.dp)
                                .fillMaxHeight()
                                .background(Color.White.copy(alpha = 0.94f))
                                .pointerInput(clip.id, pxPerMs) {
                                    var initStart = 0L
                                    var initDur = 0L
                                    var initTrimStart = 0L
                                    var accumDx = 0f
                                    detectHorizontalDragGestures(
                                        onDragStart = {
                                            initStart = latestClip.startTimeMs
                                            initDur = latestClip.durationMs
                                            initTrimStart = latestClip.trimStartMs
                                            accumDx = 0f
                                        },
                                        onDragEnd = {
                                            val deltaMs = (accumDx / pxPerMs).roundToLong()
                                                .coerceIn(-initTrimStart, initDur - 250L)
                                            onClipTrim(
                                                latestClip.id,
                                                (initStart + deltaMs).coerceAtLeast(0L),
                                                (initDur - deltaMs).coerceAtLeast(250L),
                                                (initTrimStart + deltaMs).coerceAtLeast(0L),
                                                latestClip.trimEndMs,
                                                true
                                            )
                                        },
                                        onHorizontalDrag = { change, dragAmount ->
                                            change.consume()
                                            accumDx += dragAmount
                                            val deltaMs = (accumDx / pxPerMs).roundToLong()
                                                .coerceIn(-initTrimStart, initDur - 250L)
                                            onClipTrim(
                                                latestClip.id,
                                                (initStart + deltaMs).coerceAtLeast(0L),
                                                (initDur - deltaMs).coerceAtLeast(250L),
                                                (initTrimStart + deltaMs).coerceAtLeast(0L),
                                                latestClip.trimEndMs,
                                                false
                                            )
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 2.dp, height = 14.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF101318))
                            )
                        }

                        // Right trim handle
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(12.dp)
                                .fillMaxHeight()
                                .background(Color.White.copy(alpha = 0.94f))
                                .pointerInput(clip.id, pxPerMs) {
                                    var initDur = 0L
                                    var accumDx = 0f
                                    detectHorizontalDragGestures(
                                        onDragStart = {
                                            initDur = latestClip.durationMs
                                            accumDx = 0f
                                        },
                                        onDragEnd = {
                                            val deltaMs = (accumDx / pxPerMs).roundToLong()
                                            val maxDur = (latestClip.sourceDurationMs - latestClip.trimStartMs)
                                                .coerceAtLeast(initDur)
                                            val newDur = (initDur + deltaMs).coerceIn(250L, maxDur)
                                            onClipTrim(
                                                latestClip.id,
                                                latestClip.startTimeMs,
                                                newDur,
                                                latestClip.trimStartMs,
                                                (latestClip.sourceDurationMs - latestClip.trimStartMs - newDur).coerceAtLeast(0L),
                                                true
                                            )
                                        },
                                        onHorizontalDrag = { change, dragAmount ->
                                            change.consume()
                                            accumDx += dragAmount
                                            val deltaMs = (accumDx / pxPerMs).roundToLong()
                                            val maxDur = (latestClip.sourceDurationMs - latestClip.trimStartMs)
                                                .coerceAtLeast(initDur)
                                            val newDur = (initDur + deltaMs).coerceIn(250L, maxDur)
                                            onClipTrim(
                                                latestClip.id,
                                                latestClip.startTimeMs,
                                                newDur,
                                                latestClip.trimStartMs,
                                                (latestClip.sourceDurationMs - latestClip.trimStartMs - newDur).coerceAtLeast(0L),
                                                false
                                            )
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 2.dp, height = 14.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF101318))
                            )
                        }
                    }
                }
            }
        }

        // Crisp floating white "+" button right at the end of the Video track (matching mockup)
        if (showInlineAddVideo) {
            val endMs = track.clips.maxOfOrNull { it.startTimeMs + it.durationMs } ?: 0L
            val addX = with(density) { (endMs * pxPerMs).toDp() } + if (track.clips.isNotEmpty()) 6.dp else 4.dp
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = addX)
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .clickable(onClick = onAddClip)
                    .testTag("timeline_add_clip"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.Add,
                    contentDescription = "Add Video Clip",
                    tint = Color(0xFF0A0C10),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
