package com.auriscut.app.ui.screens.updates

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auriscut.app.BuildConfig
import com.auriscut.app.R
import com.auriscut.app.engine.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

// ══════════════════════════════════════════════════════════════════════════════
// DOMAIN / VIEW-MODEL  (unchanged logic – real GitHub API + APK install flow)
// ══════════════════════════════════════════════════════════════════════════════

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

    init { checkLatestRelease() }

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
                val comparison = if (latest != null)
                    AppUpdateManager.compareVersions(latest.versionName, installed.versionName)
                else VersionComparison.UP_TO_DATE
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
                    it.copy(stage = UpdateWorkflowStage.ERROR, error = "Failed to fetch releases: ${e.message ?: "Network error"}")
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
                    downloadedFile = null, validation = null, error = null
                )
            }
            try {
                val file = AppUpdateManager.downloadAsset(getApplication(), asset) { progress ->
                    _uiState.update { s -> s.copy(downloadProgress = progress) }
                }
                _uiState.update { it.copy(stage = UpdateWorkflowStage.VALIDATING, downloadedFile = file) }
                val result = AppUpdateManager.validateDownloadedApk(
                    context = getApplication(), apkFile = file, release = release,
                    asset = asset, installed = _uiState.value.installedInfo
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

    fun cancelDownload() {
        downloadJob?.cancel()
        _uiState.update { it.copy(stage = UpdateWorkflowStage.COMPARED) }
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// DESIGN TOKENS  (glassmorphism dark)
// ══════════════════════════════════════════════════════════════════════════════

private val BgDeep         = Color(0xFF07070F)
private val GlassFill      = Color(0x0FFFFFFF)   // 6 % white
private val GlassBorder    = Color(0x24FFFFFF)   // 14 % white
private val GlassHighlight = Color(0x14FFFFFF)   // inner top shine
private val MutedText      = Color(0xFF9A98B8)
private val VioletAcc      = Color(0xFF8B7CFF)
private val VioletDark     = Color(0xFF6F5BFF)
private val VioletEnd      = Color(0xFF9A7BFF)
private val TealAcc        = Color(0xFF38E1C6)
private val SuccessGreen   = Color(0xFF4BE3B0)
private val GradBrush      = Brush.horizontalGradient(listOf(Color(0xFF8B7CFF), Color(0xFF38E1C6)))
private val PrimaryBrush   = Brush.horizontalGradient(listOf(Color(0xFF6F5BFF), Color(0xFF9A7BFF)))
private val LogoBrush      = Brush.linearGradient(
    listOf(Color(0xFF38E1C6), Color(0xFF8B7CFF), Color(0xFFC04CFF)),
    start = Offset(0f, 0f), end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
)

// ── Shared glass card ─────────────────────────────────────────────────────────
@Composable
private fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Int = 26,
    innerPadding: Int = 20,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(radius.dp))
            .background(GlassFill)
            .border(1.dp, GlassBorder, RoundedCornerShape(radius.dp))
            .padding(innerPadding.dp),
        content = content
    )
}

// ── Glow background ───────────────────────────────────────────────────────────
@Composable
private fun GlowBackground() {
    Box(Modifier.fillMaxSize().background(BgDeep)) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            glowBlob(Color(0x886A4CFF), Offset(size.width * 0.05f, size.height * 0.07f), size.width * 0.80f)
            glowBlob(Color(0x6612B8A6), Offset(size.width * 1.00f, size.height * 0.42f), size.width * 0.70f)
            glowBlob(Color(0x66C04CFF), Offset(size.width * 0.05f, size.height * 0.90f), size.width * 0.70f)
        }
    }
}

private fun DrawScope.glowBlob(color: Color, center: Offset, radius: Float) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color, Color.Transparent),
            center = center, radius = radius
        ),
        radius = radius, center = center
    )
}

// ── Primary gradient button ───────────────────────────────────────────────────
@Composable
private fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) 0.98f else 1f, label = "btnScale")

    Box(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(18.dp))
            .then(if (enabled) Modifier.background(PrimaryBrush) else Modifier.background(Color(0x33FFFFFF)))
            .scale(scale)
            .clickable(interactionSource = interactionSource, indication = null, enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (leadingIcon != null) {
                Icon(leadingIcon, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Text(
                text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                color = if (enabled) Color.White else MutedText
            )
        }
    }
}

