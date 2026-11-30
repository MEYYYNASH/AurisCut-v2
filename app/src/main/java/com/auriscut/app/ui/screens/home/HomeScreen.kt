package com.auriscut.app.ui.screens.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.auriscut.app.data.model.AspectRatio
import com.auriscut.app.data.model.Project
import com.auriscut.app.data.model.Resolution
import com.auriscut.app.ui.theme.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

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

    var showNewProjectDialog by remember { mutableStateOf(false) }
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp)
        ) {
            // Top bar
            item {
                HomeHeader(
                    onSettings = onNavigateToSettings,
                    onAIStudio = onNavigateToAIStudio,
                    colors = colors,
                    typography = typography,
                    spacing = spacing
                )
            }

            // Update available banner
            if (uiState.hasUpdateAvailable && uiState.latestReleaseTag != null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.lg, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.accentContainer)
                            .border(1.dp, colors.accent.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                            .clickable(onClick = onNavigateToUpdates)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.SystemUpdate, null, tint = colors.accentLight, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Update ${uiState.latestReleaseTag} available",
                                style = typography.labelLarge,
                                color = colors.textPrimary
                            )
                            Text("Tap to download & install", style = typography.caption, color = colors.accentLight)
                        }
                        Icon(Icons.Outlined.ChevronRight, null, tint = colors.accentLight, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // 4 Quick Tool Tiles (matching reference clean dark dashboard)
            item {
                QuickActionTilesRow(
                    onAIStudio = onNavigateToAIStudio,
                    onPhotoImport = {
                        mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onVideoImport = {
                        mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    },
                    onTemplates = onNavigateToTemplates,
                    colors = colors,
                    typography = typography,
                    spacing = spacing
                )
            }

            // Hero NEW PROJECT Card
            item {
                NewProjectHeroCard(
                    projectCount = uiState.totalActiveCount,
                    isImporting = uiState.isImporting,
                    onClick = { showNewProjectDialog = true },
                    colors = colors,
                    typography = typography,
                    spacing = spacing
                )
            }

            // Search bar
            item {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = { viewModel.setSearchQuery(it) },
                    placeholder = { Text("Search projects…", style = typography.bodySmall, color = colors.textTertiary) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, tint = colors.textTertiary, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Outlined.Close, null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.borderSubtle,
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.lg, vertical = spacing.sm)
                )
            }

            // Projects section header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.lg, vertical = spacing.sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "PROJECTS",
                        style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    TextButton(onClick = onNavigateToProjects) {
                        Text("Manage all", style = typography.labelMedium, color = colors.accentLight)
                    }
                }
            }

            if (uiState.error != null) {
                item {
                    Text(
                        text = uiState.error ?: "",
                        style = typography.bodySmall,
                        color = colors.error,
                        modifier = Modifier.padding(horizontal = spacing.lg, vertical = 4.dp)
                    )
                }
            }

            if (uiState.recentProjects.isEmpty()) {
                item {
                    EmptyProjectsState(
                        onNewProject = { showNewProjectDialog = true },
                        onImportVideo = {
                            mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                        },
                        colors = colors,
                        typography = typography,
                        spacing = spacing
                    )
                }
            } else {
                items(uiState.recentProjects, key = { it.id }) { project ->
                    ProjectCard(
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

        // Bottom Navigation
        HomeBottomNav(
            modifier = Modifier.align(Alignment.BottomCenter),
            onHome = {},
            onProjects = onNavigateToProjects,
            onTemplates = onNavigateToTemplates,
            onMediaLibrary = onNavigateToMediaLibrary,
            colors = colors
        )
    }

    // New Project Dialog with Aspect Ratio & Resolution Setup
    if (showNewProjectDialog) {
        AlertDialog(
            onDismissRequest = { showNewProjectDialog = false },
            containerColor = colors.surfaceElevated,
            title = {
                Text("Project Setup", style = typography.titleLarge, color = colors.textPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = newProjectName,
                        onValueChange = { newProjectName = it },
                        label = { Text("Project Name", color = colors.textSecondary) },
                        placeholder = { Text("My Video Edit", color = colors.textTertiary) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.border,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary,
                            cursorColor = colors.accent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Aspect Ratio", style = typography.labelMedium, color = colors.textSecondary)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AspectRatio.entries.forEach { ratio ->
                            val selected = ratio == selectedRatio
                            FilterChip(
                                selected = selected,
                                onClick = { selectedRatio = ratio },
                                label = { Text(ratio.label, style = typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.accentContainer,
                                    selectedLabelColor = colors.accentLight,
                                    labelColor = colors.textSecondary
                                )
                            )
                        }
                    }

                    Text("Resolution", style = typography.labelMedium, color = colors.textSecondary)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(Resolution.HD_720, Resolution.HD_1080, Resolution.QHD_2K, Resolution.UHD_4K).forEach { res ->
                            val selected = res == selectedResolution
                            FilterChip(
                                selected = selected,
                                onClick = { selectedResolution = res },
                                label = { Text(res.label, style = typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.accentContainer,
                                    selectedLabelColor = colors.accentLight,
                                    labelColor = colors.textSecondary
                                )
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = newProjectName.ifBlank { "Untitled Project" }
                        viewModel.createProject(name, selectedRatio, selectedResolution) { projectId ->
                            showNewProjectDialog = false
                            newProjectName = ""
                            onNewProject(projectId)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent)
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewProjectDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }

    // Rename Dialog
    if (renameTarget != null) {
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = colors.surfaceElevated,
            title = { Text("Rename Project", style = typography.titleMedium, color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    renameTarget?.let { viewModel.renameProject(it.id, renameText) }
                    renameTarget = null
                }) {
                    Text("Save", color = colors.accentLight)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun HomeHeader(
    onSettings: () -> Unit,
    onAIStudio: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    spacing: AURISSpacing
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "AURIS",
                style = typography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = colors.textPrimary
            )
            Text(
                text = "cut",
                style = typography.headlineLarge.copy(fontWeight = FontWeight.Light),
                color = colors.accentLight
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.border, RoundedCornerShape(20.dp))
                    .clickable(onClick = onAIStudio)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.AutoAwesome, null, tint = colors.accentLight, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("AI Studio", style = typography.labelMedium, color = colors.textPrimary)
                }
            }
            IconButton(
                onClick = onSettings,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceElevated)
            ) {
                Icon(Icons.Outlined.Settings, "Settings", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            }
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
            .padding(horizontal = spacing.lg, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        QuickTile("AI Tools", Icons.Outlined.AutoFixHigh, onAIStudio, colors, typography, Modifier.weight(1f))
        QuickTile("Photo Edit", Icons.Outlined.PhotoLibrary, onPhotoImport, colors, typography, Modifier.weight(1f))
        QuickTile("Import Clip", Icons.Outlined.VideoCall, onVideoImport, colors, typography, Modifier.weight(1f))
        QuickTile("Templates", Icons.Outlined.DashboardCustomize, onTemplates, colors, typography, Modifier.weight(1f))
    }
}

@Composable
private fun QuickTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp)
    ) {
        Icon(icon, label, tint = colors.textPrimary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, style = typography.labelSmall, color = colors.textSecondary, maxLines = 1)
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
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = spacing.sm)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFFD5E1DF)) // Clean high-contrast light editorial hero card from reference
            .clickable(enabled = !isImporting, onClick = onClick)
            .padding(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "NEW PROJECT",
                    style = typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = Color(0xFF101216)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isImporting) "Importing media…" else "$projectCount active projects",
                    style = typography.bodySmall,
                    color = Color(0xFF454E52)
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.accent)
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Studio v1.0",
                        style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, Color(0xFF5A656A), CircleShape)
                    .background(Color(0xFF101216)),
                contentAlignment = Alignment.Center
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(24.dp)
                    )
                } else {
                    Icon(Icons.Filled.Add, "New Project", tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
        }
    }
}

