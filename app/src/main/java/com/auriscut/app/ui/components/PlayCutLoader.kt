package com.auriscut.app.ui.components

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auriscut.app.ui.theme.AURIScutTheme
import kotlin.math.PI
import kotlin.math.sin

// ─────────────────────────────────────────────────────────────────────────────
// Play Cut Loader — Tweakable Timing, Geometry & Style Constants
// ─────────────────────────────────────────────────────────────────────────────

// 1. Layout & Typography (compact inline default, overrideable via PlayCutLoader params)
const val PLAY_CUT_DEFAULT_ICON_SIZE_DP = 28f
const val PLAY_CUT_ROW_GAP_DP = 8f
const val PLAY_CUT_TEXT_SIZE_SP = 14f

// 2. Theme Palette Constants
val PlayCutLightIconColor = Color(0xFF1C1503)
val PlayCutLightTextColor = Color(0xFF8A8578)
val PlayCutLightScreenBg = Color(0xFFECEBE7)

val PlayCutDarkIconColor = Color(0xFFF2F2F2)
val PlayCutDarkTextColor = Color(0xFF8C8C8C)
val PlayCutDarkScreenBg = Color(0xFF141414)

// 3. Design-Space & Triangle Geometry (760x760 square centered at centroid (540, 551))
const val PLAY_CUT_DESIGN_SIZE = 760f
const val PLAY_CUT_CENTROID_X = 540f
const val PLAY_CUT_CENTROID_Y = 551f

const val PLAY_CUT_P1_X = 413f
const val PLAY_CUT_P1_Y = 313f
const val PLAY_CUT_P2_X = 794f
const val PLAY_CUT_P2_Y = 551f
const val PLAY_CUT_P3_X = 413f
const val PLAY_CUT_P3_Y = 789f

const val PLAY_CUT_FILLED_STROKE_WIDTH = 44f
const val PLAY_CUT_OUTLINE_STROKE_WIDTH = 18f
const val PLAY_CUT_CUT_LINE_STROKE_WIDTH = 16f

// Diagonal cut: 133.6° through (638.7, 464.3), direction vector u = (-0.6894, 0.7246)
const val PLAY_CUT_ANGLE_DEG = 133.6f
const val PLAY_CUT_ORIGIN_X = 638.7f
const val PLAY_CUT_ORIGIN_Y = 464.3f
const val PLAY_CUT_DIR_U_X = -0.6894f
const val PLAY_CUT_DIR_U_Y = 0.7246f
// In local frame where +x is along u = (-0.6894, 0.7246) at 133.6°,
// the +y axis (90° counter-clockwise / local y > 0) is n = (-0.7246, -0.6894).
const val PLAY_CUT_NORM_N_X = -0.7246f
const val PLAY_CUT_NORM_N_Y = -0.6894f
const val PLAY_CUT_HALF_PLANE_EXTENT = 1600f
const val PLAY_CUT_LINE_HALF_SPAN = 480f

// 4. Loop & Stage Timing Constants (seconds)
const val PLAY_CUT_LOOP_DURATION_S = 3.6f
const val PLAY_CUT_LOOP_DURATION_MS = 3600
const val PLAY_CUT_STATIC_REDUCED_MOTION_TIME_S = 2.7f

// Stage 1: Draw-on (0.00 -> 0.50 s)
const val PLAY_CUT_DRAW_ON_START_S = 0.00f
const val PLAY_CUT_DRAW_ON_END_S = 0.50f

// Stage 2: Fill pop (fade 0.40 -> 0.70 s, scale 0.86 -> 1.0 over 0.40 -> 0.90 s)
const val PLAY_CUT_FILL_FADE_IN_START_S = 0.40f
const val PLAY_CUT_FILL_FADE_IN_END_S = 0.70f
const val PLAY_CUT_POP_SCALE_START_S = 0.40f
const val PLAY_CUT_POP_SCALE_END_S = 0.90f
const val PLAY_CUT_POP_SCALE_FROM = 0.86f
const val PLAY_CUT_POP_SCALE_OVERSHOOT = 1.75f

