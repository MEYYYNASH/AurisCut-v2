package com.auriscut.app.ui.screens.projects

import android.app.Application
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.auriscut.app.data.model.Project
import com.auriscut.app.data.repository.ProjectRepository
import com.auriscut.app.data.repository.SettingsRepository
import com.auriscut.app.ui.components.*
import com.auriscut.app.ui.screens.home.formatDurationShort
import com.auriscut.app.ui.theme.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

enum class ProjectTab(val label: String) {
    ALL("All"),
    DRAFTS("Drafts"),
    ARCHIVED("Archived"),
    TRASH("Trash")
}

enum class ProjectSort(val label: String) {
    MODIFIED("Recent"),
    NAME("Name"),
    DURATION("Duration")
}

class ProjectsViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ProjectRepository(application)
    private val settingsRepo = SettingsRepository(application)

    private val _selectedTab = MutableStateFlow(ProjectTab.ALL)
    private val _sort = MutableStateFlow(ProjectSort.MODIFIED)
    private val _query = MutableStateFlow("")

    val selectedTab: StateFlow<ProjectTab> = _selectedTab.asStateFlow()
    val sort: StateFlow<ProjectSort> = _sort.asStateFlow()
    val query: StateFlow<String> = _query.asStateFlow()

    val projects: StateFlow<List<Project>> = combine(
        repository.projects,
        _selectedTab,
        _sort,
        _query
    ) { all, tab, sortBy, q ->
        val filteredTab = when (tab) {
            ProjectTab.ALL -> all.filter { !it.isTrashed }
            ProjectTab.DRAFTS -> all.filter { !it.isTrashed && !it.isArchived }
            ProjectTab.ARCHIVED -> all.filter { !it.isTrashed && it.isArchived }
            ProjectTab.TRASH -> all.filter { it.isTrashed }
        }
        val searched = if (q.isBlank()) filteredTab
        else filteredTab.filter { it.name.contains(q.trim(), ignoreCase = true) }

        when (sortBy) {
            ProjectSort.MODIFIED -> searched.sortedByDescending { it.modifiedAt }
            ProjectSort.NAME -> searched.sortedBy { it.name.lowercase() }
            ProjectSort.DURATION -> searched.sortedByDescending { it.duration }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun refresh() = repository.loadProjects()
    fun setTab(tab: ProjectTab) { _selectedTab.value = tab }
    fun setSort(sort: ProjectSort) { _sort.value = sort }
    fun setQuery(q: String) { _query.value = q }

    fun createProject(name: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val defaults = settingsRepo.settings.first()
            val p = repository.createProject(
                name = name,
                aspectRatio = defaults.defaultAspectRatio,
                resolution = defaults.defaultResolution,
                frameRate = defaults.defaultFrameRate
            )
            onCreated(p.id)
        }
    }

    fun rename(id: String, name: String) = viewModelScope.launch { repository.renameProject(id, name) }
    fun duplicate(id: String) = viewModelScope.launch { repository.duplicateProject(id) }
    fun archive(id: String, archived: Boolean) = viewModelScope.launch { repository.archiveProject(id, archived) }
    fun trash(id: String, trashed: Boolean) = viewModelScope.launch { repository.moveToTrash(id, trashed) }
    fun deleteForever(id: String) = viewModelScope.launch { repository.deleteProject(id) }
}

