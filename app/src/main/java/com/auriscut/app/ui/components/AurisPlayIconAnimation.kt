package com.auriscut.app.ui.components

import android.graphics.BlurMaskFilter
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auriscut.app.ui.theme.AURIScutTheme
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Design-space palette constants from spec
private val TileYellow = Color(0xFFFFB020)
private val PlayTriangleDark = Color(0xFF1C1503)
private val PlayShadowColor = Color(0xFF5A3A00)
private val SplashDarkBg = Color(0xFF141414)
private val SplashLightBg = Color(0xFFECEBE7)

/**
 * Full-screen 3.2-second launch splash overlay built natively with Compose Canvas, Path, and Animatable.
 *
 * Design space: 1080x1080 centered at (540, 551).
 * Sequence:
 * 1. 0.15-0.75s: Tile scales in from 0 with a back-ease overshoot.
 * 2. 0.60-1.15s: Tile morphs from circle (k=0) to squircle (k=1) with ease in-out.
 * 3. 0.95-1.55s: Play triangle slides in from the left with 5 dark speed streaks of varying lengths.
 * 4. 2.00-2.90s: Triangle splits along a 133.6° diagonal; the two halves slide apart, a white slash
 *    line flashes across the cut, and they snap back into the split play lockup.
 * 5. Impact (~2.58s): Tile pulses (+4.5% scale), screen shakes slightly, a glint sweeps across,
 *    a yellow ring expands and fades, and 14 dots burst outward.
 * 6. Cross-fades into the app around 3.2s.
 *
 * Also supports press interaction (shrinks 6% with subtle tilt toward the touch point) and
 * respects "reduce motion" by showing the final static frame immediately.
 */
