package com.auriscut.app.ui.screens.templates

import android.app.Application
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auriscut.app.data.model.ProjectTemplate
import com.auriscut.app.data.repository.ProjectRepository
import com.auriscut.app.ui.theme.*
import kotlinx.coroutines.launch

class TemplatesViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ProjectRepository(application)

    fun useTemplate(template: ProjectTemplate, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val project = repository.createFromTemplate(template)
            onCreated(project.id)
        }
    }
}

@Composable
fun TemplatesScreen(
    onOpenCreatedProject: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: TemplatesViewModel = viewModel()
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val spacing = AURIScutTheme.spacing
    val templates = remember { ProjectRepository.BUILTIN_TEMPLATES }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Outlined.ArrowBack, "Back", tint = colors.textSecondary)
            }
            Column {
                Text("Templates", style = typography.headlineMedium, color = colors.textPrimary)
                Text("Starter timelines with pre-configured ratio & titles", style = typography.caption, color = colors.textTertiary)
            }
        }
        HorizontalDivider(color = colors.borderSubtle)

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
            horizontalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            items(templates, key = { it.id }) { tpl ->
                val accent = Color(tpl.accentColorHex)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.useTemplate(tpl, onOpenCreatedProject) },
                    colors = CardDefaults.cardColors(containerColor = colors.surface),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, colors.border)
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent.copy(alpha = 0.16f))
                                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(tpl.aspectRatio.label, style = typography.headlineSmall, color = accent)
                                Text("${tpl.resolution.label} · ${tpl.frameRate.fps}fps", style = typography.caption, color = colors.textSecondary)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(tpl.name, style = typography.titleSmall, color = colors.textPrimary)
                        Spacer(Modifier.height(2.dp))
                        Text(tpl.description, style = typography.caption, color = colors.textTertiary, maxLines = 2)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${tpl.durationSec}s · ${tpl.category}", style = typography.caption, color = accent)
                            Icon(Icons.Outlined.ArrowForward, null, tint = accent, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}
