package com.auriscut.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auriscut.app.ui.theme.AURIScutTheme
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

enum class LiquidTabIconType {
    HOME,
    PROJECTS,
    TEMPLATES,
    SETTINGS
}

data class LiquidNavTab(
    val route: String,
    val label: String,
    val testTag: String,
    val iconType: LiquidTabIconType
)

val AurisLiquidNavTabs = listOf(
    LiquidNavTab(route = "home",      label = "Home",      testTag = "nav_home",      iconType = LiquidTabIconType.HOME),
    LiquidNavTab(route = "projects",  label = "Projects",  testTag = "nav_projects",  iconType = LiquidTabIconType.PROJECTS),
    LiquidNavTab(route = "templates", label = "Templates", testTag = "nav_templates", iconType = LiquidTabIconType.TEMPLATES),
    LiquidNavTab(route = "settings",  label = "Settings",  testTag = "nav_settings",  iconType = LiquidTabIconType.SETTINGS)
)

/**
 * Liquid-Glass Mobile Bottom Navigation Bar:
 * - Floating pill bar, centered, 18.dp above bottom safe area.
 * - Width: 92% of screen, max 380.dp. Height: 68.dp. Fully rounded (40.dp radius). 6.dp inner padding.
 * - 4 equal tabs: Home, Projects, Templates, Settings. Each has a custom outline icon (24.dp, 1.8.dp stroke, round caps)
 *   and an 11.sp label below it.
 * - Glass "lens" sits behind the active tab: width of one tab, 12.dp shorter than bar (56.dp), 34.dp radius.
 * - Continuous finger-tracking drag + tap pickup with 1.2x lens growth, 1.035x/1.06x bar scale, rubber-band
 *   end resistance, flick velocity settling, spring overshoot, chromatic R/G/B edge refraction, and keyboard arrow support.
 */