// Stage 3: Cut line (draw 1.00 -> 1.30 s, fade out 1.35 -> 1.60 s)
const val PLAY_CUT_LINE_DRAW_START_S = 1.00f
const val PLAY_CUT_LINE_DRAW_END_S = 1.30f
const val PLAY_CUT_LINE_FADE_START_S = 1.35f
const val PLAY_CUT_LINE_FADE_END_S = 1.60f

// Stage 4: Shear split (1.20 -> 1.75 s, slide up to 130 units, rotate ±9° around centroid)
const val PLAY_CUT_SPLIT_START_S = 1.20f
const val PLAY_CUT_SPLIT_END_S = 1.75f
const val PLAY_CUT_SPLIT_MAX_SLIDE = 130f
const val PLAY_CUT_SPLIT_MAX_ROT_DEG = 9f

// Stage 5: Snap back (1.85 -> 2.25 s, strong back-ease overshoot ~1.9, clamped at -14 units)
const val PLAY_CUT_SNAP_START_S = 1.85f
const val PLAY_CUT_SNAP_END_S = 2.25f
const val PLAY_CUT_SNAP_OVERSHOOT = 1.9f
const val PLAY_CUT_SNAP_MIN_CLAMP_OFFSET = -14f

// Stage 6: Impact pulse (2.15 -> 2.50 s, +6% scale half sine)
const val PLAY_CUT_IMPACT_START_S = 2.15f
const val PLAY_CUT_IMPACT_END_S = 2.50f
const val PLAY_CUT_IMPACT_SCALE_BOOST = 0.06f

// Stage 7: Shine sweep (2.40 -> 3.00 s, 120 units wide, skewed 20°, 50% bg color)
const val PLAY_CUT_SHINE_START_S = 2.40f
const val PLAY_CUT_SHINE_END_S = 3.00f
const val PLAY_CUT_SHINE_WIDTH = 120f
const val PLAY_CUT_SHINE_SKEW_DEG = 20f
const val PLAY_CUT_SHINE_PEAK_ALPHA = 0.50f

// Stage 8: Exit (3.00 -> 3.60 s: fill fade 3.00 -> 3.30, scale to 0.9 over 3.00 -> 3.50, outline draw-off 3.05 -> 3.55)
const val PLAY_CUT_EXIT_FILL_START_S = 3.00f
const val PLAY_CUT_EXIT_FILL_END_S = 3.30f
const val PLAY_CUT_EXIT_SCALE_START_S = 3.00f
const val PLAY_CUT_EXIT_SCALE_END_S = 3.50f
const val PLAY_CUT_EXIT_SCALE_TO = 0.90f
const val PLAY_CUT_DRAW_OFF_START_S = 3.05f
const val PLAY_CUT_DRAW_OFF_END_S = 3.55f

// 5. Text Pulsing Dots Constants
const val PLAY_CUT_DOT_CYCLE_S = 1.4f
const val PLAY_CUT_DOT_PEAK_FRACTION = 0.30f
const val PLAY_CUT_DOT_MIN_ALPHA = 0.20f
const val PLAY_CUT_DOT_MAX_ALPHA = 1.00f
const val PLAY_CUT_DOT_0_DELAY_S = 0.0f
const val PLAY_CUT_DOT_1_DELAY_S = 0.2f
const val PLAY_CUT_DOT_2_DELAY_S = 0.4f

/**
 * Pre-allocated reusable drawing geometry for [PlayCutLoader] so zero objects are allocated
 * inside the 60fps Canvas draw loop.
 */
private class PlayCutScratch {
    val fullTrianglePath: Path = Path().apply {
        moveTo(PLAY_CUT_P1_X, PLAY_CUT_P1_Y)
        lineTo(PLAY_CUT_P2_X, PLAY_CUT_P2_Y)
        lineTo(PLAY_CUT_P3_X, PLAY_CUT_P3_Y)
        close()
    }

    val pathMeasure: PathMeasure = PathMeasure().apply {
        setPath(fullTrianglePath, true)
    }
    val contourLength: Float = pathMeasure.length