@Composable
fun ProjectsScreen(
    onOpenProject: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: ProjectsViewModel = viewModel()
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val spacing = AURIScutTheme.spacing
    val haptic = rememberAurisHaptics()

    val projects by viewModel.projects.collectAsState()
    val tab by viewModel.selectedTab.collectAsState()
    val sort by viewModel.sort.collectAsState()
    val query by viewModel.query.collectAsState()

    var renameTarget by remember { mutableStateOf<Project?>(null) }
    var renameText by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { viewModel.refresh() }

    Box(Modifier.fillMaxSize()) {
        AmbientGlowBackground()

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // ── Header ────────────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.lg, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Projects", style = typography.displayMedium, color = colors.textPrimary)
                    Text(
                        "${projects.size} ${if (projects.size == 1) "project" else "projects"} in ${tab.label}",
                        style = typography.caption,
                        color = colors.textSecondary
                    )
                }

                // Sort cycle glass pill
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (colors.isLight) colors.surface else colors.glassFill)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            val entries = ProjectSort.entries
                            viewModel.setSort(entries[(sort.ordinal + 1) % entries.size])
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("projects_sort_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Outlined.Sort, null, tint = colors.accentLight, modifier = Modifier.size(16.dp))
                    Text(sort.label, style = typography.labelMedium, color = colors.textPrimary)
                }

                Spacer(Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.accentContainer)
                        .border(1.dp, colors.accent.copy(alpha = 0.4f), CircleShape)
                        .clickable {
                            haptic(AurisHaptics.CLICK)
                            viewModel.createProject("New Project", onOpenProject)
                        }
                        .testTag("projects_add_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Add, "New Project", tint = colors.accentLight, modifier = Modifier.size(20.dp))
                }
            }

            // ── Filter Search Field ───────────────────────────────────────────
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.setQuery(it) },
                placeholder = { Text("Filter projects…", style = typography.bodySmall, color = colors.textTertiary) },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = colors.textTertiary, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setQuery("") }) {
                            Icon(Icons.Outlined.Close, "Clear filter", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.borderSubtle,
                    focusedContainerColor = if (colors.isLight) colors.surface else colors.surface.copy(alpha = 0.8f),
                    unfocusedContainerColor = if (colors.isLight) colors.surface else colors.surface.copy(alpha = 0.72f),
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary,
                    cursorColor = colors.accent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.lg, vertical = 4.dp)
                    .testTag("projects_filter_input")
            )

            // ── Sliding Filter Chips (All, Drafts, Archived, Trash) ───────────
            SlidingSegmentedControl(
                items = ProjectTab.entries,
                selectedItem = tab,
                labelOf = { it.label },
                onSelect = { viewModel.setTab(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.lg, vertical = 10.dp)
                    .testTag("projects_tab_selector")
            )

            // ── Project Cards / Empty State ───────────────────────────────────
            if (projects.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = spacing.lg)
                        .padding(bottom = 110.dp),
                    contentAlignment = Alignment.Center
                ) {
                    PopInItem(key = "projects_empty_${tab.name}") {
                        AurisGlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 26.dp,
                            contentPadding = PaddingValues(28.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(colors.accentContainer)
                                        .border(1.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = when (tab) {
                                            ProjectTab.TRASH -> Icons.Outlined.DeleteOutline
                                            ProjectTab.ARCHIVED -> Icons.Outlined.Archive
                                            else -> Icons.Outlined.FolderOpen
                                        },
                                        contentDescription = null,
                                        tint = colors.accentLight,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = if (query.isNotBlank()) "No matches for \"$query\"" else "No projects in ${tab.label}",
                                    style = typography.titleLarge,
                                    color = colors.textPrimary
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = when (tab) {
                                        ProjectTab.TRASH -> "Deleted edits appear here before permanent removal"
                                        ProjectTab.ARCHIVED -> "Archived projects are stored safely out of drafts"
                                        else -> "Create a new timeline to start cutting"
                                    },
                                    style = typography.bodySmall,
                                    color = colors.textSecondary
                                )
                                if (tab == ProjectTab.ALL || tab == ProjectTab.DRAFTS) {
                                    Spacer(Modifier.height(18.dp))
                                    AurisGradientButton(
                                        text = "New Project",
                                        leadingIcon = Icons.Outlined.Add,
                                        onClick = { viewModel.createProject("Untitled Project", onOpenProject) },
                                        height = 46.dp
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val dateFormat = remember { SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault()) }
                LazyColumn(
                    contentPadding = PaddingValues(start = spacing.lg, top = 4.dp, end = spacing.lg, bottom = 116.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(projects, key = { _, p -> p.id }) { idx, project ->
                        PopInItem(key = "${tab.name}_${project.id}", index = idx) {
                            ProjectDetailCard(
                                project = project,
                                formattedDate = dateFormat.format(Date(project.modifiedAt)),
                                onOpen = { if (!project.isTrashed) onOpenProject(project.id) },
                                onRename = {
                                    renameTarget = project
                                    renameText = project.name
                                },
                                onDuplicate = { viewModel.duplicate(project.id) },
                                onArchiveToggle = { viewModel.archive(project.id, !project.isArchived) },
                                onTrashToggle = { viewModel.trash(project.id, !project.isTrashed) },
                                onDeleteForever = { viewModel.deleteForever(project.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (renameTarget != null) {
        AurisApplyCancelSheet(
            title = "Rename Project",
            applyLabel = "Apply",
            cancelLabel = "Cancel",
            onDismiss = { renameTarget = null },
            onApply = {
                renameTarget?.let { viewModel.rename(it.id, renameText) }
                renameTarget = null
            }
        ) {
            OutlinedTextField(
                value = renameText,
                onValueChange = { renameText = it },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ProjectDetailCard(
    project: Project,
    formattedDate: String,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onArchiveToggle: () -> Unit,
    onTrashToggle: () -> Unit,
    onDeleteForever: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    var showMenu by remember { mutableStateOf(false) }

    val audioPeaks = remember(project.id, project.tracks) {
        project.tracks.flatMap { it.clips }.firstOrNull { it.waveform.isNotEmpty() }?.waveform ?: emptyList()
    }

    AurisGlassCard(
        modifier = Modifier.fillMaxWidth().testTag("project_card_${project.id}"),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(14.dp),
        onClick = if (!project.isTrashed) onOpen else null
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Shimmering Thumbnail
            Box(
                modifier = Modifier
                    .size(84.dp, 68.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(colors.accentContainer, colors.tealContainer)
                        )
                    )
                    .shimmerOverlay(peakAlpha = 0.20f, durationMs = 2600)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(15.dp)),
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
                    Icon(Icons.Outlined.Movie, null, tint = colors.accentLight, modifier = Modifier.size(26.dp))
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

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = project.name,
                    style = typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Ratio / Resolution / FPS pills
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    MetaSpecBadge(project.aspectRatio.label, colors.accent)
                    MetaSpecBadge(project.resolution.label, colors.teal)
                    MetaSpecBadge("${project.frameRate.fps}fps", colors.textSecondary)
                }

                // Mini waveform + modified timestamp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MiniWaveformBars(
                        peaks = audioPeaks,
                        seedKey = project.id,
                        barCount = 20,
                        modifier = Modifier.weight(1f).height(14.dp)
                    )
                    Text(
                        text = formattedDate,
                        style = typography.caption.copy(fontSize = 10.sp),
                        color = colors.textTertiary,
                        maxLines = 1
                    )
                }
            }

            if (project.isTrashed) {
                IconButton(onClick = onTrashToggle) {
                    Icon(Icons.Outlined.RestoreFromTrash, "Restore", tint = colors.teal, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onDeleteForever) {
                    Icon(Icons.Outlined.DeleteForever, "Delete forever", tint = colors.error, modifier = Modifier.size(20.dp))
                }
            } else {
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Outlined.MoreVert, "Actions", tint = colors.textSecondary, modifier = Modifier.size(20.dp))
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
                            text = { Text(if (project.isArchived) "Unarchive" else "Archive", color = colors.textPrimary) },
                            leadingIcon = { Icon(if (project.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive, null, tint = colors.textSecondary) },
                            onClick = { showMenu = false; onArchiveToggle() }
                        )
                        DropdownMenuItem(
                            text = { Text("Move to Trash", color = colors.error) },
                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = colors.error) },
                            onClick = { showMenu = false; onTrashToggle() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaSpecBadge(text: String, tint: Color) {
    val colors = AURIScutTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(tint.copy(alpha = if (colors.isLight) 0.12f else 0.16f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            style = AURIScutTheme.typography.mono.copy(fontSize = 10.sp),
            color = if (tint == colors.textSecondary) colors.textSecondary else tint
        )
    }
}
