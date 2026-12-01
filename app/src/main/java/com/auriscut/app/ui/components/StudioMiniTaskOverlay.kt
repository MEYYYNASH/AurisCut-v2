package com.auriscut.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MovieFilter
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auriscut.app.ui.theme.AURIScutTheme
import com.auriscut.app.ui.theme.StudioTokens
import kotlin.math.roundToInt

data class StudioBackgroundTask(
    val id: String = "studio_task",
    val title: String,
    val stepMessage: String,
    val progress: Float = 0f,
    val modelLabel: String? = null,
    val autoSwitchMessage: String? = null,
    val isRunning: Boolean = true,
    val isError: Boolean = false,
    val isExportTask: Boolean = false
)

/**
 * Floating Mini Task View for active AI Generation (AI Captions អក្សររត់តាមវីដេអូ, AI Enhance,
 * AI Denoise, AI Motion Tracking) and Video Rendering tasks.
 * Can be toggled between a compact mini pill and a detailed mini task card.
 */
@Composable
fun StudioMiniTaskOverlay(
    task: StudioBackgroundTask?,
    onCancelTask: () -> Unit,
    onDismissTask: () -> Unit,
    onSwitchModelNow: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()
    var isExpanded by remember(task?.id) { mutableStateOf(true) }

    AnimatedVisibility(
        visible = task != null,
        enter = fadeIn(tween(180)) + expandVertically(tween(200)),
        exit = fadeOut(tween(180)) + shrinkVertically(tween(180)),
        modifier = modifier
    ) {
        val current = task ?: return@AnimatedVisibility
        val pct = (current.progress.coerceIn(0f, 1f) * 100f).roundToInt()
        val animatedProgress by animateFloatAsState(
            targetValue = current.progress.coerceIn(0f, 1f),
            animationSpec = tween(220),
            label = "miniTaskProgress"
        )

        val infinite = rememberInfiniteTransition(label = "miniTaskPulse")
        val pulseAlpha by infinite.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(750, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseAlpha"
        )

        val borderColor = when {
            current.isError -> StudioTokens.DangerText
            !current.isRunning -> colors.success
            else -> colors.accent.copy(alpha = 0.78f)
        }

        if (!isExpanded) {
            // ── Compact Mini Task Pill ────────────────────────────────────────
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.surfaceElevated.copy(alpha = 0.96f))
                    .border(1.5.dp, borderColor, RoundedCornerShape(999.dp))
                    .clickable {
                        haptic(AurisHaptics.TICK)
                        isExpanded = true
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
                    .testTag("mini_task_overlay_compact"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (current.isRunning) {
                    CircularProgressIndicator(
                        progress = { animatedProgress.coerceAtLeast(0.08f) },
                        color = colors.accent,
                        trackColor = colors.borderSubtle,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(15.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (current.isError) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = if (current.isError) StudioTokens.DangerText else colors.success,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Text(
                    text = "${current.title} · $pct%",
                    style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    maxLines = 1
                )
                if (!current.modelLabel.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.accentContainer)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = current.modelLabel,
                            style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = colors.accent
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = "Expand mini task view",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else {
            // ── Expanded Mini Task Monitor Card ───────────────────────────────
            Column(
                modifier = Modifier
                    .widthIn(max = 350.dp)
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceElevated.copy(alpha = 0.96f))
                    .border(1.5.dp, borderColor, RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("mini_task_overlay_expanded"),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        current.isError -> StudioTokens.DangerText.copy(alpha = 0.16f)
                                        !current.isRunning -> colors.success.copy(alpha = 0.16f)
                                        else -> colors.accentContainer
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when {
                                    current.isError -> Icons.Outlined.ErrorOutline
                                    !current.isRunning -> Icons.Outlined.CheckCircle
                                    current.isExportTask -> Icons.Outlined.MovieFilter
                                    else -> Icons.Outlined.AutoAwesome
                                },
                                contentDescription = null,
                                tint = when {
                                    current.isError -> StudioTokens.DangerText
                                    !current.isRunning -> colors.success
                                    else -> colors.accent.copy(alpha = pulseAlpha)
                                },
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = current.title,
                                    style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!current.modelLabel.isNullOrBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(colors.accentContainer)
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = current.modelLabel,
                                            style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                            color = colors.accent
                                        )
                                    }
                                }
                            }
                            Text(
                                text = current.stepMessage,
                                style = typography.caption.copy(fontSize = 11.sp),
                                color = if (current.isError) StudioTokens.DangerText else colors.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "$pct%",
                            style = typography.mono.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                            color = if (current.isError) StudioTokens.DangerText else colors.accent
                        )
                        IconButton(
                            onClick = {
                                haptic(AurisHaptics.TICK)
                                isExpanded = false
                            },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowUp,
                                contentDescription = "Minimize task view",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                haptic(AurisHaptics.CLICK)
                                if (current.isRunning) onCancelTask() else onDismissTask()
                            },
                            modifier = Modifier
                                .size(24.dp)
                                .testTag("mini_task_cancel_or_dismiss_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = if (current.isRunning) "Cancel task" else "Close task view",
                                tint = if (current.isRunning) StudioTokens.DangerText else colors.textSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                LinearProgressIndicator(
                    progress = { animatedProgress.coerceIn(0f, 1f) },
                    color = when {
                        current.isError -> StudioTokens.DangerText
                        !current.isRunning -> colors.success
                        else -> colors.accent
                    },
                    trackColor = colors.borderSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                )

                if (!current.autoSwitchMessage.isNullOrBlank() || (current.isRunning && onSwitchModelNow != null)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = current.autoSwitchMessage ?: "Auto-Switch active if token limit reached",
                            style = typography.caption.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                            color = colors.accentLight,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (onSwitchModelNow != null && current.isRunning && !current.isExportTask) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(6.dp))
                                    .clickable {
                                        haptic(AurisHaptics.CLICK)
                                        onSwitchModelNow()
                                    }
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                                    .testTag("mini_task_switch_model_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Autorenew,
                                    contentDescription = "Switch AI model",
                                    tint = colors.accent,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = "Switch Model",
                                    style = typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                    color = colors.accent
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
