package com.auriscut.app.ui.screens.updates

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auriscut.app.BuildConfig
import com.auriscut.app.R
import com.auriscut.app.engine.*
import com.auriscut.app.ui.theme.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class UpdateWorkflowStage(val stepNumber: Int, val label: String) {
    CHECKING(1, "Checking Latest Release"),
    COMPARED(2, "Version Detected"),
    DOWNLOADING(4, "Downloading APK"),
    VALIDATING(5, "Validating Package"),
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
        val granted = AppUpdateManager.canRequestPackageInstalls(getApplication())
        _uiState.update { it.copy(canInstallPackages = granted) }
    }

    fun checkLatestRelease() {
        viewModelScope.launch {
            val installed = AppUpdateManager.getInstalledAppInfo(getApplication())
            _uiState.update {
                it.copy(
                    installedInfo = installed,
                    stage = UpdateWorkflowStage.CHECKING,
                    error = null
                )
            }
            try {
                val all = AppUpdateManager.fetchReleases()
                val latest = all.firstOrNull { !it.isPrerelease } ?: all.firstOrNull()
                val history = if (latest != null) all.filter { it.id != latest.id } else emptyList()
                val comparison = if (latest != null) {
                    AppUpdateManager.compareVersions(latest.versionName, installed.versionName)
                } else {
                    VersionComparison.UP_TO_DATE
                }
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
                    error = null
                )
            }
            try {
                val file = AppUpdateManager.downloadAsset(getApplication(), asset) { progress ->
                    _uiState.update { s -> s.copy(downloadProgress = progress) }
                }
                _uiState.update {
                    it.copy(stage = UpdateWorkflowStage.VALIDATING, downloadedFile = file)
                }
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
                _uiState.update {
                    it.copy(
                        stage = UpdateWorkflowStage.ERROR,
                        error = "Download or validation error: ${e.message}"
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        _uiState.update { it.copy(stage = UpdateWorkflowStage.COMPARED) }
    }
}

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
    val clipboard = LocalClipboardManager.current

    var statusToast by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshInstallPermission()
    }

    Column(
        modifier = Modifier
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
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = colors.textSecondary)
            }
            Column(Modifier.weight(1f)) {
                Text("Updates & Releases", style = typography.headlineMedium, color = colors.textPrimary)
                Text(BuildConfig.GITHUB_REPO_URL, style = typography.caption, color = colors.accentLight, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(
                onClick = { viewModel.checkLatestRelease() },
                enabled = uiState.stage != UpdateWorkflowStage.CHECKING && uiState.stage != UpdateWorkflowStage.DOWNLOADING
            ) {
                Icon(Icons.Outlined.Refresh, "Refresh", tint = colors.accentLight)
            }
        }
        HorizontalDivider(color = colors.borderSubtle)

        AnimatedVisibility(visible = statusToast != null) {
            Text(
                text = statusToast.orEmpty(),
                style = typography.caption,
                color = colors.teal,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.tealContainer)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Version & Workflow Status Hero Card
            item {
                UpdateHeroCard(
                    uiState = uiState,
                    onOpenRepo = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.GITHUB_REPO_URL)))
                    },
                    onCopyRepo = {
                        clipboard.setText(AnnotatedString(BuildConfig.GITHUB_REPO_URL))
                        statusToast = "Copied repository URL"
                    },
                    onCheckAgain = { viewModel.checkLatestRelease() },
                    colors = colors,
                    typography = typography
                )
            }

            // 2. 6-Step Workflow Pipeline Stepper
            item {
                WorkflowStepperCard(uiState = uiState, colors = colors, typography = typography)
            }

            // 3. Download Progress / Validation / Install Controls
            item {
                DownloadAndInstallCard(
                    uiState = uiState,
                    onDownloadRecommended = {
                        uiState.selectedAsset?.let { viewModel.selectAndDownloadAsset(it) }
                    },
                    onCancelDownload = { viewModel.cancelDownload() },
                    onGrantPermission = {
                        AppUpdateManager.openInstallPermissionSettings(context)
                    },
                    onRefreshPermission = { viewModel.refreshInstallPermission() },
                    onInstall = {
                        uiState.downloadedFile?.let { file ->
                            AppUpdateManager.installApk(context, file)
                        }
                    },
                    colors = colors,
                    typography = typography
                )
            }

            // 4. Structured Release Notes (What's New / Bug Fixes / Improvements / Security Updates)
            uiState.latestRelease?.let { latest ->
                item {
                    ReleaseNotesCard(
                        release = latest,
                        colors = colors,
                        typography = typography
                    )
                }

                // 5. Available Download Files & Direct APK Links
                item {
                    AvailableAssetsCard(
                        release = latest,
                        selectedAsset = uiState.selectedAsset,
                        onDownloadAsset = { asset -> viewModel.selectAndDownloadAsset(asset) },
                        onOpenAssetUrl = { url ->
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        },
                        onCopyAssetUrl = { url ->
                            clipboard.setText(AnnotatedString(url))
                            statusToast = "Copied download URL"
                        },
                        colors = colors,
                        typography = typography
                    )
                }
            }

            // 6. Previous Release History
            if (uiState.previousReleases.isNotEmpty()) {
                item {
                    Text(
                        "PREVIOUS RELEASE HISTORY (${uiState.previousReleases.size})",
                        style = typography.labelMedium,
                        color = colors.textTertiary
                    )
                }
                items(uiState.previousReleases, key = { it.id }) { past ->
                    PreviousReleaseCard(
                        release = past,
                        onOpenUrl = { url ->
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        },
                        onDownloadApk = { apk -> viewModel.selectAndDownloadAsset(apk) },
                        colors = colors,
                        typography = typography
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateHeroCard(
    uiState: UpdateUiState,
    onOpenRepo: () -> Unit,
    onCopyRepo: () -> Unit,
    onCheckAgain: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val latest = uiState.latestRelease
    val statusBadgeColor = when {
        uiState.stage == UpdateWorkflowStage.CHECKING -> colors.info
        uiState.stage == UpdateWorkflowStage.ERROR -> colors.error
        uiState.versionComparison == VersionComparison.UPDATE_AVAILABLE -> colors.accent
        else -> colors.teal
    }
    val statusLabel = when {
        uiState.stage == UpdateWorkflowStage.CHECKING -> "Checking GitHub…"
        uiState.stage == UpdateWorkflowStage.ERROR -> "Check Failed"
        uiState.versionComparison == VersionComparison.UPDATE_AVAILABLE -> "Update Available"
        uiState.versionComparison == VersionComparison.AHEAD_OF_REMOTE -> "Local Dev Build"
        else -> "Up to Date"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, statusBadgeColor.copy(alpha = 0.45f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.auriscut_logo),
                    contentDescription = "AURIScut Logo",
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("AURIScut App Updater", style = typography.titleMedium, color = colors.textPrimary)
                    Text(
                        "Installed: v${uiState.installedInfo.versionName} (code ${uiState.installedInfo.versionCode})",
                        style = typography.caption,
                        color = colors.textSecondary
                    )
                    if (latest != null) {
                        Text(
                            "Latest: ${latest.tagName} · ${latest.formattedDate}",
                            style = typography.caption,
                            color = colors.accentLight
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(statusBadgeColor.copy(alpha = 0.16f))
                        .border(1.dp, statusBadgeColor.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(statusLabel, style = typography.labelSmall, color = statusBadgeColor)
                }
            }

            if (uiState.error != null) {
                Text(uiState.error, style = typography.bodySmall, color = colors.error)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onOpenRepo,
                    border = BorderStroke(1.dp, colors.border),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, modifier = Modifier.size(15.dp), tint = colors.accentLight)
                    Spacer(Modifier.width(5.dp))
                    Text("GitHub Repo", style = typography.labelSmall, color = colors.textPrimary)
                }
                OutlinedButton(
                    onClick = onCopyRepo,
                    border = BorderStroke(1.dp, colors.border),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(15.dp), tint = colors.textSecondary)
                }
                Button(
                    onClick = onCheckAgain,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Check Now", style = typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun WorkflowStepperCard(
    uiState: UpdateUiState,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val steps = listOf(
        1 to "Check Latest Release",
        2 to "Version Detection",
        3 to "Release Notes",
        4 to "Download APK Asset",
        5 to "Update Validation (SHA-256 & Cert)",
        6 to "Install Update"
    )
    val stage = uiState.stage
    val completedUpTo = when (stage) {
        UpdateWorkflowStage.CHECKING -> 0
        UpdateWorkflowStage.COMPARED -> 3
        UpdateWorkflowStage.DOWNLOADING -> 3
        UpdateWorkflowStage.VALIDATING -> 4
        UpdateWorkflowStage.READY_TO_INSTALL -> if (uiState.validation?.isReadyToInstall == true) 5 else 4
        UpdateWorkflowStage.ERROR -> 0
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("UPDATE WORKFLOW PIPELINE", style = typography.labelMedium, color = colors.textTertiary)
            steps.forEach { (num, title) ->
                val done = num <= completedUpTo && uiState.latestRelease != null
                val active = (stage == UpdateWorkflowStage.CHECKING && num == 1) ||
                    (stage == UpdateWorkflowStage.DOWNLOADING && num == 4) ||
                    (stage == UpdateWorkflowStage.VALIDATING && num == 5) ||
                    (stage == UpdateWorkflowStage.READY_TO_INSTALL && num == 6)

                val tint = when {
                    done -> colors.teal
                    active -> colors.accentLight
                    else -> colors.textTertiary
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(tint.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (done) {
                            Icon(Icons.Outlined.Check, null, tint = tint, modifier = Modifier.size(13.dp))
                        } else if (active) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = tint, modifier = Modifier.size(12.dp))
                        } else {
                            Text("$num", style = typography.caption, color = tint)
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = title,
                        style = typography.bodySmall,
                        color = if (done || active) colors.textPrimary else colors.textTertiary
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadAndInstallCard(
    uiState: UpdateUiState,
    onDownloadRecommended: () -> Unit,
    onCancelDownload: () -> Unit,
    onGrantPermission: () -> Unit,
    onRefreshPermission: () -> Unit,
    onInstall: () -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    val asset = uiState.selectedAsset ?: return
    val animatedProgress by animateFloatAsState(
        targetValue = uiState.downloadProgress.fraction,
        animationSpec = tween(200),
        label = "dlProgress"
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = colors.surfaceElevated),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, colors.border)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.SystemUpdate, null, tint = colors.accentLight, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(asset.name, style = typography.titleSmall, color = colors.textPrimary)
                    Text(
                        "Target size: ${AppUpdateManager.formatBytes(asset.sizeBytes)}",
                        style = typography.caption,
                        color = colors.textTertiary
                    )
                }
            }

            AnimatedContent(targetState = uiState.stage, label = "dlStage") { stage ->
                when (stage) {
                    UpdateWorkflowStage.DOWNLOADING -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                color = colors.accent,
                                trackColor = colors.surface,
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "${AppUpdateManager.formatBytes(uiState.downloadProgress.bytesDownloaded)} / ${AppUpdateManager.formatBytes(uiState.downloadProgress.totalBytes)}",
                                    style = typography.caption,
                                    color = colors.textSecondary
                                )
                                Text(
                                    "${AppUpdateManager.formatBytes(uiState.downloadProgress.speedBytesPerSec)}/s",
                                    style = typography.caption,
                                    color = colors.teal
                                )
                            }
                            OutlinedButton(
                                onClick = onCancelDownload,
                                border = BorderStroke(1.dp, colors.error.copy(0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Cancel Download", color = colors.error)
                            }
                        }
                    }

                    UpdateWorkflowStage.VALIDATING -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = colors.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Verifying SHA-256 checksum & APK signature…", style = typography.bodySmall, color = colors.textSecondary)
                        }
                    }

                    UpdateWorkflowStage.READY_TO_INSTALL -> {
                        val v = uiState.validation
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (v != null) {
                                ValidationRow("File size integrity", v.sizeMatches, colors, typography)
                                ValidationRow(
                                    when (v.checksumStatus) {
                                        ChecksumStatus.VERIFIED -> "SHA-256 verified against release checksum"
                                        ChecksumStatus.MISMATCH -> "SHA-256 MISMATCH!"
                                        ChecksumStatus.NOT_PUBLISHED -> "SHA-256 computed: ${v.sha256Hex.take(16)}…"
                                    },
                                    v.checksumStatus != ChecksumStatus.MISMATCH,
                                    colors,
                                    typography
                                )
                                ValidationRow(
                                    "Package: ${v.archivePackageName ?: "unreadable"} v${v.archiveVersionName ?: "?"}",
                                    v.packageCompatible,
                                    colors,
                                    typography
                                )
                                ValidationRow(
                                    if (v.hasValidSignature) "Signing certificate verified" else "Unsigned APK (cannot install directly)",
                                    v.hasValidSignature,
                                    colors,
                                    typography
                                )
                            }

                            if (!uiState.canInstallPackages) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = onGrantPermission,
                                        colors = ButtonDefaults.buttonColors(containerColor = colors.warning),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Allow Install Permission", color = Color.Black, style = typography.labelSmall)
                                    }
                                    OutlinedButton(onClick = onRefreshPermission, shape = RoundedCornerShape(10.dp)) {
                                        Text("Recheck", style = typography.labelSmall)
                                    }
                                }
                            } else {
                                Button(
                                    onClick = onInstall,
                                    enabled = v?.isReadyToInstall == true,
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.teal),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Outlined.InstallMobile, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Install Update", color = Color.Black, style = typography.labelLarge)
                                }
                            }
                        }
                    }

                    else -> {
                        Button(
                            onClick = onDownloadRecommended,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.FileDownload, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (uiState.versionComparison == VersionComparison.UPDATE_AVAILABLE)
                                    "Download ${uiState.latestRelease?.tagName ?: ""} APK"
                                else
                                    "Download ${asset.name}",
                                style = typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ValidationRow(label: String, passed: Boolean, colors: AURISColorScheme, typography: AURISTypography) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (passed) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = if (passed) colors.teal else colors.error,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(label, style = typography.caption, color = if (passed) colors.textPrimary else colors.error)
    }
}

