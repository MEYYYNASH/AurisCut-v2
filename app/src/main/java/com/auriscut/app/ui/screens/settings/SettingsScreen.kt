package com.auriscut.app.ui.screens.settings

import android.app.Application
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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
import com.auriscut.app.BuildConfig
import com.auriscut.app.data.model.AspectRatio
import com.auriscut.app.data.model.FrameRate
import com.auriscut.app.data.model.Resolution
import com.auriscut.app.data.repository.AppSettings
import com.auriscut.app.data.repository.SettingsRepository
import com.auriscut.app.ui.theme.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = SettingsRepository(application)

    val settings = repo.settings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        AppSettings()
    )

    private val _cacheMb = MutableStateFlow(0f)
    val cacheMb = _cacheMb.asStateFlow()

    init {
        refreshCacheSize()
    }

    fun refreshCacheSize() {
        _cacheMb.value = repo.getCacheSizeBytes() / (1024f * 1024f)
    }

    fun clearCache() {
        repo.clearCache()
        refreshCacheSize()
    }

    fun setAspectRatio(ratio: AspectRatio) = viewModelScope.launch { repo.setDefaultAspectRatio(ratio) }
    fun setResolution(res: Resolution) = viewModelScope.launch { repo.setDefaultResolution(res) }
    fun setFrameRate(fps: FrameRate) = viewModelScope.launch { repo.setDefaultFrameRate(fps) }
    fun setSnapping(enabled: Boolean) = viewModelScope.launch { repo.setSnapping(enabled) }
    fun setAutosave(enabled: Boolean) = viewModelScope.launch { repo.setAutosave(enabled) }
    fun setHaptics(enabled: Boolean) = viewModelScope.launch { repo.setHaptics(enabled) }
    fun setSafeZones(enabled: Boolean) = viewModelScope.launch { repo.setSafeZones(enabled) }
}

@Composable
fun SettingsScreen(
    onNavigateToUpdates: () -> Unit,
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel()
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val spacing = AURIScutTheme.spacing

    val settings by viewModel.settings.collectAsState()
    val cacheMb by viewModel.cacheMb.collectAsState()

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = colors.textSecondary) }
            Text("Settings", style = typography.headlineMedium, color = colors.textPrimary)
        }
        HorizontalDivider(color = colors.borderSubtle)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("PROJECT DEFAULTS", style = typography.labelMedium, color = colors.textTertiary)

            // Default Aspect Ratio
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Default Aspect Ratio", style = typography.titleSmall, color = colors.textPrimary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AspectRatio.entries.forEach { ratio ->
                        FilterChip(
                            selected = settings.defaultAspectRatio == ratio,
                            onClick = { viewModel.setAspectRatio(ratio) },
                            label = { Text(ratio.label, style = typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.accentContainer,
                                selectedLabelColor = colors.accentLight,
                                labelColor = colors.textSecondary
                            )
                        )
                    }
                }
            }

            // Default Resolution
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Default Resolution", style = typography.titleSmall, color = colors.textPrimary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Resolution.entries.forEach { res ->
                        FilterChip(
                            selected = settings.defaultResolution == res,
                            onClick = { viewModel.setResolution(res) },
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

            // Default FPS
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Default Frame Rate", style = typography.titleSmall, color = colors.textPrimary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(FrameRate.FPS_24, FrameRate.FPS_30, FrameRate.FPS_60).forEach { fps ->
                        FilterChip(
                            selected = settings.defaultFrameRate == fps,
                            onClick = { viewModel.setFrameRate(fps) },
                            label = { Text(fps.label, style = typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.accentContainer,
                                selectedLabelColor = colors.accentLight,
                                labelColor = colors.textSecondary
                            )
                        )
                    }
                }
            }

            HorizontalDivider(color = colors.borderSubtle)
            Text("EDITOR BEHAVIOR", style = typography.labelMedium, color = colors.textTertiary)

            SettingSwitch("Timeline Snapping", "Snap clips to edges, playhead & markers", settings.snappingEnabled, { viewModel.setSnapping(it) }, colors, typography)
            SettingSwitch("Autosave Projects", "Save project timeline automatically after edits", settings.autosaveEnabled, { viewModel.setAutosave(it) }, colors, typography)
            SettingSwitch("Haptic Feedback", "Tactile response when snapping or scrubbing", settings.hapticFeedback, { viewModel.setHaptics(it) }, colors, typography)
            SettingSwitch("Show Safe Area Guides", "Display social media overlay margins in preview", settings.showSafeZones, { viewModel.setSafeZones(it) }, colors, typography)

            HorizontalDivider(color = colors.borderSubtle)
            Text("STORAGE & APP", style = typography.labelMedium, color = colors.textTertiary)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                    .clickable { viewModel.clearCache() }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.CleaningServices, null, tint = colors.accentLight)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Clear Temporary Cache", style = typography.titleSmall, color = colors.textPrimary)
                    Text(String.format("%.2f MB used", cacheMb), style = typography.caption, color = colors.textTertiary)
                }
                Text("Clear", style = typography.labelMedium, color = colors.accentLight)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.accentContainer)
                    .border(1.dp, colors.accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .clickable(onClick = onNavigateToUpdates)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.SystemUpdate, null, tint = colors.accentLight)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Software Updates & Releases", style = typography.titleSmall, color = colors.textPrimary)
                    Text("Check GitHub for new APK releases & changelog", style = typography.caption, color = colors.textSecondary)
                }
                Icon(Icons.Outlined.ChevronRight, null, tint = colors.accentLight)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Info, null, tint = colors.textSecondary)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("AURIScut Video Editor", style = typography.titleSmall, color = colors.textPrimary)
                    Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.GITHUB_REPO})", style = typography.caption, color = colors.textTertiary)
                }
            }

            Spacer(Modifier.height(96.dp))
        }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = typography.titleSmall, color = colors.textPrimary)
            Text(subtitle, style = typography.caption, color = colors.textTertiary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.textPrimary,
                checkedTrackColor = colors.accent
            )
        )
    }
}