    // Reused every frame via reset() for partial outline draw-on / draw-off
    val partialOutlinePath: Path = Path()

    // Half-plane A: local y > 0 relative to (638.7, 464.3) along 133.6° cut vector u = (-0.6894, 0.7246)
    val halfPlaneAPath: Path = buildHalfPlanePolygon(positiveSide = true)

    // Half-plane B: local y < 0
    val halfPlaneBPath: Path = buildHalfPlanePolygon(positiveSide = false)

    // Expanded bounding triangle path for clipping the 16-unit cut line and 120-unit shine band
    val triangleClipPath: Path = fullTrianglePath

    val filledStroke: Stroke = Stroke(
        width = PLAY_CUT_FILLED_STROKE_WIDTH,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round
    )

    val outlineStroke: Stroke = Stroke(
        width = PLAY_CUT_OUTLINE_STROKE_WIDTH,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round
    )

    private fun buildHalfPlanePolygon(positiveSide: Boolean): Path {
        val sign = if (positiveSide) 1f else -1f
        val ext = PLAY_CUT_HALF_PLANE_EXTENT
        val ox = PLAY_CUT_ORIGIN_X
        val oy = PLAY_CUT_ORIGIN_Y
        val ux = PLAY_CUT_DIR_U_X
        val uy = PLAY_CUT_DIR_U_Y
        val nx = PLAY_CUT_NORM_N_X * sign
        val ny = PLAY_CUT_NORM_N_Y * sign

        // Rectangle spanning [-ext, +ext] along u and [0, +ext] along ±n
        val c1x = ox - ux * ext
        val c1y = oy - uy * ext
        val c2x = ox + ux * ext
        val c2y = oy + uy * ext
        val c3x = c2x + nx * ext
        val c3y = c2y + ny * ext
        val c4x = c1x + nx * ext
        val c4y = c1y + ny * ext

        return Path().apply {
            moveTo(c1x, c1y)
            lineTo(c2x, c2y)
            lineTo(c3x, c3y)
            lineTo(c4x, c4y)
            close()
        }
    }
}

/**
 * "Play Cut Loader" — Native Compose & Canvas inline mini loading indicator.
 *
 * - Horizontal [Row], vertically centered, 12dp gap, transparent background.
 * - Left: 52dp × 52dp Canvas icon in a 760×760 design space centered on the triangle's centroid (540, 551),
 *   unclipped so the shear split halves can overflow the 52dp box naturally.
 * - Right: [text] in Roboto Bold 20sp followed by three pulsing dots (1.4s cycle, 0/0.2/0.4s delays).
 * - Respects system "remove animations" / app reduced-motion settings by rendering the 2.7s static frame.
 */