@Composable
private fun ReleaseNotesCard(
    release: GitHubRelease,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("RELEASE NOTES (${release.tagName})", style = typography.labelMedium, color = colors.textTertiary)
                Text(release.formattedDate, style = typography.caption, color = colors.textSecondary)
            }

            if (release.notes.hasAnySection()) {
                if (release.notes.whatsNew.isNotEmpty()) {
                    NoteSection("What's New", Icons.Outlined.NewReleases, colors.accentLight, release.notes.whatsNew, colors, typography)
                }
                if (release.notes.bugFixes.isNotEmpty()) {
                    NoteSection("Bug Fixes", Icons.Outlined.BugReport, colors.teal, release.notes.bugFixes, colors, typography)
                }
                if (release.notes.improvements.isNotEmpty()) {
                    NoteSection("Improvements", Icons.AutoMirrored.Outlined.TrendingUp, colors.info, release.notes.improvements, colors, typography)
                }
                if (release.notes.securityUpdates.isNotEmpty()) {
                    NoteSection("Security Updates", Icons.Outlined.Security, colors.warning, release.notes.securityUpdates, colors, typography)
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
}

@Composable
private fun NoteSection(
    title: String,
    icon: ImageVector,
    accent: Color,
    items: List<String>,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceElevated)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(title, style = typography.titleSmall, color = accent)
        }
        items.forEach { bullet ->
            Text("• $bullet", style = typography.caption, color = colors.textPrimary)
        }
    }
}