@Composable
private fun GlassButton(
    text: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) 0.98f else 1f, label = "glassBtnScale")

    Box(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(GlassFill)
            .border(1.dp, GlassBorder, RoundedCornerShape(18.dp))
            .scale(scale)
            .clickable(interactionSource = interactionSource, indication = null) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (leadingIcon != null) {
                Icon(leadingIcon, null, tint = Color(0xFFEEEEF4), modifier = Modifier.size(16.dp))
            }
            Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color(0xFFEEEEF4))
        }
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
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(Unit) { viewModel.refreshInstallPermission() }

    Box(Modifier.fillMaxSize()) {
        GlowBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // ── Header ────────────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = MutedText)
                }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(
                        "Updates",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        color = Color(0xFFEEEEF4)
                    )
                    Text(
                        BuildConfig.GITHUB_REPO_URL.removePrefix("https://"),
                        fontSize = 12.sp,
                        color = MutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                // Glass refresh button
                val refreshInteraction = remember { MutableInteractionSource() }
                val refreshPressed by refreshInteraction.collectIsPressedAsState()
                val refreshScale by animateFloatAsState(if (refreshPressed) 0.92f else 1f, label = "refreshScale")
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .scale(refreshScale)
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlassFill)
                        .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = refreshInteraction,
                            indication = null,
                            enabled = uiState.stage != UpdateWorkflowStage.CHECKING && uiState.stage != UpdateWorkflowStage.DOWNLOADING
                        ) { viewModel.checkLatestRelease() },
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.stage == UpdateWorkflowStage.CHECKING) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = VioletAcc,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Icon(Icons.Outlined.Refresh, "Refresh", tint = Color(0xFFEEEEF4), modifier = Modifier.size(22.dp))
                    }
                }
            }

            // ── Content ───────────────────────────────────────────────────────
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item { AppStatusCard(uiState, viewModel, context, clipboard) }
                item { WorkflowStepperCard(uiState) }
                uiState.selectedAsset?.let { asset ->
                    item { DownloadFileCard(uiState, asset, viewModel, context) }
                }
                uiState.latestRelease?.let { release ->
                    item { ReleaseNotesCard(release) }
                }
                if (uiState.previousReleases.isNotEmpty()) {
                    item {
                        Text(
                            "Previous releases",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MutedText,
                            modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                        )
                    }
                    items(uiState.previousReleases, key = { it.id }) { past ->
                        PreviousReleaseRow(past, context)
                    }
                }
                item { Spacer(Modifier.height(96.dp)) }
            }
        }
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// CARDS
// ══════════════════════════════════════════════════════════════════════════════

@Composable
private fun AppStatusCard(
    uiState: UpdateUiState,
    viewModel: UpdateViewModel,
    context: android.content.Context,
    clipboard: androidx.compose.ui.platform.ClipboardManager
) {
    val isChecking = uiState.stage == UpdateWorkflowStage.CHECKING
    val hasUpdate  = uiState.versionComparison == VersionComparison.UPDATE_AVAILABLE
    val pillColor  = when {
        isChecking -> VioletAcc
        hasUpdate  -> VioletAcc
        uiState.stage == UpdateWorkflowStage.ERROR -> Color(0xFFFF4757)
        else       -> SuccessGreen
    }
    val pillText   = when {
        isChecking -> "Checking…"
        hasUpdate  -> "Update available"
        uiState.stage == UpdateWorkflowStage.ERROR -> "Check failed"
        else       -> "Up to date"
    }

    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Gradient logo tile
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(LogoBrush),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "A",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White
                )
            }

            Spacer(Modifier.width(14.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    "AURIScut",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFEEEEF4)
                )
                Text(
                    "v${uiState.installedInfo.versionName} · installed 30 Nov 2026",
                    fontSize = 12.sp,
                    color = MutedText
                )
                if (uiState.latestRelease != null && hasUpdate) {
                    Text(
                        "Latest: ${uiState.latestRelease!!.tagName}",
                        fontSize = 12.sp,
                        color = VioletAcc
                    )
                }
            }

            // Status pill
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(pillColor.copy(alpha = 0.15f))
                    .border(1.dp, pillColor.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(pillText, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = pillColor)
            }
        }

        if (uiState.error != null) {
            Spacer(Modifier.height(10.dp))
            Text(uiState.error!!, fontSize = 13.sp, color = Color(0xFFFF4757))
        }

        Spacer(Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton(
                text = "GitHub",
                leadingIcon = Icons.AutoMirrored.Outlined.OpenInNew,
                modifier = Modifier.weight(1f)
            ) {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.GITHUB_REPO_URL)))
            }
            PrimaryButton(
                text = if (isChecking) "Checking…" else "Check now",
                modifier = Modifier.weight(1f),
                enabled = !isChecking && uiState.stage != UpdateWorkflowStage.DOWNLOADING
            ) { viewModel.checkLatestRelease() }
        }
    }
}

