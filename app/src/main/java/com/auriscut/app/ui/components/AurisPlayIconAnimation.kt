package com.auriscut.app.ui.components

import android.graphics.BlurMaskFilter
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

// Exact color tokens from Play_icon_animation.html
private val TileYellow = Color(0xFFFFB020)
private val PlayTriangleDark = Color(0xFF1C1503)
private val PlayShadowColor = Color(0xFF5A3A00)
private val SplashDarkBg = Color(0xFF141414)
private val SplashLightBg = Color(0xFFECEBE7)
private val ShadeLight = Color(0xFF7A5200)
private val ShadeDark = Color(0xFFFFB020)

private const val IDLE0 = 3.2f
private const val CYC = 4.6f
private val STREAK_LENS = floatArrayOf(1.0f, 0.7f, 0.9f, 0.6f, 0.85f)
private val STREAK_YS = floatArrayOf(364f, 449f, 544f, 629f, 714f)

/**
 * Exact state evaluation ported 1:1 from `state(t)` in `Play_icon_animation.html`:
 *
 * ```js
 * var IDLE0=3.2,CYC=4.6;
 * function state(t){
 *   var s={},p=seg(t,.95,.6),sp=0,w=0,imp=seg(t,1.55,.9);
 *   s.sc=E.back(seg(t,.15,.6));s.k=E.io(seg(t,.6,.55));
 *   s.pp=p;s.xin=-900*Math.pow(1-p,3);
 *   if(t>=2.0){sp=seg(t,2.0,.9);if(sp>0)w=82*E.back(cl((sp-.12)/.55))}
 *   if(t>=IDLE0){
 *     var u=(t-IDLE0)%CYC;sp=0;imp=seg(u,2.62,.9);
 *     if(u<2.2)w=82;
 *     else if(u<2.45)w=lerp(82,102,E.out2(seg(u,2.2,.25)));
 *     else if(u<2.62)w=lerp(102,0,E.inn(seg(u,2.45,.17)));
 *     else if(u<2.95)w=0;
 *     else{sp=seg(u,2.95,.9);w=82*E.back(cl((sp-.12)/.55))}
 *   }
 *   s.w=w;s.sp=sp;s.imp=imp;
 *   return s;
 * }
 * ```
 */
private data class PlayIconAnimState(
    val sc: Float,
    val k: Float,
    val pp: Float,
    val xin: Float,
    val w: Float,
    val sp: Float,
    val imp: Float
)

private fun evaluatePlayIconState(t: Float): PlayIconAnimState {
    val p = seg(t, 0.95f, 0.6f)
    var sp = 0f
    var w = 0f
    var imp = seg(t, 1.55f, 0.9f)

    val sc = if (t < 0.15f) 0f else easeBack(seg(t, 0.15f, 0.6f))
    val k = easeInOut(seg(t, 0.6f, 0.55f))
    val xin = -900f * (1f - p).pow(3)

    if (t >= 2.0f) {
        sp = seg(t, 2.0f, 0.9f)
        if (sp > 0f) {
            val spDelayed = cl((sp - 0.12f) / 0.55f)
            w = if (spDelayed > 0f) 82f * easeBack(spDelayed) else 0f
        }
    }

    if (t >= IDLE0) {
        val u = (t - IDLE0) % CYC
        sp = 0f
        imp = seg(u, 2.62f, 0.9f)
        w = when {
            u < 2.2f -> 82f
            u < 2.45f -> lerp(82f, 102f, easeOut2(seg(u, 2.2f, 0.25f)))
            u < 2.62f -> lerp(102f, 0f, easeIn3(seg(u, 2.45f, 0.17f)))
            u < 2.95f -> 0f
            else -> {
                sp = seg(u, 2.95f, 0.9f)
                val spDelayed = cl((sp - 0.12f) / 0.55f)
                if (spDelayed > 0f) 82f * easeBack(spDelayed) else 0f
            }
        }
    }

    return PlayIconAnimState(
        sc = sc,
        k = k,
        pp = p,
        xin = xin,
        w = w,
        sp = sp,
        imp = imp
    )
}

/**
 * Full-screen 3.2-second launch splash overlay ported 1:1 from `Play_icon_animation.html`.
 */
