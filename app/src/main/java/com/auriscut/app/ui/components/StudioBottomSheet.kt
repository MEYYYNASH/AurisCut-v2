package com.auriscut.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auriscut.app.ui.theme.AURIScutTheme
import com.auriscut.app.ui.theme.StudioTokens

val SheetEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1.0f)

enum class StudioSheetType {
    /** Live changes. Header: Reset | Title | Done */
    TOOL,
    /** Commits on Apply. Header: Cancel | Title | Apply */
    FORM,
    /** Single-tap list, closes immediately on pick. Header: Close | Title */
    PICKER,
    /** One sentence, primary/danger verb button, Cancel. Replaces every alert. */
    CONFIRM
}

enum class StudioSheetHeight(val fraction: Float) {
    COMPACT(0.36f),
    HALF(0.50f),
    FULL(0.92f)
}

/**
 * Single reusable Bottom Sheet system for AURIScut 2.0.
 *
 * - Slides up over the timeline and tool bar ONLY (preview never jumps or shrinks).
 * - 280ms cubic-bezier(.2,.8,.2,1), top corners 22.dp, neutral surface, soft elevation shadow.
 * - Supports COMPACT / HALF / FULL (92%) snap points via grab handle drag, swipe down, Back, or Escape.
 * - Closed sheets are completely inert (removed from composition when [visible] is false).
 * - Peek mode: when [isPeeking] is true (dragging an Effects/Transform slider), sheet dims to 0.16 alpha
 *   so the 9:16 preview shines straight through while adjusting live.
 */
