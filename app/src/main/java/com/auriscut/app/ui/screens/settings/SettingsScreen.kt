package com.auriscut.app.ui.screens.settings

import android.app.Application
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auriscut.app.BuildConfig
import com.auriscut.app.data.model.AppTheme
import com.auriscut.app.data.model.AspectRatio
import com.auriscut.app.data.model.FrameRate
import com.auriscut.app.data.model.Resolution
import com.auriscut.app.data.repository.AppSettings
import com.auriscut.app.data.repository.CustomFontRepository
import com.auriscut.app.data.repository.SettingsRepository
import com.auriscut.app.engine.AppUpdateManager
import com.auriscut.app.engine.VersionComparison
import com.auriscut.app.ui.components.*
import com.auriscut.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = SettingsRepository(application)
    private val tokenBudgetStore = com.auriscut.app.engine.GeminiAiEngine.attachTokenBudgetStore(application)

    val settings = repo.settings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        AppSettings()
    )

    val tokenBudget = tokenBudgetStore.budgetFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        com.auriscut.app.data.repository.GeminiTokenBudgetSnapshot()
    )

    private val _cacheMb = MutableStateFlow(0f)
    val cacheMb = _cacheMb.asStateFlow()

    private val _cacheClearedBanner = MutableStateFlow(false)
    val cacheClearedBanner = _cacheClearedBanner.asStateFlow()

    private val _latestReleaseTag = MutableStateFlow<String?>(null)
    val latestReleaseTag = _latestReleaseTag.asStateFlow()

    private val _hasUpdateAvailable = MutableStateFlow(false)
    val hasUpdateAvailable = _hasUpdateAvailable.asStateFlow()

    private val _geminiVerifyStatus = MutableStateFlow<String?>(null)
    val geminiVerifyStatus = _geminiVerifyStatus.asStateFlow()

    private val _isVerifyingGeminiKey = MutableStateFlow(false)
    val isVerifyingGeminiKey = _isVerifyingGeminiKey.asStateFlow()

    init {
        refreshCacheSize()
        checkUpdatesQuietly()
    }

    private fun checkUpdatesQuietly() {
        viewModelScope.launch {
            runCatching {
                val installed = AppUpdateManager.getInstalledAppInfo(getApplication())
                val releases = AppUpdateManager.fetchReleases()
                val latest = releases.firstOrNull { !it.isPrerelease } ?: releases.firstOrNull()
                if (latest != null) {
                    _latestReleaseTag.value = latest.tagName
                    _hasUpdateAvailable.value =
                        AppUpdateManager.compareVersions(latest.versionName, installed.versionName) ==
                            VersionComparison.UPDATE_AVAILABLE
                }
            }
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { repo.getCacheSizeBytes() }
            _cacheMb.value = bytes / (1024f * 1024f)
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.clearCache() }
            val bytes = withContext(Dispatchers.IO) { repo.getCacheSizeBytes() }
            _cacheMb.value = bytes / (1024f * 1024f)
            _cacheClearedBanner.value = true
            delay(2000)
            _cacheClearedBanner.value = false
        }
    }

    fun setAspectRatio(ratio: AspectRatio) = viewModelScope.launch { repo.setDefaultAspectRatio(ratio) }
    fun setResolution(res: Resolution) = viewModelScope.launch { repo.setDefaultResolution(res) }
    fun setFrameRate(fps: FrameRate) = viewModelScope.launch { repo.setDefaultFrameRate(fps) }
    fun setSnapping(enabled: Boolean) = viewModelScope.launch { repo.setSnapping(enabled) }
    fun setAutosave(enabled: Boolean) = viewModelScope.launch { repo.setAutosave(enabled) }
    fun setHaptics(enabled: Boolean) = viewModelScope.launch { repo.setHaptics(enabled) }
    fun setSafeZones(enabled: Boolean) = viewModelScope.launch { repo.setSafeZones(enabled) }
    fun setAppTheme(theme: AppTheme) = viewModelScope.launch { repo.setAppTheme(theme) }
    fun setReducedMotion(enabled: Boolean) = viewModelScope.launch { repo.setReducedMotion(enabled) }
    fun setGlassBlurRadius(radius: Float) = viewModelScope.launch { repo.setGlassBlurRadius(radius) }
    fun setLiquidRefractionEnabled(enabled: Boolean) = viewModelScope.launch { repo.setLiquidRefractionEnabled(enabled) }

    fun saveGeminiApiKey(rawKey: String) {
        val clean = rawKey.trim()
        if (clean.isEmpty()) {
            clearGeminiApiKey()
            return
        }
        verifyGeminiApiKey(clean)
    }

    fun clearGeminiApiKey() {
        viewModelScope.launch {
            repo.setGeminiApiKey("")
            com.auriscut.app.engine.GeminiAiEngine.resetTokenTracker()
            tokenBudgetStore.resetAll()
            _geminiVerifyStatus.value = "AI Feature Key cleared · AI tools hidden"
        }
    }

    fun setGeminiTokenLimit(limit: Long) {
        viewModelScope.launch {
            tokenBudgetStore.setTokenLimit(limit)
            _geminiVerifyStatus.value = "Token limit updated to ${com.auriscut.app.data.repository.GeminiTokenBudgetStore.formatTokenCount(limit)} tokens"
        }
    }

    fun setGeminiTokenLimitGuard(enabled: Boolean) {
        viewModelScope.launch {
            tokenBudgetStore.setEnforceLimitGuard(enabled)
            _geminiVerifyStatus.value = if (enabled) {
                "Token Limit Guard ON: AI calls will stop automatically when balance hits 0"
            } else {
                "Token Limit Guard OFF: AI usage is tracked without blocking calls"
            }
        }
    }

    fun setGeminiAutoDailyReset(enabled: Boolean) {
        viewModelScope.launch {
            tokenBudgetStore.setAutoDailyReset(enabled)
        }
    }

    fun resetGeminiTokenUsage() {
        viewModelScope.launch {
            tokenBudgetStore.resetUsage()
            com.auriscut.app.engine.GeminiAiEngine.clearQuotaCooldowns()
            _geminiVerifyStatus.value = "Token usage reset · Full balance restored"
        }
    }

    fun setSelectedGeminiModel(modelId: String) {
        viewModelScope.launch {
            repo.setSelectedGeminiModelId(modelId)
            val spec = com.auriscut.app.engine.GeminiAiEngine.resolveActiveModel(
                modelId,
                settings.value.geminiProPlanEnabled
            )
            _geminiVerifyStatus.value = "Selected AI Model: ${spec.displayName}"
        }
    }

    fun setAutoSwitchGeminiModel(enabled: Boolean) {
        viewModelScope.launch {
            repo.setAutoSwitchGeminiModel(enabled)
            _geminiVerifyStatus.value = if (enabled) {
                "Auto-Switch ON: will switch to next model automatically when out of tokens (អស់ token)"
            } else {
                "Auto-Switch OFF: will use only the selected model"
            }
        }
    }

    fun switchToNextAvailableGeminiModel() {
        viewModelScope.launch {
            val current = settings.value
            val next = com.auriscut.app.engine.GeminiAiEngine.nextFallbackModel(
                currentModelId = current.selectedGeminiModelId,
                isProPlan = current.geminiProPlanEnabled
            )
            if (next != null) {
                repo.setSelectedGeminiModelId(next.id)
                _geminiVerifyStatus.value = "Switched AI Model → ${next.displayName}"
            }
        }
    }

    fun verifyGeminiApiKey(keyToTest: String = settings.value.geminiApiKey) {
        val clean = keyToTest.trim()
        if (clean.isEmpty()) {
            _geminiVerifyStatus.value = "Enter a Gemini API Key first"
            return
        }
        viewModelScope.launch {
            _isVerifyingGeminiKey.value = true
            _geminiVerifyStatus.value = "Verifying token & auto-detecting Pro/Standard plan tier…"
            // Lock AI features while verifying
            repo.setGeminiApiKey(clean)
            val current = settings.value
            com.auriscut.app.engine.GeminiAiEngine.verifyAndDetectTier(
                apiKey = clean,
                preferredModelId = current.selectedGeminiModelId
            ).onSuccess { res ->
                repo.setVerifiedGeminiKeyResult(
                    apiKey = clean,
                    isVerified = true,
                    isProPlan = res.isProTier,
                    activeModelId = res.activeModel.id
                )
                _geminiVerifyStatus.value = res.message
            }.onFailure { err ->
                repo.setVerifiedGeminiKeyResult(
                    apiKey = clean,
                    isVerified = false,
                    isProPlan = false,
                    activeModelId = com.auriscut.app.engine.GeminiAiEngine.DEFAULT_MODEL_ID
                )
                _geminiVerifyStatus.value = "${err.message ?: "Verification failed"} · AI features remain hidden"
            }
            _isVerifyingGeminiKey.value = false
        }
    }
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
    val haptic = rememberAurisHaptics()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val settings by viewModel.settings.collectAsState()
    val cacheMb by viewModel.cacheMb.collectAsState()
    val cacheCleared by viewModel.cacheClearedBanner.collectAsState()
    val latestReleaseTag by viewModel.latestReleaseTag.collectAsState()
    val hasUpdateAvailable by viewModel.hasUpdateAvailable.collectAsState()
    val importedFonts by CustomFontRepository.importedFonts.collectAsState()

    val geminiVerifyStatus by viewModel.geminiVerifyStatus.collectAsState()
    val isVerifyingGeminiKey by viewModel.isVerifyingGeminiKey.collectAsState()
    val tokenBudget by viewModel.tokenBudget.collectAsState()

    var showAboutUsSheet by remember { mutableStateOf(false) }
    var fontStatusMessage by remember { mutableStateOf<String?>(null) }
    var geminiKeyDraft by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var showRawGeminiKey by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        CustomFontRepository.refreshImportedFonts(context)
    }

    val importFontLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                CustomFontRepository.importFontFromUri(context, uri)
                    .onSuccess { fontStatusMessage = "Imported \"${it.displayName}\"" }
                    .onFailure { fontStatusMessage = it.message ?: "Could not import font" }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.lg, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Settings", style = typography.displayMedium, color = colors.textPrimary)
                    Text("AI Feature Key, studio defaults & themes", style = typography.caption, color = colors.textSecondary)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.accentContainer)
                        .border(1.dp, colors.accent.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        style = typography.mono,
                        color = colors.accentLight
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.lg)
                    .padding(top = 6.dp, bottom = 116.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // ── 0. AI Feature Key (Gemini API) & Model Configuration ──────
                PopInItem(key = "settings_gemini_ai_key", index = 0) {
                    AurisGlassCard(
                        cornerRadius = 24.dp,
                        borderColor = if (settings.hasGeminiApiKey) colors.accent.copy(alpha = 0.55f) else colors.borderSubtle,
                        contentPadding = PaddingValues(18.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("AI Feature Key (Gemini API)", style = typography.titleLarge, color = colors.textPrimary)
                                Text(
                                    text = if (settings.hasGeminiApiKey) {
                                        "AI Captions (អក្សររត់តាមវីដេអូ) & AI Studio unlocked"
                                    } else {
                                        "Enter your Gemini API Key to unlock AI Captions & AI tools"
                                    },
                                    style = typography.caption,
                                    color = if (settings.hasGeminiApiKey) colors.accentLight else colors.textTertiary
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (settings.hasGeminiApiKey) colors.success.copy(alpha = 0.16f)
                                        else colors.surfaceElevated
                                    )
                                    .border(
                                        1.dp,
                                        if (settings.hasGeminiApiKey) colors.success.copy(alpha = 0.45f)
                                        else colors.borderSubtle,
                                        RoundedCornerShape(999.dp)
                                    )
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (settings.hasGeminiApiKey) "Active ✓" else "Not set",
                                    style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (settings.hasGeminiApiKey) colors.success else colors.textSecondary
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        // API Key Input Field + Show/Hide + Paste
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val displayKeyValue = if (showRawGeminiKey || geminiKeyDraft.length <= 10) {
                                geminiKeyDraft
                            } else {
                                "${geminiKeyDraft.take(6)}••••••••${geminiKeyDraft.takeLast(4)}"
                            }
                            StudioTextField(
                                value = if (showRawGeminiKey) geminiKeyDraft else displayKeyValue,
                                onValueChange = { newVal ->
                                    showRawGeminiKey = true
                                    geminiKeyDraft = newVal
                                },
                                placeholder = "Paste Gemini API Key (AIzaSy…)",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_gemini_api_key_input")
                            )
                            IconButton(
                                onClick = {
                                    haptic(AurisHaptics.TICK)
                                    showRawGeminiKey = !showRawGeminiKey
                                },
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surfaceElevated)
                                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                            ) {
                                Icon(
                                    imageVector = if (showRawGeminiKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = "Toggle key visibility",
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        // Action Buttons Row: Paste, Save Key, Verify, Clear
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StudioActionButton(
                                text = "Paste",
                                icon = Icons.Outlined.ContentPaste,
                                variant = StudioButtonVariant.SECONDARY,
                                onClick = {
                                    haptic(AurisHaptics.TICK)
                                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                    val pasted = clipboard?.primaryClip
                                        ?.takeIf { it.itemCount > 0 }
                                        ?.getItemAt(0)
                                        ?.coerceToText(context)
                                        ?.toString()
                                        ?.trim()
                                        .orEmpty()
                                    if (pasted.isNotEmpty()) {
                                        geminiKeyDraft = pasted
                                        viewModel.saveGeminiApiKey(pasted)
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("settings_paste_gemini_key_button")
                            )
                            StudioActionButton(
                                text = if (isVerifyingGeminiKey) "Verifying…" else "Verify & Unlock",
                                icon = Icons.Outlined.VerifiedUser,
                                variant = StudioButtonVariant.PRIMARY,
                                enabled = geminiKeyDraft.trim().isNotEmpty() && !isVerifyingGeminiKey,
                                onClick = {
                                    haptic(AurisHaptics.CLICK)
                                    showRawGeminiKey = false
                                    viewModel.saveGeminiApiKey(geminiKeyDraft)
                                },
                                modifier = Modifier.weight(1.3f).testTag("settings_save_gemini_key_button")
                            )
                            if (settings.geminiApiKey.isNotEmpty() || geminiKeyDraft.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        haptic(AurisHaptics.CLICK)
                                        geminiKeyDraft = ""
                                        viewModel.clearGeminiApiKey()
                                    },
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.error.copy(alpha = 0.14f))
                                        .border(1.dp, colors.error.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                        .testTag("settings_clear_gemini_key_button")
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "Remove key",
                                        tint = colors.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        if (!geminiVerifyStatus.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = geminiVerifyStatus!!,
                                style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = if (settings.hasGeminiApiKey) colors.success else colors.accentLight
                            )
                        }

                        // ── STRICT VERIFIED VISIBILITY GATE: Only show AI Models, Auto-Detected Plan & Token Tracker when Key is VERIFIED true! ──
                        if (settings.hasGeminiApiKey) {
                            val tokenState by com.auriscut.app.engine.GeminiAiEngine.tokenUsageState.collectAsState()
                            LaunchedEffect(settings.geminiApiKey, settings.hasGeminiApiKey) {
                                com.auriscut.app.engine.GeminiAiEngine.syncLiveModelsIfNeeded(settings.geminiApiKey)
                            }
                            val availableModels = remember(settings.geminiProPlanEnabled, tokenState.discoveredModels) {
                                com.auriscut.app.engine.GeminiAiEngine.availableModels(settings.geminiProPlanEnabled)
                            }
                            val activeModelSpec = remember(
                                settings.selectedGeminiModelId,
                                settings.geminiProPlanEnabled,
                                tokenState.discoveredModels,
                                tokenState.unavailableModelIds
                            ) {
                                com.auriscut.app.engine.GeminiAiEngine.resolveActiveModel(
                                    settings.selectedGeminiModelId,
                                    settings.geminiProPlanEnabled
                                )
                            }
                            val exhaustedIds = tokenState.exhaustedModelIds
                            val unavailableIds = tokenState.unavailableModelIds
                            val exhaustedCount = availableModels.count { it.id in exhaustedIds }
                            val unavailableCount = availableModels.count { it.id in unavailableIds }
                            val readyCount = (availableModels.size - exhaustedCount - unavailableCount).coerceAtLeast(0)

                            Spacer(Modifier.height(14.dp))
                            HorizontalDivider(color = colors.borderSubtle)
                            Spacer(Modifier.height(12.dp))

                            // 1. Read-Only Auto-Detected Tier & Live API Token Usage Tracker Card (No manual Pro Plan toggle)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.surfaceElevated.copy(alpha = 0.85f))
                                    .border(1.dp, colors.accent.copy(alpha = 0.38f), RoundedCornerShape(14.dp))
                                    .padding(12.dp)
                                    .testTag("verified_tier_and_token_tracker_card"),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (settings.geminiProPlanEnabled) Icons.Outlined.WorkspacePremium else Icons.Outlined.Verified,
                                            contentDescription = null,
                                            tint = if (settings.geminiProPlanEnabled) colors.accentLight else colors.success,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column {
                                            Text(
                                                text = if (settings.geminiProPlanEnabled) {
                                                    "Gemini Pro Plan (Auto-Detected)"
                                                } else {
                                                    "Standard Free Tier (Auto-Detected)"
                                                },
                                                style = typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                color = colors.textPrimary
                                            )
                                            Text(
                                                text = if (settings.geminiProPlanEnabled) {
                                                    "Verified via API · Pro & Standard AI models unlocked"
                                                } else {
                                                    "Verified via API · Showing non-Pro models only (locked)"
                                                },
                                                style = typography.caption,
                                                color = colors.textTertiary
                                            )
                                        }
                                    }

                                    // Locked Read-Only Tier Badge
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(
                                                if (settings.geminiProPlanEnabled) colors.accent.copy(alpha = 0.22f)
                                                else colors.tealContainer
                                            )
                                            .border(
                                                1.dp,
                                                if (settings.geminiProPlanEnabled) colors.accent else colors.teal.copy(alpha = 0.45f),
                                                RoundedCornerShape(999.dp)
                                            )
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = if (settings.geminiProPlanEnabled) "PRO VERIFIED" else "FREE VERIFIED",
                                            style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                            color = if (settings.geminiProPlanEnabled) colors.accentLight else colors.teal
                                        )
                                    }
                                }

                                HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.6f))

                                // Persistent DataStore Remaining Token Balance & Usage Bar
                                val balanceColor = when {
                                    tokenBudget.isLimitReached -> colors.error
                                    tokenBudget.isLowBalance -> colors.warning
                                    else -> colors.success
                                }
                                val animatedUsedFraction by animateFloatAsState(
                                    targetValue = tokenBudget.usageFraction,
                                    animationSpec = tween(350),
                                    label = "token_budget_progress"
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_token_balance_panel"),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = "Remaining Token Balance (Saved)",
                                                style = typography.caption,
                                                color = colors.textTertiary
                                            )
                                            Text(
                                                text = "${com.auriscut.app.data.repository.GeminiTokenBudgetStore.formatTokenCount(tokenBudget.remainingTokens)} / ${com.auriscut.app.data.repository.GeminiTokenBudgetStore.formatTokenCount(tokenBudget.tokenLimit)} tok",
                                                style = typography.mono.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                                color = balanceColor
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(balanceColor.copy(alpha = 0.16f))
                                                .border(1.dp, balanceColor.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = if (tokenBudget.isLimitReached) {
                                                    "LIMIT REACHED · BLOCKED"
                                                } else {
                                                    "${tokenBudget.remainingPercent}% LEFT"
                                                },
                                                style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                                color = balanceColor
                                            )
                                        }
                                    }

                                    // Progress Track
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(colors.surface.copy(alpha = 0.9f))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(animatedUsedFraction.coerceIn(0f, 1f))
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(balanceColor)
                                        )
                                    }

                                    // Used / Last Request / Quota Health Telemetry Row
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text("Used Total", style = typography.caption, color = colors.textTertiary)
                                            Text(
                                                text = "${com.auriscut.app.data.repository.GeminiTokenBudgetStore.formatTokenCount(tokenBudget.usedTokens)} (${tokenBudget.requestCount} req)",
                                                style = typography.mono.copy(fontWeight = FontWeight.Bold),
                                                color = colors.accentLight
                                            )
                                        }
                                        Column {
                                            Text("Last Call", style = typography.caption, color = colors.textTertiary)
                                            Text(
                                                text = "${tokenState.lastPromptTokens} in / ${tokenState.lastOutputTokens} out",
                                                style = typography.mono.copy(fontWeight = FontWeight.SemiBold),
                                                color = colors.textPrimary
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("Quota Health", style = typography.caption, color = colors.textTertiary)
                                            Text(
                                                text = when {
                                                    tokenBudget.isLimitReached -> "Calls Paused"
                                                    exhaustedCount > 0 -> "$readyCount Ready · $exhaustedCount 429"
                                                    unavailableCount > 0 -> "$readyCount Ready · $unavailableCount N/A"
                                                    else -> "$readyCount/${availableModels.size} Ready"
                                                },
                                                style = typography.mono.copy(fontWeight = FontWeight.Bold),
                                                color = when {
                                                    tokenBudget.isLimitReached -> colors.error
                                                    exhaustedCount > 0 -> colors.warning
                                                    else -> colors.success
                                                }
                                            )
                                        }
                                    }

                                    // Quick Limit Presets + Reset Usage Button
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        com.auriscut.app.data.repository.GeminiTokenBudgetStore.BUDGET_PRESETS.forEach { (label, presetLimit) ->
                                            val isCurrentLimit = tokenBudget.tokenLimit == presetLimit
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(
                                                        if (isCurrentLimit) colors.accent.copy(alpha = 0.22f)
                                                        else colors.surface.copy(alpha = 0.75f)
                                                    )
                                                    .border(
                                                        1.dp,
                                                        if (isCurrentLimit) colors.accent else colors.borderSubtle,
                                                        RoundedCornerShape(8.dp)
                                                    )
                                                    .clickable {
                                                        haptic(AurisHaptics.TICK)
                                                        viewModel.setGeminiTokenLimit(presetLimit)
                                                    }
                                                    .padding(vertical = 7.dp)
                                                    .testTag("settings_token_limit_preset_$label"),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = label,
                                                    style = typography.mono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                                    color = if (isCurrentLimit) colors.accentLight else colors.textSecondary
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(colors.tealContainer)
                                                .border(1.dp, colors.teal.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                                .clickable {
                                                    haptic(AurisHaptics.CLICK)
                                                    viewModel.resetGeminiTokenUsage()
                                                }
                                                .padding(horizontal = 10.dp, vertical = 7.dp)
                                                .testTag("settings_reset_token_usage_button"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Reset",
                                                style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = colors.teal
                                            )
                                        }
                                    }
                                }

                                // If Google API actually returned 429 on this key, show the exact reason & a Refresh action
                                if (exhaustedCount > 0 && !tokenState.lastQuotaErrorDetail.isNullOrBlank()) {
                                    HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.5f))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Google API 429: ${tokenState.lastQuotaErrorDetail}",
                                            style = typography.caption,
                                            color = colors.warning,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Clear",
                                            style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = colors.accentLight,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(colors.accent.copy(alpha = 0.2f))
                                                .clickable {
                                                    haptic(AurisHaptics.TICK)
                                                    com.auriscut.app.engine.GeminiAiEngine.clearQuotaCooldowns()
                                                }
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            // 2a. Pre-Call Token Limit Guard toggle
                            SettingToggleRow(
                                title = "Block AI Calls When Token Limit Reached",
                                subtitle = if (tokenBudget.enforceLimitGuard) {
                                    "Prevents Gemini requests when remaining balance reaches 0"
                                } else {
                                    "Warning only — usage is tracked without blocking requests"
                                },
                                checked = tokenBudget.enforceLimitGuard,
                                onCheckedChange = {
                                    haptic(AurisHaptics.CLICK)
                                    viewModel.setGeminiTokenLimitGuard(it)
                                },
                                tag = "toggle_gemini_token_limit_guard"
                            )

                            Spacer(Modifier.height(8.dp))

                            // 2b. Daily Auto-Reset toggle
                            SettingToggleRow(
                                title = "Auto-Reset Token Usage Daily (UTC)",
                                subtitle = "Automatically restores your daily balance at 00:00 UTC",
                                checked = tokenBudget.autoDailyResetEnabled,
                                onCheckedChange = {
                                    haptic(AurisHaptics.CLICK)
                                    viewModel.setGeminiAutoDailyReset(it)
                                },
                                tag = "toggle_gemini_daily_reset"
                            )

                            Spacer(Modifier.height(8.dp))

                            // 2c. Auto-Switch Gemini Model when Out of Tokens ("have button auto switch Gemini model when អស់ token")
                            SettingToggleRow(
                                title = "Auto-Switch Model When Out of Tokens (អស់ Token)",
                                subtitle = "Automatically fall back to the next ready model on HTTP 429 quota limit",
                                checked = settings.autoSwitchGeminiModel,
                                onCheckedChange = {
                                    haptic(AurisHaptics.CLICK)
                                    viewModel.setAutoSwitchGeminiModel(it)
                                },
                                tag = "toggle_gemini_auto_switch"
                            )

                            Spacer(Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = if (settings.geminiProPlanEnabled) {
                                            "Verified AI Models (Pro + Standard · ${availableModels.size})"
                                        } else {
                                            "Verified AI Models (Non-Pro Tier · ${availableModels.size})"
                                        },
                                        style = typography.labelLarge,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Active: ${activeModelSpec.displayName}",
                                        style = typography.caption,
                                        color = colors.accentLight
                                    )
                                }

                                // Quick manual button to switch to next model immediately
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.accentContainer)
                                        .border(1.dp, colors.accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                        .clickable {
                                            haptic(AurisHaptics.CLICK)
                                            viewModel.switchToNextAvailableGeminiModel()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .testTag("settings_switch_next_gemini_model_button")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.Autorenew,
                                            contentDescription = "Switch next model",
                                            tint = colors.accentLight,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Switch Model",
                                            style = typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = colors.accentLight
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                availableModels.forEach { model ->
                                    val isSelected = model.id == activeModelSpec.id
                                    val isUnavailable = model.id in unavailableIds
                                    val isExhausted = !isUnavailable && model.id in exhaustedIds
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                if (isSelected) colors.accent.copy(alpha = 0.18f)
                                                else colors.surfaceElevated.copy(alpha = 0.78f)
                                            )
                                            .border(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) colors.accent else colors.borderSubtle,
                                                shape = RoundedCornerShape(14.dp)
                                            )
                                            .clickable {
                                                haptic(AurisHaptics.CLICK)
                                                viewModel.setSelectedGeminiModel(model.id)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                            .testTag("gemini_model_option_${model.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (model.isProPlanOnly) Icons.Outlined.WorkspacePremium else Icons.Outlined.AutoAwesome,
                                            contentDescription = null,
                                            tint = if (isSelected) colors.accentLight else colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = model.displayName,
                                                    style = typography.labelLarge.copy(
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                                                    ),
                                                    color = colors.textPrimary
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(5.dp))
                                                        .background(
                                                            if (model.isProPlanOnly) colors.accent.copy(alpha = 0.24f)
                                                            else colors.tealContainer
                                                        )
                                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                                ) {
                                                    Text(
                                                        text = model.badge,
                                                        style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                                        color = if (model.isProPlanOnly) colors.accentLight else colors.teal
                                                    )
                                                }
                                                val statusBg = when {
                                                    isUnavailable -> colors.borderSubtle.copy(alpha = 0.45f)
                                                    isExhausted -> colors.warning.copy(alpha = 0.20f)
                                                    else -> colors.success.copy(alpha = 0.16f)
                                                }
                                                val statusFg = when {
                                                    isUnavailable -> colors.textTertiary
                                                    isExhausted -> colors.warning
                                                    else -> colors.success
                                                }
                                                val statusText = when {
                                                    isUnavailable -> "Unavailable"
                                                    isExhausted -> "អស់ Token (429)"
                                                    else -> "Ready"
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(5.dp))
                                                        .background(statusBg)
                                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                                ) {
                                                    Text(
                                                        text = statusText,
                                                        style = typography.mono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                                        color = statusFg
                                                    )
                                                }
                                            }
                                            Text(
                                                text = model.subtitle,
                                                style = typography.caption,
                                                color = if (isSelected) colors.textSecondary else colors.textTertiary
                                            )
                                        }
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Outlined.CheckCircle,
                                                contentDescription = "Selected model",
                                                tint = colors.accentLight,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ── 1. Themes (5 Liquid-Glass Themes + Glass Blur 0..40 Slider) ─
                PopInItem(key = "settings_theme", index = 1) {
                    AurisGlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(18.dp)) {
                        SectionHeading(
                            "Liquid-Glass Appearance",
                            "5 themes (Ocean, Sunset, Aurora, Midnight, Sakura) · 0.8s smooth transition"
                        )
                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // 1. Ocean (AppTheme.FOREST)
                            ThemeSwatchCard(
                                theme = AppTheme.FOREST,
                                bgColor = AURISColors.ForestBg,
                                primaryColor = AURISColors.ForestAccent,
                                secondaryColor = AURISColors.ForestSurface,
                                selected = settings.appTheme == AppTheme.FOREST,
                                onClick = {
                                    haptic(AurisHaptics.CLICK)
                                    viewModel.setAppTheme(AppTheme.FOREST)
                                },
                                modifier = Modifier.width(104.dp).testTag("theme_forest")
                            )
                            // 2. Sunset (AppTheme.EMBER)
                            ThemeSwatchCard(
                                theme = AppTheme.EMBER,
                                bgColor = AURISColors.EmberBg,
                                primaryColor = AURISColors.EmberAccent,
                                secondaryColor = AURISColors.EmberSurface,
                                selected = settings.appTheme == AppTheme.EMBER,
                                onClick = {
                                    haptic(AurisHaptics.CLICK)
                                    viewModel.setAppTheme(AppTheme.EMBER)
                                },
                                modifier = Modifier.width(104.dp).testTag("theme_ember")
                            )
                            // 3. Aurora (AppTheme.SLATE_VIOLET)
                            ThemeSwatchCard(
                                theme = AppTheme.SLATE_VIOLET,
                                bgColor = AURISColors.NordicBg,
                                primaryColor = AURISColors.NordicAccent,
                                secondaryColor = AURISColors.NordicSurface,
                                selected = settings.appTheme == AppTheme.SLATE_VIOLET,
                                onClick = {
                                    haptic(AurisHaptics.CLICK)
                                    viewModel.setAppTheme(AppTheme.SLATE_VIOLET)
                                },
                                modifier = Modifier.width(104.dp).testTag("theme_nordic")
                            )
                            // 4. Midnight (AppTheme.AURORA)
                            ThemeSwatchCard(
                                theme = AppTheme.AURORA,
                                bgColor = AURISColors.AuroraBg,
                                primaryColor = AURISColors.AuroraAccent,
                                secondaryColor = AURISColors.AuroraSurface,
                                selected = settings.appTheme == AppTheme.AURORA,
                                onClick = {
                                    haptic(AurisHaptics.CLICK)
                                    viewModel.setAppTheme(AppTheme.AURORA)
                                },
                                modifier = Modifier.width(104.dp).testTag("theme_aurora")
                            )
                            // 5. Sakura (AppTheme.DAYLIGHT - Light blossom with dark plum icons)
                            ThemeSwatchCard(
                                theme = AppTheme.DAYLIGHT,
                                bgColor = AURISColors.DaylightBg,
                                primaryColor = AURISColors.DaylightAccent,
                                secondaryColor = AURISColors.DaylightSurface,
                                selected = settings.appTheme == AppTheme.DAYLIGHT,
                                onClick = {
                                    haptic(AurisHaptics.CLICK)
                                    viewModel.setAppTheme(AppTheme.DAYLIGHT)
                                },
                                modifier = Modifier.width(104.dp).testTag("theme_daylight")
                            )
                        }

                        Spacer(Modifier.height(16.dp))
                        HorizontalDivider(color = colors.borderSubtle)
                        Spacer(Modifier.height(14.dp))

                        // Glass Blur Slider (0 to 40px)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Glass Blur Radius",
                                    style = typography.labelLarge,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "Adjust liquid-glass bar & lens backdrop blur (0 – 40px)",
                                    style = typography.caption,
                                    color = colors.textSecondary
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.accentContainer)
                                    .border(1.dp, colors.accent.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${settings.glassBlurRadius.toInt()}px",
                                    style = typography.mono.copy(fontWeight = FontWeight.Bold),
                                    color = colors.accentLight
                                )
                            }
                        }

                        Slider(
                            value = settings.glassBlurRadius.coerceIn(0f, 40f),
                            onValueChange = { viewModel.setGlassBlurRadius(it) },
                            valueRange = 0f..40f,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accent,
                                activeTrackColor = colors.accent,
                                inactiveTrackColor = colors.borderSubtle
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("slider_glass_blur_radius")
                        )

                        SettingsRowDivider()

                        SettingToggleRow(
                            title = "Chromatic Lens Refraction",
                            subtitle = "Bend background with R/G/B edge split (plain blur fallback when off)",
                            checked = settings.liquidRefractionEnabled,
                            onCheckedChange = {
                                haptic(AurisHaptics.CLICK)
                                viewModel.setLiquidRefractionEnabled(it)
                            },
                            tag = "toggle_liquid_refraction"
                        )

                        SettingsRowDivider()

                        SettingToggleRow(
                            title = "Reduced Motion",
                            subtitle = "Disable lens stretch, bar scale & page title slide animations",
                            checked = settings.reducedMotion,
                            onCheckedChange = { viewModel.setReducedMotion(it) },
                            tag = "toggle_reduced_motion"
                        )
                    }
                }

                // ── 2. Project Defaults (Sliding Segmented Controls) ──────────
                PopInItem(key = "settings_defaults", index = 1) {
                    AurisGlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(18.dp)) {
                        SectionHeading("Project Defaults", "Applied to every new timeline")

                        Spacer(Modifier.height(14.dp))
                        Text("Aspect Ratio", style = typography.labelLarge, color = colors.textSecondary)
                        Spacer(Modifier.height(6.dp))
                        SlidingSegmentedControl(
                            items = AspectRatio.entries,
                            selectedItem = settings.defaultAspectRatio,
                            labelOf = { it.label },
                            onSelect = { viewModel.setAspectRatio(it) },
                            scrollable = true,
                            modifier = Modifier.testTag("settings_aspect_ratio")
                        )

                        Spacer(Modifier.height(14.dp))
                        Text("Resolution", style = typography.labelLarge, color = colors.textSecondary)
                        Spacer(Modifier.height(6.dp))
                        SlidingSegmentedControl(
                            items = Resolution.entries,
                            selectedItem = settings.defaultResolution,
                            labelOf = { it.label },
                            onSelect = { viewModel.setResolution(it) },
                            modifier = Modifier.testTag("settings_resolution")
                        )

                        Spacer(Modifier.height(14.dp))
                        Text("Frame Rate", style = typography.labelLarge, color = colors.textSecondary)
                        Spacer(Modifier.height(6.dp))
                        SlidingSegmentedControl(
                            items = listOf(FrameRate.FPS_24, FrameRate.FPS_30, FrameRate.FPS_60),
                            selectedItem = if (settings.defaultFrameRate in listOf(FrameRate.FPS_24, FrameRate.FPS_30, FrameRate.FPS_60)) {
                                settings.defaultFrameRate
                            } else FrameRate.FPS_30,
                            labelOf = { it.label },
                            onSelect = { viewModel.setFrameRate(it) },
                            modifier = Modifier.testTag("settings_frame_rate")
                        )
                    }
                }

                // ── 3. Editor Behavior (Bouncy Toggles) ───────────────────────
                PopInItem(key = "settings_behavior", index = 2) {
                    AurisGlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(18.dp)) {
                        SectionHeading("Editor Behavior", "Precision & tactile workspace controls")
                        Spacer(Modifier.height(14.dp))

                        SettingToggleRow(
                            title = "Timeline Snapping",
                            subtitle = "Magnetic snap to clip edges, playhead & beats",
                            checked = settings.snappingEnabled,
                            onCheckedChange = { viewModel.setSnapping(it) },
                            tag = "toggle_snapping"
                        )
                        SettingsRowDivider()
                        SettingToggleRow(
                            title = "Autosave Projects",
                            subtitle = "Save timeline edits continuously in background",
                            checked = settings.autosaveEnabled,
                            onCheckedChange = { viewModel.setAutosave(it) },
                            tag = "toggle_autosave"
                        )
                        SettingsRowDivider()
                        SettingToggleRow(
                            title = "Haptic Feedback",
                            subtitle = "Tactile ticks on snapping, scrubbing & toggles",
                            checked = settings.hapticFeedback,
                            onCheckedChange = { viewModel.setHaptics(it) },
                            tag = "toggle_haptics"
                        )
                        SettingsRowDivider()
                        SettingToggleRow(
                            title = "Safe Area Guides",
                            subtitle = "Show 90% action & 80% title safe overlays",
                            checked = settings.showSafeZones,
                            onCheckedChange = { viewModel.setSafeZones(it) },
                            tag = "toggle_safe_zones"
                        )
                    }
                }

                // ── 4. Software Updates Card (Lives exclusively in Settings) ──
                PopInItem(key = "settings_updates_card", index = 3) {
                    AurisGlassCard(
                        cornerRadius = 24.dp,
                        borderColor = if (hasUpdateAvailable) colors.accent.copy(alpha = 0.55f) else colors.borderSubtle,
                        contentPadding = PaddingValues(18.dp),
                        onClick = {
                            haptic(AurisHaptics.CLICK)
                            onNavigateToUpdates()
                        },
                        modifier = Modifier.testTag("settings_updates_row")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (hasUpdateAvailable) colors.accentContainer else colors.tealContainer)
                                    .border(
                                        1.dp,
                                        if (hasUpdateAvailable) colors.accent.copy(alpha = 0.45f) else colors.teal.copy(alpha = 0.35f),
                                        RoundedCornerShape(14.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Outlined.SystemUpdate,
                                    contentDescription = "Software Updates",
                                    tint = if (hasUpdateAvailable) colors.accentLight else colors.teal,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(Modifier.width(13.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Software Updates", style = typography.titleMedium, color = colors.textPrimary)
                                    val badgeColor = if (hasUpdateAvailable) colors.accent else colors.success
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(badgeColor.copy(alpha = 0.16f))
                                            .border(1.dp, badgeColor.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = if (hasUpdateAvailable && latestReleaseTag != null) "$latestReleaseTag ready" else "Up to date",
                                            style = typography.labelSmall,
                                            color = badgeColor
                                        )
                                    }
                                }
                                Text(
                                    text = "Installed v${BuildConfig.VERSION_NAME} · Tap to check releases & install",
                                    style = typography.caption,
                                    color = colors.textSecondary
                                )
                            }
                            Icon(Icons.Outlined.ChevronRight, null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
                        }
                    }
                }

                // ── 5. Custom Video Fonts (.TTF / .OTF) ───────────────────────
                PopInItem(key = "settings_custom_fonts", index = 4) {
                    AurisGlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Video Fonts", style = typography.titleLarge, color = colors.textPrimary)
                                Text(
                                    text = "${VideoFontCatalog.allStyles.size} built-in styles · ${importedFonts.size} imported",
                                    style = typography.caption,
                                    color = colors.textTertiary
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.tealContainer)
                                    .border(1.dp, colors.teal.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                    .clickable {
                                        haptic(AurisHaptics.CLICK)
                                        importFontLauncher.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*"))
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                                    .testTag("settings_import_font_button")
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Outlined.UploadFile, null, tint = colors.teal, modifier = Modifier.size(15.dp))
                                    Text("Import", style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.teal)
                                }
                            }
                        }

                        if (fontStatusMessage != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(fontStatusMessage!!, style = typography.caption, color = colors.teal)
                        }

                        if (importedFonts.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                importedFonts.forEach { font ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(colors.surfaceElevated.copy(alpha = 0.72f))
                                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Outlined.FontDownload, null, tint = colors.accentLight, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = font.displayName,
                                            style = typography.labelMedium,
                                            color = colors.textPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(font.extension, style = typography.mono.copy(fontSize = 9.sp), color = colors.textTertiary)
                                        Spacer(Modifier.width(8.dp))
                                        IconButton(
                                            onClick = {
                                                haptic(AurisHaptics.CLICK)
                                                scope.launch { CustomFontRepository.deleteImportedFont(context, font) }
                                            },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(Icons.Outlined.DeleteOutline, "Remove Font", tint = colors.error, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ── 6. Storage ────────────────────────────────────────────────
                PopInItem(key = "settings_storage", index = 5) {
                    AurisGlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(16.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    haptic(AurisHaptics.CLICK)
                                    viewModel.clearCache()
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                                .testTag("settings_clear_cache"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.accentContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.CleaningServices, null, tint = colors.accentLight, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Clear Cache", style = typography.titleSmall, color = colors.textPrimary)
                                Text(
                                    text = if (cacheCleared) "Cache cleared" else String.format("%.2f MB temporary files", cacheMb),
                                    style = typography.caption,
                                    color = if (cacheCleared) colors.success else colors.textTertiary
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.accentContainer)
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Clear", style = typography.labelMedium, color = colors.accentLight)
                            }
                        }
                    }
                }

                // ── 7. Feedback & Feature Request (Telegram @MeyyS2A) ─────────
                PopInItem(key = "settings_feedback_telegram", index = 6) {
                    TelegramFeedbackCard(
                        showDismiss = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // ── 8. About Us ───────────────────────────────────────────────
                PopInItem(key = "settings_about_us", index = 7) {
                    AurisGlassCard(
                        cornerRadius = 24.dp,
                        contentPadding = PaddingValues(18.dp),
                        onClick = {
                            haptic(AurisHaptics.CLICK)
                            showAboutUsSheet = true
                        },
                        modifier = Modifier.testTag("settings_about_us_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.accentContainer)
                                    .border(1.dp, colors.accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Info, "About Us", tint = colors.accentLight, modifier = Modifier.size(22.dp))
                            }
                            Spacer(Modifier.width(13.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("About Us", style = typography.titleMedium, color = colors.textPrimary)
                                Text(
                                    text = "AURIScut Studio v${BuildConfig.VERSION_NAME} · Story, credits & contact",
                                    style = typography.caption,
                                    color = colors.textSecondary
                                )
                            }
                            Icon(Icons.Outlined.ChevronRight, null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }

    if (showAboutUsSheet) {
        AboutUsSheet(onDismiss = { showAboutUsSheet = false })
    }
}

@Composable
private fun ThemeSwatchCard(
    theme: AppTheme,
    bgColor: Color,
    primaryColor: Color,
    secondaryColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    val reducedMotion = AURIScutTheme.reducedMotion

    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.accent else colors.borderSubtle,
        animationSpec = tween(if (reducedMotion) 0 else 280),
        label = "swatchBorder"
    )
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.03f else 1f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "swatchScale"
    )

    Column(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) colors.accentContainer.copy(alpha = 0.55f) else colors.surfaceHighest.copy(alpha = 0.55f))
            .border(if (selected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Mini theme canvas preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(bgColor)
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                .padding(7.dp)
        ) {
            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(primaryColor)
                )
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(secondaryColor)
                )
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(primaryColor, secondaryColor))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(9.dp))
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = theme.label,
            style = typography.labelLarge.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
            color = if (selected) colors.textPrimary else colors.textSecondary
        )
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    Column {
        Text(title, style = typography.titleLarge, color = colors.textPrimary)
        Text(subtitle, style = typography.caption, color = colors.textTertiary)
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    val colors = AURIScutTheme.colors
    val typography = AURIScutTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = typography.titleSmall, color = colors.textPrimary)
            Text(subtitle, style = typography.caption, color = colors.textTertiary)
        }
        AurisBouncySwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun SettingsRowDivider() {
    Spacer(Modifier.height(8.dp))
    HorizontalDivider(color = AURIScutTheme.colors.borderSubtle)
    Spacer(Modifier.height(8.dp))
}
