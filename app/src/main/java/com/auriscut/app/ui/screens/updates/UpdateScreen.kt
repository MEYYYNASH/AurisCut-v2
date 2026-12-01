package com.auriscut.app.ui.screens.updates

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auriscut.app.BuildConfig
import com.auriscut.app.engine.*
import com.auriscut.app.ui.components.*
import com.auriscut.app.ui.theme.AURIScutTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

// ══════════════════════════════════════════════════════════════════════════════
// DOMAIN / VIEW-MODEL (Real GitHub Releases API + APK Download + Validation)
// ══════════════════════════════════════════════════════════════════════════════

enum class UpdateWorkflowStage(val stepNumber: Int, val label: String) {
    CHECKING(1, "Checking Latest Release"),
    COMPARED(2, "Version Detected"),
    DOWNLOADING(4, "Downloading APK"),
    VALIDATING(5, "Verifying SHA-256 & Certificate"),
    READY_TO_INSTALL(6, "Ready to Install"),
    ERROR(0, "Action Needed")
}

data class UpdateUiState(
    val installedInfo: InstalledAppInfo,
    val stage: UpdateWorkflowStage = UpdateWorkflowStage.CHECKING,
    val releases: List<GitHubRelease> = emptyList(),
    val latestRelease: GitHubRelease? = null,
    val previousReleases: List<GitHubRelease> = emptyList(),
    val versionComparison: VersionComparison = VersionComparison.UP_TO_DATE,
    val selectedAsset: ReleaseAsset? = null,
    val downloadProgress: DownloadProgress = DownloadProgress(),
    val downloadedFile: File? = null,
    val validation: UpdateValidationResult? = null,
    val canInstallPackages: Boolean = false,
    val isSavingApk: Boolean = false,
    val savedToDownloadsPath: String? = null,
    val saveApkError: String? = null,
    val error: String? = null
)

class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(
        UpdateUiState(
            installedInfo = AppUpdateManager.getInstalledAppInfo(application),
            canInstallPackages = AppUpdateManager.canRequestPackageInstalls(application)
        )
    )
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()
    private var downloadJob: Job? = null

    init {
        checkLatestRelease()
    }

    fun refreshInstallPermission() {
        _uiState.update { it.copy(canInstallPackages = AppUpdateManager.canRequestPackageInstalls(getApplication())) }
    }

    fun checkLatestRelease() {
        viewModelScope.launch {
            val installed = AppUpdateManager.getInstalledAppInfo(getApplication())
            _uiState.update { it.copy(installedInfo = installed, stage = UpdateWorkflowStage.CHECKING, error = null) }
            try {
                val all = AppUpdateManager.fetchReleases()
                val latest = all.firstOrNull { !it.isPrerelease } ?: all.firstOrNull()
                val history = if (latest != null) all.filter { it.id != latest.id } else emptyList()
                val comparison = if (latest != null) {
                    AppUpdateManager.compareVersions(latest.versionName, installed.versionName)
                } else VersionComparison.UP_TO_DATE
                val recommended = latest?.let { AppUpdateManager.selectBestApkAsset(it, installed) }
                _uiState.update {
                    it.copy(
                        stage = UpdateWorkflowStage.COMPARED,
                        releases = all,
                        latestRelease = latest,
                        previousReleases = history,
                        versionComparison = comparison,
                        selectedAsset = recommended,
                        downloadedFile = null,
                        validation = null,
                        error = if (latest == null) "No GitHub releases published yet." else null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        stage = UpdateWorkflowStage.ERROR,
                        error = "Failed to fetch releases: ${e.message ?: "Network error"}"
                    )
                }
            }
        }
    }

    fun selectAndDownloadAsset(asset: ReleaseAsset) {
        val release = _uiState.value.latestRelease ?: return
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedAsset = asset,
                    stage = UpdateWorkflowStage.DOWNLOADING,
                    downloadProgress = DownloadProgress(0L, asset.sizeBytes, 0L),
                    downloadedFile = null,
                    validation = null,
                    savedToDownloadsPath = null,
                    saveApkError = null,
                    error = null
                )
            }
            try {
                val file = AppUpdateManager.downloadAsset(getApplication(), asset) { progress ->
                    _uiState.update { s -> s.copy(downloadProgress = progress) }
                }
                _uiState.update { it.copy(stage = UpdateWorkflowStage.VALIDATING, downloadedFile = file) }
                val result = AppUpdateManager.validateDownloadedApk(
                    context = getApplication(),
                    apkFile = file,
                    release = release,
                    asset = asset,
                    installed = _uiState.value.installedInfo
                )
                _uiState.update {
                    it.copy(
                        validation = result,
                        canInstallPackages = AppUpdateManager.canRequestPackageInstalls(getApplication()),
                        stage = UpdateWorkflowStage.READY_TO_INSTALL
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(stage = UpdateWorkflowStage.ERROR, error = "Download error: ${e.message}") }
            }
        }
    }

    fun saveDownloadedApkToDownloads() {
        val file = _uiState.value.downloadedFile ?: return
        val versionTag = _uiState.value.latestRelease?.tagName
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingApk = true, saveApkError = null) }
            val result = AppUpdateManager.saveApkToDownloads(getApplication(), file, versionTag)
            result.fold(
                onSuccess = { path ->
                    _uiState.update { it.copy(isSavingApk = false, savedToDownloadsPath = path, saveApkError = null) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(isSavingApk = false, saveApkError = err.message ?: "Failed to save APK to Downloads")
                    }
                }
            )
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        _uiState.update { it.copy(stage = UpdateWorkflowStage.COMPARED) }
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// MAIN SCREEN
// ══════════════════════════════════════════════════════════════════════════════

