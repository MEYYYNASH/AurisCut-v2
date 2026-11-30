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
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import com.auriscut.app.data.model.*
import com.auriscut.app.ui.components.AurisHaptics
import com.auriscut.app.ui.components.rememberAurisHaptics
import com.auriscut.app.ui.screens.editor.preview.formatTimecode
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

private const val RULER_HEIGHT_DP = 30
private const val TRACK_LABEL_WIDTH_DP = 64
private const val DEFAULT_PX_PER_SEC = 84f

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

    var timelineWidthPx by remember { mutableStateOf(0) }
    var showAddTrackMenu by remember { mutableStateOf(false) }
    var showAllTracks by remember { mutableStateOf(false) }
    var activeTrackControlsId by remember { mutableStateOf<String?>(null) }

    // Fire crisp snap haptic whenever the snap guide locks onto a new target
    var lastSnapMs by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(timelineState.snapGuideMs) {
        val current = timelineState.snapGuideMs
        if (current != null && current != lastSnapMs) {
            haptic(AurisHaptics.SNAP)
        }
        lastSnapMs = current
    }

    // Calm default: show primary Video, Audio, Text & Subtitle tracks + any populated track; reveal all when toggled
    val visibleTracks = remember(project?.tracks, showAllTracks) {
        val all = project?.tracks ?: emptyList()
        if (showAllTracks) {
            all
        } else {
            val coreTypes = setOf(TrackType.VIDEO, TrackType.AUDIO, TrackType.TEXT, TrackType.SUBTITLE)
            val seenCore = mutableSetOf<TrackType>()
            all.filter { track ->
                track.clips.isNotEmpty() || (track.type in coreTypes && seenCore.add(track.type))
            }.ifEmpty { all }
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(colors.surface)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .onSizeChanged { timelineWidthPx = it.width }
    ) {
        // Clean Inline Timeline Controls Bar (Add, Split, Trim, Duplicate, Delete, Mute, Undo, Redo + Snap/Zoom)
        TimelineControls(
            hasSelection = selectedClipId != null,
            selectedClipMuted = selectedClipMuted,
            canUndo = canUndo,
            canRedo = canRedo,
            zoom = timelineState.zoom,
            isSnapping = timelineState.isSnapping,
            isExpanded = timelineState.isExpanded,
            showAllTracks = showAllTracks,
            hiddenTrackCount = (project?.tracks?.size ?: 0) - visibleTracks.size,
            onAddClip = { haptic(AurisHaptics.CLICK); onAddClip() },
            onSplitClip = { haptic(AurisHaptics.CLICK); onSplitClip() },
            onOpenTrim = { haptic(AurisHaptics.TICK); onOpenTrim() },
            onDuplicateClip = { haptic(AurisHaptics.TICK); onDuplicateClip() },
            onDeleteClip = { haptic(AurisHaptics.CLICK); onDeleteClip() },
            onToggleClipMute = { haptic(AurisHaptics.TICK); onToggleClipMute() },
            onUndo = { haptic(AurisHaptics.TICK); onUndo() },
            onRedo = { haptic(AurisHaptics.TICK); onRedo() },
            onZoomChange = onZoomChange,
            onToggleSnapping = { haptic(AurisHaptics.TICK); onToggleSnapping() },
            onToggleExpanded = { haptic(AurisHaptics.TICK); onToggleExpanded() },
            onToggleAllTracks = { haptic(AurisHaptics.TICK); showAllTracks = !showAllTracks },
            onAddMarker = { haptic(AurisHaptics.TICK); onAddMarker() },
            colors = colors,
            typography = typography
        )

        HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)

        val hScrollState = rememberScrollState()
        val vScrollState = rememberScrollState()

        Row(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(vScrollState)
        ) {
            // Fixed left track headers
            Column(
                modifier = Modifier
                    .width(TRACK_LABEL_WIDTH_DP.dp)
                    .background(colors.surface)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(RULER_HEIGHT_DP.dp)
                        .background(colors.surfaceElevated.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${visibleTracks.size}T",
                        style = typography.mono.copy(fontSize = 9.sp),
                        color = colors.textTertiary
                    )
                }

                visibleTracks.forEach { track ->
                    val heightDp = trackHeightDp(track.type, timelineState.isExpanded)
                    TrackLabel(
                        track = track,
                        heightDp = heightDp,
                        showControls = activeTrackControlsId == track.id,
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

                // Add track button
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            showAddTrackMenu = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Add, "Add Track", tint = colors.accent, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("Track", style = typography.labelSmall, color = colors.accent)
                    }
                    DropdownMenu(
                        expanded = showAddTrackMenu,
                        onDismissRequest = { showAddTrackMenu = false }
                    ) {
                        listOf(
                            TrackType.VIDEO to "Video Track",
                            TrackType.OVERLAY to "Overlay Track",
                            TrackType.TEXT to "Text Track",
                            TrackType.AUDIO to "Audio Track",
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

            VerticalDivider(color = colors.borderSubtle, thickness = 0.5.dp)

            // Scrollable timeline canvas area with pinch-to-zoom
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
                    trackHeightDp(it.type, timelineState.isExpanded)
                }).dp

                Column(modifier = Modifier.width(contentWidthDp)) {
                    // Ruler with markers + scrub haptics
                    TimelineRuler(
                        durationMs = totalDurationMs,
                        pxPerMs = pxPerMs,
                        playheadMs = timelineState.playheadMs,
                        markers = project?.markers ?: emptyList(),
                        onPlayheadMove = onPlayheadMove,
                        onScrubHaptic = { haptic(AurisHaptics.TICK) },
                        colors = colors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(RULER_HEIGHT_DP.dp)
                    )

                    // Tracks
                    visibleTracks.forEach { track ->
                        val heightDp = trackHeightDp(track.type, timelineState.isExpanded)
                        TrackRow(
                            track = track,
                            pxPerMs = pxPerMs,
                            selectedClipId = selectedClipId,
                            showWaveforms = timelineState.showWaveforms,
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
                            color = colors.teal,
                            start = Offset(0f, 0f),
                            end = Offset(0f, size.height),
                            strokeWidth = 3.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f)
                        )
                    }
                }

                // Glowing Draggable Playhead
                val playheadX = timelineState.playheadMs * pxPerMs
                val playheadXDp = with(density) { playheadX.toDp() }
                val latestPlayhead by rememberUpdatedState(timelineState.playheadMs)
                var lastScrubHapticTime by remember { mutableStateOf(0L) }

                // Soft glow under playhead line
                Box(
                    modifier = Modifier
                        .offset(x = (playheadXDp - 3.dp).coerceAtLeast(0.dp))
                        .width(8.dp)
                        .height(totalHeightDp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    colors.accent.copy(alpha = 0.25f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                // Playhead line
                Box(
                    modifier = Modifier
                        .offset(x = playheadXDp)
                        .width(2.dp)
                        .height(totalHeightDp)
                        .background(
                            Brush.verticalGradient(
                                listOf(colors.accent, colors.teal)
                            )
                        )
                )
                // Draggable Playhead Cap
                Box(
                    modifier = Modifier
                        .offset(x = (playheadXDp - 9.dp).coerceAtLeast(0.dp), y = 2.dp)
                        .size(20.dp, 18.dp)
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 10.dp, bottomEnd = 10.dp))
                        .background(Brush.linearGradient(listOf(colors.accent, colors.teal)))
                        .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 10.dp, bottomEnd = 10.dp))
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
                        .testTag("timeline_playhead_handle"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 2.dp, height = 6.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.9f))
                    )
                }
            }
        }
    }
}