@Composable
fun AurisLaunchSplashOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = AURIScutTheme.reducedMotion
    val isLightTheme = AURIScutTheme.colors.background.luminanceApprox() > 0.5f
    val splashBg = if (isLightTheme) SplashLightBg else SplashDarkBg

    var elapsedSeconds by remember { mutableFloatStateOf(if (reducedMotion) 3.0f else 0f) }
    val overlayAlpha = remember { Animatable(1f) }

    // Rim highlight continuous angle (120 deg/sec)
    val infiniteTransition = rememberInfiniteTransition(label = "launch_rim_rotation")
    val rimAngleDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rim_angle_deg"
    )

    // Press & touch-tilt state
    var isPressed by remember { mutableStateOf(false) }
    var touchNormX by remember { mutableFloatStateOf(0f) }
    var touchNormY by remember { mutableFloatStateOf(0f) }

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
        label = "press_scale"
    )
    val tiltX by animateFloatAsState(
        targetValue = if (isPressed) -touchNormY * 10f else 0f,
        animationSpec = tween(durationMillis = 120),
        label = "tilt_x"
    )
    val tiltY by animateFloatAsState(
        targetValue = if (isPressed) touchNormX * 10f else 0f,
        animationSpec = tween(durationMillis = 120),
        label = "tilt_y"
    )

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            elapsedSeconds = 3.0f
            delay(550)
            overlayAlpha.animateTo(0f, tween(280, easing = FastOutSlowInEasing))
            onFinished()
        } else {
            val startNanos = withFrameNanos { it }
            while (elapsedSeconds < 3.2f) {
                val now = withFrameNanos { it }
                elapsedSeconds = ((now - startNanos) / 1_000_000_000f).coerceAtMost(3.25f)
            }
            overlayAlpha.animateTo(0f, tween(320, easing = FastOutSlowInEasing))
            onFinished()
        }
    }

    // Screen shake around impact (t = 2.55s .. 2.82s)
    val shakeOffset = remember(elapsedSeconds, reducedMotion) {
        if (reducedMotion || elapsedSeconds < 2.55f || elapsedSeconds > 2.82f) {
            Offset.Zero
        } else {
            val p = ((elapsedSeconds - 2.55f) / 0.27f).coerceIn(0f, 1f)
            val decay = 1f - p
            val sx = sin(p * PI.toFloat() * 7f) * 9f * decay
            val sy = cos(p * PI.toFloat() * 5f) * 6f * decay
            Offset(sx, sy)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha.value }
            .background(splashBg)
            .testTag("launch_splash_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(280.dp)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            isPressed = true
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            touchNormX = ((down.position.x / w) - 0.5f) * 2f
                            touchNormY = ((down.position.y / h) - 0.5f) * 2f
                            do {
                                val event = awaitPointerEvent()
                                val current = event.changes.firstOrNull()
                                if (current != null) {
                                    touchNormX = ((current.position.x / w) - 0.5f).coerceIn(-0.5f, 0.5f) * 2f
                                    touchNormY = ((current.position.y / h) - 0.5f).coerceIn(-0.5f, 0.5f) * 2f
                                }
                            } while (event.changes.any { it.pressed })
                            isPressed = false
                        }
                    }
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                        rotationX = tiltX
                        rotationY = tiltY
                        translationX = shakeOffset.x
                        translationY = shakeOffset.y
                        cameraDistance = 14f * density
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawAurisPlayIconScene(
                        t = elapsedSeconds,
                        rimAngleDeg = if (reducedMotion) 42f else rimAngleDeg,
                        showAmbientShadowAndGlow = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Subtle brand wordmark that fades in after tile locks in
            val wordmarkAlpha = ((elapsedSeconds - 1.15f) / 0.45f).coerceIn(0f, 1f)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = wordmarkAlpha
                    translationY = (1f - wordmarkAlpha) * 14f
                }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "AURIS",
                        color = if (isLightTheme) Color(0xFF141414) else Color(0xFFF5F5F7),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp
                    )
                    Text(
                        text = "cut",
                        color = TileYellow,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = TileYellow.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "STUDIO 2.0.1",
                        color = TileYellow,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

/**
 * Interactive looping idle Play Icon for the Home screen header and brand lockups.
 *
 * - Renders the yellow (#FFB020) cubic-Bézier squircle tile and split dark (#1C1503) play triangle
 *   with soft drop shadow (#5A3A00, 50%, dy 14, blur 12), top/bottom gloss gradient, and 8px
 *   rotating white rim highlight at 120°/s.
 * - Shrinks 6% while pressed with a subtle 3D tilt toward the touch point.
 * - Respects "reduce motion" by rendering the static final lockup.
 */
@Composable
fun AurisAnimatedBrandIcon(
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    showAmbientGlow: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val reducedMotion = AURIScutTheme.reducedMotion
    val infiniteTransition = rememberInfiniteTransition(label = "idle_brand_icon")
    val rimAngleDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "idle_rim_angle"
    )

    var isPressed by remember { mutableStateOf(false) }
    var touchNormX by remember { mutableFloatStateOf(0f) }
    var touchNormY by remember { mutableFloatStateOf(0f) }

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing),
        label = "idle_press_scale"
    )
    val tiltX by animateFloatAsState(
        targetValue = if (isPressed) -touchNormY * 11f else 0f,
        animationSpec = tween(durationMillis = 110),
        label = "idle_tilt_x"
    )
    val tiltY by animateFloatAsState(
        targetValue = if (isPressed) touchNormX * 11f else 0f,
        animationSpec = tween(durationMillis = 110),
        label = "idle_tilt_y"
    )

    Box(
        modifier = modifier
            .size(size)
            .pointerInput(onClick) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    val w = this.size.width.toFloat().coerceAtLeast(1f)
                    val h = this.size.height.toFloat().coerceAtLeast(1f)
                    touchNormX = ((down.position.x / w) - 0.5f) * 2f
                    touchNormY = ((down.position.y / h) - 0.5f) * 2f
                    var upInside = true
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        if (change != null) {
                            touchNormX = ((change.position.x / w) - 0.5f).coerceIn(-0.5f, 0.5f) * 2f
                            touchNormY = ((change.position.y / h) - 0.5f).coerceIn(-0.5f, 0.5f) * 2f
                            if (change.position.x < 0f || change.position.x > w ||
                                change.position.y < 0f || change.position.y > h
                            ) {
                                upInside = false
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    isPressed = false
                    if (upInside) {
                        onClick?.invoke()
                    }
                }
            }
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                rotationX = tiltX
                rotationY = tiltY
                cameraDistance = 12f * density
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawAurisPlayIconScene(
                t = 3.1f,
                rimAngleDeg = if (reducedMotion) 42f else rimAngleDeg,
                showAmbientShadowAndGlow = showAmbientGlow
            )
        }
    }
}