@Composable
fun UpdateScreen(
    onBack: () -> Unit,
    viewModel: UpdateViewModel = viewModel()
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val spacing = AURIScutTheme.spacing
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val haptic = rememberAurisHaptics()

    LaunchedEffect(Unit) { viewModel.refreshInstallPermission() }

    Box(Modifier.fillMaxSize()) {
        AmbientGlowBackground()

        Column(
            modifier = Modifier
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
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(if (colors.isLight) colors.surface else colors.glassFill)
                        .border(1.dp, colors.border, RoundedCornerShape(15.dp))
                        .clickable {
                            haptic(AurisHaptics.TICK)
                            onBack()
                        }
                        .testTag("updates_back_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to Settings", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Updates", style = typography.headlineMedium, color = colors.textPrimary)
                    Text(
                        text = BuildConfig.GITHUB_REPO_URL.removePrefix("https://"),
                        style = typography.mono.copy(fontSize = 11.sp),
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Glass Refresh button
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(if (colors.isLight) colors.surface else colors.glassFill)
                        .border(1.dp, colors.border, RoundedCornerShape(15.dp))
                        .clickable(
                            enabled = uiState.stage != UpdateWorkflowStage.CHECKING && uiState.stage != UpdateWorkflowStage.DOWNLOADING
                        ) {
                            haptic(AurisHaptics.CLICK)
                            viewModel.checkLatestRelease()
                        }
                        .testTag("updates_refresh_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.stage == UpdateWorkflowStage.CHECKING) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = colors.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(Icons.Outlined.Refresh, "Refresh releases", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
                    }
                }
            }

            // ── Scrollable Cards ──────────────────────────────────────────────
            LazyColumn(
                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                contentPadding = PaddingValues(start = spacing.lg, top = 4.dp, end = spacing.lg, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    PopInItem(key = "update_ring_hero", index = 0) {
                        ProgressRingHeroCard(uiState, viewModel, context)
                    }
                }

                item {
                    PopInItem(key = "update_checklist", index = 1) {
                        UpdateChecklistCard(uiState)
                    }
                }

                if (uiState.versionComparison == VersionComparison.AHEAD_OF_REMOTE || uiState.latestRelease == null) {
                    item {
                        PopInItem(key = "installed_release_${uiState.installedInfo.versionName}", index = 2) {
                            InstalledBuildNotesCard(uiState.installedInfo)
                        }
                    }
                }

                uiState.selectedAsset?.let { asset ->
                    item {
                        PopInItem(key = "update_download_${asset.name}", index = 3) {
                            DownloadFileCard(uiState, asset, viewModel, context)
                        }
                    }
                }

                uiState.latestRelease?.let { release ->
                    item {
                        PopInItem(key = "update_notes_${release.id}", index = 4) {
                            ReleaseNotesCard(release)
                        }
                    }
                }

                if (uiState.previousReleases.isNotEmpty()) {
                    item {
                        Text(
                            text = "Previous Releases",
                            style = typography.labelLarge,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                        )
                    }
                    itemsIndexed(uiState.previousReleases, key = { _, r -> r.id }) { idx, past ->
                        PopInItem(key = "past_${past.id}", index = idx) {
                            PreviousReleaseRow(past, context)
                        }
                    }
                }
            }
        }
    }
}