private fun trackHeightDp(type: TrackType, expanded: Boolean): Int {
    if (!expanded) return 38
    return when (type) {
        TrackType.VIDEO, TrackType.OVERLAY -> 58
        TrackType.AUDIO, TrackType.SFX, TrackType.VOICEOVER -> 50
        TrackType.TEXT, TrackType.SUBTITLE -> 40
    }
}

@Composable
private fun TimelineControls(
    hasSelection: Boolean,
    selectedClipMuted: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    zoom: Float,
    isSnapping: Boolean,
    isExpanded: Boolean,
    showAllTracks: Boolean,
    hiddenTrackCount: Int,
    onAddClip: () -> Unit,
    onSplitClip: () -> Unit,
    onOpenTrim: () -> Unit,
    onDuplicateClip: () -> Unit,
    onDeleteClip: () -> Unit,
    onToggleClipMute: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onZoomChange: (Float) -> Unit,
    onToggleSnapping: () -> Unit,
    onToggleExpanded: () -> Unit,
    onToggleAllTracks: () -> Unit,
    onAddMarker: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Primary Inline Actions: Add clip, Split, Trim, Duplicate, Delete, Mute, Undo, Redo
        TimelineInlineChip("Add", Icons.Outlined.Add, true, colors.accentLight, colors.accentContainer, onAddClip, "timeline_add_clip")
        TimelineInlineChip("Split", Icons.Outlined.ContentCut, true, colors.textPrimary, colors.surfaceElevated, onSplitClip, "timeline_split_clip")
        TimelineInlineChip("Trim", Icons.Outlined.Tune, hasSelection, colors.textPrimary, colors.surfaceElevated, onOpenTrim, "timeline_trim_clip")
        TimelineInlineChip("Dup", Icons.Outlined.ContentCopy, hasSelection, colors.textPrimary, colors.surfaceElevated, onDuplicateClip, "timeline_dup_clip")
        TimelineInlineChip(
            label = if (selectedClipMuted) "Unmute" else "Mute",
            icon = if (selectedClipMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
            enabled = hasSelection,
            tint = if (selectedClipMuted) colors.warning else colors.textPrimary,
            bg = if (selectedClipMuted) colors.warning.copy(alpha = 0.16f) else colors.surfaceElevated,
            onClick = onToggleClipMute,
            tag = "timeline_mute_clip"
        )
        TimelineInlineChip("Del", Icons.Outlined.DeleteOutline, hasSelection, colors.error, colors.error.copy(alpha = 0.12f), onDeleteClip, "timeline_delete_clip")

        VerticalDivider(modifier = Modifier.height(18.dp).padding(horizontal = 2.dp), color = colors.borderSubtle)

        IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(30.dp).testTag("timeline_undo")) {
            Icon(Icons.AutoMirrored.Outlined.Undo, "Undo", tint = if (canUndo) colors.textPrimary else colors.textDisabled, modifier = Modifier.size(16.dp))
        }
        IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(30.dp).testTag("timeline_redo")) {
            Icon(Icons.AutoMirrored.Outlined.Redo, "Redo", tint = if (canRedo) colors.textPrimary else colors.textDisabled, modifier = Modifier.size(16.dp))
        }

        VerticalDivider(modifier = Modifier.height(18.dp).padding(horizontal = 2.dp), color = colors.borderSubtle)

        // Snap indicator pill
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (isSnapping) colors.teal.copy(alpha = 0.16f) else Color.Transparent)
                .border(
                    1.dp,
                    if (isSnapping) colors.teal.copy(alpha = 0.45f) else colors.borderSubtle,
                    RoundedCornerShape(10.dp)
                )
                .clickable(onClick = onToggleSnapping)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(
                    Icons.Outlined.GridOn,
                    contentDescription = "Snap",
                    tint = if (isSnapping) colors.teal else colors.textTertiary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    "Snap",
                    style = typography.labelSmall,
                    color = if (isSnapping) colors.teal else colors.textTertiary
                )
            }
        }

        IconButton(onClick = onAddMarker, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Outlined.BookmarkAdd, "Add Marker", tint = colors.textSecondary, modifier = Modifier.size(15.dp))
        }
        IconButton(onClick = onToggleExpanded, modifier = Modifier.size(28.dp)) {
            Icon(
                if (isExpanded) Icons.Outlined.UnfoldLess else Icons.Outlined.UnfoldMore,
                "Toggle Track Height",
                tint = colors.textSecondary,
                modifier = Modifier.size(15.dp)
            )
        }
        if (hiddenTrackCount > 0 || showAllTracks) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (showAllTracks) colors.accentContainer else Color.Transparent)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleAllTracks)
                    .padding(horizontal = 7.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (showAllTracks) "Focus" else "+$hiddenTrackCount",
                    style = typography.labelSmall,
                    color = if (showAllTracks) colors.accentLight else colors.textSecondary
                )
            }
        }
        IconButton(onClick = { onZoomChange((zoom / 1.4f).coerceAtLeast(0.15f)) }, modifier = Modifier.size(26.dp)) {
            Icon(Icons.Outlined.ZoomOut, "Zoom Out", tint = colors.textSecondary, modifier = Modifier.size(15.dp))
        }
        IconButton(onClick = { onZoomChange((zoom * 1.4f).coerceAtMost(8f)) }, modifier = Modifier.size(26.dp)) {
            Icon(Icons.Outlined.ZoomIn, "Zoom In", tint = colors.textSecondary, modifier = Modifier.size(15.dp))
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
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) bg else Color.Transparent)
            .border(1.dp, if (enabled) colors.borderSubtle else colors.borderSubtle.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, label, tint = effectiveTint, modifier = Modifier.size(13.dp))
        Text(label, style = typography.labelSmall, color = effectiveTint)
    }
}

