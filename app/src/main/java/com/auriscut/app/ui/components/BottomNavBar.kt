package com.auriscut.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ── Design tokens ─────────────────────────────────────────────────────────────
private val BarBg          = Color(0xB80C0C18) // rgba(12,12,24,.72)
private val ActiveTabBg    = Color(0x1EFFFFFF) // rgba(255,255,255,.12)
private val TabBorderColor = Color(0x24FFFFFF) // rgba(255,255,255,.14)
private val InactiveIcon   = Color(0xFFA3A1C2)
private val TealAccent     = Color(0xFF38E1C6)
private val VioletStart    = Color(0xFF6F5BFF)
private val VioletEnd      = Color(0xFF9A7BFF)
private val CreateStart    = Color(0xFF6F5BFF)
private val CreateEnd      = Color(0xFF38E1C6)

private val PillEasing = CubicBezierEasing(0.3f, 0.9f, 0.3f, 1f)

// ── Tab definition ─────────────────────────────────────────────────────────────
data class NavTab(
    val route: String,
    val label: String,
    val outlinedIcon: ImageVector,
    val filledIcon: ImageVector
)

val AurisNavTabs = listOf(
    NavTab("home",     "Home",     Icons.Outlined.Home,      Icons.Filled.Home),
    NavTab("projects", "Projects", Icons.Outlined.GridView,  Icons.Filled.GridView),
    NavTab("updates",  "Updates",  Icons.Outlined.Autorenew, Icons.Filled.Autorenew),
    NavTab("settings", "Profile",  Icons.Outlined.Person,    Icons.Filled.Person)
)

// ── Main component ─────────────────────────────────────────────────────────────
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
    var showCreateSheet by remember { mutableStateOf(false) }

    val barAlpha by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "barAlpha"
    )
    val barTranslateY by animateFloatAsState(
        targetValue = if (isVisible) 0f else 160f,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "barTranslateY"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .graphicsLayer {
                alpha = barAlpha
                translationY = barTranslateY
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(BarBg)
                .border(1.dp, TabBorderColor, RoundedCornerShape(999.dp))
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Home
            val homeTab = AurisNavTabs[0]
            val homeActive = currentRoute == homeTab.route
            val homeWeight by animateFloatAsState(
                targetValue = if (homeActive) 2.5f else 1f,
                animationSpec = tween(260, easing = PillEasing),
                label = "homeW"
            )
            PillTabItem(homeTab, homeActive, false, Modifier.weight(homeWeight)) {
                onNavigate(homeTab.route)
            }

            Spacer(Modifier.width(4.dp))

            // Projects
            val projectsTab = AurisNavTabs[1]
            val projectsActive = currentRoute == projectsTab.route
            val projectsWeight by animateFloatAsState(
                targetValue = if (projectsActive) 2.5f else 1f,
                animationSpec = tween(260, easing = PillEasing),
                label = "projW"
            )
            PillTabItem(projectsTab, projectsActive, false, Modifier.weight(projectsWeight)) {
                onNavigate(projectsTab.route)
            }

            Spacer(Modifier.width(4.dp))

            // Create button (not a tab – opens bottom sheet)
            CreateCircleButton(onClick = { showCreateSheet = true })

            Spacer(Modifier.width(4.dp))

            // Updates
            val updatesTab = AurisNavTabs[2]
            val updatesActive = currentRoute == updatesTab.route
            val updatesWeight by animateFloatAsState(
                targetValue = if (updatesActive) 2.5f else 1f,
                animationSpec = tween(260, easing = PillEasing),
                label = "updW"
            )
            PillTabItem(updatesTab, updatesActive, hasUpdateBadge, Modifier.weight(updatesWeight)) {
                onNavigate(updatesTab.route)
            }

            Spacer(Modifier.width(4.dp))

            // Profile
            val profileTab = AurisNavTabs[3]
            val profileActive = currentRoute == profileTab.route
            val profileWeight by animateFloatAsState(
                targetValue = if (profileActive) 2.5f else 1f,
                animationSpec = tween(260, easing = PillEasing),
                label = "profW"
            )
            PillTabItem(profileTab, profileActive, false, Modifier.weight(profileWeight)) {
                onNavigate(profileTab.route)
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

// ── Expanding pill tab ─────────────────────────────────────────────────────────
@Composable
private fun PillTabItem(
    tab: NavTab,
    isActive: Boolean,
    hasBadge: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "iconScale"
    )
    val labelAlpha by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = tween(durationMillis = if (isActive) 200 else 100),
        label = "labelAlpha"
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(999.dp))
            .then(
                if (isActive) Modifier
                    .background(ActiveTabBg)
                    .border(1.dp, TabBorderColor, RoundedCornerShape(999.dp))
                else Modifier
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = if (isActive) 14.dp else 0.dp)
        ) {
            Icon(
                imageVector = if (isActive) tab.filledIcon else tab.outlinedIcon,
                contentDescription = tab.label,
                tint = if (isActive) Color.White else InactiveIcon,
                modifier = Modifier.size(24.dp).scale(scale)
            )
            if (labelAlpha > 0.01f) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = tab.label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = labelAlpha),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Update badge dot
        if (hasBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = if (isActive) 18.dp else 8.dp)
                    .size(9.dp)
                    .clip(CircleShape)
                    .border(2.dp, BarBg, CircleShape)
                    .background(TealAccent, CircleShape)
            )
        }
    }
}

// ── Create gradient circle ─────────────────────────────────────────────────────
@Composable
private fun CreateCircleButton(onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessHigh),
        label = "createScale"
    )
    Box(
        modifier = Modifier
            .size(44.dp)
            .scale(scale)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(CreateStart, CreateEnd),
                    start = Offset(0f, 0f),
                    end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
                )
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Filled.Add,
            contentDescription = "Create new project",
            tint = Color.White,
            modifier = Modifier.size(22.dp)
        )
    }
}

// ── Create bottom sheet ────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateBottomSheet(
    onDismiss: () -> Unit,
    onNewProject: () -> Unit,
    onImportVideo: () -> Unit,
    onRecord: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF13131A),
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0x40FFFFFF))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Create",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFEEEEF4),
                modifier = Modifier.padding(bottom = 4.dp)
            )
            CreateSheetOption(Icons.Outlined.Movie,       "New project",  "Start a blank timeline",        onNewProject)
            CreateSheetOption(Icons.Outlined.CloudUpload, "Import video", "Pick from your media library",  onImportVideo)
            CreateSheetOption(Icons.Outlined.Mic,         "Record",       "Capture directly with camera",  onRecord)
        }
    }
}

@Composable
private fun CreateSheetOption(
    icon: ImageVector,
    label: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0x0FFFFFFF))
            .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color(0xFF8B7CFF), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column {
            Text(label,    fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Color(0xFFEEEEF4))
            Text(subtitle, fontSize = 12.sp, color = Color(0xFF9A98B8))
        }
    }
}