@Composable
fun AurisLaunchSplashOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = AURIScutTheme.reducedMotion
    val isLightTheme = AURIScutTheme.colors.background.luminanceApprox() > 0.5f
    val splashBg = if (isLightTheme) SplashLightBg else SplashDarkBg

    var elapsedSeconds by remember { mutableFloatStateOf(if (reducedMotion) IDLE0 else 0f) }
    val overlayAlpha = remember { Animatable(1f) }

    // Smoothly damped press & tilt state matching `cx+=(tx-cx)*.12; cy+=(ty-cy)*.12; press+=(pt-press)*.25;`
    var targetTx by remember { mutableFloatStateOf(0f) }
    var targetTy by remember { mutableFloatStateOf(0f) }
    var targetPt by remember { mutableFloatStateOf(0f) }

    var cx by remember { mutableFloatStateOf(0f) }
    var cy by remember { mutableFloatStateOf(0f) }
    var press by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            elapsedSeconds = IDLE0
            delay(550)
            overlayAlpha.animateTo(0f, tween(280, easing = FastOutSlowInEasing))
            onFinished()
        } else {
            val startNanos = withFrameNanos { it }
            while (elapsedSeconds < 3.25f) {
                val now = withFrameNanos { it }
                elapsedSeconds = ((now - startNanos) / 1_000_000_000f)
                cx += (targetTx - cx) * 0.12f
                cy += (targetTy - cy) * 0.12f
                press += (targetPt - press) * 0.25f
            }
            overlayAlpha.animateTo(0f, tween(320, easing = FastOutSlowInEasing))
            onFinished()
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
                    .size(310.dp)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            targetPt = 1f
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val nx = ((down.position.x / w) - 0.5f) * 2f
                            val ny = ((down.position.y / h) - 0.5f) * 2f
                            targetTx = nx.coerceIn(-1f, 1f) * 12f
                            targetTy = -ny.coerceIn(-1f, 1f) * 12f
                            do {
                                val event = awaitPointerEvent()
                                val current = event.changes.firstOrNull()
                                if (current != null) {
                                    val cnx = ((current.position.x / w) - 0.5f) * 2f
                                    val cny = ((current.position.y / h) - 0.5f) * 2f
                                    targetTx = cnx.coerceIn(-1f, 1f) * 12f
                                    targetTy = -cny.coerceIn(-1f, 1f) * 12f
                                }
                            } while (event.changes.any { it.pressed })
                            targetPt = 0f
                            targetTx = 0f
                            targetTy = 0f
                        }
                    }
                    .graphicsLayer {
                        rotationX = cy
                        rotationY = cx
                        cameraDistance = 14f * density
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawHtmlPlayIconScene(
                        t = elapsedSeconds,
                        press = press,
                        cx = cx,
                        cy = cy,
                        isLightTheme = isLightTheme,
                        useFullViewBox = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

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
 * Interactive looping idle Play Icon for the Home screen header and brand lockups,
 * running the exact `t >= IDLE0` (`3.2s + u % 4.6s`) continuous idle loop from `Play_icon_animation.html`
 * where the split channel widens (`82 -> 102`), snaps closed (`102 -> 0`), re-splits (`0 -> 82`)
 * with the white slash & impact glint/pulse, and responds to press/tilt!
 */
@Composable
fun AurisAnimatedBrandIcon(
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    showAmbientGlow: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val reducedMotion = AURIScutTheme.reducedMotion
    val isLightTheme = AURIScutTheme.colors.background.luminanceApprox() > 0.5f

    var elapsedSeconds by remember { mutableFloatStateOf(IDLE0) }
    var targetTx by remember { mutableFloatStateOf(0f) }
    var targetTy by remember { mutableFloatStateOf(0f) }
    var targetPt by remember { mutableFloatStateOf(0f) }

    var cx by remember { mutableFloatStateOf(0f) }
    var cy by remember { mutableFloatStateOf(0f) }
    var press by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            elapsedSeconds = IDLE0
        } else {
            val startNanos = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                elapsedSeconds = IDLE0 + ((now - startNanos) / 1_000_000_000f)
                cx += (targetTx - cx) * 0.12f
                cy += (targetTy - cy) * 0.12f
                press += (targetPt - press) * 0.25f
            }
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .pointerInput(onClick) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    targetPt = 1f
                    val w = this.size.width.toFloat().coerceAtLeast(1f)
                    val h = this.size.height.toFloat().coerceAtLeast(1f)
                    val nx = ((down.position.x / w) - 0.5f) * 2f
                    val ny = ((down.position.y / h) - 0.5f) * 2f
                    targetTx = nx.coerceIn(-1f, 1f) * 12f
                    targetTy = -ny.coerceIn(-1f, 1f) * 12f
                    var upInside = true
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        if (change != null) {
                            val cnx = ((change.position.x / w) - 0.5f) * 2f
                            val cny = ((change.position.y / h) - 0.5f) * 2f
                            targetTx = cnx.coerceIn(-1f, 1f) * 12f
                            targetTy = -cny.coerceIn(-1f, 1f) * 12f
                            if (change.position.x < 0f || change.position.x > w ||
                                change.position.y < 0f || change.position.y > h
                            ) {
                                upInside = false
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    targetPt = 0f
                    targetTx = 0f
                    targetTy = 0f
                    if (upInside) {
                        onClick?.invoke()
                    }
                }
            }
            .graphicsLayer {
                rotationX = cy
                rotationY = cx
                cameraDistance = 12f * density
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawHtmlPlayIconScene(
                t = elapsedSeconds,
                press = press,
                cx = cx,
                cy = cy,
                isLightTheme = isLightTheme,
                useFullViewBox = showAmbientGlow
            )
        }
    }
}