private fun completedStepsCount(uiState: UpdateUiState): Int = when (uiState.stage) {
    UpdateWorkflowStage.CHECKING         -> 0
    UpdateWorkflowStage.COMPARED         -> if (uiState.latestRelease != null) 3 else 1
    UpdateWorkflowStage.DOWNLOADING      -> 3
    UpdateWorkflowStage.VALIDATING       -> 4
    UpdateWorkflowStage.READY_TO_INSTALL -> if (uiState.validation?.isReadyToInstall == true) 5 else 4
    UpdateWorkflowStage.ERROR            -> 0
}

private fun overallRingProgress(uiState: UpdateUiState): Float = when (uiState.stage) {
    UpdateWorkflowStage.CHECKING         -> 0.14f
    UpdateWorkflowStage.COMPARED         -> if (uiState.latestRelease != null) 3f / 6f else 1f / 6f
    UpdateWorkflowStage.DOWNLOADING      -> (3f + uiState.downloadProgress.fraction) / 6f
    UpdateWorkflowStage.VALIDATING       -> 4.7f / 6f
    UpdateWorkflowStage.READY_TO_INSTALL -> if (uiState.validation?.isReadyToInstall == true) 1f else 5f / 6f
    UpdateWorkflowStage.ERROR            -> 0.08f
}

// ── Progress Ring Hero Card ───────────────────────────────────────────────────
@Composable
private fun ProgressRingHeroCard(
    uiState: UpdateUiState,
    viewModel: UpdateViewModel,
    context: android.content.Context
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val reducedMotion = AURIScutTheme.reducedMotion

    val isChecking = uiState.stage == UpdateWorkflowStage.CHECKING
    val hasUpdate = uiState.versionComparison == VersionComparison.UPDATE_AVAILABLE

    val isAhead = uiState.versionComparison == VersionComparison.AHEAD_OF_REMOTE
    val needsCleanReinstall = uiState.stage == UpdateWorkflowStage.READY_TO_INSTALL &&
        uiState.validation?.needsCleanReinstall == true
    val pillColor = when {
        isChecking -> colors.accent
        needsCleanReinstall -> colors.warning
        hasUpdate -> colors.accent
        isAhead -> colors.teal
        uiState.stage == UpdateWorkflowStage.READY_TO_INSTALL -> colors.success
        uiState.stage == UpdateWorkflowStage.ERROR -> colors.error
        else -> colors.success
    }
    val pillText = when {
        isChecking -> "Checking…"
        uiState.stage == UpdateWorkflowStage.DOWNLOADING -> "Downloading"
        uiState.stage == UpdateWorkflowStage.VALIDATING -> "Verifying"
        needsCleanReinstall -> "Reinstall needed"
        uiState.stage == UpdateWorkflowStage.READY_TO_INSTALL -> "Ready to install"
        hasUpdate -> "Update available"
        isAhead -> "v${uiState.installedInfo.versionName} Local"
        uiState.stage == UpdateWorkflowStage.ERROR -> "Check failed"
        else -> "Up to date"
    }

    val targetProgress = overallRingProgress(uiState)
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(if (reducedMotion) 0 else 550, easing = FastOutSlowInEasing),
        label = "ringProgress"
    )
    val spinAngle = if (isChecking && !reducedMotion) {
        val inf = rememberInfiniteTransition(label = "ringSpin")
        val a by inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
            label = "spinA"
        )
        a
    } else -90f

    AurisGlassCard(cornerRadius = 26.dp, contentPadding = PaddingValues(20.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Animated Progress Ring
            Box(
                modifier = Modifier.size(92.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
                    val strokePx = 7.dp.toPx()
                    val diameter = size.minDimension - strokePx
                    val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                    val arcSize = Size(diameter, diameter)

                    // Track ring
                    drawArc(
                        color = colors.borderSubtle,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )

                    // Gradient sweep
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(colors.accent, colors.teal, colors.accentLight, colors.accent)
                        ),
                        startAngle = if (isChecking) spinAngle else -90f,
                        sweepAngle = if (isChecking) 110f else (360f * animatedProgress).coerceAtLeast(10f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val centerText = when (uiState.stage) {
                        UpdateWorkflowStage.DOWNLOADING -> "${(uiState.downloadProgress.fraction * 100).toInt()}%"
                        else -> "${completedStepsCount(uiState)}/6"
                    }
                    Text(
                        text = centerText,
                        style = typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    Text(
                        text = if (uiState.stage == UpdateWorkflowStage.DOWNLOADING) "APK" else "steps",
                        style = typography.caption.copy(fontSize = 10.sp),
                        color = colors.textTertiary
                    )
                }
            }

            Spacer(Modifier.width(16.dp))

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AURIScut", style = typography.headlineSmall, color = colors.textPrimary)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(pillColor.copy(alpha = 0.16f))
                            .border(1.dp, pillColor.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(pillText, style = typography.labelSmall, color = pillColor)
                    }
                }
                Text(
                    text = "Installed v${uiState.installedInfo.versionName} (build ${uiState.installedInfo.versionCode})",
                    style = typography.mono,
                    color = colors.textSecondary
                )
                uiState.latestRelease?.let { latest ->
                    Text(
                        text = "GitHub latest ${latest.tagName} · ${latest.formattedDate}",
                        style = typography.caption,
                        color = if (hasUpdate) colors.accentLight else colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (uiState.error != null) {
            Spacer(Modifier.height(10.dp))
            Text(uiState.error!!, style = typography.bodySmall, color = colors.error)
        }

        Spacer(Modifier.height(16.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AurisGlassButton(
                text = "GitHub",
                leadingIcon = Icons.AutoMirrored.Outlined.OpenInNew,
                onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.GITHUB_REPO_URL)))
                },
                modifier = Modifier.weight(1f),
                height = 46.dp
            )
            AurisGradientButton(
                text = if (isChecking) "Checking…" else "Check now",
                onClick = { viewModel.checkLatestRelease() },
                enabled = !isChecking && uiState.stage != UpdateWorkflowStage.DOWNLOADING,
                modifier = Modifier.weight(1f).testTag("updates_check_now_button"),
                height = 46.dp
            )
        }
    }
}