@Composable
private fun TrackLabel(
    track: Track,
    heightDp: Int,
    showControls: Boolean,
    onToggleControls: () -> Unit,
    onMute: () -> Unit,
    onLock: () -> Unit,
    onHide: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val accentTint = when (track.type) {
        TrackType.VIDEO, TrackType.OVERLAY -> colors.timelineClipVideo
        TrackType.AUDIO, TrackType.SFX, TrackType.VOICEOVER -> colors.timelineClipAudio
        TrackType.TEXT, TrackType.SUBTITLE -> colors.timelineClipText
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .background(colors.surface)
            .clickable(onClick = onToggleControls)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accentTint)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = track.name.ifBlank { track.type.name.take(3) },
                style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textSecondary,
                maxLines = 1
            )
        }
        if (showControls || track.isMuted || track.isLocked || track.isHidden) {
            Spacer(Modifier.height(3.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(
                    if (track.isMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                    contentDescription = "Mute Track",
                    tint = if (track.isMuted) colors.error else colors.textTertiary,
                    modifier = Modifier.size(13.dp).clickable(onClick = onMute)
                )
                Icon(
                    if (track.isLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    contentDescription = "Lock Track",
                    tint = if (track.isLocked) colors.warning else colors.textTertiary,
                    modifier = Modifier.size(13.dp).clickable(onClick = onLock)
                )
                Icon(
                    if (track.isHidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = "Hide Track",
                    tint = if (track.isHidden) colors.textDisabled else colors.textTertiary,
                    modifier = Modifier.size(13.dp).clickable(onClick = onHide)
                )
            }
        }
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
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val currentPlayhead by rememberUpdatedState(playheadMs)
    var lastHapticTime by remember { mutableStateOf(0L) }
    val tickColor = colors.textTertiary.copy(alpha = 0.45f)
    val labelArgb = colors.textSecondary.toArgb()

    Canvas(
        modifier = modifier
            .background(colors.surfaceElevated.copy(alpha = 0.72f))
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
            textSize = with(density) { 9.sp.toPx() }
            isAntiAlias = true
        }

        val stepMs = when {
            pxPerMs < 0.02f -> 60_000L
            pxPerMs < 0.1f  -> 10_000L
            pxPerMs < 0.5f  -> 5_000L
            pxPerMs < 2f    -> 1_000L
            else            -> 500L
        }

        var t = 0L
        while (t <= durationMs + stepMs) {
            val x = t * pxPerMs
            if (x > size.width) break
            // Major tick
            drawLine(
                color = tickColor,
                start = Offset(x, size.height * 0.58f),
                end = Offset(x, size.height),
                strokeWidth = 1.2f
            )
            // Minor half-step tick
            val midX = (t + stepMs / 2L) * pxPerMs
            if (midX <= size.width) {
                drawLine(
                    color = tickColor.copy(alpha = 0.45f),
                    start = Offset(midX, size.height * 0.76f),
                    end = Offset(midX, size.height),
                    strokeWidth = 1f
                )
            }
            drawContext.canvas.nativeCanvas.drawText(
                formatTimecode(t),
                x + 3f,
                size.height * 0.46f,
                textPaint
            )
            t += stepMs
        }

        // Draw markers (amber diamonds for Beat Sync, teal diamonds for manual markers)
        markers.forEach { marker ->
            val mx = marker.timeMs * pxPerMs
            val r = 5.5f
            val cy = size.height * 0.78f
            val path = Path().apply {
                moveTo(mx, cy - r)
                lineTo(mx + r, cy)
                lineTo(mx, cy + r)
                lineTo(mx - r, cy)
                close()
            }
            drawPath(
                path = path,
                color = if (marker.isBeatMarker) colors.warning else colors.teal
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
    onClipSelect: (String?) -> Unit,
    onClipMove: (String, Long, Boolean) -> Unit,
    onClearSnapGuide: () -> Unit,
    onClipTrim: (String, Long, Long, Long, Long, Boolean) -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val trackColor = when (track.type) {
        TrackType.VIDEO, TrackType.OVERLAY -> colors.timelineClipVideo
        TrackType.AUDIO, TrackType.SFX, TrackType.VOICEOVER -> colors.timelineClipAudio
        TrackType.TEXT, TrackType.SUBTITLE -> colors.timelineClipText
    }

    Box(
        modifier = modifier
            .background(if (track.isHidden) colors.timelineTrackBg.copy(alpha = 0.45f) else colors.timelineTrackBg)
            .alpha(if (track.isHidden) 0.5f else 1f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClipSelect(null) }
    ) {
        HorizontalDivider(
            modifier = Modifier.align(Alignment.BottomCenter),
            color = colors.borderSubtle,
            thickness = 0.5.dp
        )

        track.clips.forEach { clip ->
            key(clip.id) {
                val latestClip by rememberUpdatedState(clip)
                val clipStartDp = with(density) { (clip.startTimeMs * pxPerMs).toDp() }
                val clipWidthDp = with(density) { (clip.durationMs * pxPerMs).toDp() }.coerceAtLeast(22.dp)
                val isSelected = clip.id == selectedClipId
                val clipShape = RoundedCornerShape(10.dp)

                val borderColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White else Color.White.copy(alpha = 0.16f),
                    animationSpec = tween(160),
                    label = "clipBorder"
                )

                Box(
                    modifier = Modifier
                        .offset(x = clipStartDp)
                        .width(clipWidthDp)
                        .fillMaxHeight()
                        .padding(vertical = 4.dp)
                        .clip(clipShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    trackColor.copy(alpha = if (isSelected) 0.96f else 0.78f),
                                    trackColor.copy(alpha = if (isSelected) 0.78f else 0.56f)
                                )
                            )
                        )
                        .border(
                            width = if (isSelected) 1.8.dp else 0.75.dp,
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
                    // Async cached video/image thumbnail filmstrip for VIDEO & OVERLAY tracks
                    if ((track.type == TrackType.VIDEO || track.type == TrackType.OVERLAY) && clip.mediaUri.isNotBlank()) {
                        if (clip.type == ClipType.IMAGE) {
                            AsyncImage(
                                model = clip.mediaUri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().alpha(0.68f)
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
                                Row(modifier = Modifier.fillMaxSize().alpha(0.70f)) {
                                    frames.forEach { bmp ->
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.weight(1f).fillMaxHeight()
                                        )
                                    }
                                }
                                // Subtle dark gradient scrim so clip title remains legible
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Black.copy(alpha = 0.42f), Color.Black.copy(alpha = 0.22f))
                                            )
                                        )
                                )
                            }
                        }
                    }

                    // Crisp rounded waveform overlay for audio clips
                    if (showWaveforms && (clip.waveform.isNotEmpty() || track.type == TrackType.AUDIO || track.type == TrackType.SFX || track.type == TrackType.VOICEOVER)) {
                        val peaks = remember(clip.id, clip.waveform) {
                            if (clip.waveform.isNotEmpty()) clip.waveform
                            else List(32) { i -> 0.25f + 0.55f * kotlin.math.abs(kotlin.math.sin((i + clip.id.hashCode()) * 0.65)).toFloat() }
                        }
                        Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 5.dp)) {
                            val barSlot = (size.width / peaks.size.coerceAtLeast(1)).coerceAtLeast(2.5f)
                            val barW = (barSlot * 0.58f).coerceAtLeast(1.5f)
                            peaks.forEachIndexed { idx, amp ->
                                val barH = (amp.coerceIn(0.10f, 1f) * size.height * 0.86f)
                                val x = idx * barSlot
                                val top = (size.height - barH) / 2f
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.42f),
                                    topLeft = Offset(x, top),
                                    size = Size(barW, barH),
                                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                                )
                            }
                        }
                    }

                    // Keyframe diamonds along bottom edge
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

                    // Clip Label & subtle metadata badges
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(horizontal = if (isSelected) 14.dp else 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val clipLabel = when {
                            clip.textData != null -> clip.textData.text.take(18)
                            clip.label.isNotBlank() -> clip.label.take(18)
                            clip.mediaUri.isNotBlank() -> clip.mediaUri.substringAfterLast("/").take(18)
                            else -> track.name
                        }
                        Text(
                            text = clipLabel,
                            style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (kotlin.math.abs(clip.speed - 1f) > 0.02f) {
                            Text(
                                text = "${String.format("%.1f", clip.speed)}x",
                                style = typography.mono.copy(fontSize = 9.sp),
                                color = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.Black.copy(alpha = 0.35f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                        if (clip.transition != null) {
                            Icon(
                                Icons.Outlined.AutoAwesomeMotion,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }

                    // Precision Trim Handles when selected
                    if (isSelected && !track.isLocked) {
                        // Left trim handle
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(12.dp)
                                .fillMaxHeight()
                                .background(Color.White.copy(alpha = 0.92f))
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
                                    .background(trackColor)
                            )
                        }

                        // Right trim handle
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(12.dp)
                                .fillMaxHeight()
                                .background(Color.White.copy(alpha = 0.92f))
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
                                    .background(trackColor)
                            )
                        }
                    }
                }
            }
        }
    }
}
