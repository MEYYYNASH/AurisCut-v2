package com.auriscut.app.ui.screens.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.auriscut.app.ui.components.*
import com.auriscut.app.ui.theme.*

private data class AIFeatureSpec(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val statusLabel: String,
    val isLive: Boolean = false
)

@Composable
fun AIStudioScreen(onBack: () -> Unit) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val spacing = AURIScutTheme.spacing

    val features = remember {
        listOf(
            AIFeatureSpec("Auto Captions", "Word-by-word highlighted captions & SRT/VTT import inside Editor", Icons.Outlined.ClosedCaption, "In Editor", true),
            AIFeatureSpec("Beat Sync", "Waveform peak detection & beat markers on your timeline", Icons.Outlined.MusicNote, "In Editor", true),
            AIFeatureSpec("AI Video Generator", "Text-to-video & image-to-video synthesis", Icons.Outlined.MovieCreation, "Roadmap"),
            AIFeatureSpec("AI Image Generator", "Generate overlays & backdrops from prompts", Icons.Outlined.Image, "Roadmap"),
            AIFeatureSpec("Background Removal", "Subject segmentation without green screen", Icons.Outlined.AutoFixHigh, "Roadmap"),
            AIFeatureSpec("Super Upscaling", "Detail-preserving 4K enhancement", Icons.Outlined.HighQuality, "Roadmap"),
            AIFeatureSpec("Vocal Isolation", "Clean speech separation & noise removal", Icons.Outlined.VolumeOff, "Roadmap"),
            AIFeatureSpec("Smart Reframe", "Automatic subject tracking across 9:16 & 16:9", Icons.Outlined.AspectRatio, "Roadmap")
        )
    }

    Box(Modifier.fillMaxSize()) {
        AmbientGlowBackground()

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = colors.textPrimary)
                }
                Column {
                    Text("AI Studio", style = typography.headlineMedium, color = colors.textPrimary)
                    Text("Smart editing tools & upcoming models", style = typography.caption, color = colors.textSecondary)
                }
            }

            AurisGlassCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.lg, vertical = 6.dp),
                cornerRadius = 18.dp,
                contentPadding = PaddingValues(14.dp)
            ) {
                Text(
                    text = "Beat Sync and Auto Captions with word-by-word highlight run locally inside the Editor today. Cloud generative features are marked Roadmap.",
                    style = typography.caption,
                    color = colors.textSecondary
                )
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
                horizontalArrangement = Arrangement.spacedBy(spacing.md)
            ) {
                itemsIndexed(features) { idx, feature ->
                    PopInItem(key = feature.title, index = idx) {
                        AurisGlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 22.dp,
                            borderColor = if (feature.isLive) colors.accent.copy(alpha = 0.45f) else null,
                            contentPadding = PaddingValues(15.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (feature.isLive) {
                                                Brush.linearGradient(listOf(colors.accent.copy(alpha = 0.25f), colors.teal.copy(alpha = 0.25f)))
                                            } else {
                                                Brush.linearGradient(listOf(colors.accentContainer, colors.accentContainer))
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        feature.icon,
                                        null,
                                        tint = if (feature.isLive) colors.teal else colors.accentLight,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (feature.isLive) colors.tealContainer else colors.surfaceHighest)
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        feature.statusLabel,
                                        style = typography.labelSmall,
                                        color = if (feature.isLive) colors.teal else colors.textTertiary
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(feature.title, style = typography.titleSmall, color = colors.textPrimary)
                            Spacer(Modifier.height(3.dp))
                            Text(feature.description, style = typography.caption, color = colors.textSecondary, maxLines = 3)
                        }
                    }
                }
            }
        }
    }
}