// ── 6-Step Checklist Card ─────────────────────────────────────────────────────
private enum class StepState { DONE, ACTIVE, PENDING }

@Composable
private fun UpdateChecklistCard(uiState: UpdateUiState) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    val steps = listOf(
        "Check release" to "Query GitHub Releases API",
        "Detect version" to "Compare semantic versions against v${uiState.installedInfo.versionName}",
        "Release notes" to "Parse changelog sections & assets",
        "Download APK" to "Stream release package to secure cache",
        "Verify SHA-256 & certificate" to "Validate file integrity & signing cert",
        "Install" to "Launch Android package installer"
    )

    val completedUpTo = completedStepsCount(uiState)
    val activeStep = when (uiState.stage) {
        UpdateWorkflowStage.CHECKING         -> 1
        UpdateWorkflowStage.DOWNLOADING      -> 4
        UpdateWorkflowStage.VALIDATING       -> 5
        UpdateWorkflowStage.READY_TO_INSTALL -> 6
        else                                 -> -1
    }

    AurisGlassCard(cornerRadius = 26.dp, contentPadding = PaddingValues(20.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Release Pipeline", style = typography.titleLarge, color = colors.textPrimary)
            Text("$completedUpTo of 6 done", style = typography.mono, color = colors.accentLight)
        }

        Spacer(Modifier.height(16.dp))

        steps.forEachIndexed { idx, (title, detail) ->
            val num = idx + 1
            val state = when {
                num <= completedUpTo && (uiState.latestRelease != null || num == 1) -> StepState.DONE
                num == activeStep -> StepState.ACTIVE
                else -> StepState.PENDING
            }
            ChecklistStepRow(
                num = num,
                title = title,
                detail = detail,
                state = state,
                isLast = idx == steps.lastIndex
            )
        }
    }
}

