package com.auriscut.app.ui.screens.templates

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auriscut.app.data.model.ProjectTemplate
import com.auriscut.app.data.repository.ProjectRepository
import com.auriscut.app.ui.components.*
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

    Box(Modifier.fillMaxSize()) {
        AmbientGlowBackground()

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = colors.textPrimary)
                }
                Column {
                    Text("Templates", style = typography.headlineMedium, color = colors.textPrimary)
                    Text("Starter timelines with ratio & animated titles", style = typography.caption, color = colors.textSecondary)
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
                horizontalArrangement = Arrangement.spacedBy(spacing.md)
            ) {
                itemsIndexed(templates, key = { _, t -> t.id }) { idx, tpl ->
                    val accent = Color(tpl.accentColorHex)
                    PopInItem(key = tpl.id, index = idx) {
                        AurisGlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 22.dp,
                            contentPadding = PaddingValues(14.dp),
                            onClick = { viewModel.useTemplate(tpl, onOpenCreatedProject) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(104.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(accent.copy(alpha = 0.25f), colors.accent.copy(alpha = 0.14f))
                                        )
                                    )
                                    .shimmerOverlay(peakAlpha = 0.18f)
                                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(tpl.aspectRatio.label, style = typography.headlineSmall, color = accent)
                                    Text("${tpl.resolution.label} · ${tpl.frameRate.fps}fps", style = typography.mono, color = colors.textSecondary)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(tpl.name, style = typography.titleSmall, color = colors.textPrimary)
                            Spacer(Modifier.height(2.dp))
                            Text(tpl.description, style = typography.caption, color = colors.textTertiary, maxLines = 2)
                            Spacer(Modifier.height(10.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${tpl.durationSec}s · ${tpl.category}", style = typography.mono, color = accent)
                                Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = accent, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