@Composable
fun PlayCutLoader(
    modifier: Modifier = Modifier,
    text: String = "Searching YouTube",
    iconSize: Dp = PLAY_CUT_DEFAULT_ICON_SIZE_DP.dp,
    accentColor: Color? = null,
    surfaceBackgroundColor: Color? = null,
    isDarkThemeOverride: Boolean? = null
) {
    val context = LocalContext.current
    val systemAnimatorScale = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
    }
    val removeAnimations = AURIScutTheme.reducedMotion || systemAnimatorScale == 0f

    val themeColors = AURIScutTheme.colors
    val isDark = isDarkThemeOverride ?: !themeColors.isLight

    val resolvedIconColor = accentColor ?: if (isDark) PlayCutDarkIconColor else PlayCutLightIconColor
    val resolvedTextColor = if (isDark) PlayCutDarkTextColor else PlayCutLightTextColor
    val resolvedCutAndShineBgColor = surfaceBackgroundColor
        ?: if (isDark) PlayCutDarkScreenBg else PlayCutLightScreenBg

    // Single infinite transition driving both the 3.6s icon loop and the 1.4s dot cycle
    // (12,600ms is the exact LCM of 3,600ms and 1,400ms, or we drive two floats from one transition)
    val infiniteTransition = rememberInfiniteTransition(label = "play_cut_loader_transition")
    val loopTimeSeconds by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = PLAY_CUT_LOOP_DURATION_S,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = PLAY_CUT_LOOP_DURATION_MS,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "play_cut_loop_time_s"
    )
    val dotTimeSeconds by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = PLAY_CUT_DOT_CYCLE_S,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = (PLAY_CUT_DOT_CYCLE_S * 1000).toInt(),
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "play_cut_dot_time_s"
    )

    val effectiveTimeS = if (removeAnimations) PLAY_CUT_STATIC_REDUCED_MOTION_TIME_S else loopTimeSeconds
    val scratch = remember { PlayCutScratch() }

    val dot0Alpha = if (removeAnimations) 1f else computeDotAlpha(dotTimeSeconds, PLAY_CUT_DOT_0_DELAY_S)
    val dot1Alpha = if (removeAnimations) 1f else computeDotAlpha(dotTimeSeconds, PLAY_CUT_DOT_1_DELAY_S)
    val dot2Alpha = if (removeAnimations) 1f else computeDotAlpha(dotTimeSeconds, PLAY_CUT_DOT_2_DELAY_S)

    Row(
        modifier = modifier
            .semantics(mergeDescendants = true) {
                contentDescription = "$text..."
                liveRegion = LiveRegionMode.Polite
            }
            .testTag("play_cut_loader"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PLAY_CUT_ROW_GAP_DP.dp)
    ) {
        // Left: 52dp x 52dp Canvas icon (unclipped so split halves can overflow past edges)
        Canvas(
            modifier = Modifier
                .size(iconSize)
                .testTag("play_cut_loader_canvas")
        ) {
            drawPlayCutIconFrame(
                t = effectiveTimeS,
                iconColor = resolvedIconColor,
                cutAndShineBgColor = resolvedCutAndShineBgColor,
                scratch = scratch
            )
        }

        // Right: Roboto Bold 20sp text + three animated dots
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = text,
                color = resolvedTextColor,
                fontFamily = FontFamily.SansSerif, // Roboto on Android
                fontWeight = FontWeight.Bold,
                fontSize = PLAY_CUT_TEXT_SIZE_SP.sp
            )
            Text(
                text = ".",
                color = resolvedTextColor,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = PLAY_CUT_TEXT_SIZE_SP.sp,
                modifier = Modifier.graphicsLayer { alpha = dot0Alpha }
            )
            Text(
                text = ".",
                color = resolvedTextColor,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = PLAY_CUT_TEXT_SIZE_SP.sp,
                modifier = Modifier.graphicsLayer { alpha = dot1Alpha }
            )
            Text(
                text = ".",
                color = resolvedTextColor,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = PLAY_CUT_TEXT_SIZE_SP.sp,
                modifier = Modifier.graphicsLayer { alpha = dot2Alpha }
            )
        }
    }
}

/**
 * Zero-allocation 60fps draw routine for the 3.6-second Play Cut Loader timeline.
 */
