package com.auriscut.app.ui.screens.editor.timeline

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.auriscut.app.data.model.*
import com.auriscut.app.ui.screens.editor.preview.formatTimecode
import com.auriscut.app.ui.theme.*
import kotlin.math.roundToLong

private const val RULER_HEIGHT_DP = 28
private const val TRACK_LABEL_WIDTH_DP = 68
private const val DEFAULT_PX_PER_SEC = 80f

@Composable
fun TimelineView(
    project: Project?,
    timelineState: TimelineState,
    selectedClipId: String?,
    onPlayheadMove: (Long) -> Unit,
    onClipSelect: (String?) -> Unit,
    onClipMove: (String, Long, Boolean) -> Unit,
    onClearSnapGuide: () -> Unit,
    onClipTrim: (String, Long, Long, Long, Long, Boolean) -> Unit,
    onZoomChange: (Float) -> Unit,
    onToggleSnapping: () -> Unit,
    onToggleExpanded: () -> Unit,
    onAddMarker: () -> Unit,
    onTrackMute: (String) -> Unit,
    onTrackLock: (String) -> Unit,
    onTrackHide: (String) -> Unit,
    onAddTrack: (TrackType) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val density = LocalDensity.current
    val pxPerMs = DEFAULT_PX_PER_SEC * timelineState.zoom / 1000f
    val currentZoom by rememberUpdatedState(timelineState.zoom)

    var timelineWidthPx by remember { mutableStateOf(0) }
    var showAddTrackMenu by remember { mutableStateOf(false) }
    var activeTrackControlsId by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .background(colors.background)
            .onSizeChanged { timelineWidthPx = it.width }
    ) {
        // Timeline control bar
        TimelineControls(
            zoom = timelineState.zoom,
            isSnapping = timelineState.isSnapping,
            isExpanded = timelineState.isExpanded,
            onZoomChange = onZoomChange,
            onToggleSnapping = onToggleSnapping,
            onToggleExpanded = onToggleExpanded,
            onAddMarker = onAddMarker,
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
            // Track labels (fixed left column)
            Column(
                modifier = Modifier
                    .width(TRACK_LABEL_WIDTH_DP.dp)
                    .background(colors.surface)
            ) {
                Spacer(Modifier.height(RULER_HEIGHT_DP.dp))
                project?.tracks?.forEach { track ->
                    val heightDp = trackHeightDp(track.type, timelineState.isExpanded)
                    TrackLabel(
                        track = track,
                        heightDp = heightDp,
                        showControls = activeTrackControlsId == track.id,
                        onToggleControls = {
                            activeTrackControlsId = if (activeTrackControlsId == track.id) null else track.id
                        },
                        onMute = { onTrackMute(track.id) },
                        onLock = { onTrackLock(track.id) },
                        onHide = { onTrackHide(track.id) },
                        colors = colors,
                        typography = typography
                    )
                }

                // Add track button
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .clickable { showAddTrackMenu = true },
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Add, "Add Track", tint = colors.accent, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("Track", style = typography.caption, color = colors.accent)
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
                                    showAddTrackMenu = false
                                }
                            )
                        }
                    }
                }
            }

            VerticalDivider(color = colors.border, thickness = 0.5.dp)

            // Scrollable timeline canvas area (with pinch-to-zoom)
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
                val totalHeightDp = (RULER_HEIGHT_DP + (project?.tracks?.sumOf {
                    trackHeightDp(it.type, timelineState.isExpanded)
                } ?: 0)).dp

                Column(modifier = Modifier.width(contentWidthDp)) {
                    // Ruler with markers
                    TimelineRuler(
                        durationMs = totalDurationMs,
                        pxPerMs = pxPerMs,
                        playheadMs = timelineState.playheadMs,
                        markers = project?.markers ?: emptyList(),
                        onPlayheadMove = onPlayheadMove,
                        colors = colors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(RULER_HEIGHT_DP.dp)
                    )

                    // Tracks
                    project?.tracks?.forEach { track ->
                        val heightDp = trackHeightDp(track.type, timelineState.isExpanded)
                        TrackRow(
                            track = track,
                            pxPerMs = pxPerMs,
                            selectedClipId = selectedClipId,
                            showWaveforms = timelineState.showWaveforms,
                            onClipSelect = onClipSelect,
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

                // Snap guide vertical dashed line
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
                            strokeWidth = 3f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        )
                    }
                }

                // Playhead line
                val playheadX = timelineState.playheadMs * pxPerMs
                val playheadXDp = with(density) { playheadX.toDp() }
                Box(
                    modifier = Modifier
                        .offset(x = playheadXDp)
                        .width(2.dp)
                        .height(totalHeightDp)
                        .background(colors.timelinePlayhead)
                )
                // Playhead handle
                Box(
                    modifier = Modifier
                        .offset(x = (playheadXDp - 6.dp).coerceAtLeast(0.dp))
                        .size(14.dp, 14.dp)
                        .clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp))
                        .background(colors.timelinePlayhead)
                )
            }
        }
    }
}