@Composable
private fun AvailableAssetsCard(
    release: GitHubRelease,
    selectedAsset: ReleaseAsset?,
    onDownloadAsset: (ReleaseAsset) -> Unit,
    onOpenAssetUrl: (String) -> Unit,
    onCopyAssetUrl: (String) -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("AVAILABLE DOWNLOAD FILES (${release.assets.size})", style = typography.labelMedium, color = colors.textTertiary)
            if (release.assets.isEmpty()) {
                Text("No downloadable assets attached to ${release.tagName}.", style = typography.caption, color = colors.textTertiary)
            } else {
                release.assets.forEach { asset ->
                    val isSelected = selectedAsset?.name == asset.name
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) colors.accentContainer else colors.surfaceElevated)
                            .border(1.dp, if (isSelected) colors.accent else colors.borderSubtle, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (asset.isApk) Icons.Outlined.Android else Icons.Outlined.VerifiedUser,
                            null,
                            tint = if (asset.isApk) colors.teal else colors.warning,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(asset.name, style = typography.labelLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${AppUpdateManager.formatBytes(asset.sizeBytes)} · ${asset.downloadCount} downloads",
                                style = typography.caption,
                                color = colors.textSecondary
                            )
                        }
                        IconButton(onClick = { onCopyAssetUrl(asset.downloadUrl) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Outlined.ContentCopy, "Copy link", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { onOpenAssetUrl(asset.downloadUrl) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open link", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                        if (asset.isApk) {
                            IconButton(onClick = { onDownloadAsset(asset) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Outlined.FileDownload, "Download & Validate", tint = colors.accentLight, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviousReleaseCard(
    release: GitHubRelease,
    onOpenUrl: (String) -> Unit,
    onDownloadApk: (ReleaseAsset) -> Unit,
    colors: AURISColorScheme,
    typography: AURISTypography
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${release.name} (${release.tagName})", style = typography.titleSmall, color = colors.textPrimary)
                    Text(release.formattedDate, style = typography.caption, color = colors.textTertiary)
                }
                Text("${release.assets.size} files", style = typography.caption, color = colors.accentLight)
                Spacer(Modifier.width(6.dp))
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    null,
                    tint = colors.textSecondary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                    if (release.notes.rawBody.isNotBlank()) {
                        Text(release.notes.rawBody, style = typography.caption, color = colors.textSecondary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onOpenUrl(release.htmlUrl) }, shape = RoundedCornerShape(8.dp)) {
                            Text("View Release", style = typography.labelSmall)
                        }
                        release.assets.firstOrNull { it.isApk }?.let { apk ->
                            OutlinedButton(onClick = { onDownloadApk(apk) }, shape = RoundedCornerShape(8.dp)) {
                                Text("Get ${apk.name}", style = typography.labelSmall, color = colors.accentLight)
                            }
                        }
                    }
                }
            }
        }
    }
}