/**
 * Draws the entire 1080x1080 Play Icon scene at timeline time [t] (in seconds).
 */
private fun DrawScope.drawAurisPlayIconScene(
    t: Float,
    rimAngleDeg: Float,
    showAmbientShadowAndGlow: Boolean
) {
    // When used as a compact icon (no ambient shadow/glow), zoom slightly so the 820x820 tile fills the box cleanly
    val virtualViewport = if (showAmbientShadowAndGlow) 1080f else 860f
    val scaleFactor = size.minDimension / virtualViewport
    val centerX = 540f
    val centerY = 551f

    // 1. 0.15–0.75s: Tile scales in from 0 with a back-ease overshoot
    val scaleInProgress = ((t - 0.15f) / 0.60f).coerceIn(0f, 1f)
    val baseTileScale = if (t < 0.15f) 0f else easeOutBack(scaleInProgress, overshoot = 1.65f)

    // 5. Impact pulse around t = 2.55..2.85s (+4.5% scale)
    val impactPulse = if (t in 2.55f..2.88f) {
        val p = (t - 2.55f) / 0.33f
        sin(p * PI.toFloat()) * 0.045f
    } else {
        0f
    }
    val totalTileScale = (baseTileScale * (1f + impactPulse)).coerceAtLeast(0f)
    if (totalTileScale <= 0.001f) return

    // 2. 0.60–1.15s: Tile morphs from circle (k = 0) to squircle (k = 1) with ease in-out
    val morphProgress = ((t - 0.60f) / 0.55f).coerceIn(0f, 1f)
    val k = easeInOutCubic(morphProgress)

    // 3. 0.95–1.55s: Triangle slides in from the left with 5 dark speed streaks
    val slideProgress = ((t - 0.95f) / 0.60f).coerceIn(0f, 1f)
    val slideEased = easeOutCubic(slideProgress)
    // Play triangle bbox X is 413..794 (visual centroid ~565). Shifting triangle X by -24px in design space
    // places the split play triangle's optical center right at x = 540 inside the squircle tile.
    val triangleOpticalCenterShiftX = -24f
    val triangleSlideOffsetX = (1f - slideEased) * -560f + triangleOpticalCenterShiftX
    val triangleAlpha = ((t - 0.95f) / 0.15f).coerceIn(0f, 1f)

    // 4. 2.00–2.90s: Triangle splits along 133.6° diagonal; two halves slide apart, white slash flashes, snap back
    // Wait until t=2.00s as solid triangle; 2.00..2.42s slide apart; 2.42..2.58s snap into split lockup
    val splitGapHalfWidth: Float
    val splitSlideShear: Float
    val slashFlashAlpha: Float
    when {
        t < 2.00f -> {
            splitGapHalfWidth = 0f
            splitSlideShear = 0f
            slashFlashAlpha = 0f
        }
        t < 2.38f -> {
            // Two halves slide apart along the 133.6° cut and widen slightly
            val p = easeOutCubic(((t - 2.00f) / 0.38f).coerceIn(0f, 1f))
            splitGapHalfWidth = 34f * p
            splitSlideShear = 26f * p
            // Slash flashes across the cut
            slashFlashAlpha = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        }
        t < 2.58f -> {
            // Snap back together into the iconic split play triangle lockup (final channel half-width = 21px)
            val p = easeInOutCubic(((t - 2.38f) / 0.20f).coerceIn(0f, 1f))
            splitGapHalfWidth = 34f + (21f - 34f) * p
            splitSlideShear = 26f * (1f - p)
            slashFlashAlpha = (1f - p) * 0.75f
        }
        else -> {
            splitGapHalfWidth = 21f
            splitSlideShear = 0f
            slashFlashAlpha = 0f
        }
    }

    // IMPORTANT: Translate design center (540, 551) to Canvas center (size.width/2, size.height/2)
    // and then scale around (540, 551) so (540, 551) maps to the exact center of the Canvas at every size.
    withTransform({
        translate(
            left = size.width / 2f - centerX,
            top = size.height / 2f - centerY
        )
        scale(scaleFactor, scaleFactor, pivot = Offset(centerX, centerY))
    }) {
        // Radial yellow glow behind the tile & soft ground-shadow ellipse under it
        if (showAmbientShadowAndGlow) {
            val glowAlpha = (baseTileScale.coerceIn(0f, 1f)) * 0.36f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        TileYellow.copy(alpha = glowAlpha),
                        TileYellow.copy(alpha = glowAlpha * 0.35f),
                        Color.Transparent
                    ),
                    center = Offset(centerX, centerY),
                    radius = 520f * totalTileScale
                ),
                radius = 520f * totalTileScale,
                center = Offset(centerX, centerY)
            )

            // Soft ground-shadow ellipse under the tile
            val shadowWidth = 640f * totalTileScale
            val shadowHeight = 76f * totalTileScale
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.42f * baseTileScale.coerceIn(0f, 1f)),
                        Color.Transparent
                    ),
                    center = Offset(centerX, centerY + 455f),
                    radius = (shadowWidth / 2f).coerceAtLeast(1f)
                ),
                topLeft = Offset(centerX - shadowWidth / 2f, centerY + 455f - shadowHeight / 2f),
                size = Size(shadowWidth, shadowHeight)
            )
        }

        // Scale the tile & contents around (540, 551)
        withTransform({
            scale(totalTileScale, totalTileScale, pivot = Offset(centerX, centerY))
        }) {
            val tileHalfRadius = 410f
            val squirclePath = buildMorphingSquirclePath(
                cx = centerX,
                cy = centerY,
                r = tileHalfRadius,
                k = k
            )

            // Base yellow (#FFB020) squircle tile
            drawPath(
                path = squirclePath,
                color = TileYellow
            )

            // Gloss gradient on the tile: white 30% at top -> clear at middle -> black 16% at bottom
            val tileTop = centerY - tileHalfRadius
            val tileBottom = centerY + tileHalfRadius
            drawPath(
                path = squirclePath,
                brush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = 0.30f),
                    0.5f to Color.Transparent,
                    1.0f to Color.Black.copy(alpha = 0.16f),
                    startY = tileTop,
                    endY = tileBottom
                )
            )

            // Clip inner content (triangle, streaks, slash, glint) to the squircle tile
            clipPath(squirclePath) {
                // 3. 5 dark speed streaks trailing behind the sliding play triangle (0.95..1.55s)
                if (t in 0.95f..1.60f) {
                    val streakEnvelope = sin(((t - 0.95f) / 0.65f).coerceIn(0f, 1f) * PI.toFloat())
                    val streakYPositions = floatArrayOf(355f, 445f, 551f, 650f, 738f)
                    val streakLengths = floatArrayOf(150f, 240f, 310f, 210f, 135f)
                    val streakThickness = floatArrayOf(12f, 16f, 20f, 15f, 11f)

                    for (i in streakYPositions.indices) {
                        val sy = streakYPositions[i]
                        val len = streakLengths[i] * streakEnvelope
                        val endX = 405f + triangleSlideOffsetX - 18f
                        val startX = endX - len
                        if (endX > startX) {
                            drawLine(
                                color = PlayTriangleDark.copy(alpha = 0.45f * streakEnvelope),
                                start = Offset(startX, sy),
                                end = Offset(endX, sy),
                                strokeWidth = streakThickness[i],
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }

                // Play triangle (solid before 2.0s, split along 133.6° diagonal from 2.0s onward)
                if (t >= 0.95f) {
                    val (upperPath, lowerPath) = buildSplitPlayTrianglePaths(
                        halfGap = splitGapHalfWidth,
                        slideAlongCut = splitSlideShear,
                        offsetX = triangleSlideOffsetX
                    )

                    // Soft drop shadow (#5A3A00, 50%, dy 14, blur 12)
                    drawIntoCanvas { canvas ->
                        val shadowPaint = Paint().asFrameworkPaint().apply {
                            isAntiAlias = true
                            style = android.graphics.Paint.Style.FILL
                            color = PlayShadowColor.copy(alpha = 0.50f * triangleAlpha).toArgb()
                            maskFilter = BlurMaskFilter(12f, BlurMaskFilter.Blur.NORMAL)
                        }
                        canvas.nativeCanvas.save()
                        canvas.nativeCanvas.translate(0f, 14f)
                        canvas.nativeCanvas.drawPath(upperPath.asAndroidPath(), shadowPaint)
                        if (!lowerPath.isEmpty) {
                            canvas.nativeCanvas.drawPath(lowerPath.asAndroidPath(), shadowPaint)
                        }
                        canvas.nativeCanvas.restore()
                    }

                    // Dark (#1C1503) play triangle pieces
                    drawPath(
                        path = upperPath,
                        color = PlayTriangleDark.copy(alpha = triangleAlpha)
                    )
                    if (!lowerPath.isEmpty) {
                        drawPath(
                            path = lowerPath,
                            color = PlayTriangleDark.copy(alpha = triangleAlpha)
                        )
                    }
                }

                // 4. White slash line flashing across the 133.6° diagonal cut during split (2.00..2.58s)
                if (slashFlashAlpha > 0.01f) {
                    val slashProgress = ((t - 2.00f) / 0.50f).coerceIn(0f, 1f)
                    // 133.6° diagonal direction vector from upper-right to lower-left across the cut center (515, 551)
                    val angleRad = (133.6f * PI / 180.0).toFloat()
                    val dirX = cos(angleRad) // -0.6896
                    val dirY = sin(angleRad) // +0.7242
                    val cutCenter = Offset(507f, 559f)
                    val span = 340f
                    val pStart = Offset(
                        cutCenter.x - dirX * span * (1f - slashProgress * 0.25f),
                        cutCenter.y - dirY * span * (1f - slashProgress * 0.25f)
                    )
                    val pEnd = Offset(
                        cutCenter.x + dirX * span * (0.3f + slashProgress * 0.7f),
                        cutCenter.y + dirY * span * (0.3f + slashProgress * 0.7f)
                    )
                    drawLine(
                        color = Color.White.copy(alpha = slashFlashAlpha * 0.92f),
                        start = pStart,
                        end = pEnd,
                        strokeWidth = 14f,
                        cap = StrokeCap.Round
                    )
                }

                // 5. Impact glint sweeping diagonally across the tile (2.56..2.98s)
                if (t in 2.56f..3.00f) {
                    val glintP = ((t - 2.56f) / 0.44f).coerceIn(0f, 1f)
                    val glintCenter = 140f + glintP * 860f
                    val glintBand = 135f
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.42f * (1f - glintP * 0.5f)),
                                Color.Transparent
                            ),
                            start = Offset(glintCenter - glintBand, glintCenter - glintBand),
                            end = Offset(glintCenter + glintBand, glintCenter + glintBand)
                        ),
                        topLeft = Offset(centerX - tileHalfRadius, centerY - tileHalfRadius),
                        size = Size(tileHalfRadius * 2f, tileHalfRadius * 2f),
                        blendMode = BlendMode.Plus
                    )
                }
            }

            // 8px rim stroke with a white highlight band that rotates at 120°/s
            drawPath(
                path = squirclePath,
                color = Color.White.copy(alpha = 0.14f),
                style = Stroke(width = 8f, join = StrokeJoin.Round)
            )
            rotate(degrees = rimAngleDeg, pivot = Offset(centerX, centerY)) {
                drawPath(
                    path = squirclePath,
                    brush = Brush.sweepGradient(
                        0.00f to Color.Transparent,
                        0.08f to Color.White.copy(alpha = 0.92f),
                        0.18f to Color.White.copy(alpha = 0.25f),
                        0.28f to Color.Transparent,
                        0.58f to Color.Transparent,
                        0.68f to Color.White.copy(alpha = 0.45f),
                        0.76f to Color.Transparent,
                        1.00f to Color.Transparent,
                        center = Offset(centerX, centerY)
                    ),
                    style = Stroke(width = 8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }

        // 5. Impact outer effects: expanding yellow ring + 14 dots bursting outward (2.56..3.10s)
        if (t in 2.56f..3.12f) {
            val burstP = ((t - 2.56f) / 0.54f).coerceIn(0f, 1f)
            val easedBurst = easeOutCubic(burstP)
            val fadeOut = (1f - burstP).coerceIn(0f, 1f)

            // Expanding yellow ring
            val ringScale = 1.0f + easedBurst * 0.34f
            withTransform({
                scale(ringScale, ringScale, pivot = Offset(centerX, centerY))
            }) {
                val ringPath = buildMorphingSquirclePath(
                    cx = centerX,
                    cy = centerY,
                    r = 410f,
                    k = 1f
                )
                drawPath(
                    path = ringPath,
                    color = TileYellow.copy(alpha = 0.65f * fadeOut),
                    style = Stroke(width = (10f * fadeOut).coerceAtLeast(1.5f))
                )
            }

            // 14 dots bursting outward around (540, 551)
            val dotCount = 14
            for (i in 0 until dotCount) {
                val baseAngle = (i * (360f / dotCount) + 12f) * (PI.toFloat() / 180f)
                val speedMultiplier = if (i % 2 == 0) 1.0f else 0.84f
                val radius = (390f + easedBurst * 165f * speedMultiplier)
                val dx = centerX + cos(baseAngle) * radius
                val dy = centerY + sin(baseAngle) * radius
                val dotRadius = (if (i % 3 == 0) 11f else 8f) * (0.35f + 0.65f * fadeOut)
                drawCircle(
                    color = if (i % 4 == 0) Color.White.copy(alpha = 0.9f * fadeOut)
                    else TileYellow.copy(alpha = 0.95f * fadeOut),
                    radius = dotRadius,
                    center = Offset(dx, dy)
                )
            }
        }
    }
}

