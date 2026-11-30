package com.auriscut.app.ui.screens.ai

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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.auriscut.app.ui.theme.*

private data class AIFeatureSpec(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val statusLabel: String
)

@Composable
fun AIStudioScreen(onBack: () -> Unit) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val spacing = AURIScutTheme.spacing

    val features = remember {
        listOf(
            AIFeatureSpec("AI Captions", "Speech-to-text subtitles (SRT/VTT import available now in Editor)", Icons.Outlined.ClosedCaption, "Coming Soon"),
            AIFeatureSpec("AI Video Generator", "Text-to-video & image-to-video synthesis", Icons.Outlined.MovieCreation, "Coming Soon"),
            AIFeatureSpec("AI Image Generator", "Generate overlays & backdrops from prompts", Icons.Outlined.Image, "Coming Soon"),
            AIFeatureSpec("AI Background Removal", "Subject segmentation without green screen", Icons.Outlined.AutoFixHigh, "Coming Soon"),
            AIFeatureSpec("AI Upscaling", "Super-resolution video enhancement", Icons.Outlined.HighQuality, "Coming Soon"),
            AIFeatureSpec("AI Noise Removal", "Vocal isolation & background cleanup", Icons.Outlined.VolumeOff, "Coming Soon"),
            AIFeatureSpec("AI Beat Sync", "Snap cuts automatically to music peaks", Icons.Outlined.MusicNote, "Coming Soon"),
            AIFeatureSpec("AI Script & Voice", "Script writer and neural voiceover", Icons.Outlined.RecordVoiceOver, "Coming Soon"),
            AIFeatureSpec("AI Object Removal", "Paint out unwanted scene elements", Icons.Outlined.CleaningServices, "Coming Soon"),
            AIFeatureSpec("AI Reframe", "Smart subject tracking across 9:16 / 16:9", Icons.Outlined.AspectRatio, "Coming Soon")
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Outlined.ArrowBack, "Back", tint = colors.textSecondary)
            }
            Column {
                Text("AI Studio", style = typography.headlineMedium, color = colors.textPrimary)
                Text("Cloud & on-device ML roadmap", style = typography.caption, color = colors.textTertiary)
            }
        }
        HorizontalDivider(color = colors.borderSubtle)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.lg, vertical = spacing.sm)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceElevated)
                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            Text(
                text = "No AI model backend is connected yet. Features below are clearly marked Coming Soon — manual captions & SRT/VTT import work offline in the Editor.",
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
            items(features) { feature ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Column {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(colors.accentContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(feature.icon, null, tint = colors.accentLight, modifier = Modifier.size(18.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.surfaceHighest)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(feature.statusLabel, style = typography.caption, color = colors.textTertiary)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(feature.title, style = typography.titleSmall, color = colors.textPrimary)
                        Spacer(Modifier.height(2.dp))
                        Text(feature.description, style = typography.caption, color = colors.textTertiary, maxLines = 3)
                    }
                }
            }
        }
    }
}