@Composable
fun StudioBottomSheetHost(
    visible: Boolean,
    title: String,
    type: StudioSheetType,
    initialHeight: StudioSheetHeight = StudioSheetHeight.HALF,
    leftLabel: String? = null,
    rightLabel: String? = null,
    rightEnabled: Boolean = true,
    isPeeking: Boolean = false,
    onLeftAction: () -> Unit = {},
    onRightAction: () -> Unit = {},
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val reducedMotion = AURIScutTheme.reducedMotion
    val animMs = if (reducedMotion) 0 else 280
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    val effectiveSurface = if (colors.isLight) colors.surface else StudioTokens.Surface
    val effectiveLine = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val effectiveLine2 = if (colors.isLight) colors.border else StudioTokens.Line2
    val effectiveText = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val effectiveMuted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted
    val effectiveAccent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val effectiveInk = if (colors.isLight) Color.White else StudioTokens.Ink

    val resolvedLeftLabel = leftLabel ?: when (type) {
        StudioSheetType.TOOL -> "Reset"
        StudioSheetType.FORM -> "Cancel"
        StudioSheetType.PICKER -> "Close"
        StudioSheetType.CONFIRM -> null
    }
    val resolvedRightLabel = rightLabel ?: when (type) {
        StudioSheetType.TOOL -> "Done"
        StudioSheetType.FORM -> "Apply"
        StudioSheetType.PICKER -> null
        StudioSheetType.CONFIRM -> null
    }

    var currentSnap by remember(visible, title, initialHeight) { mutableStateOf(initialHeight) }
    var dragOffsetPx by remember(visible, title) { mutableFloatStateOf(0f) }

    val sheetAlpha by animateFloatAsState(
        targetValue = if (isPeeking) 0.16f else 1f,
        animationSpec = tween(if (reducedMotion) 0 else 180),
        label = "sheetPeekAlpha"
    )

    if (visible) {
        BackHandler(enabled = true) { onDismiss() }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { ev ->
                if (visible && ev.type == KeyEventType.KeyDown && ev.key == Key.Escape) {
                    onDismiss()
                    true
                } else false
            }
    ) {
        val totalHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val density = LocalDensity.current

        // Subtle scrim only for FULL or CONFIRM sheets (keep preview unobstructed for TOOL/HALF sheets!)
        val showScrim = visible && (currentSnap == StudioSheetHeight.FULL || type == StudioSheetType.CONFIRM)
        AnimatedVisibility(
            visible = showScrim,
            enter = fadeIn(tween(if (reducedMotion) 0 else 200)),
            exit = fadeOut(tween(if (reducedMotion) 0 else 180))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (isPeeking) 0.0f else 0.44f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        // Slide-up sheet anchored to the bottom over timeline + tool bar
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(durationMillis = animMs, easing = SheetEasing)
            ) + fadeIn(tween(if (reducedMotion) 0 else 140)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(durationMillis = animMs, easing = SheetEasing)
            ) + fadeOut(tween(if (reducedMotion) 0 else 120)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val targetFraction = currentSnap.fraction
            val targetHeightDp = with(density) { (totalHeightPx * targetFraction).toDp() }
            val animatedHeightDp by animateDpAsState(
                targetValue = targetHeightDp,
                animationSpec = tween(durationMillis = if (reducedMotion) 0 else 240, easing = SheetEasing),
                label = "sheetSnapHeight"
            )
            val dragDp = with(density) { dragOffsetPx.coerceAtLeast(0f).toDp() }
            val sheetShape = RoundedCornerShape(
                topStart = StudioTokens.SheetRadius,
                topEnd = StudioTokens.SheetRadius
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (type == StudioSheetType.CONFIRM) {
                            Modifier.heightIn(min = 180.dp, max = with(density) { (totalHeightPx * 0.50f).toDp() })
                        } else {
                            Modifier.height(animatedHeightDp)
                        }
                    )
                    .offset(y = dragDp)
                    .alpha(sheetAlpha)
                    .shadow(
                        elevation = if (isPeeking) 0.dp else 16.dp,
                        shape = sheetShape,
                        clip = false
                    )
                    .clip(sheetShape)
                    .background(effectiveSurface)
                    .border(
                        width = 1.dp,
                        color = effectiveLine,
                        shape = sheetShape
                    )
                    .navigationBarsPadding()
                    .testTag("studio_bottom_sheet")
            ) {
                // Grab handle with drag-to-snap & swipe-down-to-close
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .pointerInput(currentSnap, type) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    when {
                                        dragOffsetPx > 110f -> {
                                            if (currentSnap == StudioSheetHeight.FULL && type != StudioSheetType.CONFIRM) {
                                                currentSnap = StudioSheetHeight.HALF
                                            } else {
                                                onDismiss()
                                            }
                                        }
                                        dragOffsetPx < -80f && type != StudioSheetType.CONFIRM -> {
                                            currentSnap = when (currentSnap) {
                                                StudioSheetHeight.COMPACT -> StudioSheetHeight.HALF
                                                StudioSheetHeight.HALF -> StudioSheetHeight.FULL
                                                StudioSheetHeight.FULL -> StudioSheetHeight.FULL
                                            }
                                        }
                                    }
                                    dragOffsetPx = 0f
                                },
                                onDragCancel = { dragOffsetPx = 0f },
                                onVerticalDrag = { _, dragAmount ->
                                    dragOffsetPx = (dragOffsetPx + dragAmount).coerceIn(-160f, 360f)
                                }
                            )
                        }
                        .testTag("studio_sheet_grab_handle"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(effectiveLine2)
                    )
                }

                // Header (Left action | Centered title | Right action) — 44dp min touch targets
                if (type != StudioSheetType.CONFIRM) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                            .padding(horizontal = 12.dp, vertical = 2.dp)
                    ) {
                        if (resolvedLeftLabel != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .defaultMinSize(minWidth = StudioTokens.MinTouchTarget, minHeight = StudioTokens.MinTouchTarget)
                                    .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                                    .clickable { onLeftAction() }
                                    .padding(horizontal = 10.dp)
                                    .testTag("studio_sheet_left_action"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = resolvedLeftLabel,
                                    style = typography.labelLarge,
                                    color = effectiveMuted
                                )
                            }
                        }

                        Text(
                            text = title,
                            style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = effectiveText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 84.dp)
                                .testTag("studio_sheet_title")
                        )

                        if (resolvedRightLabel != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .defaultMinSize(minWidth = 64.dp, minHeight = 36.dp)
                                    .clip(RoundedCornerShape(StudioTokens.PillRadius))
                                    .background(if (rightEnabled) effectiveAccent else effectiveLine)
                                    .clickable(enabled = rightEnabled) { onRightAction() }
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .testTag("studio_sheet_right_action"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = resolvedRightLabel,
                                    style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (rightEnabled) effectiveInk else effectiveMuted
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = effectiveLine, thickness = 1.dp)
                }

                // Scrolling body (16.dp padding, 10.dp vertical gap)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (type != StudioSheetType.CONFIRM) Modifier.weight(1f) else Modifier)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// CONTROL LIBRARY (Calm neutral surfaces, single soft blue accent, 44dp targets)
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * Slider row with label, live tabular readout, and drag-state callback for Peek Mode.
 */
