package com.auriscut.app.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auriscut.app.ui.theme.AURIScutTheme
import com.auriscut.app.ui.theme.rotateHue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ── Haptic Feedback Helper (respects Settings haptic toggle) ──────────────────
@Composable
fun rememberAurisHaptics(): (Int) -> Unit {
    val view = LocalView.current
    val enabled = AURIScutTheme.hapticsEnabled
    return remember(view, enabled) {
        { constant: Int ->
            if (enabled) {
                view.performHapticFeedback(constant)
            }
        }
    }
}

object AurisHaptics {
    val TICK = HapticFeedbackConstants.CLOCK_TICK
    val SNAP = HapticFeedbackConstants.LONG_PRESS
    val CLICK = HapticFeedbackConstants.VIRTUAL_KEY
}

// ── Slow-Drifting Ambient Glow Background (Draw-phase only, 0 recompositions) ─
@Composable
fun AmbientGlowBackground(
    modifier: Modifier = Modifier,
    intensity: Float = 1f
) {
    val colors = AURIScutTheme.colors
    val reducedMotion = AURIScutTheme.reducedMotion
    val accentController = AURIScutTheme.accentController

    val driftPhaseState: State<Float> = if (reducedMotion) {
        remember { mutableFloatStateOf(0f) }
    } else {
        val transition = rememberInfiniteTransition(label = "ambientDrift")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 22000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "driftPhase"
        )
    }

    val alphaScale = (if (colors.isLight) 0.14f else 0.24f) * intensity
    val basePrimary = colors.glowPrimary.copy(alpha = alphaScale)
    val baseSecondary = colors.glowSecondary.copy(alpha = alphaScale * 0.80f)
    val baseTertiary = colors.glowTertiary.copy(alpha = alphaScale * 0.60f)

    Box(modifier = modifier.fillMaxSize().background(colors.background)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val driftPhase = driftPhaseState.value
            val hueShift = accentController.hueOffset.value
            val w = size.width
            val h = size.height

            val glowPrimary = basePrimary.rotateHue(hueShift)
            val glowSecondary = baseSecondary.rotateHue(hueShift * 0.5f)
            val glowTertiary = baseTertiary.rotateHue(hueShift * 0.7f)

            val c1 = Offset(
                x = w * (0.14f + 0.06f * cos(driftPhase)),
                y = h * (0.09f + 0.04f * sin(driftPhase))
            )
            val c2 = Offset(
                x = w * (0.88f + 0.05f * sin(driftPhase * 0.8f)),
                y = h * (0.38f + 0.05f * cos(driftPhase * 0.8f))
            )
            val c3 = Offset(
                x = w * (0.20f + 0.07f * sin(driftPhase * 0.6f + 1.2f)),
                y = h * (0.84f + 0.04f * cos(driftPhase * 0.6f + 1.2f))
            )

            drawGlowOrb(glowPrimary, c1, w * 0.70f)
            drawGlowOrb(glowSecondary, c2, w * 0.65f)
            drawGlowOrb(glowTertiary, c3, w * 0.58f)
        }
    }
}

private fun DrawScope.drawGlowOrb(color: Color, center: Offset, radius: Float) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color, color.copy(alpha = color.alpha * 0.3f), Color.Transparent),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
}

// ── Diagonal Shimmer Overlay Modifier (Thumbnails & Hero Card) ────────────────
fun Modifier.shimmerOverlay(
    enabled: Boolean = true,
    tint: Color = Color.White,
    peakAlpha: Float = 0.22f,
    durationMs: Int = 2600
): Modifier = composed {
    val reducedMotion = AURIScutTheme.reducedMotion
    if (!enabled || reducedMotion) return@composed this

    val transition = rememberInfiniteTransition(label = "shimmer")
    val progressState = transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerProgress"
    )

    drawWithContent {
        drawContent()
        val w = size.width
        val h = size.height
        if (w > 0f && h > 0f) {
            val startX = w * progressState.value
            val band = w * 0.45f
            val brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    tint.copy(alpha = peakAlpha * 0.45f),
                    tint.copy(alpha = peakAlpha),
                    tint.copy(alpha = peakAlpha * 0.45f),
                    Color.Transparent
                ),
                start = Offset(startX - band, 0f),
                end = Offset(startX + band, h)
            )
            drawRect(brush = brush)
        }
    }
}

// ── Pop-In Card Entrance Wrapper (Single-Animatable GPU render-phase only) ────
private val CrispPopEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

@Composable
fun PopInItem(
    key: Any,
    index: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val reducedMotion = AURIScutTheme.reducedMotion
    val progress = remember(key) { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(key, reducedMotion) {
        if (reducedMotion) {
            progress.snapTo(1f)
        } else if (progress.value < 1f) {
            val delayMs = (index.coerceAtMost(4) * 16L)
            if (delayMs > 0L) kotlinx.coroutines.delay(delayMs)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 200, easing = CrispPopEasing)
            )
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            val p = progress.value
            val s = 0.965f + 0.035f * p
            scaleX = s
            scaleY = s
            alpha = p
            translationY = (1f - p) * 14f
        }
    ) {
        content()
    }
}