@Composable
private fun ChecklistStepRow(
    num: Int,
    title: String,
    detail: String,
    state: StepState,
    isLast: Boolean
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val reducedMotion = AURIScutTheme.reducedMotion

    val checkScale by animateFloatAsState(
        targetValue = if (state == StepState.DONE) 1f else 0.7f,
        animationSpec = if (reducedMotion) tween(0) else spring(
            dampingRatio = 0.5f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "chkScale$num"
    )

    val pulseAlpha = if (state == StepState.ACTIVE && !reducedMotion) {
        val inf = rememberInfiniteTransition(label = "pulse$num")
        val a by inf.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
            label = "pa$num"
        )
        a
    } else 1f

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            when (state) {
                StepState.DONE -> {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .scale(checkScale)
                            .clip(CircleShape)
                            .background(colors.success.copy(alpha = 0.20f))
                            .border(1.5.dp, colors.success, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Check, null, tint = colors.success, modifier = Modifier.size(14.dp))
                    }
                }
                StepState.ACTIVE -> {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .graphicsLayer { alpha = pulseAlpha }
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.18f))
                            .border(1.5.dp, colors.accent, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = colors.accent,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                StepState.PENDING -> {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceHighest)
                            .border(1.dp, colors.borderSubtle, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("$num", style = typography.mono.copy(fontSize = 10.sp), color = colors.textTertiary)
                    }
                }
            }

            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(26.dp)
                        .background(
                            if (state == StepState.DONE) colors.success.copy(alpha = 0.5f)
                            else colors.borderSubtle
                        )
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.padding(bottom = if (isLast) 0.dp else 8.dp)) {
            Text(
                text = title,
                style = typography.titleSmall.copy(
                    fontWeight = if (state == StepState.PENDING) FontWeight.Medium else FontWeight.SemiBold
                ),
                color = when (state) {
                    StepState.DONE -> colors.textPrimary
                    StepState.ACTIVE -> colors.accentLight
                    StepState.PENDING -> colors.textSecondary
                }
            )
            Text(
                text = detail,
                style = typography.caption,
                color = colors.textTertiary
            )
        }
    }
}