@Composable
private fun ProjectCard(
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
    val dateFormat = remember { SimpleDateFormat("dd MMM yy", Locale.getDefault()) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = 5.dp)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(68.dp, 56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceHighest),
                contentAlignment = Alignment.Center
            ) {
                val thumb = project.thumbnailPath
                if (thumb != null && File(thumb).exists()) {
                    AsyncImage(
                        model = File(thumb),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Outlined.Movie, null, tint = colors.textTertiary, modifier = Modifier.size(26.dp))
                }
            }

            Spacer(Modifier.width(spacing.md))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.name,
                    style = typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${project.aspectRatio.label} · ${project.resolution.label} · ${project.frameRate.fps}fps",
                    style = typography.labelSmall,
                    color = colors.textSecondary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${dateFormat.format(Date(project.modifiedAt))}   ${formatDurationShort(project.duration)}",
                    style = typography.caption,
                    color = colors.textTertiary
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Outlined.VideoLibrary, null, tint = colors.textTertiary, modifier = Modifier.size(52.dp))
        Spacer(Modifier.height(spacing.md))
        Text("No matching projects", style = typography.titleMedium, color = colors.textSecondary)
        Spacer(Modifier.height(4.dp))
        Text(
            "Start a blank timeline or import a video clip",
            style = typography.bodySmall,
            color = colors.textTertiary
        )
        Spacer(Modifier.height(spacing.lg))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onImportVideo,
                border = BorderStroke(1.dp, colors.border),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Import Video", color = colors.textPrimary)
            }
            Button(
                onClick = onNewProject,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("New Project")
            }
        }
    }
}

@Composable
private fun HomeBottomNav(
    modifier: Modifier = Modifier,
    onHome: () -> Unit,
    onProjects: () -> Unit,
    onTemplates: () -> Unit,
    onMediaLibrary: () -> Unit,
    colors: AURISColorScheme
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, colors.background)))
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surface)
                .border(1.dp, colors.border, RoundedCornerShape(20.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            BottomNavItem(Icons.Outlined.Home, "Home", true, onHome, colors)
            BottomNavItem(Icons.Outlined.FolderOpen, "Projects", false, onProjects, colors)
            BottomNavItem(Icons.Outlined.GridView, "Templates", false, onTemplates, colors)
            BottomNavItem(Icons.Outlined.PermMedia, "Media", false, onMediaLibrary, colors)
        }
    }
}

@Composable
private fun BottomNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    colors: AURISColorScheme
) {
    val typography = AURIScutTheme.typography
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(icon, label, tint = if (selected) colors.accentLight else colors.textTertiary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, style = typography.caption, color = if (selected) colors.accentLight else colors.textTertiary)
    }
}

fun formatDurationShort(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60
    val secs = totalSec % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
