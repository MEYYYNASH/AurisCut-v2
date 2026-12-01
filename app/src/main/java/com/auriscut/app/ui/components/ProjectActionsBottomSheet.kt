package com.auriscut.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.auriscut.app.data.model.Project
import com.auriscut.app.ui.theme.AURIScutTheme
import com.auriscut.app.ui.theme.StudioTokens
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Clean, modern Project Actions Bottom Sheet replacing legacy Material DropdownMenus.
 * Opens when tapping the `...` button OR long-pressing (holding) any project card on Home / Projects screens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectActionsBottomSheet(
    project: Project,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onArchiveToggle: () -> Unit,
    onTrashToggle: () -> Unit,
    onDeleteForever: (() -> Unit)? = null
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val haptic = rememberAurisHaptics()
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.getDefault()) }
    val clipCount = remember(project.id, project.tracks) {
        project.tracks.sumOf { it.clips.size }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = if (colors.isLight) colors.surface else colors.surfaceElevated,
        contentColor = colors.textPrimary,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(colors.border)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // ── Sleek Project Summary Header Card ──────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (colors.isLight) colors.background else colors.surface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                    .clickable(enabled = !project.isTrashed) {
                        haptic(AurisHaptics.CLICK)
                        onDismiss()
                        onOpen()
                    }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 68.dp, height = 56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(colors.accentContainer, colors.tealContainer)
                            )
                        )
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val thumb = project.thumbnailPath
                    if (thumb != null && File(thumb).exists()) {
                        AsyncImage(
                            model = File(thumb),
                            contentDescription = project.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            Icons.Outlined.Movie,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(3.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color.Black.copy(alpha = 0.70f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        val totalSec = (project.duration / 1000L).coerceAtLeast(0L)
                        Text(
                            text = String.format(Locale.US, "%02d:%02d", totalSec / 60, totalSec % 60),
                            style = typography.mono.copy(fontSize = 8.sp),
                            color = Color.White
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = project.name,
                        style = typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${project.aspectRatio.label} · ${project.resolution.label} · ${project.frameRate.fps}fps · $clipCount ${if (clipCount == 1) "clip" else "clips"}",
                        style = typography.mono.copy(fontSize = 10.sp),
                        color = colors.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Modified ${dateFormat.format(Date(project.modifiedAt))}",
                        style = typography.caption.copy(fontSize = 11.sp),
                        color = colors.textSecondary,
                        maxLines = 1
                    )
                }

                if (!project.isTrashed) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.accentContainer)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Open",
                            style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.accent
                        )
                    }
                }
            }

            // ── Action Rows ───────────────────────────────────────────────────
            if (project.isTrashed) {
                ProjectActionRowCard(
                    title = "Restore Project",
                    subtitle = "Move back to active drafts",
                    icon = Icons.Outlined.RestoreFromTrash,
                    tint = colors.teal,
                    tag = "project_sheet_restore"
                ) {
                    haptic(AurisHaptics.CLICK)
                    onDismiss()
                    onTrashToggle()
                }

                if (onDeleteForever != null) {
                    ProjectActionRowCard(
                        title = "Delete Permanently",
                        subtitle = "Remove project and its timeline data forever",
                        icon = Icons.Outlined.DeleteForever,
                        tint = colors.error,
                        isDanger = true,
                        tag = "project_sheet_delete_forever"
                    ) {
                        haptic(AurisHaptics.CLICK)
                        onDismiss()
                        onDeleteForever()
                    }
                }
            } else {
                // Quick 2-tile top action row: Rename & Duplicate
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProjectQuickTileCard(
                        title = "Rename",
                        subtitle = "Edit title",
                        icon = Icons.Outlined.Edit,
                        tint = colors.accent,
                        modifier = Modifier.weight(1f),
                        tag = "project_sheet_rename"
                    ) {
                        haptic(AurisHaptics.TICK)
                        onDismiss()
                        onRename()
                    }

                    ProjectQuickTileCard(
                        title = "Duplicate",
                        subtitle = "Clone timeline",
                        icon = Icons.Outlined.ContentCopy,
                        tint = colors.teal,
                        modifier = Modifier.weight(1f),
                        tag = "project_sheet_duplicate"
                    ) {
                        haptic(AurisHaptics.CLICK)
                        onDismiss()
                        onDuplicate()
                    }
                }

                ProjectActionRowCard(
                    title = if (project.isArchived) "Unarchive Project" else "Archive Project",
                    subtitle = if (project.isArchived) {
                        "Restore project to your main recent drafts"
                    } else {
                        "Keep safe in Archived tab without cluttering Recent"
                    },
                    icon = if (project.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                    tint = colors.accentLight,
                    tag = "project_sheet_archive"
                ) {
                    haptic(AurisHaptics.TICK)
                    onDismiss()
                    onArchiveToggle()
                }

                ProjectActionRowCard(
                    title = "Move to Trash",
                    subtitle = "Can be restored anytime from the Trash tab",
                    icon = Icons.Outlined.DeleteOutline,
                    tint = colors.error,
                    isDanger = true,
                    tag = "project_sheet_trash"
                ) {
                    haptic(AurisHaptics.CLICK)
                    onDismiss()
                    onTrashToggle()
                }
            }

            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ProjectQuickTileCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    tag: String,
    onClick: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 62.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (colors.isLight) colors.background else colors.surface)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(tint.copy(alpha = 0.14f))
                .border(1.dp, tint.copy(alpha = 0.28f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1
            )
            Text(
                text = subtitle,
                style = typography.caption,
                color = colors.textSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ProjectActionRowCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    isDanger: Boolean = false,
    tag: String,
    onClick: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (isDanger) colors.error.copy(alpha = 0.08f)
                else if (colors.isLight) colors.background
                else colors.surface
            )
            .border(
                1.dp,
                if (isDanger) colors.error.copy(alpha = 0.30f) else colors.borderSubtle,
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(tint.copy(alpha = 0.14f))
                .border(1.dp, tint.copy(alpha = 0.26f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (isDanger) colors.error else colors.textPrimary
            )
            Text(
                text = subtitle,
                style = typography.caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = if (isDanger) colors.error.copy(alpha = 0.7f) else colors.textTertiary,
            modifier = Modifier.size(18.dp)
        )
    }
}
