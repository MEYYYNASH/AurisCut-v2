package com.auriscut.app.ui.screens.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.auriscut.app.BuildConfig
import com.auriscut.app.R
import com.auriscut.app.data.model.AspectRatio
import com.auriscut.app.data.model.Project
import com.auriscut.app.data.model.Resolution
import com.auriscut.app.ui.components.*
import com.auriscut.app.ui.theme.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun HomeScreen(
    onNewProject: (String) -> Unit,
    onOpenProject: (String) -> Unit,
    onNavigateToProjects: () -> Unit,
    onNavigateToTemplates: () -> Unit,
    onNavigateToMediaLibrary: () -> Unit,
    onNavigateToAIStudio: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToUpdates: () -> Unit,
    viewModel: HomeViewModel = viewModel()
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val spacing = AURIScutTheme.spacing
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val haptic = rememberAurisHaptics()

    var showNewProjectSheet by remember { mutableStateOf(false) }
    var newProjectName by remember { mutableStateOf("") }
    var selectedRatio by remember { mutableStateOf(AspectRatio.VERTICAL_9_16) }
    var selectedResolution by remember { mutableStateOf(Resolution.HD_1080) }
    var renameTarget by remember { mutableStateOf<Project?>(null) }
    var renameText by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.refreshProjects()
    }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: ""
            val isImage = mime.startsWith("image/")
            viewModel.createProjectFromMedia(uri, isImage = isImage, onCreated = onNewProject)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientGlowBackground()

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 116.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ── Header: Logo + AI Studio Pill ─────────────────────────────────
            item {
                HomeHeader(
                    onAIStudio = onNavigateToAIStudio,
                    colors = colors,
                    typography = typography,
                    spacing = spacing
                )
            }

            // ── Update Available Banner (when detected) ───────────────────────
            if (uiState.hasUpdateAvailable && uiState.latestReleaseTag != null) {
                item {
                    PopInItem(key = "update_banner", index = 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.lg)
                                .clip(RoundedCornerShape(18.dp))
                                .background(colors.accentContainer.copy(alpha = 0.85f))
                                .border(1.dp, colors.accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                                .clickable(onClick = onNavigateToUpdates)
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent.copy(alpha = 0.22f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.SystemUpdate, null, tint = colors.accentLight, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Release ${uiState.latestReleaseTag} ready",
                                    style = typography.labelLarge,
                                    color = colors.textPrimary
                                )
                                Text("Tap to review notes & update", style = typography.caption, color = colors.textSecondary)
                            }
                            Icon(Icons.Outlined.ChevronRight, null, tint = colors.accentLight, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // ── 4 Quick Tools ─────────────────────────────────────────────────
            item {
                QuickActionTilesRow(
                    onAIStudio = onNavigateToAIStudio,
                    onPhotoImport = {
                        haptic(AurisHaptics.CLICK)
                        mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onVideoImport = {
                        haptic(AurisHaptics.CLICK)
                        mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    },
                    onTemplates = onNavigateToTemplates,
                    colors = colors,
                    typography = typography,
                    spacing = spacing
                )
            }

            // ── Hero NEW PROJECT Card (Flowing Gradient + Shimmer + Studio v1.0)
            item {
                NewProjectHeroCard(
                    projectCount = uiState.totalActiveCount,
                    isImporting = uiState.isImporting,
                    onClick = {
                        haptic(AurisHaptics.CLICK)
                        showNewProjectSheet = true
                    },
                    colors = colors,
                    typography = typography,
                    spacing = spacing
                )
            }

            // ── Recent Header ─────────────────────────────────────────────────
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.lg)
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Recent",
                            style = typography.headlineSmall,
                            color = colors.textPrimary
                        )
                        if (uiState.totalActiveCount > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.accentContainer)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "${uiState.totalActiveCount}",
                                    style = typography.mono.copy(fontSize = 11.sp),
                                    color = colors.accentLight
                                )
                            }
                        }
                    }
                    TextButton(
                        onClick = onNavigateToProjects,
                        modifier = Modifier.testTag("home_manage_all_button")
                    ) {
                        Text("See all", style = typography.labelLarge, color = colors.accentLight)
                        Spacer(Modifier.width(2.dp))
                        Icon(Icons.Outlined.ChevronRight, null, tint = colors.accentLight, modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (uiState.error != null) {
                item {
                    Text(
                        text = uiState.error ?: "",
                        style = typography.bodySmall,
                        color = colors.error,
                        modifier = Modifier.padding(horizontal = spacing.lg)
                    )
                }
            }

            // ── Recent List or Empty State ────────────────────────────────────
            if (uiState.recentProjects.isEmpty()) {
                item {
                    PopInItem(key = "home_empty", index = 1) {
                        EmptyProjectsState(
                            onNewProject = { showNewProjectSheet = true },
                            onImportVideo = {
                                mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            },
                            colors = colors,
                            typography = typography,
                            spacing = spacing
                        )
                    }
                }
            } else {
                itemsIndexed(uiState.recentProjects, key = { _, p -> p.id }) { idx, project ->
                    PopInItem(key = project.id, index = idx) {
                        HomeProjectCard(
                            project = project,
                            onClick = { onOpenProject(project.id) },
                            onRename = {
                                renameTarget = project
                                renameText = project.name
                            },
                            onDuplicate = { viewModel.duplicateProject(project.id) },
                            onArchive = { viewModel.archiveProject(project.id) },
                            onTrash = { viewModel.moveToTrash(project.id) },
                            colors = colors,
                            typography = typography,
                            spacing = spacing
                        )
                    }
                }
            }
        }
    }

    // ── New Project Slide-Up Sheet (Apply / Cancel) ───────────────────────────
    if (showNewProjectSheet) {
        AurisApplyCancelSheet(
            title = "New Project",
            subtitle = "Choose canvas format and resolution",
            applyLabel = "Apply",
            cancelLabel = "Cancel",
            onDismiss = { showNewProjectSheet = false },
            onApply = {
                val name = newProjectName.ifBlank { "Untitled Project" }
                viewModel.createProject(name, selectedRatio, selectedResolution) { projectId ->
                    showNewProjectSheet = false
                    newProjectName = ""
                    onNewProject(projectId)
                }
            }
        ) {
            OutlinedTextField(
                value = newProjectName,
                onValueChange = { newProjectName = it },
                label = { Text("Project Name") },
                placeholder = { Text("Midnight Cut", color = colors.textTertiary) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.border,
                    focusedContainerColor = if (colors.isLight) colors.background else colors.surface,
                    unfocusedContainerColor = if (colors.isLight) colors.background else colors.surface,
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary,
                    cursorColor = colors.accent
                ),
                modifier = Modifier.fillMaxWidth().testTag("new_project_name_input")
            )

            Text("Aspect Ratio", style = typography.labelLarge, color = colors.textSecondary)
            SlidingSegmentedControl(
                items = AspectRatio.entries,
                selectedItem = selectedRatio,
                labelOf = { it.label },
                onSelect = { selectedRatio = it },
                scrollable = true
            )

            Text("Resolution", style = typography.labelLarge, color = colors.textSecondary)
            SlidingSegmentedControl(
                items = listOf(Resolution.SD_480, Resolution.HD_720, Resolution.HD_1080, Resolution.QHD_2K, Resolution.UHD_4K),
                selectedItem = selectedResolution,
                labelOf = { it.label },
                onSelect = { selectedResolution = it }
            )
        }
    }

    // ── Rename Slide-Up Sheet (Apply / Cancel) ────────────────────────────────
    if (renameTarget != null) {
        AurisApplyCancelSheet(
            title = "Rename Project",
            applyLabel = "Apply",
            cancelLabel = "Cancel",
            onDismiss = { renameTarget = null },
            onApply = {
                renameTarget?.let { viewModel.renameProject(it.id, renameText) }
                renameTarget = null
            }
        ) {
            OutlinedTextField(
                value = renameText,
                onValueChange = { renameText = it },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.border,
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary,
                    cursorColor = colors.accent
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun HomeHeader(
    onAIStudio: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .shadow(8.dp, RoundedCornerShape(12.dp), ambientColor = colors.accent.copy(alpha = 0.5f))
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.linearGradient(listOf(colors.accent, colors.teal))
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.auriscut_logo),
                    contentDescription = "AURIScut logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().padding(2.dp).clip(RoundedCornerShape(10.dp))
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "AURIS",
                    style = typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
                    color = colors.textPrimary
                )
                Text(
                    text = "cut",
                    style = typography.headlineMedium.copy(fontWeight = FontWeight.Light, letterSpacing = (-0.3).sp),
                    color = colors.accentLight
                )
            }
        }

        // AI Studio Glass Pill
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            colors.accent.copy(alpha = if (colors.isLight) 0.14f else 0.22f),
                            colors.teal.copy(alpha = if (colors.isLight) 0.14f else 0.18f)
                        )
                    )
                )
                .border(1.dp, colors.accent.copy(alpha = 0.42f), RoundedCornerShape(999.dp))
                .clickable(onClick = onAIStudio)
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .testTag("home_ai_studio_pill"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Outlined.AutoAwesome, "AI Studio", tint = colors.teal, modifier = Modifier.size(15.dp))
            Text(
                text = "AI Studio",
                style = typography.labelLarge,
                color = colors.textPrimary
            )
        }
    }
}