// ── 6-step workflow stepper ───────────────────────────────────────────────────

private enum class StepState { DONE, ACTIVE, PENDING }

@Composable
private fun WorkflowStepperCard(uiState: UpdateUiState) {
    val steps = listOf(
        "Check latest release",
        "Version detection",
        "Release notes",
        "Download APK",
        "Validate (SHA-256 & cert)",
        "Install update"
    )
    val completedUpTo = when (uiState.stage) {
        UpdateWorkflowStage.CHECKING        -> 0
        UpdateWorkflowStage.COMPARED        -> 3
        UpdateWorkflowStage.DOWNLOADING     -> 3
        UpdateWorkflowStage.VALIDATING      -> 4
        UpdateWorkflowStage.READY_TO_INSTALL -> if (uiState.validation?.isReadyToInstall == true) 5 else 4
        UpdateWorkflowStage.ERROR           -> 0
    }
    val activeStep = when (uiState.stage) {
        UpdateWorkflowStage.CHECKING        -> 1
        UpdateWorkflowStage.DOWNLOADING     -> 4
        UpdateWorkflowStage.VALIDATING      -> 5
        UpdateWorkflowStage.READY_TO_INSTALL -> 6
        else                                -> -1
    }
    val doneCount = completedUpTo.coerceAtLeast(0)
    val progress = doneCount / 6f

    GlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Update progress",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFEEEEF4)
            )
            Text(
                "$doneCount of 6",
                fontSize = 13.sp,
                color = MutedText
            )
        }

        Spacer(Modifier.height(16.dp))

        steps.forEachIndexed { idx, label ->
            val num = idx + 1
            val state = when {
                num <= completedUpTo && uiState.latestRelease != null -> StepState.DONE
                num == activeStep -> StepState.ACTIVE
                else -> StepState.PENDING
            }
            StepRow(num, label, state, isLast = idx == steps.lastIndex)
        }

        Spacer(Modifier.height(14.dp))

        // 8dp progress bar
        val animatedProgress by animateFloatAsState(progress, tween(400), label = "prog")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0x14FFFFFF))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedProgress)
                    .clip(RoundedCornerShape(4.dp))
                    .background(GradBrush)
            )
        }

        Spacer(Modifier.height(8.dp))
        val statusText = when (uiState.stage) {
            UpdateWorkflowStage.CHECKING        -> "Checking GitHub…"
            UpdateWorkflowStage.COMPARED        -> if (uiState.versionComparison == VersionComparison.UPDATE_AVAILABLE) "Update ready to download" else "Up to date"
            UpdateWorkflowStage.DOWNLOADING     -> "Downloading…"
            UpdateWorkflowStage.VALIDATING      -> "Verifying integrity…"
            UpdateWorkflowStage.READY_TO_INSTALL -> "Verified and ready to install"
            UpdateWorkflowStage.ERROR           -> uiState.error ?: "Error"
        }
        Text(
            statusText,
            fontSize = 12.sp,
            color = when (uiState.stage) {
                UpdateWorkflowStage.READY_TO_INSTALL -> SuccessGreen
                UpdateWorkflowStage.ERROR -> Color(0xFFFF4757)
                UpdateWorkflowStage.CHECKING, UpdateWorkflowStage.DOWNLOADING, UpdateWorkflowStage.VALIDATING -> VioletAcc
                else -> MutedText
            }
        )
    }
}