/**
 * Builds the 4-quadrant cubic-Bézier tile path centered at ([cx], [cy]) with half-size [r].
 * When [k] = 0, handle length is 0.55228 * r (near circle).
 * When [k] = 1, the anchor inset and handle length morph smoothly to a continuous-curvature squircle.
 */
private fun buildMorphingSquirclePath(
    cx: Float,
    cy: Float,
    r: Float,
    k: Float
): Path {
    val clampedK = k.coerceIn(0f, 1f)
    // Circle has cardinal points at distance r and control handle distance 0.5522847f * r.
    // As k -> 1 (squircle), straight-ish side segments extend to cornerStart = 0.42f * r
    // and cubic Bézier handles reach 0.89f * r toward the corners for smooth superellipse curvature.
    val sideExtent = r * (0.42f * clampedK)
    val handleReach = r * (0.5522847f * (1f - clampedK) + 0.90f * clampedK)

    val left = cx - r
    val right = cx + r
    val top = cy - r
    val bottom = cy + r

    return Path().apply {
        // Start on top edge
        moveTo(cx - sideExtent, top)
        if (sideExtent > 0.5f) {
            lineTo(cx + sideExtent, top)
        }
        // Top-Right corner
        cubicTo(
            cx + handleReach, top,
            right, cy - handleReach,
            right, cy - sideExtent
        )
        if (sideExtent > 0.5f) {
            lineTo(right, cy + sideExtent)
        }
        // Bottom-Right corner
        cubicTo(
            right, cy + handleReach,
            cx + handleReach, bottom,
            cx + sideExtent, bottom
        )
        if (sideExtent > 0.5f) {
            lineTo(cx - sideExtent, bottom)
        }
        // Bottom-Left corner
        cubicTo(
            cx - handleReach, bottom,
            left, cy + handleReach,
            left, cy + sideExtent
        )
        if (sideExtent > 0.5f) {
            lineTo(left, cy - sideExtent)
        }
        // Top-Left corner
        cubicTo(
            left, cy - handleReach,
            cx - handleReach, top,
            cx - sideExtent, top
        )
        close()
    }
}

