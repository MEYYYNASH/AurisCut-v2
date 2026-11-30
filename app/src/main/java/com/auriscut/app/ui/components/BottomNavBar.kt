package com.auriscut.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auriscut.app.ui.theme.AURIScutTheme

private val PillEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

data class NavTab(
    val route: String,
    val label: String,
    val outlinedIcon: ImageVector,
    val filledIcon: ImageVector
)

val AurisNavTabs = listOf(
    NavTab("home",      "Home",      Icons.Outlined.Home,               Icons.Filled.Home),
    NavTab("projects",  "Projects",  Icons.Outlined.GridView,           Icons.Filled.GridView),
    NavTab("templates", "Templates", Icons.Outlined.DashboardCustomize, Icons.Filled.DashboardCustomize),
    NavTab("settings",  "Settings",  Icons.Outlined.Settings,           Icons.Filled.Settings)
)

@OptIn(ExperimentalMaterial3Api::class)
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
    val haptic = rememberAurisHaptics()
    var showCreateSheet by remember { mutableStateOf(false) }

    val capsuleShape = remember { RoundedCornerShape(30.dp) }
    val glassBg = if (colors.isLight) {
        colors.surface.copy(alpha = 0.94f)
    } else {
        colors.surface.copy(alpha = 0.90f)
    }
    val borderBrush = remember(colors.isLight, colors.accent, colors.borderSubtle) {
        Brush.verticalGradient(
            listOf(
                if (colors.isLight) colors.accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.20f),
                colors.borderSubtle
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .shadow(
                    elevation = if (colors.isLight) 10.dp else 14.dp,
                    shape = capsuleShape,
                    clip = false
                )
                .clip(capsuleShape)
                .background(glassBg)
                .border(1.dp, borderBrush, capsuleShape)
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left group: Home, Projects
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                val homeTab = AurisNavTabs[0]
                PillTabItem(
                    tab = homeTab,
                    isActive = currentRoute == homeTab.route,
                    hasBadge = false,
                    modifier = Modifier.testTag("nav_home")
                ) {
                    haptic(AurisHaptics.TICK)
                    onNavigate(homeTab.route)
                }

                val projectsTab = AurisNavTabs[1]
                PillTabItem(
                    tab = projectsTab,
                    isActive = currentRoute == projectsTab.route,
                    hasBadge = false,
                    modifier = Modifier.testTag("nav_projects")
                ) {
                    haptic(AurisHaptics.TICK)
                    onNavigate(projectsTab.route)
                }
            }

            Spacer(Modifier.width(6.dp))

            // Center + Gradient Button
            CreateCircleButton(
                onClick = {
                    haptic(AurisHaptics.CLICK)
                    showCreateSheet = true
                },
                modifier = Modifier.testTag("nav_create_button")
            )

            Spacer(Modifier.width(6.dp))

            // Right group: Templates, Settings
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                val templatesTab = AurisNavTabs[2]
                PillTabItem(
                    tab = templatesTab,
                    isActive = currentRoute == templatesTab.route,
                    hasBadge = false,
                    modifier = Modifier.testTag("nav_templates")
                ) {
                    haptic(AurisHaptics.TICK)
                    onNavigate(templatesTab.route)
                }

                val settingsTab = AurisNavTabs[3]
                PillTabItem(
                    tab = settingsTab,
                    isActive = currentRoute == settingsTab.route,
                    hasBadge = hasUpdateBadge,
                    modifier = Modifier.testTag("nav_settings")
                ) {
                    haptic(AurisHaptics.TICK)
                    onNavigate(settingsTab.route)
                }
            }
        }
    }

    if (showCreateSheet) {
        CreateBottomSheet(
            onDismiss = { showCreateSheet = false },
            onNewProject = { showCreateSheet = false; onNewProject() },
            onImportVideo = { showCreateSheet = false; onImportVideo() },
            onRecord = { showCreateSheet = false; onRecord() }
        )
    }
}