// ── Glass Card Surface ────────────────────────────────────────────────────────
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AurisGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    borderColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = AURIScutTheme.colors
    val reducedMotion = AURIScutTheme.reducedMotion
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed && (onClick != null || onLongClick != null) && !reducedMotion) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessHigh),
        label = "cardScale"
    )

    val cardFill = if (colors.isLight) colors.surface else colors.surface.copy(alpha = 0.82f)
    val edgeHighlight = Brush.verticalGradient(
        colors = listOf(
            borderColor ?: colors.glassHighlight,
            borderColor?.copy(alpha = 0.35f) ?: colors.borderSubtle
        )
    )

    Column(
        modifier = modifier
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .background(cardFill)
            .border(1.dp, edgeHighlight, shape)
            .then(
                if (onClick != null || onLongClick != null) {
                    Modifier.combinedClickable(
                        interactionSource = interactionSource,
                        indication = ripple(color = colors.accent.copy(alpha = 0.2f)),
                        onClick = { onClick?.invoke() },
                        onLongClick = onLongClick
                    )
                } else Modifier
            )
            .padding(contentPadding),
        content = content
    )
}

// ── Primary Gradient Button ───────────────────────────────────────────────────
@Composable
fun AurisGradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
    cornerRadius: Dp = 18.dp,
    height: Dp = 50.dp
) {
    val colors = AURIScutTheme.colors
    val reducedMotion = AURIScutTheme.reducedMotion
    val haptic = rememberAurisHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessHigh),
        label = "gradBtnScale"
    )

    val shape = RoundedCornerShape(cornerRadius)
    val gradient = Brush.linearGradient(
        colors = listOf(colors.accent, colors.teal),
        start = Offset(0f, 0f),
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
    )

    Box(
        modifier = modifier
            .height(height)
            .scale(scale)
            .clip(shape)
            .then(
                if (enabled) Modifier.background(gradient)
                else Modifier.background(colors.surfaceHighest)
            )
            .border(1.dp, Color.White.copy(alpha = if (enabled) 0.22f else 0.08f), shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = Color.White.copy(alpha = 0.25f)),
                enabled = enabled
            ) {
                haptic(AurisHaptics.CLICK)
                onClick()
            }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (enabled) Color.White else colors.textTertiary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = text,
                style = AURIScutTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (enabled) Color.White else colors.textTertiary,
                maxLines = 1
            )
        }
    }
}

// ── Secondary Glass Button ────────────────────────────────────────────────────
@Composable
fun AurisGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
    cornerRadius: Dp = 18.dp,
    height: Dp = 50.dp
) {
    val colors = AURIScutTheme.colors
    val reducedMotion = AURIScutTheme.reducedMotion
    val haptic = rememberAurisHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessHigh),
        label = "glassBtnScale"
    )
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .height(height)
            .scale(scale)
            .clip(shape)
            .background(if (colors.isLight) colors.surface else colors.glassFill)
            .border(1.dp, colors.border, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = colors.accent.copy(alpha = 0.18f)),
                enabled = enabled
            ) {
                haptic(AurisHaptics.CLICK)
                onClick()
            }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(17.dp)
                )
            }
            Text(
                text = text,
                style = AURIScutTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1
            )
        }
    }
}

