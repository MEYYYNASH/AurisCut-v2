package com.auriscut.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.scale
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

private val PillEasing = CubicBezierEasing(0.28f, 0.92f, 0.32f, 1f)

data class NavTab(
    val route: String,
    val label: String,
    val outlinedIcon: ImageVector,
    val filledIcon: ImageVector
)

val AurisNavTabs = listOf(
    NavTab("home",      "Home",      Icons.Outlined.Home,              Icons.Filled.Home),
    NavTab("projects",  "Projects",  Icons.Outlined.GridView,          Icons.Filled.GridView),
    NavTab("templates", "Templates", Icons.Outlined.DashboardCustomize, Icons.Filled.DashboardCustomize),
    NavTab("settings",  "Settings",  Icons.Outlined.Settings,          Icons.Filled.Settings)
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
    isVisible: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val reducedMotion = AURIScutTheme.reducedMotion
    val haptic = rememberAurisHaptics()
    var showCreateSheet by remember { mutableStateOf(false) }

    val barAlpha by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = tween(if (reducedMotion) 0 else 260, easing = FastOutSlowInEasing),
        label = "barAlpha"
    )
    val barTranslateY by animateFloatAsState(
        targetValue = if (isVisible) 0f else 160f,
        animationSpec = tween(if (reducedMotion) 0 else 260, easing = FastOutSlowInEasing),
        label = "barTranslateY"
    )

    val capsuleShape = RoundedCornerShape(30.dp)
    val glassBg = if (colors.isLight) {
        colors.surface.copy(alpha = 0.90f)
    } else {
        colors.surface.copy(alpha = 0.84f)
    }
    val borderBrush = Brush.verticalGradient(
        listOf(
            if (colors.isLight) colors.accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.22f),
            colors.borderSubtle
        )
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .graphicsLayer {
                alpha = barAlpha
                translationY = barTranslateY
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .shadow(
                    elevation = if (colors.isLight) 16.dp else 22.dp,
                    shape = capsuleShape,
                    ambientColor = colors.accent.copy(alpha = 0.35f),
                    spotColor = colors.accent.copy(alpha = 0.45f)
                )
                .clip(capsuleShape)
                .background(glassBg)
                .border(1.dp, borderBrush, capsuleShape)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val weightSpec = tween<Float>(
                durationMillis = if (reducedMotion) 0 else 280,
                easing = PillEasing
            )

            // Home
            val homeTab = AurisNavTabs[0]
            val homeActive = currentRoute == homeTab.route
            val homeWeight by animateFloatAsState(if (homeActive) 2.35f else 1f, weightSpec, label = "homeW")
            PillTabItem(homeTab, homeActive, false, Modifier.weight(homeWeight).testTag("nav_home")) {
                haptic(AurisHaptics.TICK)
                onNavigate(homeTab.route)
            }

            Spacer(Modifier.width(4.dp))

            // Projects
            val projectsTab = AurisNavTabs[1]
            val projectsActive = currentRoute == projectsTab.route
            val projectsWeight by animateFloatAsState(if (projectsActive) 2.35f else 1f, weightSpec, label = "projW")
            PillTabItem(projectsTab, projectsActive, false, Modifier.weight(projectsWeight).testTag("nav_projects")) {
                haptic(AurisHaptics.TICK)
                onNavigate(projectsTab.route)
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

            // Templates
            val templatesTab = AurisNavTabs[2]
            val templatesActive = currentRoute == templatesTab.route
            val templatesWeight by animateFloatAsState(if (templatesActive) 2.35f else 1f, weightSpec, label = "tplW")
            PillTabItem(templatesTab, templatesActive, false, Modifier.weight(templatesWeight).testTag("nav_templates")) {
                haptic(AurisHaptics.TICK)
                onNavigate(templatesTab.route)
            }

            Spacer(Modifier.width(4.dp))

            // Settings (shows subtle dot when a newer release is available)
            val settingsTab = AurisNavTabs[3]
            val settingsActive = currentRoute == settingsTab.route
            val settingsWeight by animateFloatAsState(if (settingsActive) 2.35f else 1f, weightSpec, label = "setW")
            PillTabItem(settingsTab, settingsActive, hasUpdateBadge, Modifier.weight(settingsWeight).testTag("nav_settings")) {
                haptic(AurisHaptics.TICK)
                onNavigate(settingsTab.route)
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
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.90f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "iconScale"
    )
    val labelAlpha by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else if (isActive) 220 else 90),
        label = "labelAlpha"
    )
    val activeBg by animateColorAsState(
        targetValue = if (isActive) {
            if (colors.isLight) colors.accentContainer else colors.accent.copy(alpha = 0.22f)
        } else Color.Transparent,
        animationSpec = tween(if (reducedMotion) 0 else 260),
        label = "pillBg"
    )
    val activeBorder by animateColorAsState(
        targetValue = if (isActive) colors.accent.copy(alpha = 0.45f) else Color.Transparent,
        animationSpec = tween(if (reducedMotion) 0 else 260),
        label = "pillBorder"
    )
    val contentTint by animateColorAsState(
        targetValue = if (isActive) {
            if (colors.isLight) colors.accentDark else Color.White
        } else colors.textSecondary,
        animationSpec = tween(if (reducedMotion) 0 else 220),
        label = "pillTint"
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(24.dp))
            .background(activeBg)
            .border(1.dp, activeBorder, RoundedCornerShape(24.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = if (isActive) 10.dp else 0.dp)
        ) {
            Icon(
                imageVector = if (isActive) tab.filledIcon else tab.outlinedIcon,
                contentDescription = tab.label,
                tint = contentTint,
                modifier = Modifier.size(21.dp).scale(scale)
            )
            if (labelAlpha > 0.02f) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = tab.label,
                    style = AURIScutTheme.typography.labelLarge.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = contentTint.copy(alpha = labelAlpha),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        if (hasBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 7.dp, end = if (isActive) 12.dp else 8.dp)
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
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessHigh),
        label = "createScale"
    )

    Box(
        modifier = modifier
            .size(48.dp)
            .scale(scale)
            .shadow(
                elevation = 14.dp,
                shape = CircleShape,
                ambientColor = colors.accent.copy(alpha = 0.65f),
                spotColor = colors.teal.copy(alpha = 0.65f)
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