// ── Download & Validation Card ────────────────────────────────────────────────
@Composable
private fun DownloadFileCard(
    uiState: UpdateUiState,
    asset: ReleaseAsset,
    viewModel: UpdateViewModel,
    context: android.content.Context
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val animatedProgress by animateFloatAsState(
        uiState.downloadProgress.fraction, tween(280), label = "dlFraction"
    )

    AurisGlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.accentContainer)
                    .border(1.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Android, null, tint = colors.accentLight, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(asset.name, style = typography.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(AppUpdateManager.formatBytes(asset.sizeBytes), style = typography.mono, color = colors.textSecondary)
            }
        }

        Spacer(Modifier.height(14.dp))

        AnimatedContent(targetState = uiState.stage, label = "dlAction") { stage ->
            when (stage) {
                UpdateWorkflowStage.DOWNLOADING -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceHighest)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(animatedProgress)
                                    .clip(CircleShape)
                                    .background(Brush.horizontalGradient(listOf(colors.accent, colors.teal)))
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "${AppUpdateManager.formatBytes(uiState.downloadProgress.bytesDownloaded)} / ${AppUpdateManager.formatBytes(uiState.downloadProgress.totalBytes)}",
                                style = typography.mono,
                                color = colors.textSecondary
                            )
                            Text(
                                "${AppUpdateManager.formatBytes(uiState.downloadProgress.speedBytesPerSec)}/s",
                                style = typography.mono,
                                color = colors.teal
                            )
                        }
                        AurisGlassButton("Cancel", onClick = { viewModel.cancelDownload() }, modifier = Modifier.fillMaxWidth(), height = 44.dp)
                    }
                }
                UpdateWorkflowStage.VALIDATING -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = colors.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Verifying SHA-256 & signing certificate…", style = typography.bodySmall, color = colors.textSecondary)
                    }
                }
                UpdateWorkflowStage.READY_TO_INSTALL -> {
                    val v = uiState.validation
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (v != null) {
                            ValidationRow("File size verified", v.sizeMatches)
                            ValidationRow(
                                when (v.checksumStatus) {
                                    ChecksumStatus.VERIFIED -> "SHA-256 matches release checksum"
                                    ChecksumStatus.MISMATCH -> "SHA-256 MISMATCH — do not install"
                                    ChecksumStatus.NOT_PUBLISHED -> "SHA-256: ${v.sha256Hex.take(16)}…"
                                },
                                v.checksumStatus != ChecksumStatus.MISMATCH
                            )
                            ValidationRow(
                                if (!v.versionCodeCompatible) {
                                    "Version code (${v.archiveVersionCode ?: "?"}) is older than installed (${uiState.installedInfo.versionCode})"
                                } else {
                                    "Package: ${v.archivePackageName ?: "unreadable"} v${v.archiveVersionName ?: "?"}"
                                },
                                v.packageCompatible && v.versionCodeCompatible
                            )
                            ValidationRow(
                                when {
                                    !v.hasValidSignature -> "Unsigned APK — cannot install"
                                    !v.signatureMatchesInstalled -> "Different signing key — clean reinstall required"
                                    else -> "Signing certificate matches installed app"
                                },
                                v.hasValidSignature && v.signatureMatchesInstalled
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        if (v?.needsCleanReinstall == true) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.warning.copy(alpha = 0.12f))
                                    .border(1.dp, colors.warning.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Outlined.WarningAmber,
                                        contentDescription = "Signing key conflict",
                                        tint = colors.warning,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "One-time clean reinstall required",
                                        style = typography.labelLarge,
                                        color = colors.warning
                                    )
                                }
                                Text(
                                    text = "Android blocks overwriting an app signed with a different key. Save the APK to Downloads, uninstall this old build once, then tap the APK in Downloads to install.",
                                    style = typography.caption,
                                    color = colors.textSecondary
                                )
                                if (v.installedCertSha256 != null && v.archiveCertSha256 != null) {
                                    Text(
                                        text = "Installed key: ${v.installedCertSha256.take(8).uppercase()} · APK key: ${v.archiveCertSha256.take(8).uppercase()}",
                                        style = typography.mono,
                                        color = colors.textTertiary
                                    )
                                }
                                uiState.savedToDownloadsPath?.let { savedPath ->
                                    Text(
                                        text = "Saved to $savedPath — ready to uninstall & install.",
                                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.success
                                    )
                                }
                                uiState.saveApkError?.let { err ->
                                    Text(err, style = typography.caption, color = colors.error)
                                }
                            }
                            AurisGradientButton(
                                text = when {
                                    uiState.isSavingApk -> "Saving to Downloads…"
                                    uiState.savedToDownloadsPath != null -> "Saved to Downloads"
                                    else -> "1. Save APK to Downloads"
                                },
                                leadingIcon = if (uiState.savedToDownloadsPath != null) Icons.Outlined.CheckCircle else Icons.Outlined.SaveAlt,
                                enabled = !uiState.isSavingApk,
                                onClick = { viewModel.saveDownloadedApkToDownloads() },
                                modifier = Modifier.fillMaxWidth().testTag("updates_save_apk_button"),
                                height = 46.dp
                            )
                            AurisGlassButton(
                                text = "2. Uninstall current app",
                                leadingIcon = Icons.Outlined.DeleteOutline,
                                onClick = { AppUpdateManager.requestUninstallCurrentApp(context) },
                                modifier = Modifier.fillMaxWidth().testTag("updates_uninstall_button"),
                                height = 46.dp
                            )
                        } else if (!uiState.canInstallPackages) {
                            AurisGradientButton(
                                text = "Allow install permission",
                                onClick = { AppUpdateManager.openInstallPermissionSettings(context) },
                                modifier = Modifier.fillMaxWidth().testTag("updates_allow_install_button"),
                                height = 46.dp
                            )
                        } else {
                            AurisGradientButton(
                                text = "Install update",
                                leadingIcon = Icons.Outlined.InstallMobile,
                                enabled = v?.isReadyToInstall == true,
                                onClick = { uiState.downloadedFile?.let { AppUpdateManager.installApk(context, it) } },
                                modifier = Modifier.fillMaxWidth().testTag("updates_install_button"),
                                height = 46.dp
                            )
                        }
                    }
                }
                else -> {
                    AurisGradientButton(
                        text = if (uiState.versionComparison == VersionComparison.UPDATE_AVAILABLE) {
                            "Download ${uiState.latestRelease?.tagName ?: ""} APK"
                        } else "Download ${asset.name}",
                        leadingIcon = Icons.Outlined.FileDownload,
                        onClick = { viewModel.selectAndDownloadAsset(asset) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 46.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun ValidationRow(label: String, passed: Boolean) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (passed) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
            null,
            tint = if (passed) colors.success else colors.error,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(7.dp))
        Text(label, style = typography.caption, color = if (passed) colors.textPrimary else colors.error)
    }
}