// ── Bouncy Toggle Switch ──────────────────────────────────────────────────────
@Composable
fun AurisBouncySwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val reducedMotion = AURIScutTheme.reducedMotion
    val haptic = rememberAurisHaptics()

    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.accent else colors.surfaceHighest,
        animationSpec = tween(if (reducedMotion) 0 else 240),
        label = "switchTrack"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) colors.accentLight.copy(alpha = 0.7f) else colors.border,
        animationSpec = tween(if (reducedMotion) 0 else 240),
        label = "switchBorder"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = if (reducedMotion) tween(0) else spring(
            dampingRatio = 0.52f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "thumbOffset"
    )
    val thumbScale by animateFloatAsState(
        targetValue = if (checked) 1.06f else 0.94f,
        animationSpec = if (reducedMotion) tween(0) else spring(
            dampingRatio = 0.45f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "thumbScale"
    )

    Box(
        modifier = modifier
            .width(52.dp)
            .height(30.dp)
            .clip(CircleShape)
            .background(
                if (checked) Brush.horizontalGradient(listOf(colors.accent, colors.teal))
                else Brush.horizontalGradient(listOf(trackColor, trackColor))
            )
            .border(1.dp, borderColor, CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptic(AurisHaptics.TICK)
                onCheckedChange(!checked)
            }
            .padding(2.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(24.dp)
                .scale(thumbScale)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

// ── Sliding Segmented Control ─────────────────────────────────────────────────
@Composable
fun <T> SlidingSegmentedControl(
    items: List<T>,
    selectedItem: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val reducedMotion = AURIScutTheme.reducedMotion
    val haptic = rememberAurisHaptics()
    val density = LocalDensity.current

    val selectedIndex = items.indexOf(selectedItem).coerceAtLeast(0)
    val itemBounds = remember(items.size) { mutableStateMapOf<Int, Pair<Float, Float>>() }

    val targetX = itemBounds[selectedIndex]?.first ?: 0f
    val targetW = itemBounds[selectedIndex]?.second ?: 0f

    val animX by animateFloatAsState(
        targetValue = targetX,
        animationSpec = if (reducedMotion) tween(0) else spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "segX"
    )
    val animW by animateFloatAsState(
        targetValue = targetW,
        animationSpec = if (reducedMotion) tween(0) else spring(
            dampingRatio = 0.75f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "segW"
    )

    val containerShape = RoundedCornerShape(16.dp)
    val pillShape = RoundedCornerShape(12.dp)

    val innerModifier = if (scrollable) {
        Modifier.horizontalScroll(rememberScrollState())
    } else {
        Modifier.fillMaxWidth()
    }

    Box(
        modifier = modifier
            .clip(containerShape)
            .background(if (colors.isLight) colors.surfaceHighest else colors.surface)
            .border(1.dp, colors.borderSubtle, containerShape)
            .padding(4.dp)
    ) {
        Box(modifier = innerModifier) {
            // Sliding glowing indicator pill
            if (animW > 0f) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(animX.roundToInt(), 0) }
                        .width(with(density) { animW.toDp() })
                        .height(36.dp)
                        .clip(pillShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    colors.accent.copy(alpha = if (colors.isLight) 0.92f else 0.85f),
                                    colors.teal.copy(alpha = if (colors.isLight) 0.82f else 0.75f)
                                )
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.25f), pillShape)
                )
            }

            Row(
                modifier = if (scrollable) Modifier else Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { idx, item ->
                    val isSelected = idx == selectedIndex
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) Color.White else colors.textSecondary,
                        animationSpec = tween(if (reducedMotion) 0 else 200),
                        label = "segTxt$idx"
                    )
                    Box(
                        modifier = Modifier
                            .then(if (scrollable) Modifier else Modifier.weight(1f))
                            .height(36.dp)
                            .onGloballyPositioned { coords ->
                                itemBounds[idx] = coords.positionInParent().x to coords.size.width.toFloat()
                            }
                            .clip(pillShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (!isSelected) {
                                    haptic(AurisHaptics.TICK)
                                    onSelect(item)
                                }
                            }
                            .padding(horizontal = if (scrollable) 14.dp else 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = labelOf(item),
                            style = typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 12.sp
                            ),
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

// ── Mini Waveform Visual (Project Cards) ──────────────────────────────────────
@Composable
fun MiniWaveformBars(
    peaks: List<Float>,
    seedKey: String,
    modifier: Modifier = Modifier,
    barCount: Int = 26
) {
    val colors = AURIScutTheme.colors
    val bars = remember(peaks, seedKey, barCount) {
        if (peaks.size >= 8) {
            List(barCount) { idx ->
                val srcIdx = ((idx.toFloat() / barCount) * peaks.size).toInt().coerceIn(0, peaks.lastIndex)
                peaks[srcIdx].coerceIn(0.16f, 1f)
            }
        } else {
            val hash = abs(seedKey.hashCode())
            List(barCount) { idx ->
                val wave = abs(sin((idx + (hash % 11)) * 0.52) * cos((idx + (hash % 7)) * 0.24))
                (0.20f + 0.72f * wave.toFloat()).coerceIn(0.18f, 0.96f)
            }
        }
    }

    Canvas(modifier = modifier) {
        val count = bars.size
        if (count == 0) return@Canvas
        val gap = 2.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1.5f)
        val gradient = Brush.horizontalGradient(listOf(colors.accent, colors.teal))

        bars.forEachIndexed { idx, amp ->
            val h = (size.height * amp).coerceAtLeast(3f)
            val x = idx * (barWidth + gap)
            val y = (size.height - h) / 2f
            drawRoundRect(
                brush = gradient,
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                alpha = 0.78f
            )
        }
    }
}

// ── Slide-Up Glass Sheet with Apply / Cancel ──────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AurisApplyCancelSheet(
    title: String,
    subtitle: String? = null,
    applyLabel: String = "Apply",
    cancelLabel: String = "Cancel",
    applyEnabled: Boolean = true,
    onDismiss: () -> Unit,
    onApply: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = if (colors.isLight) colors.surface else colors.surfaceElevated,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(colors.border)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column {
                Text(title, style = typography.headlineSmall, color = colors.textPrimary)
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(subtitle, style = typography.bodySmall, color = colors.textSecondary)
                }
            }

            content()

            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AurisGlassButton(
                    text = cancelLabel,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    height = 48.dp
                )
                AurisGradientButton(
                    text = applyLabel,
                    onClick = onApply,
                    enabled = applyEnabled,
                    modifier = Modifier.weight(1f),
                    height = 48.dp
                )
            }
        }
    }
}