@Composable
private fun PillTabItem(
    tab: NavTab,
    isActive: Boolean,
    hasBadge: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val reducedMotion = AURIScutTheme.reducedMotion
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.91f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessHigh),
        label = "iconScale"
    )
    val colorSpec = remember(reducedMotion) {
        tween<Color>(durationMillis = if (reducedMotion) 0 else 200, easing = PillEasing)
    }
    val activeBg by animateColorAsState(
        targetValue = if (isActive) {
            if (colors.isLight) colors.accentContainer else colors.accent.copy(alpha = 0.22f)
        } else Color.Transparent,
        animationSpec = colorSpec,
        label = "pillBg"
    )
    val activeBorder by animateColorAsState(
        targetValue = if (isActive) colors.accent.copy(alpha = 0.48f) else Color.Transparent,
        animationSpec = colorSpec,
        label = "pillBorder"
    )
    val contentTint by animateColorAsState(
        targetValue = if (isActive) {
            if (colors.isLight) colors.accentDark else Color.White
        } else colors.textSecondary,
        animationSpec = colorSpec,
        label = "pillTint"
    )

    val pillShape = remember { RoundedCornerShape(24.dp) }

    Box(
        modifier = modifier
            .height(48.dp)
            .defaultMinSize(minWidth = 48.dp)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(pillShape)
            .background(activeBg)
            .border(1.dp, activeBorder, pillShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = if (isActive) 12.dp else 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (isActive) tab.filledIcon else tab.outlinedIcon,
                contentDescription = tab.label,
                tint = contentTint,
                modifier = Modifier.size(21.dp)
            )
            AnimatedVisibility(
                visible = isActive,
                enter = fadeIn(tween(if (reducedMotion) 0 else 180, easing = PillEasing)) +
                    expandHorizontally(
                        animationSpec = if (reducedMotion) tween(0) else spring(
                            dampingRatio = 0.86f,
                            stiffness = Spring.StiffnessMedium
                        ),
                        expandFrom = Alignment.Start
                    ),
                exit = fadeOut(tween(if (reducedMotion) 0 else 110)) +
                    shrinkHorizontally(
                        animationSpec = if (reducedMotion) tween(0) else spring(
                            dampingRatio = 0.90f,
                            stiffness = Spring.StiffnessMedium
                        ),
                        shrinkTowards = Alignment.Start
                    )
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = tab.label,
                        style = AURIScutTheme.typography.labelLarge.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = contentTint,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        if (hasBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = if (isActive) 4.dp else 6.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, colors.surface, CircleShape)
                    .background(colors.teal, CircleShape)
            )
        }
    }
}

@Composable
private fun CreateCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val reducedMotion = AURIScutTheme.reducedMotion
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.89f else 1f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessHigh),
        label = "createScale"
    )

    Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .shadow(
                elevation = 10.dp,
                shape = CircleShape,
                clip = false
            )
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(colors.accent, colors.teal),
                    start = Offset(0f, 0f),
                    end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = Color.White.copy(alpha = 0.3f)),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = "Create new project",
            tint = Color.White,
            modifier = Modifier.size(24.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateBottomSheet(
    onDismiss: () -> Unit,
    onNewProject: () -> Unit,
    onImportVideo: () -> Unit,
    onRecord: () -> Unit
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
                    .padding(vertical = 12.dp)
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
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Create",
                style = typography.headlineSmall,
                color = colors.textPrimary,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            CreateSheetOption(
                icon = Icons.Outlined.Movie,
                label = "New Project",
                subtitle = "Start a clean multi-track timeline",
                accent = colors.accent,
                onClick = onNewProject
            )
            CreateSheetOption(
                icon = Icons.Outlined.CloudUpload,
                label = "Import Video",
                subtitle = "Pick a clip from your media library",
                accent = colors.teal,
                onClick = onImportVideo
            )
            CreateSheetOption(
                icon = Icons.Outlined.Videocam,
                label = "Quick Capture",
                subtitle = "Create a camera capture timeline",
                accent = colors.accentLight,
                onClick = onRecord
            )
            Spacer(Modifier.height(4.dp))
            AurisGlassButton(
                text = "Cancel",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                height = 46.dp
            )
        }
    }
}

@Composable
private fun CreateSheetOption(
    icon: ImageVector,
    label: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (colors.isLight) colors.background else colors.glassFill)
            .border(1.dp, colors.borderSubtle, shape)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(accent.copy(alpha = 0.16f))
                .border(1.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = typography.titleMedium, color = colors.textPrimary)
            Text(subtitle, style = typography.caption, color = colors.textSecondary)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = colors.textTertiary, modifier = Modifier.size(18.dp))
    }
}