@Composable
fun AURISBottomNavBar(
    currentRoute: String,
    onNavigate: (String) -> Unit,
    onNewProject: () -> Unit = {},
    onImportVideo: () -> Unit = {},
    onRecord: () -> Unit = {},
    hasUpdateBadge: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val reducedMotion = AURIScutTheme.reducedMotion
    val blurRadius = AURIScutTheme.glassBlurRadius.coerceIn(0f, 40f)
    val refractionPref = AURIScutTheme.liquidRefractionEnabled
    val haptic = rememberAurisHaptics()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    val activeTabIndex = remember(currentRoute) {
        AurisLiquidNavTabs.indexOfFirst { it.route == currentRoute }.let { if (it >= 0) it else 0 }
    }

    // Continuous lens position in tab units [0f..3f], with rubber-band overshoot outside [0f..3f]
    val lensPos = remember { Animatable(activeTabIndex.toFloat()) }
    var isHeld by remember { mutableStateOf(false) }
    var horizontalVelocityNorm by remember { mutableFloatStateOf(0f) }
    var barWidthPx by remember { mutableFloatStateOf(0f) }
    var lastHapticTab by remember { mutableIntStateOf(activeTabIndex) }

    // Frame-drop monitor fallback: disables chromatic refraction automatically if frame deltas exceed 30ms repeatedly
    var frameDropFallback by remember { mutableStateOf(false) }
    LaunchedEffect(isHeld, refractionPref) {
        if (!isHeld || !refractionPref) return@LaunchedEffect
        var slowFrames = 0
        var lastFrameNs = 0L
        while (isHeld) {
            withFrameNanos { nowNs ->
                if (lastFrameNs != 0L) {
                    val deltaMs = (nowNs - lastFrameNs) / 1_000_000L
                    if (deltaMs > 30L) {
                        slowFrames++
                        if (slowFrames >= 5) frameDropFallback = true
                    } else if (slowFrames > 0) {
                        slowFrames--
                    }
                }
                lastFrameNs = nowNs
            }
        }
    }

    val useRefraction = refractionPref && !frameDropFallback && !reducedMotion

    // Sync lens to external route changes when not actively held by finger
    LaunchedEffect(activeTabIndex) {
        if (!isHeld) {
            lastHapticTab = activeTabIndex
            if (reducedMotion) {
                lensPos.snapTo(activeTabIndex.toFloat())
            } else {
                // Soft settling spring with one gentle overshoot
                lensPos.animateTo(
                    targetValue = activeTabIndex.toFloat(),
                    animationSpec = spring(
                        dampingRatio = 0.68f,
                        stiffness = 380f
                    )
                )
            }
        }
    }

    // Whole bar scale when held: 1.035 wide, 1.06 tall
    val barScaleX by animateFloatAsState(
        targetValue = if (isHeld && !reducedMotion) 1.035f else 1f,
        animationSpec = spring(
            dampingRatio = 0.64f,
            stiffness = 460f
        ),
        label = "barScaleX"
    )
    val barScaleY by animateFloatAsState(
        targetValue = if (isHeld && !reducedMotion) 1.06f else 1f,
        animationSpec = spring(
            dampingRatio = 0.64f,
            stiffness = 460f
        ),
        label = "barScaleY"
    )

    // Lens pickup scale: grows to ~1.2x while held, plus speed stretch/squash
    val lensBaseScale by animateFloatAsState(
        targetValue = if (isHeld && !reducedMotion) 1.20f else 1f,
        animationSpec = spring(
            dampingRatio = if (isHeld) 0.72f else 0.66f,
            stiffness = if (isHeld) 520f else 360f
        ),
        label = "lensBaseScale"
    )

    // Smooth decay of velocity stretch
    val smoothedSpeed by animateFloatAsState(
        targetValue = if (reducedMotion) 0f else horizontalVelocityNorm.coerceIn(-1.25f, 1.25f),
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = 540f
        ),
        label = "smoothedSpeed"
    )

    val currentNavigateCallback by rememberUpdatedState(onNavigate)
    val currentActiveTabIndex by rememberUpdatedState(activeTabIndex)
    val currentReducedMotion by rememberUpdatedState(reducedMotion)

    // Rubber-band helper at the ends (< 0f or > 3f)
    fun applyRubberBand(rawTabFloat: Float): Float {
        val minTab = 0f
        val maxTab = (AurisLiquidNavTabs.size - 1).toFloat()
        return when {
            rawTabFloat < minTab -> {
                val over = minTab - rawTabFloat
                minTab - (1f - (1f / (1f + over * 0.85f))) * 0.42f
            }
            rawTabFloat > maxTab -> {
                val over = rawTabFloat - maxTab
                maxTab + (1f - (1f / (1f + over * 0.85f))) * 0.42f
            }
            else -> rawTabFloat
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 18.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 380.dp)
                .height(68.dp)
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                            Key.DirectionLeft -> {
                                val nextIdx = (currentActiveTabIndex - 1).coerceAtLeast(0)
                                if (nextIdx != currentActiveTabIndex) {
                                    haptic(AurisHaptics.TICK)
                                    currentNavigateCallback(AurisLiquidNavTabs[nextIdx].route)
                                }
                                true
                            }
                            Key.DirectionRight -> {
                                val nextIdx = (currentActiveTabIndex + 1).coerceAtMost(AurisLiquidNavTabs.lastIndex)
                                if (nextIdx != currentActiveTabIndex) {
                                    haptic(AurisHaptics.TICK)
                                    currentNavigateCallback(AurisLiquidNavTabs[nextIdx].route)
                                }
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                }
                .onSizeChanged { barWidthPx = it.width.toFloat() }
                .graphicsLayer {
                    scaleX = barScaleX
                    scaleY = barScaleY
                }
                .pointerInput(Unit) {
                    val innerPadPx = 6.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val totalWidth = barWidthPx.coerceAtLeast(1f)
                        val innerWidth = (totalWidth - innerPadPx * 2f).coerceAtLeast(1f)
                        val tabWidth = innerWidth / AurisLiquidNavTabs.size.toFloat()

                        fun xToRawTab(x: Float): Float {
                            return ((x - innerPadPx) / tabWidth) - 0.5f
                        }

                        isHeld = true
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)

                        val initialTabFloat = applyRubberBand(xToRawTab(down.position.x))
                        val initialHoveredIdx = initialTabFloat.roundToInt()
                            .coerceIn(0, AurisLiquidNavTabs.lastIndex)

                        if (initialHoveredIdx != lastHapticTab) {
                            lastHapticTab = initialHoveredIdx
                            haptic(AurisHaptics.TICK)
                            currentNavigateCallback(AurisLiquidNavTabs[initialHoveredIdx].route)
                        } else {
                            // Subtle pickup tick when grabbing the lens
                            haptic(AurisHaptics.TICK)
                        }

                        // Firm and tight spring while picking up / dragging
                        scope.launch {
                            if (currentReducedMotion) {
                                lensPos.snapTo(initialTabFloat)
                            } else {
                                lensPos.animateTo(
                                    targetValue = initialTabFloat,
                                    animationSpec = spring(
                                        dampingRatio = 0.88f,
                                        stiffness = 1400f
                                    )
                                )
                            }
                        }

                        var pointerId = down.id
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId }
                                ?: event.changes.firstOrNull()
                                ?: break

                            if (!change.pressed) {
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                break
                            }

                            pointerId = change.id
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val dx = change.positionChange().x
                            change.consume()

                            // Normalize speed for lens stretch & squash
                            horizontalVelocityNorm = (dx / (tabWidth * 0.28f)).coerceIn(-1.25f, 1.25f)

                            val targetFloat = applyRubberBand(xToRawTab(change.position.x))
                            val liveIdx = targetFloat.roundToInt()
                                .coerceIn(0, AurisLiquidNavTabs.lastIndex)

                            // Live tab activation + tiny haptic tick on each tab crossing
                            if (liveIdx != lastHapticTab) {
                                lastHapticTab = liveIdx
                                haptic(AurisHaptics.TICK)
                                currentNavigateCallback(AurisLiquidNavTabs[liveIdx].route)
                            }

                            scope.launch {
                                if (currentReducedMotion) {
                                    lensPos.snapTo(targetFloat)
                                } else {
                                    // Firm, tight tracking while dragging
                                    lensPos.animateTo(
                                        targetValue = targetFloat,
                                        animationSpec = spring(
                                            dampingRatio = 0.92f,
                                            stiffness = 2200f
                                        )
                                    )
                                }
                            }
                        }

                        // Released: settle on nearest tab, or carry to next tab on a quick flick
                        isHeld = false
                        horizontalVelocityNorm = 0f

                        val vx = velocityTracker.calculateVelocity().x
                        val flickThreshold = tabWidth * 3.1f
                        val currentFloat = lensPos.value
                        val baseIdx = currentFloat.roundToInt().coerceIn(0, AurisLiquidNavTabs.lastIndex)
                        val settledIdx = when {
                            vx > flickThreshold -> (baseIdx + 1).coerceAtMost(AurisLiquidNavTabs.lastIndex)
                            vx < -flickThreshold -> (baseIdx - 1).coerceAtLeast(0)
                            else -> baseIdx
                        }

                        if (settledIdx != lastHapticTab) {
                            lastHapticTab = settledIdx
                            haptic(AurisHaptics.TICK)
                        }
                        currentNavigateCallback(AurisLiquidNavTabs[settledIdx].route)

                        scope.launch {
                            if (currentReducedMotion) {
                                lensPos.snapTo(settledIdx.toFloat())
                            } else {
                                // Soft spring with one gentle overshoot when settling
                                val tabVelocity = (vx / tabWidth).coerceIn(-12f, 12f)
                                lensPos.animateTo(
                                    targetValue = settledIdx.toFloat(),
                                    initialVelocity = tabVelocity,
                                    animationSpec = spring(
                                        dampingRatio = 0.66f,
                                        stiffness = 370f
                                    )
                                )
                            }
                        }
                    }
                }
        ) {
            // 1. Unified Liquid-Glass Bar + Lens + Chromatic Refraction Canvas
            Canvas(modifier = Modifier.fillMaxSize()) {
                val barRadiusPx = 40.dp.toPx()
                val innerPadPx = 6.dp.toPx()
                val lensRadiusPx = 34.dp.toPx()
                val lensHeightPx = size.height - 12.dp.toPx() // 56.dp (12.dp shorter than 68.dp bar)
                val innerWidth = (size.width - innerPadPx * 2f).coerceAtLeast(1f)
                val tabWidthPx = innerWidth / AurisLiquidNavTabs.size.toFloat()

                val blurFactor = (blurRadius / 22f).coerceIn(0f, 1.85f)
                val isLightTheme = colors.isLight // Sakura theme

                // --- SOFT DROP SHADOW (0 12px 32px, 22% black) ---
                val shadowOffsetY = 12.dp.toPx()
                val shadowSpread = 32.dp.toPx()
                for (i in 4 downTo 1) {
                    val fraction = i / 4f
                    val expand = shadowSpread * 0.28f * fraction
                    val alpha = (0.22f / 4f) * (1.15f - fraction * 0.3f)
                    drawRoundRect(
                        color = Color.Black.copy(alpha = alpha.coerceIn(0f, 0.22f)),
                        topLeft = Offset(-expand * 0.5f, shadowOffsetY * fraction * 0.65f),
                        size = Size(size.width + expand, size.height + expand * 0.6f),
                        cornerRadius = CornerRadius(barRadiusPx + expand * 0.5f, barRadiusPx + expand * 0.5f)
                    )
                }

                // Clip interior of the bar pill for background blur & saturation 1.8 simulation
                val barPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            rect = Rect(0f, 0f, size.width, size.height),
                            cornerRadius = CornerRadius(barRadiusPx, barRadiusPx)
                        )
                    )
                }

                clipPath(barPath) {
                    // Base translucent backdrop (adapts to blur slider 0..40 + saturation 1.8 boost)
                    val baseBackdropAlpha = if (isLightTheme) {
                        (0.58f + 0.24f * (blurRadius / 40f)).coerceIn(0.35f, 0.88f)
                    } else {
                        (0.46f + 0.34f * (blurRadius / 40f)).coerceIn(0.24f, 0.84f)
                    }
                    drawRect(
                        color = colors.surface.copy(alpha = baseBackdropAlpha)
                    )

                    // Saturation 1.8 ambient color bloom passing through the frosted glass
                    if (blurRadius > 0.5f) {
                        val satAlpha = (0.22f * blurFactor).coerceIn(0.04f, 0.38f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    colors.glowPrimary.copy(alpha = satAlpha),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.22f, size.height * 0.5f),
                                radius = size.width * 0.55f
                            ),
                            radius = size.width * 0.55f,
                            center = Offset(size.width * 0.22f, size.height * 0.5f)
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    colors.glowSecondary.copy(alpha = satAlpha * 0.92f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.78f, size.height * 0.5f),
                                radius = size.width * 0.55f
                            ),
                            radius = size.width * 0.55f,
                            center = Offset(size.width * 0.78f, size.height * 0.5f)
                        )
                    }

                    // --- BAR GLASS: 14% white fill (modulated by theme glassBarOpacity) ---
                    val barWhiteFillAlpha = colors.glassBarOpacity.coerceIn(0.10f, 0.36f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = (barWhiteFillAlpha * 1.18f).coerceAtMost(0.48f)),
                                Color.White.copy(alpha = barWhiteFillAlpha * 0.86f)
                            )
                        )
                    )

                    // Subtle top specular sheen across bar
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isLightTheme) 0.30f else 0.14f),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = size.height * 0.42f
                        )
                    )
                }

                // --- BAR 1px GRADIENT RIM (bright top-left & bottom-right, faint in the middle) ---
                val rimStrength = colors.glassRimStrength.coerceIn(0.4f, 1.3f)
                val barRimBrush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.00f to Color.White.copy(alpha = (0.58f * rimStrength).coerceAtMost(0.92f)),
                        0.28f to Color.White.copy(alpha = 0.16f * rimStrength),
                        0.50f to Color.White.copy(alpha = 0.05f * rimStrength),
                        0.72f to Color.White.copy(alpha = 0.16f * rimStrength),
                        1.00f to Color.White.copy(alpha = (0.52f * rimStrength).coerceAtMost(0.88f))
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
                drawRoundRect(
                    brush = barRimBrush,
                    topLeft = Offset(0.5f, 0.5f),
                    size = Size(size.width - 1f, size.height - 1f),
                    cornerRadius = CornerRadius(barRadiusPx, barRadiusPx),
                    style = Stroke(width = 1.dp.toPx())
                )

                // --- GLASS LENS BEHIND ACTIVE TAB ---
                val currentLensTab = lensPos.value
                val speedAbs = abs(smoothedSpeed).coerceIn(0f, 1.25f)

                // Rubber-band stretch at bar ends (< 0 or > 3)
                val endOvershoot = when {
                    currentLensTab < 0f -> abs(currentLensTab)
                    currentLensTab > 3f -> currentLensTab - 3f
                    else -> 0f
                }

                // Velocity stretch horizontally & squash vertically (disabled in reducedMotion)
                val stretchX = if (reducedMotion) 1f else {
                    lensBaseScale * (1f + speedAbs * 0.14f + endOvershoot * 0.24f)
                }
                val squashY = if (reducedMotion) 1f else {
                    lensBaseScale * (1f - speedAbs * 0.08f - endOvershoot * 0.10f).coerceAtLeast(0.82f)
                }

                val lensCenterX = innerPadPx + (currentLensTab + 0.5f) * tabWidthPx
                val lensCenterY = size.height / 2f
                val lensTopLeft = Offset(
                    x = lensCenterX - tabWidthPx / 2f,
                    y = (size.height - lensHeightPx) / 2f
                )
                val lensSize = Size(width = tabWidthPx, height = lensHeightPx)

                withTransform({
                    scale(
                        scaleX = stretchX,
                        scaleY = squashY,
                        pivot = Offset(lensCenterX, lensCenterY)
                    )
                }) {
                    // 1. Refraction: bend background at lens edges with a slight Red/Green/Blue chromatic split
                    // Stronger while the lens is held or moving rapidly
                    if (useRefraction && blurRadius > 0f) {
                        val chromaIntensity = if (isHeld) 1.0f else (0.48f + speedAbs * 0.45f).coerceAtMost(0.95f)
                        val shiftPx = (if (isHeld) 2.4.dp.toPx() else 1.3.dp.toPx()) * (0.7f + speedAbs * 0.3f)

                        // Red channel dispersion (left/top edge bend)
                        drawRoundRect(
                            color = Color(0xFFFF3B5C).copy(alpha = 0.20f * chromaIntensity),
                            topLeft = Offset(lensTopLeft.x - shiftPx, lensTopLeft.y - shiftPx * 0.35f),
                            size = lensSize,
                            cornerRadius = CornerRadius(lensRadiusPx, lensRadiusPx),
                            style = Stroke(width = 1.6.dp.toPx())
                        )

                        // Green/Cyan channel dispersion (vertical caustic bend)
                        drawRoundRect(
                            color = Color(0xFF2EEEDB).copy(alpha = 0.16f * chromaIntensity),
                            topLeft = Offset(lensTopLeft.x, lensTopLeft.y + shiftPx * 0.5f),
                            size = lensSize,
                            cornerRadius = CornerRadius(lensRadiusPx, lensRadiusPx),
                            style = Stroke(width = 1.3.dp.toPx())
                        )

                        // Blue channel dispersion (right/bottom edge bend)
                        drawRoundRect(
                            color = Color(0xFF38BDF8).copy(alpha = 0.22f * chromaIntensity),
                            topLeft = Offset(lensTopLeft.x + shiftPx, lensTopLeft.y + shiftPx * 0.35f),
                            size = lensSize,
                            cornerRadius = CornerRadius(lensRadiusPx, lensRadiusPx),
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                    }

                    // 2. Lens Glass Fill: 28% white fill at 40% strength (0.112f base) + light blur & brightness boost
                    val lensFillBaseAlpha = 0.28f * 0.40f // 11.2% white fill
                    val boostAlpha = if (isHeld) 0.065f else 0.025f
                    val lensFillBrush = Brush.verticalGradient(
                        colors = if (isLightTheme) {
                            listOf(
                                Color.White.copy(alpha = (0.52f + boostAlpha).coerceAtMost(0.76f)),
                                Color(0xFFFCE7F3).copy(alpha = 0.38f + boostAlpha)
                            )
                        } else {
                            listOf(
                                Color.White.copy(alpha = lensFillBaseAlpha + boostAlpha + 0.05f),
                                colors.glowPrimary.copy(alpha = 0.10f + (blurRadius / 40f) * 0.08f),
                                Color.White.copy(alpha = lensFillBaseAlpha + boostAlpha)
                            )
                        },
                        startY = lensTopLeft.y,
                        endY = lensTopLeft.y + lensSize.height
                    )
                    drawRoundRect(
                        brush = lensFillBrush,
                        topLeft = lensTopLeft,
                        size = lensSize,
                        cornerRadius = CornerRadius(lensRadiusPx, lensRadiusPx)
                    )

                    // 3. Soft inner glow inside the lens
                    val innerGlowAlpha = if (isHeld) 0.28f else 0.18f
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = innerGlowAlpha),
                                colors.glowPrimary.copy(alpha = innerGlowAlpha * 0.45f),
                                Color.Transparent
                            ),
                            center = Offset(lensCenterX, lensTopLeft.y + lensSize.height * 0.35f),
                            radius = lensSize.width * 0.72f
                        ),
                        topLeft = lensTopLeft,
                        size = lensSize,
                        cornerRadius = CornerRadius(lensRadiusPx, lensRadiusPx)
                    )

                    // Inner rim glow ring (soft inner highlight)
                    val inset = 1.4.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isHeld) 0.34f else 0.22f),
                                Color.White.copy(alpha = 0.04f),
                                Color.White.copy(alpha = if (isHeld) 0.18f else 0.10f)
                            ),
                            startY = lensTopLeft.y,
                            endY = lensTopLeft.y + lensSize.height
                        ),
                        topLeft = Offset(lensTopLeft.x + inset, lensTopLeft.y + inset),
                        size = Size(lensSize.width - inset * 2f, lensSize.height - inset * 2f),
                        cornerRadius = CornerRadius(lensRadiusPx - inset, lensRadiusPx - inset),
                        style = Stroke(width = 1.2.dp.toPx())
                    )

                    // 4. Stronger Rim Gradient on the Lens (bright top-left & bottom-right)
                    val lensRimBoost = if (isHeld) 1.25f else 1.0f
                    val lensRimBrush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.00f to Color.White.copy(alpha = (0.82f * rimStrength * lensRimBoost).coerceAtMost(0.98f)),
                            0.30f to Color.White.copy(alpha = (0.28f * rimStrength * lensRimBoost).coerceAtMost(0.65f)),
                            0.50f to Color.White.copy(alpha = 0.10f * rimStrength),
                            0.70f to Color.White.copy(alpha = (0.28f * rimStrength * lensRimBoost).coerceAtMost(0.65f)),
                            1.00f to Color.White.copy(alpha = (0.74f * rimStrength * lensRimBoost).coerceAtMost(0.95f))
                        ),
                        start = lensTopLeft,
                        end = Offset(lensTopLeft.x + lensSize.width, lensTopLeft.y + lensSize.height)
                    )
                    drawRoundRect(
                        brush = lensRimBrush,
                        topLeft = lensTopLeft,
                        size = lensSize,
                        cornerRadius = CornerRadius(lensRadiusPx, lensRadiusPx),
                        style = Stroke(width = 1.25.dp.toPx())
                    )
                }
            }

            // 2. 4 Equal Interactive Tabs (Home, Search, Library, Profile)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val currentLensFloat = lensPos.value
                AurisLiquidNavTabs.forEachIndexed { index, tab ->
                    // Proximity: 1.0 when lens is centered on this tab, smoothly 0.0 when 1+ tab away
                    val distance = abs(currentLensFloat - index.toFloat())
                    val proximity = (1f - distance).coerceIn(0f, 1f)
                    val isSelected = activeTabIndex == index

                    // Color interpolation:
                    // Dark themes: dimmed white (48% alpha) -> full white (100% alpha)
                    // Sakura light theme: muted plum (#7A416F at 62% alpha) -> dark plum (#4A1942 at 100% alpha)
                    val inactiveColor = if (colors.isLight) {
                        Color(0xFF7A416F).copy(alpha = 0.62f)
                    } else {
                        Color.White.copy(alpha = 0.46f)
                    }
                    val activeColor = if (colors.isLight) {
                        Color(0xFF4A1942)
                    } else {
                        Color.White
                    }
                    val tabTint = lerp(inactiveColor, activeColor, proximity)

                    // Icon lift & scale:
                    // Lifts 3.dp (-3.dp) and scales up ~25% (1.25f), and more while held (1.33f, -4.2.dp)
                    val extraHoldScale = if (isHeld && !reducedMotion) 0.08f * proximity else 0f
                    val iconScale = if (reducedMotion) 1f else (1f + 0.25f * proximity + extraHoldScale)
                    val iconLiftPx = if (reducedMotion) 0f else {
                        with(density) { (-3.dp.toPx() * proximity) - (if (isHeld) 1.2.dp.toPx() * proximity else 0f) }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag(tab.testTag)
                            .semantics {
                                role = Role.Tab
                                selected = isSelected
                                contentDescription = tab.label
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                        translationY = iconLiftPx
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val strokePx = 1.8.dp.toPx()
                                    drawLiquidTabOutlineIcon(
                                        type = tab.iconType,
                                        color = tabTint,
                                        strokeWidth = strokePx,
                                        proximity = proximity
                                    )
                                }

                                // Optional update dot on Settings tab
                                if (tab.iconType == LiquidTabIconType.SETTINGS && hasUpdateBadge) {
                                    Canvas(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(7.dp)
                                    ) {
                                        drawCircle(color = colors.teal)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(3.dp))

                            Text(
                                text = tab.label,
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                fontWeight = if (proximity > 0.55f) FontWeight.SemiBold else FontWeight.Medium,
                                color = tabTint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.graphicsLayer {
                                    if (!reducedMotion) {
                                        translationY = iconLiftPx * 0.25f
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Custom 24.dp outline icons with 1.8.dp stroke and round caps/joins for Home, Projects, Templates, Settings.
 */
private fun DrawScope.drawLiquidTabOutlineIcon(
    type: LiquidTabIconType,
    color: Color,
    strokeWidth: Float,
    proximity: Float
) {
    val stroke = Stroke(
        width = strokeWidth,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round
    )
    val w = size.width
    val h = size.height

    when (type) {
        LiquidTabIconType.HOME -> {
            val housePath = Path().apply {
                moveTo(w * 0.15f, h * 0.44f)
                lineTo(w * 0.50f, h * 0.15f)
                lineTo(w * 0.85f, h * 0.44f)
                lineTo(w * 0.85f, h * 0.82f)
                quadraticTo(w * 0.85f, h * 0.86f, w * 0.80f, h * 0.86f)
                lineTo(w * 0.20f, h * 0.86f)
                quadraticTo(w * 0.15f, h * 0.86f, w * 0.15f, h * 0.82f)
                close()
            }
            if (proximity > 0.2f) {
                drawPath(path = housePath, color = color.copy(alpha = 0.12f * proximity))
            }
            drawPath(path = housePath, color = color, style = stroke)

            // Rounded doorway arch
            val doorPath = Path().apply {
                moveTo(w * 0.41f, h * 0.85f)
                lineTo(w * 0.41f, h * 0.60f)
                quadraticTo(w * 0.50f, h * 0.53f, w * 0.59f, h * 0.60f)
                lineTo(w * 0.59f, h * 0.85f)
            }
            drawPath(path = doorPath, color = color, style = stroke)
        }

        LiquidTabIconType.PROJECTS -> {
            // Video project folder with subtle play glyph
            val folderPath = Path().apply {
                moveTo(w * 0.14f, h * 0.26f)
                quadraticTo(w * 0.14f, h * 0.20f, w * 0.20f, h * 0.20f)
                lineTo(w * 0.40f, h * 0.20f)
                lineTo(w * 0.48f, h * 0.30f)
                lineTo(w * 0.80f, h * 0.30f)
                quadraticTo(w * 0.86f, h * 0.30f, w * 0.86f, h * 0.36f)
                lineTo(w * 0.86f, h * 0.78f)
                quadraticTo(w * 0.86f, h * 0.84f, w * 0.80f, h * 0.84f)
                lineTo(w * 0.20f, h * 0.84f)
                quadraticTo(w * 0.14f, h * 0.84f, w * 0.14f, h * 0.78f)
                close()
            }
            if (proximity > 0.2f) {
                drawPath(path = folderPath, color = color.copy(alpha = 0.12f * proximity))
            }
            drawPath(path = folderPath, color = color, style = stroke)

            val playPath = Path().apply {
                moveTo(w * 0.44f, h * 0.48f)
                lineTo(w * 0.61f, h * 0.58f)
                lineTo(w * 0.44f, h * 0.68f)
                close()
            }
            drawPath(path = playPath, color = color, style = stroke)
        }

        LiquidTabIconType.TEMPLATES -> {
            // Modular template layout grid (tall hero tile + 2 stacked tiles)
            val corner = CornerRadius(w * 0.08f, w * 0.08f)
            if (proximity > 0.2f) {
                drawRoundRect(
                    color = color.copy(alpha = 0.12f * proximity),
                    topLeft = Offset(w * 0.16f, h * 0.18f),
                    size = Size(w * 0.30f, h * 0.64f),
                    cornerRadius = corner
                )
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.16f, h * 0.18f),
                size = Size(w * 0.30f, h * 0.64f),
                cornerRadius = corner,
                style = stroke
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.54f, h * 0.18f),
                size = Size(w * 0.30f, h * 0.28f),
                cornerRadius = corner,
                style = stroke
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.54f, h * 0.54f),
                size = Size(w * 0.30f, h * 0.28f),
                cornerRadius = corner,
                style = stroke
            )
        }

        LiquidTabIconType.SETTINGS -> {
            // Clean 6-tooth settings gear with inner hub
            val cx = w * 0.50f
            val cy = h * 0.50f
            val outerR = w * 0.33f
            val innerR = w * 0.25f
            val hubR = w * 0.125f

            if (proximity > 0.2f) {
                drawCircle(
                    color = color.copy(alpha = 0.12f * proximity),
                    radius = innerR,
                    center = Offset(cx, cy)
                )
            }
            drawCircle(
                color = color,
                radius = innerR,
                center = Offset(cx, cy),
                style = stroke
            )
            drawCircle(
                color = color,
                radius = hubR,
                center = Offset(cx, cy),
                style = stroke
            )
            for (i in 0 until 6) {
                val angle = (i * 60.0) * PI / 180.0
                val ca = cos(angle).toFloat()
                val sa = sin(angle).toFloat()
                drawLine(
                    color = color,
                    start = Offset(cx + ca * innerR, cy + sa * innerR),
                    end = Offset(cx + ca * outerR, cy + sa * outerR),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