@Composable
fun StudioSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    onValueChange: (Float) -> Unit,
    onDragStateChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val line2 = if (colors.isLight) colors.border else StudioTokens.Line2
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted

    Column(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = StudioTokens.MinTouchTarget),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = textCol
            )
            Text(
                text = valueLabel,
                style = typography.mono,
                color = muted
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = {
                onDragStateChange(true)
                onValueChange(it)
            },
            onValueChangeFinished = { onDragStateChange(false) },
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = line2
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Accessible switch row (Role.Switch, 200ms motion, 44dp minimum touch target).
 */
@Composable
fun StudioSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val reducedMotion = AURIScutTheme.reducedMotion
    val haptic = rememberAurisHaptics()
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted
    val ink = if (colors.isLight) Color.White else StudioTokens.Ink

    val trackColor by animateColorAsState(
        targetValue = if (checked) accent else raised,
        animationSpec = tween(if (reducedMotion) 0 else 200),
        label = "studioSwitchTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 2.dp,
        animationSpec = tween(if (reducedMotion) 0 else 200),
        label = "studioSwitchThumb"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
            .clip(RoundedCornerShape(StudioTokens.CardRadius))
            .background(raised)
            .border(1.dp, line, RoundedCornerShape(StudioTokens.CardRadius))
            .semantics(mergeDescendants = true) {
                role = Role.Switch
                stateDescription = if (checked) "On" else "Off"
            }
            .clickable {
                haptic(AurisHaptics.TICK)
                onCheckedChange(!checked)
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = textCol
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = typography.caption,
                    color = muted
                )
            }
        }
        Box(
            modifier = Modifier
                .size(width = 46.dp, height = 26.dp)
                .clip(CircleShape)
                .background(trackColor)
                .border(1.dp, if (checked) accent else line, CircleShape)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = thumbOffset)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (checked) ink else textCol)
            )
        }
    }
}

/**
 * Radio chip group that wraps cleanly (`FlowRow`, `selectableGroup`, `Role.RadioButton`, 44dp min height).
 * Selected = accent-soft background + accent text.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> StudioChipGroup(
    items: List<T>,
    selectedItem: T?,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    trailingChip: (@Composable () -> Unit)? = null
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val accentSoft = if (colors.isLight) colors.accentContainer else StudioTokens.AccentSoft
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text

    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { item ->
            val isSelected = item == selectedItem
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
                    .clip(RoundedCornerShape(StudioTokens.ChipRadius))
                    .background(if (isSelected) accentSoft else raised)
                    .border(
                        width = 1.dp,
                        color = if (isSelected) accent else line,
                        shape = RoundedCornerShape(StudioTokens.ChipRadius)
                    )
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = {
                            haptic(AurisHaptics.TICK)
                            onSelect(item)
                        }
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = labelOf(item),
                    style = typography.labelLarge.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = if (isSelected) accent else textCol,
                    maxLines = 1
                )
            }
        }
        trailingChip?.invoke()
    }
}

/**
 * Clean neutral text field (`14.dp` radius, raised surface, accent focus border).
 */
@Composable
fun StudioTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    label: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 5,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (label != null) {
            Text(label, style = typography.labelMedium, color = muted)
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder, style = typography.bodySmall, color = muted) },
            textStyle = typography.bodyMedium.copy(color = textCol),
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            shape = RoundedCornerShape(StudioTokens.CardRadius),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = raised,
                unfocusedContainerColor = raised,
                focusedBorderColor = accent,
                unfocusedBorderColor = line,
                cursorColor = accent,
                focusedTextColor = textCol,
                unfocusedTextColor = textCol
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