/**
 * Builds the dark play triangle with vertices (413,313), (794,551), (413,789),
 * either solid (when [halfGap] <= 0.1f) or split along the 133.6° diagonal cut channel.
 */
private fun buildSplitPlayTrianglePaths(
    halfGap: Float,
    slideAlongCut: Float,
    offsetX: Float
): Pair<Path, Path> {
    val ax = 413f + offsetX
    val ay = 313f
    val bx = 794f + offsetX
    val by = 551f
    val cx = 413f + offsetX
    val cy = 789f

    if (halfGap <= 0.2f && kotlin.math.abs(slideAlongCut) <= 0.2f) {
        val full = Path().apply {
            moveTo(ax, ay)
            lineTo(bx, by)
            lineTo(cx, cy)
            close()
        }
        return full to Path()
    }

    // 133.6° cut direction vector: u = (cos 133.6°, sin 133.6°) = (-0.6896, +0.7242)
    // Unit normal perpendicular to cut line: n = (0.7242, 0.6896)
    // Cut line equation: n.x * x + n.y * y = C0
    // In reference lockup, the cut channel center passes at C0 = 885.5:
    // Upper cut boundary: C_up = C0 - halfGap
    // Lower cut boundary: C_low = C0 + halfGap
    val nx = 0.7242f
    val ny = 0.6896f
    val ux = -0.6896f
    val uy = 0.7242f
    val c0 = 885.5f + nx * offsetX

    val cUp = c0 - halfGap
    val cLow = c0 + halfGap

    // Intersect upper line (nx * x + ny * y = cUp) with:
    // 1) Left edge x = ax -> yLeftUp = (cUp - nx * ax) / ny
    // 2) Top edge A(ax, 313) -> B(bx, 551)
    val yLeftUp = ((cUp - nx * ax) / ny).coerceIn(ay + 20f, cy - 20f)
    val tTopUp = ((cUp - nx * ax - ny * ay) / (nx * (bx - ax) + ny * (by - ay))).coerceIn(0.05f, 0.95f)
    val xTopUp = ax + tTopUp * (bx - ax)
    val yTopUp = ay + tTopUp * (by - ay)

    // Intersect lower line (nx * x + ny * y = cLow) with:
    // 1) Left edge x = ax -> yLeftLow = (cLow - nx * ax) / ny
    // 2) Top edge A(ax, 313) -> B(bx, 551)
    val yLeftLow = ((cLow - nx * ax) / ny).coerceIn(ay + 30f, cy - 10f)
    val tTopLow = ((cLow - nx * ax - ny * ay) / (nx * (bx - ax) + ny * (by - ay))).coerceIn(0.08f, 0.97f)
    val xTopLow = ax + tTopLow * (bx - ax)
    val yTopLow = ay + tTopLow * (by - ay)

    // Slide the two halves in opposite directions along the 133.6° cut vector during the split peak
    val upShiftX = -ux * slideAlongCut
    val upShiftY = -uy * slideAlongCut
    val lowShiftX = ux * slideAlongCut
    val lowShiftY = uy * slideAlongCut

    val upperHalf = Path().apply {
        moveTo(ax + upShiftX, ay + upShiftY)
        lineTo(xTopUp + upShiftX, yTopUp + upShiftY)
        lineTo(ax + upShiftX, yLeftUp + upShiftY)
        close()
    }

    val lowerHalf = Path().apply {
        moveTo(xTopLow + lowShiftX, yTopLow + lowShiftY)
        lineTo(bx + lowShiftX, by + lowShiftY)
        lineTo(cx + lowShiftX, cy + lowShiftY)
        lineTo(ax + lowShiftX, yLeftLow + lowShiftY)
        close()
    }

    return upperHalf to lowerHalf
}

private fun easeOutBack(t: Float, overshoot: Float = 1.70158f): Float {
    val p = t.coerceIn(0f, 1f) - 1f
    return p * p * ((overshoot + 1f) * p + overshoot) + 1f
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
        1f - (-2f * p + 2f).let { it * it * it } / 2f
    }
}

private fun Color.luminanceApprox(): Float {
    return 0.299f * red + 0.587f * green + 0.114f * blue
}