@Composable
private fun QuickActionTilesRow(
    onAIStudio: () -> Unit,
    onPhotoImport: () -> Unit,
    onVideoImport: () -> Unit,
    onTemplates: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        QuickTile("AI Tools", Icons.Outlined.AutoFixHigh, colors.accent, onAIStudio, Modifier.weight(1f).testTag("quick_ai_tools"))
        QuickTile("Photo Edit", Icons.Outlined.PhotoLibrary, colors.teal, onPhotoImport, Modifier.weight(1f).testTag("quick_photo_edit"))
        QuickTile("Import Clip", Icons.Outlined.VideoCall, colors.accentLight, onVideoImport, Modifier.weight(1f).testTag("quick_import_clip"))
        QuickTile("Templates", Icons.Outlined.DashboardCustomize, colors.teal, onTemplates, Modifier.weight(1f).testTag("quick_templates"))
    }
}

@Composable
private fun QuickTile(
    label: String,
    icon: ImageVector,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val reducedMotion = AURIScutTheme.reducedMotion
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessHigh),
        label = "qtScale"
    )
    val shape = RoundedCornerShape(20.dp)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .background(if (colors.isLight) colors.surface else colors.surface.copy(alpha = 0.78f))
            .border(1.dp, colors.borderSubtle, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = iconTint.copy(alpha = 0.2f)),
                onClick = onClick
            )
            .padding(vertical = 13.dp, horizontal = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconTint.copy(alpha = 0.14f))
                .border(1.dp, iconTint.copy(alpha = 0.28f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, label, tint = iconTint, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = label,
            style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun NewProjectHeroCard(
    projectCount: Int,
    isImporting: Boolean,
    onClick: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    val reducedMotion = AURIScutTheme.reducedMotion
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "heroScale"
    )

    val phase = if (reducedMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "heroFlow")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
            label = "heroPhase"
        )
        value
    }

    val shape = RoundedCornerShape(28.dp)
    val flowingBrush = Brush.linearGradient(
        colors = listOf(
            colors.accentDark,
            colors.accent,
            colors.teal
        ),
        start = Offset(x = 120f * cos(phase), y = 80f * sin(phase)),
        end = Offset(x = 900f + 140f * sin(phase), y = 460f + 120f * cos(phase))
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg)
            .scale(scale)
            .shadow(
                elevation = 20.dp,
                shape = shape,
                ambientColor = colors.accent.copy(alpha = 0.45f),
                spotColor = colors.teal.copy(alpha = 0.4f)
            )
            .clip(shape)
            .background(flowingBrush)
            .shimmerOverlay(enabled = !reducedMotion, peakAlpha = 0.20f, durationMs = 3200)
            .border(1.dp, Color.White.copy(alpha = 0.28f), shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = Color.White.copy(alpha = 0.22f)),
                enabled = !isImporting,
                onClick = onClick
            )
            .padding(22.dp)
            .testTag("home_new_project_hero")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.18f))
                        .border(1.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 11.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Studio v${BuildConfig.VERSION_NAME}",
                        style = typography.mono.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = Color.White
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "New Project",
                    style = typography.displayMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isImporting) "Importing media…"
                    else if (projectCount == 1) "1 active cut · Multi-track timeline"
                    else "$projectCount active cuts · Multi-track timeline",
                    style = typography.bodySmall,
                    color = Color.White.copy(alpha = 0.86f)
                )
            }

            Spacer(Modifier.width(12.dp))

            Box(
                modifier = Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.20f))
                    .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(24.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "New Project",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeProjectCard(
    project: Project,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onArchive: () -> Unit,
    onTrash: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    var showMenu by remember { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }
    val audioPeaks = remember(project.id, project.tracks) {
        project.tracks.flatMap { it.clips }.firstOrNull { it.waveform.isNotEmpty() }?.waveform ?: emptyList()
    }

    AurisGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg)
            .testTag("home_project_card_${project.id}"),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(13.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Shimmering Thumbnail
            Box(
                modifier = Modifier
                    .size(78.dp, 64.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                colors.accentContainer,
                                colors.tealContainer
                            )
                        )
                    )
                    .shimmerOverlay(peakAlpha = 0.18f, durationMs = 2800)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp)),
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
                    Icon(Icons.Outlined.Movie, null, tint = colors.accentLight, modifier = Modifier.size(24.dp))
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = formatDurationShort(project.duration),
                        style = typography.mono.copy(fontSize = 9.sp),
                        color = Color.White
                    )
                }
            }

            Spacer(Modifier.width(13.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = project.name,
                    style = typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${project.aspectRatio.label} · ${project.resolution.label} · ${project.frameRate.fps}fps · ${dateFormat.format(Date(project.modifiedAt))}",
                    style = typography.mono.copy(fontSize = 10.sp),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                MiniWaveformBars(
                    peaks = audioPeaks,
                    seedKey = project.id,
                    barCount = 22,
                    modifier = Modifier
                        .fillMaxWidth(0.85f)
                        .height(14.dp)
                        .padding(top = 2.dp)
                )
            }

            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Filled.MoreHoriz, "Project options", tint = colors.textSecondary)
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    modifier = Modifier.background(colors.surfaceElevated)
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename", color = colors.textPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = colors.textSecondary) },
                        onClick = { showMenu = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text("Duplicate", color = colors.textPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, tint = colors.textSecondary) },
                        onClick = { showMenu = false; onDuplicate() }
                    )
                    DropdownMenuItem(
                        text = { Text("Archive", color = colors.textPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.Archive, null, tint = colors.textSecondary) },
                        onClick = { showMenu = false; onArchive() }
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Trash", color = colors.error) },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = colors.error) },
                        onClick = { showMenu = false; onTrash() }
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyProjectsState(
    onNewProject: () -> Unit,
    onImportVideo: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    AurisGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg),
        cornerRadius = 26.dp,
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(colors.accent.copy(alpha = 0.22f), colors.teal.copy(alpha = 0.22f))
                        )
                    )
                    .border(1.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.VideoLibrary, null, tint = colors.accentLight, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text("Your studio is quiet", style = typography.titleLarge, color = colors.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                "Import a clip from your gallery or start a blank timeline",
                style = typography.bodySmall,
                color = colors.textSecondary
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AurisGlassButton(
                    text = "Import Video",
                    leadingIcon = Icons.Outlined.VideoCall,
                    onClick = onImportVideo,
                    modifier = Modifier.weight(1f).testTag("empty_import_video_button"),
                    height = 46.dp
                )
                AurisGradientButton(
                    text = "New Project",
                    leadingIcon = Icons.Filled.Add,
                    onClick = onNewProject,
                    modifier = Modifier.weight(1f).testTag("empty_new_project_button"),
                    height = 46.dp
                )
            }
        }
    }
}

fun formatDurationShort(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60
    val secs = totalSec % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