private fun trackHeightDp(type: TrackType, expanded: Boolean): Int {
    if (!expanded) return 34
    return when (type) {
        TrackType.VIDEO, TrackType.OVERLAY -> 58
        TrackType.AUDIO, TrackType.SFX, TrackType.VOICEOVER -> 50
        TrackType.TEXT, TrackType.SUBTITLE -> 40
    }
}

@Composable
private fun TimelineControls(
    zoom: Float,
    isSnapping: Boolean,
    isExpanded: Boolean,
    onZoomChange: (Float) -> Unit,
    onToggleSnapping: () -> Unit,
    onToggleExpanded: () -> Unit,
    onAddMarker: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("Timeline", style = typography.labelMedium, color = colors.textTertiary)

        // Snap toggle
        IconButton(onClick = onToggleSnapping, modifier = Modifier.size(28.dp)) {
            Icon(
                Icons.Outlined.GridOn,
                contentDescription = "Snap",
                tint = if (isSnapping) colors.teal else colors.textTertiary,
                modifier = Modifier.size(16.dp)
            )
        }

        // Add Marker
        IconButton(onClick = onAddMarker, modifier = Modifier.size(28.dp)) {
            Icon(
                Icons.Outlined.BookmarkAdd,
                contentDescription = "Add Marker",
                tint = colors.textSecondary,
                modifier = Modifier.size(16.dp)
            )
        }

        // Expand / Collapse track heights
        IconButton(onClick = onToggleExpanded, modifier = Modifier.size(28.dp)) {
            Icon(
                if (isExpanded) Icons.Outlined.UnfoldLess else Icons.Outlined.UnfoldMore,
                contentDescription = "Toggle Track Height",
                tint = colors.textSecondary,
                modifier = Modifier.size(16.dp)
            )
        }

        Spacer(Modifier.weight(1f))

        IconButton(
            onClick = { onZoomChange((zoom / 1.4f).coerceAtLeast(0.15f)) },
            modifier = Modifier.size(26.dp)
        ) {
            Icon(Icons.Outlined.ZoomOut, "Zoom Out", tint = colors.textSecondary, modifier = Modifier.size(15.dp))
        }
        Slider(
            value = zoom,
            onValueChange = onZoomChange,
            valueRange = 0.15f..8f,
            modifier = Modifier.width(72.dp),
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.border
            )
        )
        IconButton(
            onClick = { onZoomChange((zoom * 1.4f).coerceAtMost(8f)) },
            modifier = Modifier.size(26.dp)
        ) {
            Icon(Icons.Outlined.ZoomIn, "Zoom In", tint = colors.textSecondary, modifier = Modifier.size(15.dp))
        }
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
            .padding(horizontal = 5.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = when (track.type) {
                    TrackType.VIDEO -> Icons.Outlined.Movie
                    TrackType.AUDIO -> Icons.Outlined.MusicNote
                    TrackType.TEXT -> Icons.Outlined.Title
                    TrackType.SUBTITLE -> Icons.Outlined.ClosedCaption
                    TrackType.OVERLAY -> Icons.Outlined.Layers
                    TrackType.SFX -> Icons.Outlined.VolumeUp
                    TrackType.VOICEOVER -> Icons.Outlined.Mic
                },
                contentDescription = null,
                tint = accentTint,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(3.dp))
            Text(
                text = track.name.ifBlank { track.type.name.take(3) },
                style = typography.caption,
                color = colors.textSecondary,
                maxLines = 1
            )
        }
        if (showControls || track.isMuted || track.isLocked || track.isHidden) {
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    if (track.isMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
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
private fun TimelineRuler(
    durationMs: Long,
    pxPerMs: Float,
    playheadMs: Long,
    markers: List<TimelineMarker>,
    onPlayheadMove: (Long) -> Unit,
    colors: AURISColorScheme,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val currentPlayhead by rememberUpdatedState(playheadMs)
    Canvas(
        modifier = modifier
            .background(Color(0xFF161622))
            .pointerInput(pxPerMs) {
                detectTapGestures { offset ->
                    val ms = (offset.x / pxPerMs).toLong().coerceAtLeast(0)
                    onPlayheadMove(ms)
                }
            }
            .pointerInput(pxPerMs) {
                detectHorizontalDragGestures { _, dragAmount ->
                    val deltaMsFromDrag = (dragAmount / pxPerMs).toLong()
                    onPlayheadMove((currentPlayhead + deltaMsFromDrag).coerceAtLeast(0))
                }
            }
    ) {
        val textPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.argb(160, 180, 180, 200)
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
            drawLine(
                color = Color(0xFF3A3A4A),
                start = Offset(x, size.height * 0.62f),
                end = Offset(x, size.height),
                strokeWidth = 1f
            )
            drawContext.canvas.nativeCanvas.drawText(
                formatTimecode(t),
                x + 2f,
                size.height * 0.5f,
                textPaint
            )
            t += stepMs
        }

        // Draw markers as teal/warning diamonds
        markers.forEach { marker ->
            val mx = marker.timeMs * pxPerMs
            val r = 6f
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
                val clipWidthDp = with(density) { (clip.durationMs * pxPerMs).toDp() }.coerceAtLeast(18.dp)
                val isSelected = clip.id == selectedClipId

                Box(
                    modifier = Modifier
                        .offset(x = clipStartDp)
                        .width(clipWidthDp)
                        .fillMaxHeight()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isSelected) trackColor else trackColor.copy(alpha = 0.72f))
                        .border(
                            width = if (isSelected) 2.dp else 0.5.dp,
                            color = if (isSelected) Color.White else Color.Black.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(6.dp)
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
                    // Waveform overlay for audio clips
                    if (showWaveforms && clip.waveform.isNotEmpty()) {
                        Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 4.dp)) {
                            val peaks = clip.waveform
                            val barW = (size.width / peaks.size.coerceAtLeast(1)).coerceAtLeast(2f)
                            peaks.forEachIndexed { idx, amp ->
                                val barH = (amp.coerceIn(0.08f, 1f) * size.height * 0.8f)
                                val x = idx * barW
                                val top = (size.height - barH) / 2f
                                drawRect(
                                    color = Color.White.copy(alpha = 0.38f),
                                    topLeft = Offset(x, top),
                                    size = Size((barW * 0.65f).coerceAtLeast(1.5f), barH)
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

                    // Clip Label & badges
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val clipLabel = when {
                            clip.textData != null -> clip.textData.text.take(16)
                            clip.label.isNotBlank() -> clip.label.take(16)
                            clip.mediaUri.isNotBlank() -> clip.mediaUri.substringAfterLast("/").take(16)
                            else -> track.name
                        }
                        Text(
                            text = clipLabel,
                            style = typography.caption,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (clip.speed != 1f) {
                            Text(
                                text = "${String.format("%.1f", clip.speed)}x",
                                style = typography.caption,
                                color = Color.White.copy(alpha = 0.8f)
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

                    // Trim handles when selected
                    if (isSelected && !track.isLocked) {
                        // Left trim handle
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(10.dp)
                                .fillMaxHeight()
                                .background(Color.White.copy(alpha = 0.85f))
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
                                }
                        )

                        // Right trim handle
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(10.dp)
                                .fillMaxHeight()
                                .background(Color.White.copy(alpha = 0.85f))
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
                                }
                        )
                    }
                }
            }
        }
    }
}