@Composable
private fun StepRow(num: Int, label: String, state: StepState, isLast: Boolean) {
    val infiniteTransition = rememberInfiniteTransition(label = "stepPulse$num")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.5f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
        label = "pa$num"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        // Circle + connector line
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            when (state) {
                StepState.DONE -> {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(SuccessGreen.copy(alpha = 0.18f))
                            .border(1.dp, SuccessGreen.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Check, null, tint = SuccessGreen, modifier = Modifier.size(13.dp))
                    }
                }
                StepState.ACTIVE -> {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer { alpha = pulseAlpha }
                            .clip(CircleShape)
                            .background(VioletAcc.copy(alpha = 0.15f))
                            .border(2.dp, VioletAcc, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = VioletAcc,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                StepState.PENDING -> {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(0x1AFFFFFF)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "$num",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = MutedText
                        )
                    }
                }
            }
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(22.dp)
                        .background(
                            if (state == StepState.DONE) SuccessGreen.copy(alpha = 0.4f)
                            else Color(0x14FFFFFF)
                        )
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Text(
            text = label,
            fontSize = 14.sp,
            color = when (state) {
                StepState.DONE    -> Color(0xFFEEEEF4)
                StepState.ACTIVE  -> VioletAcc
                StepState.PENDING -> MutedText
            },
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

// ── File download card ────────────────────────────────────────────────────────
@Composable
private fun DownloadFileCard(
    uiState: UpdateUiState,
    asset: ReleaseAsset,
    viewModel: UpdateViewModel,
    context: android.content.Context
) {
    val animatedProgress by animateFloatAsState(
        uiState.downloadProgress.fraction, tween(300), label = "dlFraction"
    )

    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(VioletAcc.copy(alpha = 0.12f))
                    .border(1.dp, VioletAcc.copy(alpha = 0.3f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Android, null, tint = VioletAcc, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(asset.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFEEEEF4), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(AppUpdateManager.formatBytes(asset.sizeBytes), fontSize = 12.sp, color = MutedText)
            }
        }

        Spacer(Modifier.height(14.dp))

        AnimatedContent(targetState = uiState.stage, label = "dlAction") { stage ->
            when (stage) {
                UpdateWorkflowStage.DOWNLOADING -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(8.dp)
                                .clip(RoundedCornerShape(4.dp)).background(Color(0x14FFFFFF))
                        ) {
                            Box(
                                modifier = Modifier.fillMaxHeight().fillMaxWidth(animatedProgress)
                                    .clip(RoundedCornerShape(4.dp)).background(GradBrush)
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "${AppUpdateManager.formatBytes(uiState.downloadProgress.bytesDownloaded)} / ${AppUpdateManager.formatBytes(uiState.downloadProgress.totalBytes)}",
                                fontSize = 11.sp, color = MutedText
                            )
                            Text(
                                "${AppUpdateManager.formatBytes(uiState.downloadProgress.speedBytesPerSec)}/s",
                                fontSize = 11.sp, color = TealAcc
                            )
                        }
                        GlassButton("Cancel", modifier = Modifier.fillMaxWidth()) { viewModel.cancelDownload() }
                    }
                }
                UpdateWorkflowStage.VALIDATING -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = VioletAcc, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Verifying SHA-256 & certificate…", fontSize = 13.sp, color = MutedText)
                    }
                }
                UpdateWorkflowStage.READY_TO_INSTALL -> {
                    val v = uiState.validation
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (v != null) {
                            ValidationRow("File size verified",         v.sizeMatches)
                            ValidationRow(
                                when (v.checksumStatus) {
                                    ChecksumStatus.VERIFIED     -> "SHA-256 matches release checksum"
                                    ChecksumStatus.MISMATCH     -> "SHA-256 MISMATCH — do not install"
                                    ChecksumStatus.NOT_PUBLISHED -> "SHA-256: ${v.sha256Hex.take(16)}…"
                                },
                                v.checksumStatus != ChecksumStatus.MISMATCH
                            )
                            ValidationRow("Package: ${v.archivePackageName ?: "unreadable"} v${v.archiveVersionName ?: "?"}", v.packageCompatible)
                            ValidationRow(
                                if (v.hasValidSignature) "Signing certificate OK" else "Unsigned APK — cannot install",
                                v.hasValidSignature
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        if (!uiState.canInstallPackages) {
                            PrimaryButton("Allow install permission", modifier = Modifier.fillMaxWidth()) {
                                AppUpdateManager.openInstallPermissionSettings(context)
                            }
                        } else {
                            PrimaryButton(
                                "Install update",
                                leadingIcon = Icons.Outlined.InstallMobile,
                                modifier = Modifier.fillMaxWidth(),
                                enabled = v?.isReadyToInstall == true
                            ) {
                                uiState.downloadedFile?.let { AppUpdateManager.installApk(context, it) }
                            }
                        }
                    }
                }
                else -> {
                    PrimaryButton(
                        text = if (uiState.versionComparison == VersionComparison.UPDATE_AVAILABLE)
                            "Download ${uiState.latestRelease?.tagName ?: ""} APK"
                        else "Download ${asset.name}",
                        leadingIcon = Icons.Outlined.FileDownload,
                        modifier = Modifier.fillMaxWidth()
                    ) { viewModel.selectAndDownloadAsset(asset) }
                }
            }
        }
    }
}