private fun DrawScope.drawPlayCutIconFrame(
    t: Float,
    iconColor: Color,
    cutAndShineBgColor: Color,
    scratch: PlayCutScratch
) {
    // ── Derive timeline properties from t (0.0 .. 3.6 s) ─────────────────────

    // 1. Whole-icon scale:
    //    - Fill pop (0.40..0.90 s): 0.86 -> 1.0 with back-ease overshoot
    //    - Impact pulse (2.15..2.50 s): +6% half-sine
    //    - Exit (3.00..3.50 s): 1.0 -> 0.90
    val baseScale = when {
        t < PLAY_CUT_POP_SCALE_START_S -> 1.0f
        t < PLAY_CUT_POP_SCALE_END_S -> {
            val p = norm(t, PLAY_CUT_POP_SCALE_START_S, PLAY_CUT_POP_SCALE_END_S)
            val eased = backEase(p, PLAY_CUT_POP_SCALE_OVERSHOOT)
            PLAY_CUT_POP_SCALE_FROM + (1.0f - PLAY_CUT_POP_SCALE_FROM) * eased
        }
        t < PLAY_CUT_EXIT_SCALE_START_S -> 1.0f
        t < PLAY_CUT_EXIT_SCALE_END_S -> {
            val p = easeInOutCubic(norm(t, PLAY_CUT_EXIT_SCALE_START_S, PLAY_CUT_EXIT_SCALE_END_S))
            1.0f + (PLAY_CUT_EXIT_SCALE_TO - 1.0f) * p
        }
        else -> PLAY_CUT_EXIT_SCALE_TO
    }

    val impactScaleMultiplier = if (t in PLAY_CUT_IMPACT_START_S..PLAY_CUT_IMPACT_END_S) {
        val p = norm(t, PLAY_CUT_IMPACT_START_S, PLAY_CUT_IMPACT_END_S)
        1.0f + PLAY_CUT_IMPACT_SCALE_BOOST * sin(p * PI.toFloat())
    } else {
        1.0f
    }
    val totalScale = baseScale * impactScaleMultiplier

    // 2. Filled triangle alpha:
    //    - Fades in 0.40..0.70 s
    //    - Stays 1.0 until 3.00 s
    //    - Fades out 3.00..3.30 s
    val fillAlpha = when {
        t < PLAY_CUT_FILL_FADE_IN_START_S -> 0f
        t < PLAY_CUT_FILL_FADE_IN_END_S -> easeOutCubic(norm(t, PLAY_CUT_FILL_FADE_IN_START_S, PLAY_CUT_FILL_FADE_IN_END_S))
        t < PLAY_CUT_EXIT_FILL_START_S -> 1f
        t < PLAY_CUT_EXIT_FILL_END_S -> 1f - easeInOutCubic(norm(t, PLAY_CUT_EXIT_FILL_START_S, PLAY_CUT_EXIT_FILL_END_S))
        else -> 0f
    }.coerceIn(0f, 1f)

    // 3. Outline triangle (used only for draw-on 0.00..0.50 s and draw-off 3.05..3.55 s,
    //    with smooth handoff into/out of the filled triangle):
    var drawOutline = false
    var outlineStartFrac = 0f
    var outlineEndFrac = 0f
    var outlineAlpha = 1f

    if (t <= PLAY_CUT_FILL_FADE_IN_END_S) {
        drawOutline = true
        outlineStartFrac = 0f
        outlineEndFrac = if (t <= PLAY_CUT_DRAW_ON_END_S) {
            easeOutCubic(norm(t, PLAY_CUT_DRAW_ON_START_S, PLAY_CUT_DRAW_ON_END_S))
        } else {
            1f
        }
        // Fade out outline smoothly once fill reaches full opacity at 0.70 s
        if (t > PLAY_CUT_DRAW_ON_END_S) {
            outlineAlpha = 1f - norm(t, PLAY_CUT_DRAW_ON_END_S, PLAY_CUT_FILL_FADE_IN_END_S)
        }
    } else if (t in PLAY_CUT_EXIT_FILL_START_S..PLAY_CUT_DRAW_OFF_END_S) {
        drawOutline = true
        // Draw itself away from its start point over 3.05..3.55 s
        outlineStartFrac = if (t <= PLAY_CUT_DRAW_OFF_START_S) {
            0f
        } else {
            easeInOutCubic(norm(t, PLAY_CUT_DRAW_OFF_START_S, PLAY_CUT_DRAW_OFF_END_S))
        }
        outlineEndFrac = 1f
        outlineAlpha = if (t < PLAY_CUT_DRAW_OFF_START_S) {
            norm(t, PLAY_CUT_EXIT_FILL_START_S, PLAY_CUT_DRAW_OFF_START_S)
        } else {
            1f
        }
    }

    // 4 & 5. Shear split (1.20..1.75 s) & Snap back (1.85..2.25 s):
    //    - Slide distance along cut line up to 130 design units
    //    - Snap back with strong back-ease (overshoot ~1.9), crossing up to -14 units (clamped at -14)
    val slideOffsetUnits = when {
        t < PLAY_CUT_SPLIT_START_S -> 0f
        t < PLAY_CUT_SPLIT_END_S -> {
            val p = easeOutCubic(norm(t, PLAY_CUT_SPLIT_START_S, PLAY_CUT_SPLIT_END_S))
            PLAY_CUT_SPLIT_MAX_SLIDE * p
        }
        t < PLAY_CUT_SNAP_START_S -> PLAY_CUT_SPLIT_MAX_SLIDE
        t < PLAY_CUT_SNAP_END_S -> {
            val p = norm(t, PLAY_CUT_SNAP_START_S, PLAY_CUT_SNAP_END_S)
            val eased = backEase(p, PLAY_CUT_SNAP_OVERSHOOT)
            val rawOffset = PLAY_CUT_SPLIT_MAX_SLIDE * (1f - eased)
            rawOffset.coerceAtLeast(PLAY_CUT_SNAP_MIN_CLAMP_OFFSET)
        }
        else -> 0f
    }

    // Proportional rotation around centroid: Half A up to -9°, Half B up to +9°
    val slideRatio = (slideOffsetUnits / PLAY_CUT_SPLIT_MAX_SLIDE).coerceIn(-0.25f, 1f)
    val rotADeg = -PLAY_CUT_SPLIT_MAX_ROT_DEG * slideRatio
    val rotBDeg = PLAY_CUT_SPLIT_MAX_ROT_DEG * slideRatio

    // Map 760x760 design space centered at (540, 551) into the 52dp Canvas box
    val designScale = size.minDimension / PLAY_CUT_DESIGN_SIZE

    withTransform({
        translate(
            left = size.width / 2f - PLAY_CUT_CENTROID_X,
            top = size.height / 2f - PLAY_CUT_CENTROID_Y
        )
        scale(
            scaleX = designScale * totalScale,
            scaleY = designScale * totalScale,
            pivot = Offset(PLAY_CUT_CENTROID_X, PLAY_CUT_CENTROID_Y)
        )
    }) {
        // ── Filled Triangle (Solid or Split Halves A & B) ───────────────────
        if (fillAlpha > 0.002f) {
            val activeFillColor = iconColor.copy(alpha = fillAlpha)
            val isSplitActive = t in PLAY_CUT_SPLIT_START_S..PLAY_CUT_SNAP_END_S &&
                kotlin.math.abs(slideOffsetUnits) > 0.05f

            if (!isSplitActive) {
                drawPath(
                    path = scratch.fullTrianglePath,
                    color = activeFillColor,
                    style = Fill
                )
                drawPath(
                    path = scratch.fullTrianglePath,
                    color = activeFillColor,
                    style = scratch.filledStroke
                )
            } else {
                // Half A (local y > 0): slides +slideOffsetUnits along u and rotates rotADeg around centroid
                val shiftAX = PLAY_CUT_DIR_U_X * slideOffsetUnits
                val shiftAY = PLAY_CUT_DIR_U_Y * slideOffsetUnits
                withTransform({
                    rotate(
                        degrees = rotADeg,
                        pivot = Offset(PLAY_CUT_CENTROID_X, PLAY_CUT_CENTROID_Y)
                    )
                    translate(left = shiftAX, top = shiftAY)
                }) {
                    clipPath(scratch.halfPlaneAPath) {
                        drawPath(
                            path = scratch.fullTrianglePath,
                            color = activeFillColor,
                            style = Fill
                        )
                        drawPath(
                            path = scratch.fullTrianglePath,
                            color = activeFillColor,
                            style = scratch.filledStroke
                        )
                    }
                }

                // Half B (local y < 0): slides -slideOffsetUnits along u and rotates rotBDeg around centroid
                val shiftBX = -PLAY_CUT_DIR_U_X * slideOffsetUnits
                val shiftBY = -PLAY_CUT_DIR_U_Y * slideOffsetUnits
                withTransform({
                    rotate(
                        degrees = rotBDeg,
                        pivot = Offset(PLAY_CUT_CENTROID_X, PLAY_CUT_CENTROID_Y)
                    )
                    translate(left = shiftBX, top = shiftBY)
                }) {
                    clipPath(scratch.halfPlaneBPath) {
                        drawPath(
                            path = scratch.fullTrianglePath,
                            color = activeFillColor,
                            style = Fill
                        )
                        drawPath(
                            path = scratch.fullTrianglePath,
                            color = activeFillColor,
                            style = scratch.filledStroke
                        )
                    }
                }
            }
        }

        // ── Stage 3: Cut Line (1.00..1.30 s draw, 1.35..1.60 s fade out) ────
        if (t in PLAY_CUT_LINE_DRAW_START_S..PLAY_CUT_LINE_FADE_END_S) {
            val drawProg = easeInOutCubic(norm(t, PLAY_CUT_LINE_DRAW_START_S, PLAY_CUT_LINE_DRAW_END_S))
            val cutAlpha = if (t < PLAY_CUT_LINE_FADE_START_S) {
                1f
            } else {
                1f - easeInOutCubic(norm(t, PLAY_CUT_LINE_FADE_START_S, PLAY_CUT_LINE_FADE_END_S))
            }.coerceIn(0f, 1f)

            if (drawProg > 0.002f && cutAlpha > 0.002f) {
                val startX = PLAY_CUT_ORIGIN_X - PLAY_CUT_DIR_U_X * PLAY_CUT_LINE_HALF_SPAN
                val startY = PLAY_CUT_ORIGIN_Y - PLAY_CUT_DIR_U_Y * PLAY_CUT_LINE_HALF_SPAN
                val fullEndX = PLAY_CUT_ORIGIN_X + PLAY_CUT_DIR_U_X * PLAY_CUT_LINE_HALF_SPAN
                val fullEndY = PLAY_CUT_ORIGIN_Y + PLAY_CUT_DIR_U_Y * PLAY_CUT_LINE_HALF_SPAN

                val curEndX = startX + (fullEndX - startX) * drawProg
                val curEndY = startY + (fullEndY - startY) * drawProg

                clipPath(scratch.triangleClipPath) {
                    drawLine(
                        color = cutAndShineBgColor.copy(alpha = cutAlpha),
                        start = Offset(startX, startY),
                        end = Offset(curEndX, curEndY),
                        strokeWidth = PLAY_CUT_CUT_LINE_STROKE_WIDTH,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        // ── Stage 7: Shine Sweep (2.40..3.00 s, 120 units wide, skewed 20°) ─
        if (t in PLAY_CUT_SHINE_START_S..PLAY_CUT_SHINE_END_S) {
            val shineProg = easeInOutCubic(norm(t, PLAY_CUT_SHINE_START_S, PLAY_CUT_SHINE_END_S))
            // Sweep from left of triangle (x = 290) to right of triangle (x = 890)
            val centerX = 290f + (890f - 290f) * shineProg
            val halfW = PLAY_CUT_SHINE_WIDTH / 2f

            clipPath(scratch.triangleClipPath) {
                withTransform({
                    rotate(
                        degrees = PLAY_CUT_SHINE_SKEW_DEG,
                        pivot = Offset(centerX, PLAY_CUT_CENTROID_Y)
                    )
                }) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.0f to Color.Transparent,
                            0.5f to cutAndShineBgColor.copy(alpha = PLAY_CUT_SHINE_PEAK_ALPHA),
                            1.0f to Color.Transparent,
                            startX = centerX - halfW,
                            endX = centerX + halfW
                        ),
                        topLeft = Offset(centerX - halfW, PLAY_CUT_CENTROID_Y - 460f),
                        size = androidx.compose.ui.geometry.Size(PLAY_CUT_SHINE_WIDTH, 920f)
                    )
                }
            }
        }

        // ── Stage 1 & 8: Outline Triangle (Draw-on and Draw-off) ────────────
        if (drawOutline && outlineAlpha > 0.002f && outlineEndFrac - outlineStartFrac > 0.002f) {
            scratch.partialOutlinePath.reset()
            scratch.pathMeasure.getSegment(
                startDistance = scratch.contourLength * outlineStartFrac.coerceIn(0f, 1f),
                stopDistance = scratch.contourLength * outlineEndFrac.coerceIn(0f, 1f),
                destination = scratch.partialOutlinePath,
                startWithMoveTo = true
            )
            drawPath(
                path = scratch.partialOutlinePath,
                color = iconColor.copy(alpha = outlineAlpha.coerceIn(0f, 1f)),
                style = scratch.outlineStroke
            )
        }
    }
}

/**
 * Computes the pulsing opacity for a dot with a 1.4s cycle:
 * 0.2 -> 1.0 at 30% of its cycle -> 0.2.
 */
private fun computeDotAlpha(cycleTimeSeconds: Float, delaySeconds: Float): Float {
    val raw = ((cycleTimeSeconds - delaySeconds) % PLAY_CUT_DOT_CYCLE_S + PLAY_CUT_DOT_CYCLE_S) % PLAY_CUT_DOT_CYCLE_S
    val phase = (raw / PLAY_CUT_DOT_CYCLE_S).coerceIn(0f, 1f)
    return if (phase <= PLAY_CUT_DOT_PEAK_FRACTION) {
        val p = easeInOutCubic(phase / PLAY_CUT_DOT_PEAK_FRACTION)
        PLAY_CUT_DOT_MIN_ALPHA + (PLAY_CUT_DOT_MAX_ALPHA - PLAY_CUT_DOT_MIN_ALPHA) * p
    } else {
        val p = easeInOutCubic((phase - PLAY_CUT_DOT_PEAK_FRACTION) / (1f - PLAY_CUT_DOT_PEAK_FRACTION))
        PLAY_CUT_DOT_MAX_ALPHA - (PLAY_CUT_DOT_MAX_ALPHA - PLAY_CUT_DOT_MIN_ALPHA) * p
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Private Easing & Interpolation Helpers
// ─────────────────────────────────────────────────────────────────────────────

private fun norm(value: Float, start: Float, end: Float): Float {
    if (end <= start) return 1f
    return ((value - start) / (end - start)).coerceIn(0f, 1f)
}

private fun easeOutCubic(t: Float): Float {
    val p = 1f - t.coerceIn(0f, 1f)
    return 1f - p * p * p
}

private fun easeInOutCubic(t: Float): Float {
    val p = t.coerceIn(0f, 1f)
    return if (p < 0.5f) {
        4f * p * p * p
    } else {
        val f = -2f * p + 2f
        1f - (f * f * f) / 2f
    }
}

private fun backEase(t: Float, overshoot: Float = 1.70158f): Float {
    val p = t.coerceIn(0f, 1f) - 1f
    return p * p * ((overshoot + 1f) * p + overshoot) + 1f
}

// ─────────────────────────────────────────────────────────────────────────────
// Light & Dark Theme Previews
// ─────────────────────────────────────────────────────────────────────────────

@Preview(name = "Play Cut Loader — Light Theme", showBackground = true, backgroundColor = 0xFFECEBE7)
@Composable
private fun PlayCutLoaderLightPreview() {
    Box(
        modifier = Modifier
            .background(PlayCutLightScreenBg)
            .padding(horizontal = 24.dp, vertical = 20.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        PlayCutLoader(
            text = "Searching YouTube",
            iconSize = 52.dp,
            surfaceBackgroundColor = PlayCutLightScreenBg,
            isDarkThemeOverride = false
        )
    }
}

@Preview(name = "Play Cut Loader — Dark Theme", showBackground = true, backgroundColor = 0xFF141414)
@Composable
private fun PlayCutLoaderDarkPreview() {
    Box(
        modifier = Modifier
            .background(PlayCutDarkScreenBg)
            .padding(horizontal = 24.dp, vertical = 20.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        PlayCutLoader(
            text = "Searching YouTube",
            iconSize = 52.dp,
            surfaceBackgroundColor = PlayCutDarkScreenBg,
            isDarkThemeOverride = true
        )
    }
}
