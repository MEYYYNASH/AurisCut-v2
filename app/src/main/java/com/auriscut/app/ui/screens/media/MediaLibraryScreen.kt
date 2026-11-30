package com.auriscut.app.ui.screens.media

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auriscut.app.data.model.Clip
import com.auriscut.app.data.model.ClipType
import com.auriscut.app.data.model.TrackType
import com.auriscut.app.data.repository.ProjectRepository
import com.auriscut.app.data.repository.SettingsRepository
import com.auriscut.app.engine.MediaManager
import com.auriscut.app.ui.components.*
import com.auriscut.app.ui.theme.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

class MediaLibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val projectRepo = ProjectRepository(application)
    private val settingsRepo = SettingsRepository(application)

    private val _isBusy = MutableStateFlow(false)
    val isBusy = _isBusy.asStateFlow()

    val builtInSfx = listOf("Pop", "Whoosh", "Chime", "Riser", "Click")

    fun createProjectFromUri(uri: Uri, isImage: Boolean, isAudio: Boolean, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val defaults = settingsRepo.settings.first()
                val p = projectRepo.createProject(
                    name = "Media_${System.currentTimeMillis() % 10000}",
                    aspectRatio = defaults.defaultAspectRatio,
                    resolution = defaults.defaultResolution,
                    frameRate = defaults.defaultFrameRate
                )
                val probed = MediaManager.importAndProbeMedia(getApplication(), uri, p.id, isImage = isImage, isAudio = isAudio)
                val clip = Clip(
                    id = UUID.randomUUID().toString(),
                    mediaUri = probed.localUri,
                    label = probed.displayName,
                    type = when {
                        isImage -> ClipType.IMAGE
                        isAudio -> ClipType.AUDIO
                        else -> ClipType.VIDEO
                    },
                    startTimeMs = 0L,
                    durationMs = probed.durationMs,
                    sourceDurationMs = probed.durationMs,
                    waveform = probed.waveform
                )
                val targetTrack = if (isAudio) TrackType.AUDIO else TrackType.VIDEO
                val tracks = p.tracks.map { if (it.type == targetTrack) it.copy(clips = listOf(clip)) else it }
                val updated = p.copy(
                    name = probed.displayName.substringBeforeLast('.').take(28).ifBlank { p.name },
                    thumbnailPath = probed.thumbnailPath,
                    tracks = tracks
                )
                projectRepo.saveProject(updated)
                onCreated(updated.id)
            } finally {
                _isBusy.value = false
            }
        }
    }
}

@Composable
fun MediaLibraryScreen(
    onCreateProjectWithMedia: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: MediaLibraryViewModel = viewModel()
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val spacing = AURIScutTheme.spacing
    val isBusy by viewModel.isBusy.collectAsState()

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.createProjectFromUri(uri, isImage = false, isAudio = false, onCreated = onCreateProjectWithMedia)
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.createProjectFromUri(uri, isImage = true, isAudio = false, onCreated = onCreateProjectWithMedia)
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.createProjectFromUri(uri, isImage = false, isAudio = true, onCreated = onCreateProjectWithMedia)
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
                    Text("Media Library", style = typography.headlineMedium, color = colors.textPrimary)
                    Text("Import clips or browse offline SFX", style = typography.caption, color = colors.textSecondary)
                }
            }

            if (isBusy) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.accent,
                    trackColor = colors.surfaceHighest
                )
            }

            LazyColumn(
                contentPadding = PaddingValues(spacing.lg),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text("DEVICE MEDIA", style = typography.labelLarge, color = colors.textSecondary)
                }
                item {
                    PopInItem(key = "pick_vid", index = 0) {
                        MediaSourceCard(
                            title = "Import Video from Gallery",
                            subtitle = "MP4, MOV, MKV — opens straight into Editor",
                            icon = Icons.Outlined.VideoLibrary,
                            tint = colors.accent,
                            onClick = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
                        )
                    }
                }
                item {
                    PopInItem(key = "pick_img", index = 1) {
                        MediaSourceCard(
                            title = "Import Photo from Gallery",
                            subtitle = "JPG, PNG, WebP — 4s still ready for keyframes",
                            icon = Icons.Outlined.PhotoLibrary,
                            tint = colors.teal,
                            onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        )
                    }
                }
                item {
                    PopInItem(key = "pick_aud", index = 2) {
                        MediaSourceCard(
                            title = "Import Audio / Music",
                            subtitle = "MP3, M4A, WAV — automatic waveform & beat sync",
                            icon = Icons.Outlined.LibraryMusic,
                            tint = colors.accentLight,
                            onClick = { audioPicker.launch("audio/*") }
                        )
                    }
                }
                item {
                    Spacer(Modifier.height(6.dp))
                    Text("BUILT-IN SOUND EFFECTS", style = typography.labelLarge, color = colors.textSecondary)
                }
                itemsIndexed(viewModel.builtInSfx) { idx, sfx ->
                    PopInItem(key = "sfx_$sfx", index = idx + 3) {
                        AurisGlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 18.dp,
                            contentPadding = PaddingValues(horizontal = 15.dp, vertical = 12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.GraphicEq, null, tint = colors.teal, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(sfx, style = typography.titleSmall, color = colors.textPrimary, modifier = Modifier.weight(1f))
                                Text("Editor → Audio", style = typography.mono, color = colors.textTertiary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaSourceCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    AurisGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(16.dp),
        onClick = onClick
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tint.copy(alpha = 0.16f))
                    .border(1.dp, tint.copy(alpha = 0.34f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = typography.titleMedium, color = colors.textPrimary)
                Text(subtitle, style = typography.caption, color = colors.textSecondary)
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = colors.textTertiary)
        }
    }
}