enum class StudioButtonVariant { PRIMARY, SECONDARY, DANGER }

/**
 * 44.dp minimum height action button.
 * - PRIMARY: solid accent + ink text
 * - SECONDARY: raised surface + neutral text
 * - DANGER: red text ONLY on neutral/raised surface
 */
@Composable
fun StudioActionButton(
    text: String,
    onClick: () -> Unit,
    variant: StudioButtonVariant = StudioButtonVariant.SECONDARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val ink = if (colors.isLight) Color.White else StudioTokens.Ink
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text

    val bgColor = when {
        !enabled -> line
        variant == StudioButtonVariant.PRIMARY -> accent
        else -> raised
    }
    val fgColor = when {
        !enabled -> StudioTokens.Muted
        variant == StudioButtonVariant.PRIMARY -> ink
        variant == StudioButtonVariant.DANGER -> StudioTokens.DangerText
        else -> textCol
    }
    val borderColor = when {
        variant == StudioButtonVariant.PRIMARY -> Color.Transparent
        else -> line
    }

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
            .clip(RoundedCornerShape(StudioTokens.CardRadius))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(StudioTokens.CardRadius))
            .clickable(enabled = enabled) {
                haptic(AurisHaptics.CLICK)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Single-tap option row for Picker sheets (`44.dp` min height).
 */
@Composable
fun StudioPickerOptionRow(
    title: String,
    subtitle: String? = null,
    selected: Boolean,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent
    val accentSoft = if (colors.isLight) colors.accentContainer else StudioTokens.AccentSoft
    val raised = if (colors.isLight) colors.surfaceElevated else StudioTokens.Raised
    val line = if (colors.isLight) colors.borderSubtle else StudioTokens.Line
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val muted = if (colors.isLight) colors.textSecondary else StudioTokens.Muted

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(StudioTokens.CardRadius))
            .background(if (selected) accentSoft else raised)
            .border(1.dp, if (selected) accent else line, RoundedCornerShape(StudioTokens.CardRadius))
            .semantics {
                this.selected = selected
                role = Role.RadioButton
            }
            .clickable {
                haptic(AurisHaptics.TICK)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) accent else muted,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (selected) accent else textCol
            )
            if (subtitle != null) {
                Text(text = subtitle, style = typography.caption, color = muted)
            }
        }
        if (selected) {
            Icon(
                Icons.Outlined.Check,
                contentDescription = "Selected",
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Calm muted hint line.
 */
@Composable
fun StudioHintLine(
    text: String,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    Text(
        text = text,
        style = typography.caption,
        color = if (colors.isLight) colors.textSecondary else StudioTokens.Muted,
        modifier = modifier.fillMaxWidth()
    )
}

/**
 * 200ms toast pill with optional inline action (e.g. "Clip removed · Undo").
 */
@Composable
fun StudioToast(
    visible: Boolean,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val reducedMotion = AURIScutTheme.reducedMotion
    val animMs = if (reducedMotion) 0 else 200
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val raised = if (colors.isLight) colors.surface else StudioTokens.Raised
    val line2 = if (colors.isLight) colors.border else StudioTokens.Line2
    val textCol = if (colors.isLight) colors.textPrimary else StudioTokens.Text
    val accent = if (colors.isLight) colors.accent else StudioTokens.Accent

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(animMs)) + slideInVertically(tween(animMs)) { it / 2 },
        exit = fadeOut(tween(animMs)) + slideOutVertically(tween(animMs)) { it / 2 },
        modifier = modifier
    ) {
        Surface(
            color = raised,
            shape = RoundedCornerShape(StudioTokens.PillRadius),
            border = BorderStroke(1.dp, line2),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = StudioTokens.MinTouchTarget)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = message,
                    style = typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = textCol,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (actionLabel != null && onAction != null) {
                    Text(
                        text = actionLabel,
                        style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onAction)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("studio_toast_action")
                    )
                }
            }
        }
    }
}
