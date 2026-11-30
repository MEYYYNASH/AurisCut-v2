package com.auriscut.app.ui.screens.media

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
                val targetTrack = when {
                    isAudio -> TrackType.AUDIO
                    else -> TrackType.VIDEO
                }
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
            Text("Media Library", style = typography.headlineMedium, color = colors.textPrimary)
        }
        HorizontalDivider(color = colors.borderSubtle)

        if (isBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.accent)
        }

        LazyColumn(
            contentPadding = PaddingValues(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("DEVICE PICKERS", style = typography.labelMedium, color = colors.textTertiary)
            }
            item {
                MediaSourceRow(
                    title = "Import Video from Gallery",
                    subtitle = "MP4, MOV, MKV — creates an editable timeline",
                    icon = Icons.Outlined.VideoLibrary,
                    onClick = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                    colors = colors,
                    typography = typography
                )
            }
            item {
                MediaSourceRow(
                    title = "Import Photo from Gallery",
                    subtitle = "JPG, PNG, WebP — 4s still clip ready for keyframes",
                    icon = Icons.Outlined.PhotoLibrary,
                    onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    colors = colors,
                    typography = typography
                )
            }
            item {
                MediaSourceRow(
                    title = "Import Audio / Music File",
                    subtitle = "MP3, M4A, WAV — waveform extracted automatically",
                    icon = Icons.Outlined.LibraryMusic,
                    onClick = { audioPicker.launch("audio/*") },
                    colors = colors,
                    typography = typography
                )
            }
            item {
                Spacer(Modifier.height(6.dp))
                Text("BUILT-IN SOUND EFFECTS (OFFLINE WAV)", style = typography.labelMedium, color = colors.textTertiary)
            }
            items(viewModel.builtInSfx) { sfx ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.GraphicEq, null, tint = colors.teal, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(sfx, style = typography.titleSmall, color = colors.textPrimary, modifier = Modifier.weight(1f))
                    Text("Available in Editor → Audio → SFX", style = typography.caption, color = colors.textTertiary)
                }
            }
        }
    }
}

@Composable
private fun MediaSourceRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .border(1.dp, colors.border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.accentContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = colors.accentLight, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = typography.titleSmall, color = colors.textPrimary)
            Text(subtitle, style = typography.caption, color = colors.textTertiary)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = colors.textSecondary)
    }
}