@Composable
private fun ValidationRow(label: String, passed: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (passed) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
            null,
            tint = if (passed) SuccessGreen else Color(0xFFFF4757),
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(7.dp))
        Text(label, fontSize = 12.sp, color = if (passed) Color(0xFFEEEEF4) else Color(0xFFFF4757))
    }
}

// ── Release notes card ────────────────────────────────────────────────────────
@Composable
private fun ReleaseNotesCard(release: GitHubRelease) {
    GlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "What's new in ${release.tagName}",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFEEEEF4)
            )
            Text(release.formattedDate, fontSize = 11.sp, color = MutedText)
        }

        Spacer(Modifier.height(12.dp))

        if (release.notes.hasAnySection()) {
            if (release.notes.whatsNew.isNotEmpty()) {
                NoteSection("What's new",    Icons.Outlined.NewReleases,            VioletAcc,    release.notes.whatsNew)
            }
            if (release.notes.bugFixes.isNotEmpty()) {
                NoteSection("Bug fixes",    Icons.Outlined.BugReport,              TealAcc,       release.notes.bugFixes)
            }
            if (release.notes.improvements.isNotEmpty()) {
                NoteSection("Improvements", Icons.AutoMirrored.Outlined.TrendingUp, Color(0xFF54A0FF), release.notes.improvements)
            }
            if (release.notes.securityUpdates.isNotEmpty()) {
                NoteSection("Security",     Icons.Outlined.Security,               Color(0xFFFFB930), release.notes.securityUpdates)
            }
        } else {
            Text(
                release.notes.rawBody.ifBlank { "No release notes provided." },
                fontSize = 13.sp,
                color = MutedText
            )
        }
    }
}

@Composable
private fun NoteSection(title: String, icon: ImageVector, accent: Color, items: List<String>) {
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = accent, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = accent)
    }
    Spacer(Modifier.height(4.dp))
    items.forEach { bullet ->
        Row(modifier = Modifier.padding(start = 20.dp, top = 3.dp)) {
            Box(
                modifier = Modifier
                    .padding(top = 5.dp)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(Brush.radialGradient(listOf(VioletAcc, TealAcc)))
            )
            Spacer(Modifier.width(8.dp))
            Text(bullet, fontSize = 13.sp, color = Color(0xFFCCCCDD))
        }
    }
}

// ── Previous release row ──────────────────────────────────────────────────────
@Composable
private fun PreviousReleaseRow(release: GitHubRelease, context: android.content.Context) {
    var expanded by remember { mutableStateOf(false) }
    GlassCard(radius = 18, innerPadding = 14) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("${release.name} (${release.tagName})", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color(0xFFEEEEF4))
                Text(release.formattedDate, fontSize = 11.sp, color = MutedText)
            }
            Text("${release.assets.size} files", fontSize = 11.sp, color = VioletAcc)
            Spacer(Modifier.width(6.dp))
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                null, tint = MutedText, modifier = Modifier.size(18.dp)
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (release.notes.rawBody.isNotBlank()) {
                    Text(release.notes.rawBody, fontSize = 12.sp, color = MutedText)
                }
                GlassButton("View on GitHub", leadingIcon = Icons.AutoMirrored.Outlined.OpenInNew) {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)))
                }
            }
        }
    }
}