@Composable
private fun InstalledBuildNotesCard(installed: InstalledAppInfo) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val notes = listOf(
        "New Gemini Token Balance & Limit Guard (DataStore): persists token usage and remaining balance across restarts, auto-resets daily (UTC), lets you choose budget presets (50K–2M), and blocks outgoing API calls automatically when the token limit is reached",
        "Live Paginated Gemini Model Sync & AI Studio: dynamically discovers active models from your verified API key, supports AI Timed Video Captions (អក្សររត់តាមវីដេអូ), AI Caption Translator, and automatic 429 model fallback",
        "Pro Creator Video Suite: Velocity Speed Curve Editor, GPU Chroma Key (Green/Blue Screen), 8-Channel HSL Selective Color & .cube 3D LUT Color Grading, and On-Device Auto-Cut Silences",
        "Audio Fade Studio & Segment Trimmer: smooth fade-in/fade-out envelopes, waveform trim handles, and exact YouTube/TikTok audio importing"
    )

    AurisGlassCard(
        cornerRadius = 24.dp,
        borderColor = colors.teal.copy(alpha = 0.45f),
        contentPadding = PaddingValues(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Installed v${installed.versionName}", style = typography.titleLarge, color = colors.textPrimary)
            Text(
                text = "Local build",
                style = typography.labelSmall,
                color = colors.teal,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.teal.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Push and tag v${installed.versionName} on GitHub (or run the Release workflow) to publish this version to GitHub Releases.",
            style = typography.caption,
            color = colors.textSecondary
        )
        NoteSection("What's new in v${installed.versionName}", Icons.Outlined.NewReleases, colors.accentLight, notes)
    }
}

@Composable
private fun ReleaseNotesCard(release: GitHubRelease) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography

    AurisGlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(18.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("What's new in ${release.tagName}", style = typography.titleLarge, color = colors.textPrimary)
            Text(release.formattedDate, style = typography.caption, color = colors.textTertiary)
        }

        Spacer(Modifier.height(10.dp))

        if (release.notes.hasAnySection()) {
            if (release.notes.whatsNew.isNotEmpty()) {
                NoteSection("What's new", Icons.Outlined.NewReleases, colors.accentLight, release.notes.whatsNew)
            }
            if (release.notes.bugFixes.isNotEmpty()) {
                NoteSection("Bug fixes", Icons.Outlined.BugReport, colors.teal, release.notes.bugFixes)
            }
            if (release.notes.improvements.isNotEmpty()) {
                NoteSection("Improvements", Icons.AutoMirrored.Outlined.TrendingUp, colors.info, release.notes.improvements)
            }
            if (release.notes.securityUpdates.isNotEmpty()) {
                NoteSection("Security", Icons.Outlined.Security, colors.warning, release.notes.securityUpdates)
            }
        } else {
            Text(
                release.notes.rawBody.ifBlank { "No release notes provided." },
                style = typography.bodySmall,
                color = colors.textSecondary
            )
        }
    }
}

@Composable
private fun NoteSection(title: String, icon: ImageVector, accent: Color, items: List<String>) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = accent, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(title, style = typography.labelLarge, color = accent)
    }
    Spacer(Modifier.height(4.dp))
    items.forEach { bullet ->
        Row(modifier = Modifier.padding(start = 18.dp, top = 3.dp)) {
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(Brush.radialGradient(listOf(colors.accent, colors.teal)))
            )
            Spacer(Modifier.width(8.dp))
            Text(bullet, style = typography.bodySmall, color = colors.textSecondary)
        }
    }
}

@Composable
private fun PreviousReleaseRow(release: GitHubRelease, context: android.content.Context) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    var expanded by remember { mutableStateOf(false) }

    AurisGlassCard(
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(15.dp),
        onClick = { expanded = !expanded }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("${release.name} (${release.tagName})", style = typography.titleSmall, color = colors.textPrimary)
                Text(release.formattedDate, style = typography.caption, color = colors.textTertiary)
            }
            Text("${release.assets.size} files", style = typography.mono, color = colors.accentLight)
            Spacer(Modifier.width(6.dp))
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                null,
                tint = colors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (release.notes.rawBody.isNotBlank()) {
                    Text(release.notes.rawBody, style = typography.bodySmall, color = colors.textSecondary)
                }
                AurisGlassButton(
                    text = "View on GitHub",
                    leadingIcon = Icons.AutoMirrored.Outlined.OpenInNew,
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    height = 42.dp
                )
            }
        }
    }
}