/**
 * Exact 1:1 Canvas renderer of `render(t, press, cx, cy)` from `Play_icon_animation.html`.
 */
private fun DrawScope.drawHtmlPlayIconScene(
    t: Float,
    press: Float,
    cx: Float,
    cy: Float,
    isLightTheme: Boolean,
    useFullViewBox: Boolean
) {
    val s = evaluatePlayIconState(t)

    // In the HTML SVG: viewBox="-160 -149 1400 1400" centered at (540, 551).
    // The tile itself spans X: 0..1080, Y: 11..1091 (1080x1080 centered at (540, 551)).
    val viewportSpan = if (useFullViewBox) 1400f else 1120f
    val scaleFactor = size.minDimension / viewportSpan
    val centerX = 540f
    val centerY = 551f

    val ia = s.imp > 0f && s.imp < 1f
    val pulse = if (ia) 0.045f * sin(PI.toFloat() * cl(s.imp * 2.25f)) else 0f
    val tileScale = max(0f, s.sc * (1f + pulse) * (1f - 0.06f * press))

    val shakeAmp = if (ia) 10f * (1f - cl(s.imp * 2f)).pow(2) else 0f
    val worldDx = shakeAmp * sin(80f * t)
    val worldDy = shakeAmp * cos(61f * t)

    withTransform({
        translate(
            left = size.width / 2f - centerX,
            top = size.height / 2f - centerY
        )
        scale(scaleFactor, scaleFactor, pivot = Offset(centerX, centerY))
    }) {
        // 1. Background radial glow (<circle id="glow" cx="540" cy="551" r="760">)
        if (useFullViewBox) {
            val glowOpacity = (cl(s.sc) * (1f + 4f * pulse)).coerceIn(0f, 1f)
            val glowScale = 0.8f + 0.2f * cl(s.sc)
            val glowRadius = 760f * glowScale
            if (glowOpacity > 0.005f && glowRadius > 1f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            TileYellow.copy(alpha = 0.50f * glowOpacity),
                            TileYellow.copy(alpha = 0f)
                        ),
                        center = Offset(centerX, centerY),
                        radius = glowRadius
                    ),
                    radius = glowRadius,
                    center = Offset(centerX, centerY)
                )
            }

            // 2. Ground shadow ellipse (<ellipse id="shadow" cx="540" cy="1150" rx="380" ry="42">)
            val shadowOpacity = 0.35f * cl(s.sc)
            if (shadowOpacity > 0.005f) {
                val shadeColor = if (isLightTheme) ShadeLight else ShadeDark
                withTransform({
                    translate(left = centerX, top = 1150f)
                    scale(scaleX = 1f, scaleY = 42f / 380f, pivot = Offset.Zero)
                }) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                shadeColor.copy(alpha = shadowOpacity),
                                shadeColor.copy(alpha = 0f)
                            ),
                            center = Offset.Zero,
                            radius = 380f
                        ),
                        radius = 380f,
                        center = Offset.Zero
                    )
                }
            }
        }

        // 3. <g id="world"> with impact screen shake
        withTransform({
            translate(left = worldDx, top = worldDy)
        }) {
            val finalSquirclePath = buildHtmlSquirclePath(1f)

            // Expanding impact ring (<path id="ring">) & 14 bursting dots (<g id="dots">)
            if (ia) {
                val e = easeOut(s.imp)
                val ringScale = lerp(0.97f, 1.3f, e)
                val ringOpacity = (0.7f * (1f - e)).coerceIn(0f, 1f)
                withTransform({
                    scale(ringScale, ringScale, pivot = Offset(centerX, centerY))
                }) {
                    drawPath(
                        path = finalSquirclePath,
                        color = TileYellow.copy(alpha = ringOpacity),
                        style = Stroke(width = 8f, join = StrokeJoin.Round)
                    )
                }

                // 14 dots bursting outward at R = 650 + 130 * e
                val dotCount = 14
                for (m in 0 until dotCount) {
                    val an = (m.toFloat() / dotCount) * (PI.toFloat() * 2f) + 0.2f
                    val rad = 650f + 130f * e
                    val dotR = (if (m % 2 == 1) 14f else 9f) * (1f - s.imp)
                    if (dotR > 0.2f) {
                        drawCircle(
                            color = TileYellow,
                            radius = dotR,
                            center = Offset(
                                x = centerX + rad * cos(an),
                                y = centerY + rad * sin(an)
                            )
                        )
                    }
                }
            }

            // 4. <g id="tile"> scaled by tileScale around (540, 551)
            if (tileScale > 0.001f) {
                withTransform({
                    scale(tileScale, tileScale, pivot = Offset(centerX, centerY))
                }) {
                    val morphSquirclePath = buildHtmlSquirclePath(s.k)

                    // <path id="tilep" fill="#ffb020"/>
                    drawPath(
                        path = morphSquirclePath,
                        color = TileYellow
                    )

                    // <path id="glp" fill="url(#gloss)"/> (top white 30% -> 50% clear -> bottom black 16%)
                    drawPath(
                        path = morphSquirclePath,
                        brush = Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = 0.30f),
                            0.5f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.16f),
                            startY = 11f,
                            endY = 1091f
                        )
                    )

                    // 5. Speed streaks (<rect class="sk">) clipped to final squircle
                    if (s.pp > 0f && s.pp < 1f) {
                        clipPath(finalSquirclePath) {
                            for (j in 0 until 5) {
                                val len = 760f * STREAK_LENS[j] * (1f - s.pp).pow(2)
                                if (len > 1f) {
                                    val xStart = 413f + s.xin - len
                                    val yTop = STREAK_YS[j]
                                    drawRoundRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(
                                                PlayTriangleDark.copy(alpha = 0f),
                                                PlayTriangleDark.copy(alpha = 0.60f)
                                            ),
                                            startX = xStart,
                                            endX = xStart + len
                                        ),
                                        topLeft = Offset(xStart, yTop),
                                        size = Size(len, 14f),
                                        cornerRadius = CornerRadius(7f, 7f)
                                    )
                                }
                            }
                        }
                    }

                    // 6. <g id="tri"> Play triangle halves + drop shadow + white slash line
                    if (s.pp > 0f) {
                        val triTx = cx * 1.8f + s.xin
                        val triTy = -cy * 1.8f
                        val shadowDx = -cx * 1.2f
                        val shadowDy = 14f + cy * 1.2f

                        val w = max(0f, s.w * (1f - 0.7f * press))
                        val sp = s.sp
                        val off = if (sp > 0f && sp < 1f) 150f * sin(PI.toFloat() * sp) * (1f - sp) else 0f

                        val paDx = -0.6894f * off
                        val paDy = 0.7246f * off
                        val pbDx = 0.6894f * off
                        val pbDy = -0.7246f * off

                        val triPath = buildPlayTrianglePath()
                        // <rect id="ra" transform="translate(638.7 464.3) rotate(133.6)" x="-700" y="w/2 or -2" width="1400" height="700"/>
                        val clipAPath = buildRotatedClipRectPath(
                            yMin = if (w > 1f) w / 2f else -2f,
                            height = 700f
                        )
                        // <rect id="rb" transform="translate(638.7 464.3) rotate(133.6)" x="-700" y="-700" width="1400" height="700-w/2 or 702"/>
                        val clipBPath = buildRotatedClipRectPath(
                            yMin = -700f,
                            height = if (w > 1f) 700f - w / 2f else 702f
                        )

                        withTransform({
                            translate(left = triTx, top = triTy)
                        }) {
                            // Drop shadow filter (#5a3a00, 50% opacity, dx = -cx*1.2, dy = 14+cy*1.2, blur = 12)
                            drawIntoCanvas { canvas ->
                                val shadowPaint = Paint().asFrameworkPaint().apply {
                                    isAntiAlias = true
                                    style = android.graphics.Paint.Style.FILL
                                    color = PlayShadowColor.copy(alpha = 0.50f).toArgb()
                                    maskFilter = BlurMaskFilter(12f, BlurMaskFilter.Blur.NORMAL)
                                }
                                // Shadow for Half A
                                canvas.nativeCanvas.save()
                                canvas.nativeCanvas.translate(shadowDx + paDx, shadowDy + paDy)
                                canvas.nativeCanvas.clipPath(clipAPath.asAndroidPath())
                                canvas.nativeCanvas.drawPath(triPath.asAndroidPath(), shadowPaint)
                                canvas.nativeCanvas.restore()

                                // Shadow for Half B
                                canvas.nativeCanvas.save()
                                canvas.nativeCanvas.translate(shadowDx + pbDx, shadowDy + pbDy)
                                canvas.nativeCanvas.clipPath(clipBPath.asAndroidPath())
                                canvas.nativeCanvas.drawPath(triPath.asAndroidPath(), shadowPaint)
                                canvas.nativeCanvas.restore()
                            }

                            // Half A (<g id="pa">)
                            withTransform({
                                translate(left = paDx, top = paDy)
                            }) {
                                clipPath(clipAPath) {
                                    drawPath(path = triPath, color = PlayTriangleDark)
                                }
                            }

                            // Half B (<g id="pb">)
                            withTransform({
                                translate(left = pbDx, top = pbDy)
                            }) {
                                clipPath(clipBPath) {
                                    drawPath(path = triPath, color = PlayTriangleDark)
                                }
                            }

                            // White slash line (<line id="sl" x1="411.2" y1="703.4" ... clip-path="url(#triclip)"/>)
                            val slashOpacity = if (sp > 0f) (1f - seg(sp, 0.1f, 0.4f)).coerceIn(0f, 1f) else 0f
                            if (slashOpacity > 0.005f) {
                                val se = easeOut(cl(sp / 0.2f))
                                val x2 = lerp(411.2f, 866.2f, se)
                                val y2 = lerp(703.4f, 225.2f, se)
                                clipPath(triPath) {
                                    drawLine(
                                        color = Color.White.copy(alpha = slashOpacity),
                                        start = Offset(411.2f, 703.4f),
                                        end = Offset(x2, y2),
                                        strokeWidth = 8f,
                                        cap = StrokeCap.Round
                                    )
                                }
                            }
                        }
                    }

                    // 7. Impact glint (<rect id="glint" width="170" height="1800" transform="rotate(20 540 551)"/>)
                    if (ia) {
                        val glintX = lerp(-320f, 1450f, easeInOut(s.imp))
                        clipPath(finalSquirclePath) {
                            withTransform({
                                rotate(degrees = 20f, pivot = Offset(centerX, centerY))
                            }) {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        0.0f to Color.White.copy(alpha = 0f),
                                        0.5f to Color.White.copy(alpha = 0.70f),
                                        1.0f to Color.White.copy(alpha = 0f),
                                        startX = glintX,
                                        endX = glintX + 170f
                                    ),
                                    topLeft = Offset(glintX, -300f),
                                    size = Size(170f, 1800f)
                                )
                            }
                        }
                    }

                    // 8. Rotating rim highlight (<path id="rim" stroke="url(#rimg)" stroke-width="8"/>)
                    // In HTML: linearGradient x1=0 y1=551 x2=1080 y2=551 rotated by (t*120%360) around (540, 551),
                    // with stops 0.4 transparent -> 0.5 white 95% -> 0.6 transparent.
                    val rimOpacity = (cl(s.sc) * 0.9f).coerceIn(0f, 1f)
                    if (rimOpacity > 0.005f) {
                        val angleRad = ((t * 120f) % 360f) * (PI.toFloat() / 180f)
                        val cosA = cos(angleRad)
                        val sinA = sin(angleRad)
                        val halfSpan = 540f
                        val gStart = Offset(
                            x = centerX - cosA * halfSpan,
                            y = centerY - sinA * halfSpan
                        )
                        val gEnd = Offset(
                            x = centerX + cosA * halfSpan,
                            y = centerY + sinA * halfSpan
                        )
                        drawPath(
                            path = morphSquirclePath,
                            brush = Brush.linearGradient(
                                0.00f to Color.Transparent,
                                0.40f to Color.Transparent,
                                0.50f to Color.White.copy(alpha = 0.95f * rimOpacity),
                                0.60f to Color.Transparent,
                                1.00f to Color.Transparent,
                                start = gStart,
                                end = gEnd
                            ),
                            style = Stroke(width = 8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Exact port of `squircle(k)` from `Play_icon_animation.html`:
 * ```js
 * function squircle(k){
 *   var cx=540,cy=551,T=11,B=1091,L=0,R=1080,a=190*k,b=lerp(298,193,k);
 *   return 'M'+(cx-a)+' '+T+'H'+(cx+a)+'C'+(cx+a+b)+' '+T+' '+R+' '+(cy-a-b)+' '+R+' '+(cy-a)+
 *     'V'+(cy+a)+'C'+R+' '+(cy+a+b)+' '+(cx+a+b)+' '+B+' '+(cx+a)+' '+B+
 *     'H'+(cx-a)+'C'+(cx-a-b)+' '+B+' '+L+' '+(cy+a+b)+' '+L+' '+(cy+a)+
 *     'V'+(cy-a)+'C'+L+' '+(cy-a-b)+' '+(cx-a-b)+' '+T+' '+(cx-a)+' '+T+'Z';
 * }
 * ```
 */
private fun buildHtmlSquirclePath(k: Float): Path {
    val ck = cl(k)
    val cx = 540f
    val cy = 551f
    val t = 11f
    val btm = 1091f
    val l = 0f
    val r = 1080f
    val a = 190f * ck
    val b = lerp(298f, 193f, ck)

    return Path().apply {
        moveTo(cx - a, t)
        lineTo(cx + a, t)
        cubicTo(cx + a + b, t, r, cy - a - b, r, cy - a)
        lineTo(r, cy + a)
        cubicTo(r, cy + a + b, cx + a + b, btm, cx + a, btm)
        lineTo(cx - a, btm)
        cubicTo(cx - a - b, btm, l, cy + a + b, l, cy + a)
        lineTo(l, cy - a)
        cubicTo(l, cy - a - b, cx - a - b, t, cx - a, t)
        close()
    }
}

private fun buildPlayTrianglePath(): Path {
    return Path().apply {
        moveTo(413f, 313f)
        lineTo(794f, 551f)
        lineTo(413f, 789f)
        close()
    }
}

/**
 * Builds the transformed clip rectangle:
 * `<rect transform="translate(638.7 464.3) rotate(133.6)" x="-700" y="[yMin]" width="1400" height="[height]"/>`
 */
private fun buildRotatedClipRectPath(yMin: Float, height: Float): Path {
    val ox = 638.7f
    val oy = 464.3f
    val angleRad = (133.6f * PI / 180.0).toFloat()
    val cosA = cos(angleRad)
    val sinA = sin(angleRad)

    val x0 = -700f
    val x1 = 700f
    val y0 = yMin
    val y1 = yMin + height

    fun mapPt(lx: Float, ly: Float): Offset {
        return Offset(
            x = ox + lx * cosA - ly * sinA,
            y = oy + lx * sinA + ly * cosA
        )
    }

    val p0 = mapPt(x0, y0)
    val p1 = mapPt(x1, y0)
    val p2 = mapPt(x1, y1)
    val p3 = mapPt(x0, y1)

    return Path().apply {
        moveTo(p0.x, p0.y)
        lineTo(p1.x, p1.y)
        lineTo(p2.x, p2.y)
        lineTo(p3.x, p3.y)
        close()
    }
}

// ── Exact Easing & Math Helpers from Play_icon_animation.html ────────────────

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun cl(x: Float): Float = min(1f, max(0f, x))

private fun seg(t: Float, s: Float, d: Float): Float = cl((t - s) / d)

private fun easeBack(t: Float): Float {
    val c = 1.70158f
    val c3 = c + 1f
    return 1f + c3 * (t - 1f).pow(3) + c * (t - 1f).pow(2)
}

private fun easeInOut(t: Float): Float {
    return if (t < 0.5f) {
        4f * t * t * t
    } else {
        1f - (-2f * t + 2f).pow(3) / 2f
    }
}

private fun easeOut(t: Float): Float = 1f - (1f - t).pow(3)

private fun easeOut2(t: Float): Float = 1f - (1f - t) * (1f - t)

private fun easeIn3(t: Float): Float = t * t * t

private fun Color.luminanceApprox(): Float {
    return 0.299f * red + 0.587f * green + 0.114f * blue
}
