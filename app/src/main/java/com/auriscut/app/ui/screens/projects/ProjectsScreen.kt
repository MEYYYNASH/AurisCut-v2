package com.auriscut.app.ui.screens.projects

import android.app.Application
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.auriscut.app.data.model.Project
import com.auriscut.app.data.repository.ProjectRepository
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
            val p = repository.createProject(name)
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

    val projects by viewModel.projects.collectAsState()
    val tab by viewModel.selectedTab.collectAsState()
    val sort by viewModel.sort.collectAsState()
    val query by viewModel.query.collectAsState()

    LaunchedEffect(Unit) { viewModel.refresh() }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Outlined.ArrowBack, "Back", tint = colors.textSecondary)
            }
            Text("Projects", style = typography.headlineMedium, color = colors.textPrimary, modifier = Modifier.weight(1f))
            // Sort cycle button
            TextButton(onClick = {
                val entries = ProjectSort.entries
                viewModel.setSort(entries[(sort.ordinal + 1) % entries.size])
            }) {
                Icon(Icons.Outlined.Sort, null, tint = colors.accentLight, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(sort.label, style = typography.labelMedium, color = colors.accentLight)
            }
            IconButton(onClick = { viewModel.createProject("New Project", onOpenProject) }) {
                Icon(Icons.Outlined.AddCircleOutline, "New Project", tint = colors.accentLight)
            }
        }

        // Search
        OutlinedTextField(
            value = query,
            onValueChange = { viewModel.setQuery(it) },
            placeholder = { Text("Filter projects…", style = typography.bodySmall, color = colors.textTertiary) },
            leadingIcon = { Icon(Icons.Outlined.Search, null, tint = colors.textTertiary, modifier = Modifier.size(18.dp)) },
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
                .padding(horizontal = spacing.lg, vertical = 4.dp)
        )

        // Folder tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = spacing.lg, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProjectTab.entries.forEach { t ->
                val selected = t == tab
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) colors.accentContainer else colors.surface)
                        .border(1.dp, if (selected) colors.accent else colors.borderSubtle, RoundedCornerShape(10.dp))
                        .clickable { viewModel.setTab(t) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        t.label,
                        style = typography.labelMedium,
                        color = if (selected) colors.accentLight else colors.textSecondary
                    )
                }
            }
        }

        HorizontalDivider(color = colors.borderSubtle)

        if (projects.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.FolderOpen, null, tint = colors.textTertiary, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("No projects in ${tab.label}", color = colors.textTertiary, style = typography.bodyMedium)
                }
            }
        } else {
            val dateFormat = remember { SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.getDefault()) }
            LazyColumn(
                contentPadding = PaddingValues(start = spacing.lg, top = spacing.lg, end = spacing.lg, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(projects, key = { it.id }) { project ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !project.isTrashed) { onOpenProject(project.id) },
                        colors = CardDefaults.cardColors(containerColor = colors.surface),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.borderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp, 52.dp)
                                    .clip(RoundedCornerShape(8.dp))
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
                                    Icon(Icons.Outlined.Movie, null, tint = colors.textTertiary)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(project.name, style = typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${project.folderName} · ${project.aspectRatio.label} · ${formatDurationShort(project.duration)}",
                                    style = typography.labelSmall,
                                    color = colors.textSecondary
                                )
                                Text(dateFormat.format(Date(project.modifiedAt)), style = typography.caption, color = colors.textTertiary)
                            }
                            if (project.isTrashed) {
                                IconButton(onClick = { viewModel.trash(project.id, false) }) {
                                    Icon(Icons.Outlined.RestoreFromTrash, "Restore", tint = colors.teal)
                                }
                                IconButton(onClick = { viewModel.deleteForever(project.id) }) {
                                    Icon(Icons.Outlined.DeleteForever, "Delete forever", tint = colors.error)
                                }
                            } else {
                                IconButton(onClick = { viewModel.duplicate(project.id) }) {
                                    Icon(Icons.Outlined.ContentCopy, "Duplicate", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { viewModel.archive(project.id, !project.isArchived) }) {
                                    Icon(
                                        if (project.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                        "Archive",
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(onClick = { viewModel.trash(project.id, true) }) {
                                    Icon(Icons.Outlined.DeleteOutline, "Trash", tint = colors.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
