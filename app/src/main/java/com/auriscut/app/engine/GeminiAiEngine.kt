package com.auriscut.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.util.Base64
import com.auriscut.app.data.model.Clip
import com.auriscut.app.data.model.ClipType
import com.auriscut.app.data.model.ColorGrade
import com.auriscut.app.data.model.EasingType
import com.auriscut.app.data.model.Keyframe
import com.auriscut.app.data.model.KeyframeProperty
import com.auriscut.app.data.model.Project
import com.auriscut.app.data.repository.GeminiTokenBudgetStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToLong

data class GeminiModelSpec(
    val id: String,
    val displayName: String,
    val badge: String,
    val subtitle: String,
    val isProPlanOnly: Boolean
)

data class GeminiTokenUsageState(
    val lastPromptTokens: Int = 0,
    val lastOutputTokens: Int = 0,
    val lastTotalTokens: Int = 0,
    val sessionTotalTokens: Long = 0L,
    val totalRequests: Int = 0,
    val lastUsedModelId: String = "",
    /** Models that genuinely returned HTTP 429 / RESOURCE_EXHAUSTED, mapped to cooldown expiry epoch ms. */
    val exhaustedUntilMs: Map<String, Long> = emptyMap(),
    /** Models not available on the user's API key (HTTP 404 / deprecated / absent from /v1beta/models). */
    val unavailableModelIds: Set<String> = emptySet(),
    /** Exact concise message returned by Google API when HTTP 429 occurred, so the user knows why. */
    val lastQuotaErrorDetail: String? = null,
    val discoveredServerModels: Int = 0,
    /** Live generateContent-capable models returned by GET /v1beta/models for the user's API key. */
    val discoveredModels: List<GeminiModelSpec> = emptyList()
) {
    /** Active quota-exhausted model IDs (automatically expires temporary 60s RPM limits). */
    val exhaustedModelIds: Set<String>
        get() {
            val now = System.currentTimeMillis()
            return exhaustedUntilMs.filterValues { it > now }.keys
        }
}

data class GeminiKeyVerificationResult(
    val isVerified: Boolean,
    val isProTier: Boolean,
    val activeModel: GeminiModelSpec,
    val discoveredModelCount: Int,
    val probeTokensUsed: Int,
    val message: String
)

data class AiTimedCaptionCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

data class AiCaptionGenerationResult(
    val cues: List<AiTimedCaptionCue>,
    val modelUsed: GeminiModelSpec,
    val autoSwitchedFrom: GeminiModelSpec? = null,
    val switchReason: String? = null
)

data class AiEnhancementResult(
    val suggestedGrade: ColorGrade,
    val summary: String,
    val modelUsed: GeminiModelSpec,
    val autoSwitchedFrom: GeminiModelSpec? = null
)

object GeminiAiEngine {

    @Volatile
    private var budgetStore: GeminiTokenBudgetStore? = null

    private val _tokenUsageState = MutableStateFlow(GeminiTokenUsageState())
    val tokenUsageState: StateFlow<GeminiTokenUsageState> = _tokenUsageState.asStateFlow()

    /**
     * Attaches the application-wide DataStore-backed [GeminiTokenBudgetStore] so every Gemini API
     * call enforces remaining token balance and persists token consumption across app restarts.
     */
    fun attachTokenBudgetStore(context: Context): GeminiTokenBudgetStore {
        val store = GeminiTokenBudgetStore.getInstance(context)
        budgetStore = store
        return store
    }

    /** Returns true when remaining token balance permits sending a Gemini API request. */
    suspend fun canMakeApiCall(estimatedMinTokens: Long = 64L): Boolean {
        val store = budgetStore ?: return true
        return store.canMakeApiCall(estimatedMinTokens)
    }

    fun resetTokenTracker() {
        _tokenUsageState.value = GeminiTokenUsageState()
    }

    fun clearQuotaCooldowns() {
        _tokenUsageState.update {
            it.copy(
                exhaustedUntilMs = emptyMap(),
                lastQuotaErrorDetail = null
            )
        }
    }

    private val defaultCatalogModels: List<GeminiModelSpec> = listOf(
        GeminiModelSpec(
            id = "gemini-2.5-pro",
            displayName = "Gemini 2.5 Pro",
            badge = "PRO",
            subtitle = "Deep reasoning & high-accuracy Khmer/multilingual video captions",
            isProPlanOnly = true
        ),
        GeminiModelSpec(
            id = "gemini-2.5-flash",
            displayName = "Gemini 2.5 Flash",
            badge = "FAST",
            subtitle = "Fast multimodal audio & video timed captions (អក្សររត់តាមវីដេអូ)",
            isProPlanOnly = false
        ),
        GeminiModelSpec(
            id = "gemini-2.5-flash-lite",
            displayName = "Gemini 2.5 Flash-Lite",
            badge = "LITE",
            subtitle = "High-speed, low-token caption generation",
            isProPlanOnly = false
        ),
        GeminiModelSpec(
            id = "gemini-3-flash-preview",
            displayName = "Gemini 3 Flash",
            badge = "NEW",
            subtitle = "Next-gen fast multimodal video & audio understanding",
            isProPlanOnly = false
        ),
        GeminiModelSpec(
            id = "gemini-flash-latest",
            displayName = "Gemini Flash Latest",
            badge = "AUTO",
            subtitle = "Always points to Google's latest standard Flash model",
            isProPlanOnly = false
        ),
        GeminiModelSpec(
            id = "gemini-2.0-flash",
            displayName = "Gemini 2.0 Flash",
            badge = "FREE",
            subtitle = "Balanced multimodal audio transcription & scene analysis",
            isProPlanOnly = false
        ),
        GeminiModelSpec(
            id = "gemini-2.0-flash-lite",
            displayName = "Gemini 2.0 Flash-Lite",
            badge = "SAVER",
            subtitle = "Ultra-low token quota fallback when primary models are exhausted",
            isProPlanOnly = false
        )
    )

    private val knownModelMetadata: Map<String, GeminiModelSpec> = mapOf(
        "gemini-3.1-pro-preview" to GeminiModelSpec(
            id = "gemini-3.1-pro-preview",
            displayName = "Gemini 3.1 Pro",
            badge = "PRO",
            subtitle = "Flagship Pro reasoning & ultra-accurate Khmer/multilingual captions",
            isProPlanOnly = true
        ),
        "gemini-3-pro-preview" to GeminiModelSpec(
            id = "gemini-3-pro-preview",
            displayName = "Gemini 3 Pro",
            badge = "PRO",
            subtitle = "Advanced Pro multimodal reasoning & subtitle precision",
            isProPlanOnly = true
        ),
        "gemini-2.5-pro" to GeminiModelSpec(
            id = "gemini-2.5-pro",
            displayName = "Gemini 2.5 Pro",
            badge = "PRO",
            subtitle = "Deep reasoning & high-accuracy Khmer/multilingual video captions",
            isProPlanOnly = true
        ),
        "gemini-pro-latest" to GeminiModelSpec(
            id = "gemini-pro-latest",
            displayName = "Gemini Pro Latest",
            badge = "PRO",
            subtitle = "Always points to Google's latest Pro model",
            isProPlanOnly = true
        ),
        "gemini-3-flash-preview" to GeminiModelSpec(
            id = "gemini-3-flash-preview",
            displayName = "Gemini 3 Flash",
            badge = "NEW",
            subtitle = "Next-gen fast multimodal video & audio timed captions",
            isProPlanOnly = false
        ),
        "gemini-3.1-flash-lite-preview" to GeminiModelSpec(
            id = "gemini-3.1-flash-lite-preview",
            displayName = "Gemini 3.1 Flash-Lite",
            badge = "LITE",
            subtitle = "Ultra-fast next-gen low-token caption & translation model",
            isProPlanOnly = false
        ),
        "gemini-2.5-flash" to GeminiModelSpec(
            id = "gemini-2.5-flash",
            displayName = "Gemini 2.5 Flash",
            badge = "FAST",
            subtitle = "Fast multimodal audio & video timed captions (អក្សររត់តាមវីដេអូ)",
            isProPlanOnly = false
        ),
        "gemini-2.5-flash-lite" to GeminiModelSpec(
            id = "gemini-2.5-flash-lite",
            displayName = "Gemini 2.5 Flash-Lite",
            badge = "LITE",
            subtitle = "High-speed, low-token caption generation",
            isProPlanOnly = false
        ),
        "gemini-flash-latest" to GeminiModelSpec(
            id = "gemini-flash-latest",
            displayName = "Gemini Flash Latest",
            badge = "AUTO",
            subtitle = "Always points to Google's latest stable Flash model",
            isProPlanOnly = false
        ),
        "gemini-flash-lite-latest" to GeminiModelSpec(
            id = "gemini-flash-lite-latest",
            displayName = "Gemini Flash-Lite Latest",
            badge = "SAVER",
            subtitle = "Always points to Google's latest low-token Flash-Lite model",
            isProPlanOnly = false
        ),
        "gemini-2.0-flash" to GeminiModelSpec(
            id = "gemini-2.0-flash",
            displayName = "Gemini 2.0 Flash",
            badge = "FREE",
            subtitle = "Balanced multimodal audio transcription & scene analysis",
            isProPlanOnly = false
        ),
        "gemini-2.0-flash-lite" to GeminiModelSpec(
            id = "gemini-2.0-flash-lite",
            displayName = "Gemini 2.0 Flash-Lite",
            badge = "SAVER",
            subtitle = "Ultra-low token quota fallback when primary models are exhausted",
            isProPlanOnly = false
        )
    )

    private val preferredModelOrder: List<String> = listOf(
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite",
        "gemini-3-flash-preview",
        "gemini-3.1-flash-lite-preview",
        "gemini-flash-latest",
        "gemini-flash-lite-latest",
        "gemini-2.0-flash",
        "gemini-2.0-flash-lite",
        "gemini-2.5-pro",
        "gemini-3.1-pro-preview",
        "gemini-3-pro-preview",
        "gemini-pro-latest"
    )

    /**
     * Live models discovered from the user's Gemini API key, falling back to modern defaults before first sync.
     */
    val allModels: List<GeminiModelSpec>
        get() = _tokenUsageState.value.discoveredModels.ifEmpty { defaultCatalogModels }

    const val DEFAULT_MODEL_ID = "gemini-2.5-flash"

    /**
     * Returns the list of models available for the user's current plan tier:
     * - If [isProPlan] is true: shows ALL live models (including Pro-only models).
     * - If [isProPlan] is false: shows ONLY non-Pro models (`!it.isProPlanOnly`).
     */
    fun availableModels(isProPlan: Boolean): List<GeminiModelSpec> {
        val models = allModels
        if (isProPlan) return models
        val nonPro = models.filter { !it.isProPlanOnly }
        return nonPro.ifEmpty { models }
    }

    fun resolveActiveModel(selectedModelId: String, isProPlan: Boolean): GeminiModelSpec {
        val allowed = availableModels(isProPlan)
        val unavailable = _tokenUsageState.value.unavailableModelIds
        return allowed.firstOrNull { it.id == selectedModelId && it.id !in unavailable }
            ?: allowed.firstOrNull { it.id == DEFAULT_MODEL_ID && it.id !in unavailable }
            ?: allowed.firstOrNull { it.id !in unavailable }
            ?: allowed.firstOrNull { it.id == selectedModelId }
            ?: allowed.first()
    }

    fun nextFallbackModel(
        currentModelId: String,
        isProPlan: Boolean,
        attemptedIds: Set<String> = emptySet()
    ): GeminiModelSpec? {
        val allowed = availableModels(isProPlan)
        if (allowed.size <= 1) return null
        val state = _tokenUsageState.value
        val exhausted = state.exhaustedModelIds
        val unavailable = state.unavailableModelIds
        val currentIdx = allowed.indexOfFirst { it.id == currentModelId }.coerceAtLeast(0)
        // First pass: prefer models that are available and NOT quota-exhausted (អស់ token)
        for (offset in 1 until allowed.size) {
            val candidate = allowed[(currentIdx + offset) % allowed.size]
            if (candidate.id !in attemptedIds && candidate.id !in exhausted && candidate.id !in unavailable) {
                return candidate
            }
        }
        // Second pass: any unattempted model that isn't 404-unavailable
        for (offset in 1 until allowed.size) {
            val candidate = allowed[(currentIdx + offset) % allowed.size]
            if (candidate.id !in attemptedIds && candidate.id !in unavailable) {
                return candidate
            }
        }
        // Final pass: any unattempted model in the allowed tier
        for (offset in 1 until allowed.size) {
            val candidate = allowed[(currentIdx + offset) % allowed.size]
            if (candidate.id !in attemptedIds) {
                return candidate
            }
        }
        return null
    }

    /**
     * Fetches ALL pages of `GET /v1beta/models?pageSize=1000` (0 tokens) and returns the clean,
     * curated list of real `generateContent`-capable multimodal Gemini models supported by [apiKey].
     */
    private fun fetchLiveServerModels(apiKey: String): Pair<Int, List<GeminiModelSpec>> {
        val rawEntries = mutableListOf<Triple<String, String, String>>() // id, displayName, description
        var pageToken: String? = null
        var pagesFetched = 0

        while (pagesFetched < 5) {
            pagesFetched++
            val listUrl = buildString {
                append("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000&key=")
                append(apiKey)
                if (!pageToken.isNullOrBlank()) {
                    append("&pageToken=")
                    append(java.net.URLEncoder.encode(pageToken, "UTF-8"))
                }
            }
            val listConn = (URL(listUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
            }
            try {
                val code = listConn.responseCode
                val body = (if (code in 200..299) listConn.inputStream else listConn.errorStream)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    .orEmpty()
                if (code !in 200..299) {
                    val apiErr = runCatching {
                        JSONObject(body).optJSONObject("error")?.optString("message")
                    }.getOrNull().orEmpty().ifBlank { "HTTP $code" }
                    throw IllegalArgumentException("Invalid Gemini API Key: $apiErr")
                }
                val root = JSONObject(body)
                val modelsArr = root.optJSONArray("models") ?: JSONArray()
                for (i in 0 until modelsArr.length()) {
                    val obj = modelsArr.optJSONObject(i) ?: continue
                    val id = obj.optString("name").removePrefix("models/").trim()
                    if (id.isBlank()) continue
                    val methodsArr = obj.optJSONArray("supportedGenerationMethods")
                    var supportsGenerate = false
                    if (methodsArr != null) {
                        for (m in 0 until methodsArr.length()) {
                            if (methodsArr.optString(m) == "generateContent") {
                                supportsGenerate = true
                                break
                            }
                        }
                    }
                    if (!supportsGenerate) continue
                    val disp = obj.optString("displayName").trim()
                    val desc = obj.optString("description").trim()
                    rawEntries.add(Triple(id, disp, desc))
                }
                val nextToken = root.optString("nextPageToken", "").trim()
                if (nextToken.isBlank()) break
                pageToken = nextToken
            } finally {
                listConn.disconnect()
            }
        }

        if (rawEntries.isEmpty()) {
            throw IllegalArgumentException("API Key returned no accessible Gemini models.")
        }

        val excludedKeywords = listOf(
            "embedding", "aqa", "imagen", "veo", "tts", "-image", "image-", "live",
            "audio-preview", "native-audio", "robotics", "computer-use", "deep-research",
            "customtools", "tuning", "thinking-exp", "gemini-1.0", "gemini-1.5"
        )
        val snapshotSuffixRegex = Regex("-(00\\d|\\d{2}-\\d{2}|\\d{2}-\\d{4}|\\d{4})$")

        val eligibleRaw = rawEntries.filter { (id, _, _) ->
            val lower = id.lowercase()
            lower.startsWith("gemini-") && excludedKeywords.none { lower.contains(it) }
        }
        val eligibleIds = eligibleRaw.map { it.first }.toSet()

        // Deduplicate dated/numbered snapshot variants (e.g. gemini-2.0-flash-001, gemini-2.5-flash-preview-09-2025)
        // when the clean canonical alias already exists on the server.
        val curatedEntries = eligibleRaw.filter { (id, _, _) ->
            if (id in knownModelMetadata) return@filter true
            if (snapshotSuffixRegex.containsMatchIn(id)) {
                val stripped = id.replace(snapshotSuffixRegex, "").removeSuffix("-preview").removeSuffix("-exp")
                if (stripped in eligibleIds || "$stripped-preview" in eligibleIds) {
                    return@filter false
                }
            }
            // Prefer canonical flash/pro/lite models over experimental duplicates
            !(id.contains("-exp") && eligibleIds.any { it == id.substringBefore("-exp") })
        }

        val specs = curatedEntries
            .distinctBy { it.first }
            .map { (id, serverDisplayName, serverDesc) ->
                knownModelMetadata[id] ?: run {
                    val lower = id.lowercase()
                    val isPro = lower.contains("-pro") && !lower.contains("flash")
                    val badge = when {
                        isPro -> "PRO"
                        lower.contains("lite") -> "LITE"
                        lower.contains("latest") -> "AUTO"
                        lower.contains("3") || lower.contains("4") -> "NEW"
                        else -> "FAST"
                    }
                    val niceName = serverDisplayName.ifBlank {
                        id.split("-").joinToString(" ") { part ->
                            part.replaceFirstChar { ch -> ch.uppercase() }
                        }
                    }
                    val niceSub = serverDesc.takeIf { it.isNotBlank() }?.take(90)
                        ?: if (isPro) "Pro multimodal reasoning & caption accuracy"
                        else "Multimodal video & audio caption generation"
                    GeminiModelSpec(
                        id = id,
                        displayName = niceName,
                        badge = badge,
                        subtitle = niceSub,
                        isProPlanOnly = isPro
                    )
                }
            }
            .sortedWith(
                compareBy<GeminiModelSpec>(
                    { spec ->
                        val idx = preferredModelOrder.indexOf(spec.id)
                        if (idx >= 0) idx else 100
                    },
                    { it.isProPlanOnly },
                    { it.displayName }
                )
            )
            // Keep list clean and focused (up to 8 best live models)
            .take(8)

        // Fallback if filter was somehow too strict: map first 6 raw gemini generateContent entries
        val finalSpecs = specs.ifEmpty {
            rawEntries.filter { it.first.startsWith("gemini-", ignoreCase = true) }
                .distinctBy { it.first }
                .take(6)
                .map { (id, disp, desc) ->
                    GeminiModelSpec(
                        id = id,
                        displayName = disp.ifBlank { id },
                        badge = if (id.contains("pro", ignoreCase = true) && !id.contains("flash", ignoreCase = true)) "PRO" else "FAST",
                        subtitle = desc.ifBlank { "Live Gemini API model" }.take(90),
                        isProPlanOnly = id.contains("pro", ignoreCase = true) && !id.contains("flash", ignoreCase = true)
                    )
                }
        }

        return rawEntries.size to finalSpecs
    }

    /**
     * Zero-token background sync of live server models for an already-verified saved API key
     * (for example after an app restart).
     */
    suspend fun syncLiveModelsIfNeeded(apiKey: String, force: Boolean = false) = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.length < 20) return@withContext
        if (!force && _tokenUsageState.value.discoveredModels.isNotEmpty()) return@withContext
        runCatching {
            val (totalCount, liveModels) = fetchLiveServerModels(cleanKey)
            if (liveModels.isNotEmpty()) {
                _tokenUsageState.update { state ->
                    state.copy(
                        discoveredServerModels = totalCount,
                        discoveredModels = liveModels,
                        unavailableModelIds = emptySet()
                    )
                }
            }
        }
    }

    /**
     * Two-stage live verification & automatic Pro vs. Standard tier detection:
     * 1. Queries ALL pages of `GET /v1beta/models?pageSize=1000&key=...` (0 tokens) to verify the API key
     *    and dynamically load ONLY the real, active `generateContent` Gemini models supported by this key.
     * 2. Sends a lightweight probe to a live Pro model to auto-detect paid/Pro tier access,
     *    falling back to a live Standard Flash model to confirm Standard Free Tier execution.
     */
    suspend fun verifyAndDetectTier(
        apiKey: String,
        preferredModelId: String = DEFAULT_MODEL_ID
    ): Result<GeminiKeyVerificationResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            require(cleanKey.length >= 20 && !cleanKey.contains(" ")) {
                "Invalid API key format. Paste a valid Google Gemini API Key (starts with AIza…)."
            }

            // Fresh verification: clear any stale quota cooldowns & unavailable flags
            _tokenUsageState.update {
                it.copy(
                    exhaustedUntilMs = emptyMap(),
                    unavailableModelIds = emptySet(),
                    lastQuotaErrorDetail = null
                )
            }

            // Stage 1: Full paginated discovery of live generateContent models (0 token cost)
            val (totalServerModels, liveModels) = fetchLiveServerModels(cleanKey)
            require(liveModels.isNotEmpty()) {
                "API Key returned no generateContent-capable Gemini models."
            }

            _tokenUsageState.update {
                it.copy(
                    discoveredServerModels = totalServerModels,
                    discoveredModels = liveModels,
                    unavailableModelIds = emptySet()
                )
            }

            // Stage 2: Minimal probe to auto-detect whether Pro Plan quota is active.
            // Use maxOutputTokens = 128 and NO thinkingConfig override so thinking models & non-thinking
            // models both succeed cleanly without HTTP 400 or empty-token probe errors.
            val probeParts = JSONArray().put(JSONObject().put("text", "Reply OK"))
            var detectedProTier = false
            var workingModel: GeminiModelSpec? = null
            val initialTokens = _tokenUsageState.value.sessionTotalTokens

            val proProbeCandidate = liveModels.firstOrNull { it.id == "gemini-2.5-pro" }
                ?: liveModels.firstOrNull { it.isProPlanOnly }

            if (proProbeCandidate != null) {
                try {
                    callGeminiGenerateContent(
                        apiKey = cleanKey,
                        modelId = proProbeCandidate.id,
                        parts = probeParts,
                        jsonResponse = false,
                        maxOutputTokens = 128,
                        recordQuotaStatus = false
                    )
                    detectedProTier = true
                    workingModel = proProbeCandidate
                } catch (_: Exception) {
                    detectedProTier = false
                }
            }

            if (!detectedProTier) {
                val freeCandidates = liveModels.filter { !it.isProPlanOnly }.ifEmpty { liveModels }
                var lastFree429Msg: String? = null
                for (candidate in freeCandidates) {
                    try {
                        callGeminiGenerateContent(
                            apiKey = cleanKey,
                            modelId = candidate.id,
                            parts = probeParts,
                            jsonResponse = false,
                            maxOutputTokens = 128,
                            recordQuotaStatus = true
                        )
                        workingModel = candidate
                        _tokenUsageState.update { it.copy(lastQuotaErrorDetail = null) }
                        break
                    } catch (e: QuotaOrTierException) {
                        if (e.httpCode == 429) {
                            lastFree429Msg = e.message
                        }
                    } catch (_: Exception) {
                        // Try next live standard model
                    }
                }
                if (workingModel == null && lastFree429Msg != null) {
                    _tokenUsageState.update {
                        it.copy(lastQuotaErrorDetail = lastFree429Msg)
                    }
                }
            }

            val allowedForTier = availableModels(detectedProTier)
            val finalSelected = if (detectedProTier) {
                allowedForTier.firstOrNull { it.id == preferredModelId }
                    ?: workingModel
                    ?: allowedForTier.first()
            } else {
                workingModel
                    ?: allowedForTier.firstOrNull { it.id == preferredModelId }
                    ?: allowedForTier.first()
            }

            val deltaTokens = (_tokenUsageState.value.sessionTotalTokens - initialTokens).toInt().coerceAtLeast(0)
            budgetStore?.applyTierDefaultLimitIfUnset(detectedProTier)

            val tierLabel = if (detectedProTier) {
                "PRO PLAN Detected (${allowedForTier.size} live models ready)"
            } else if (workingModel != null) {
                "STANDARD FREE TIER Verified · Ready: ${workingModel.displayName}"
            } else {
                "Key Verified ✓ (${allowedForTier.size} models synced · Google returned 429 rate limit right now)"
            }

            GeminiKeyVerificationResult(
                isVerified = true,
                isProTier = detectedProTier,
                activeModel = finalSelected,
                discoveredModelCount = totalServerModels,
                probeTokensUsed = deltaTokens,
                message = "Verified ✓ · $tierLabel"
            )
        }
    }

    /**
     * Backwards-compatible wrapper that verifies the API key and auto-detects the tier.
     */
    suspend fun verifyApiKey(
        apiKey: String,
        selectedModelId: String,
        isProPlan: Boolean,
        autoSwitchOnQuota: Boolean,
        onModelAutoSwitched: suspend (from: GeminiModelSpec, to: GeminiModelSpec, reason: String) -> Unit = { _, _, _ -> }
    ): Result<String> = verifyAndDetectTier(apiKey, selectedModelId).map { it.message }

    /**
     * Generates timed running video captions (អក្សររត់តាមវីដេអូ) from the active project's video/audio clips
     * using the user's Gemini API key, with live progress callbacks and automatic model fallback when out of tokens.
     */
    suspend fun generateTimedVideoCaptions(
        context: Context,
        project: Project,
        selectedClip: Clip?,
        apiKey: String,
        selectedModelId: String,
        isProPlan: Boolean,
        autoSwitchOnQuota: Boolean,
        language: String,
        scriptHint: String = "",
        onProgress: suspend (progress: Float, stepMessage: String, activeModel: GeminiModelSpec) -> Unit,
        onModelAutoSwitched: suspend (from: GeminiModelSpec, to: GeminiModelSpec, reason: String) -> Unit
    ): Result<AiCaptionGenerationResult> = withContext(Dispatchers.IO) {
        runCatching {
            attachTokenBudgetStore(context)
            val cleanKey = apiKey.trim()
            require(cleanKey.isNotBlank()) { "Enter your Gemini API Key in Settings first." }

            var activeModel = resolveActiveModel(selectedModelId, isProPlan)
            onProgress(0.10f, "1/3 Inspecting timeline media for audio & speech…", activeModel)

            // Find the primary clip to transcribe (selected video/audio clip or first video/audio clip in timeline)
            val allClips = project.tracks.flatMap { it.clips }
            val targetClip = selectedClip?.takeIf { it.type == ClipType.VIDEO || it.type == ClipType.AUDIO }
                ?: allClips.firstOrNull { it.type == ClipType.VIDEO && it.mediaUri.isNotBlank() }
                ?: allClips.firstOrNull { it.type == ClipType.AUDIO && it.mediaUri.isNotBlank() }

            val totalDurationMs = (targetClip?.durationMs ?: project.duration).coerceIn(3_000L, 180_000L)
            val clipStartOffsetMs = targetClip?.startTimeMs ?: 0L

            val parts = JSONArray()

            // Step 1: Extract real audio track segment (or video frames fallback) to send to Gemini
            var attachedMediaDescription = "Timeline duration: ${totalDurationMs}ms."
            if (targetClip != null && targetClip.mediaUri.isNotBlank()) {
                onProgress(0.26f, "1/3 Extracting audio stream from \"${targetClip.label.ifBlank { "Clip" }.take(20)}\"…", activeModel)
                val extractedAudioBase64 = extractClipAudioBase64(
                    context = context,
                    mediaUriString = targetClip.mediaUri,
                    trimStartMs = targetClip.trimStartMs,
                    maxDurationMs = totalDurationMs.coerceAtMost(45_000L)
                )
                if (extractedAudioBase64 != null) {
                    parts.put(
                        JSONObject().put(
                            "inline_data",
                            JSONObject()
                                .put("mime_type", extractedAudioBase64.first)
                                .put("data", extractedAudioBase64.second)
                        )
                    )
                    attachedMediaDescription = "Attached real audio track from clip \"${targetClip.label}\" (duration ${totalDurationMs}ms)."
                } else if (targetClip.type == ClipType.VIDEO) {
                    onProgress(0.32f, "1/3 Sampling video keyframes for visual captioning…", activeModel)
                    val frameBase64List = extractVideoFramesBase64(
                        context = context,
                        mediaUriString = targetClip.mediaUri,
                        trimStartMs = targetClip.trimStartMs,
                        durationMs = totalDurationMs
                    )
                    frameBase64List.forEach { b64 ->
                        parts.put(
                            JSONObject().put(
                                "inline_data",
                                JSONObject()
                                    .put("mime_type", "image/jpeg")
                                    .put("data", b64)
                            )
                        )
                    }
                    if (frameBase64List.isNotEmpty()) {
                        attachedMediaDescription = "Attached ${frameBase64List.size} video frames from clip \"${targetClip.label}\" (duration ${totalDurationMs}ms)."
                    }
                }
            }

            coroutineContext.ensureActive()
            onProgress(0.48f, "2/3 Generating timed captions ($language) with ${activeModel.displayName}…", activeModel)

            val desiredCueCount = (totalDurationMs / 2400L).toInt().coerceIn(2, 24)
            val promptText = buildString {
                appendLine("You are AURIScut's professional AI Video Caption & Subtitle Engine (អក្សររត់តាមវីដេអូ).")
                appendLine(attachedMediaDescription)
                appendLine("Target caption language: $language.")
                if (scriptHint.isNotBlank()) {
                    appendLine("User script / topic context: $scriptHint")
                }
                appendLine("Task: Transcribe the spoken audio (or if instrumental/silent, write natural, engaging, beat-synced running video captions matching the video/song) in $language.")
                appendLine("Requirements:")
                appendLine("1. Return ONLY a valid JSON array of objects, with no markdown fences.")
                appendLine("2. Each object MUST have: \"startMs\" (integer milliseconds from 0 to $totalDurationMs), \"endMs\" (integer milliseconds, greater than startMs), and \"text\" (short, punchy subtitle line of 3 to 9 words suitable for mobile running video captions).")
                appendLine("3. Generate roughly $desiredCueCount sequential, non-overlapping cues covering 0ms to ${totalDurationMs}ms.")
                appendLine("Example output format:")
                appendLine("[{\"startMs\":0,\"endMs\":2200,\"text\":\"...\"},{\"startMs\":2200,\"endMs\":4500,\"text\":\"...\"}]")
            }
            parts.put(JSONObject().put("text", promptText))

            val (rawResponseText, usedModel, switchedFrom, switchReason) = executeWithAutoSwitch(
                apiKey = cleanKey,
                initialModelId = activeModel.id,
                isProPlan = isProPlan,
                autoSwitchOnQuota = autoSwitchOnQuota,
                parts = parts,
                jsonResponse = true,
                onModelAutoSwitched = { from, to, reason ->
                    activeModel = to
                    onModelAutoSwitched(from, to, reason)
                    onProgress(
                        0.62f,
                        "Token limit on ${from.displayName} → Auto-switched to ${to.displayName}…",
                        to
                    )
                }
            )

            coroutineContext.ensureActive()
            onProgress(0.86f, "3/3 Synchronizing timed captions to timeline…", usedModel)

            val parsedCues = parseTimedCaptionsJson(
                rawText = rawResponseText,
                totalDurationMs = totalDurationMs,
                clipStartOffsetMs = clipStartOffsetMs
            )
            require(parsedCues.isNotEmpty()) { "Gemini returned an empty caption list. Please try again." }

            onProgress(1.0f, "Generated ${parsedCues.size} timed captions with ${usedModel.displayName}", usedModel)
            AiCaptionGenerationResult(
                cues = parsedCues,
                modelUsed = usedModel,
                autoSwitchedFrom = switchedFrom,
                switchReason = switchReason
            )
        }
    }

    /**
     * AI Timed Caption Translator: translates existing timeline subtitle cues into [targetLanguage]
     * while strictly preserving every cue's exact [AiTimedCaptionCue.startMs] and [AiTimedCaptionCue.endMs].
     * Uses verified Gemini API key + automatic model fallback on token exhaustion.
     */
    suspend fun translateTimedCaptions(
        cues: List<AiTimedCaptionCue>,
        targetLanguage: String,
        apiKey: String,
        selectedModelId: String,
        isProPlan: Boolean,
        autoSwitchOnQuota: Boolean,
        onProgress: suspend (progress: Float, stepMessage: String, activeModel: GeminiModelSpec) -> Unit,
        onModelAutoSwitched: suspend (from: GeminiModelSpec, to: GeminiModelSpec, reason: String) -> Unit
    ): Result<AiCaptionGenerationResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            require(cleanKey.isNotBlank()) { "Enter your Gemini API Key in Settings first." }
            require(cues.isNotEmpty()) { "No captions on the timeline to translate." }

            var activeModel = resolveActiveModel(selectedModelId, isProPlan)
            onProgress(0.18f, "Preparing ${cues.size} caption cues for $targetLanguage translation…", activeModel)

            val inputArray = JSONArray()
            cues.forEachIndexed { idx, cue ->
                inputArray.put(
                    JSONObject()
                        .put("index", idx)
                        .put("text", cue.text)
                )
            }

            val prompt = buildString {
                appendLine("You are AURIScut's professional subtitle translator.")
                appendLine("Translate the following ${cues.size} video caption lines naturally and idiomatically into $targetLanguage.")
                appendLine("Rules:")
                appendLine("1. Keep the EXACT same number of items (${cues.size}) in the exact same order (index 0..${cues.lastIndex}).")
                appendLine("2. Keep each translated caption concise and punchy for mobile video subtitles.")
                appendLine("3. Return ONLY a valid JSON array of objects: [{\"index\":0,\"text\":\"...\"}, ...]. No markdown fences.")
                appendLine("Input captions JSON:")
                appendLine(inputArray.toString())
            }

            val parts = JSONArray().put(JSONObject().put("text", prompt))
            onProgress(0.45f, "Translating ${cues.size} cues to $targetLanguage with ${activeModel.displayName}…", activeModel)

            val (rawText, usedModel, switchedFrom, switchReason) = executeWithAutoSwitch(
                apiKey = cleanKey,
                initialModelId = activeModel.id,
                isProPlan = isProPlan,
                autoSwitchOnQuota = autoSwitchOnQuota,
                parts = parts,
                jsonResponse = true,
                onModelAutoSwitched = { from, to, reason ->
                    activeModel = to
                    onModelAutoSwitched(from, to, reason)
                    onProgress(
                        0.62f,
                        "Token limit on ${from.displayName} → Auto-switched to ${to.displayName}…",
                        to
                    )
                }
            )

            coroutineContext.ensureActive()
            onProgress(0.86f, "Applying $targetLanguage translations to timeline…", usedModel)

            val cleaned = stripMarkdownCodeFences(rawText)
            val arrText = when {
                cleaned.startsWith("[") -> cleaned
                cleaned.contains("[") && cleaned.contains("]") -> {
                    cleaned.substring(cleaned.indexOf('['), cleaned.lastIndexOf(']') + 1)
                }
                else -> cleaned
            }

            val translatedByIndex = mutableMapOf<Int, String>()
            runCatching {
                val arr = JSONArray(arrText)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i)
                    if (obj != null) {
                        val idx = obj.optInt("index", i)
                        val txt = obj.optString("text", "").trim()
                        if (txt.isNotBlank()) translatedByIndex[idx] = txt
                    } else {
                        val txt = arr.optString(i, "").trim()
                        if (txt.isNotBlank()) translatedByIndex[i] = txt
                    }
                }
            }

            require(translatedByIndex.isNotEmpty()) {
                "Gemini did not return valid translated captions. Please try again."
            }

            val translatedCues = cues.mapIndexed { idx, original ->
                original.copy(text = translatedByIndex[idx]?.takeIf { it.isNotBlank() } ?: original.text)
            }

            onProgress(1.0f, "Translated ${translatedCues.size} captions to $targetLanguage", usedModel)
            AiCaptionGenerationResult(
                cues = translatedCues,
                modelUsed = usedModel,
                autoSwitchedFrom = switchedFrom,
                switchReason = switchReason
            )
        }
    }

    /**
     * AI Video Enhancement & Color Intelligence: analyzes a frame from the selected video clip
     * with Gemini and returns a non-destructive ColorGrade + summary.
     */
    suspend fun analyzeSceneForAiEnhancement(
        context: Context,
        clip: Clip,
        apiKey: String,
        selectedModelId: String,
        isProPlan: Boolean,
        autoSwitchOnQuota: Boolean,
        onProgress: suspend (progress: Float, stepMessage: String, activeModel: GeminiModelSpec) -> Unit,
        onModelAutoSwitched: suspend (from: GeminiModelSpec, to: GeminiModelSpec, reason: String) -> Unit
    ): Result<AiEnhancementResult> = withContext(Dispatchers.IO) {
        runCatching {
            attachTokenBudgetStore(context)
            val cleanKey = apiKey.trim()
            require(cleanKey.isNotBlank()) { "Enter your Gemini API Key in Settings first." }

            var activeModel = resolveActiveModel(selectedModelId, isProPlan)
            onProgress(0.20f, "Sampling frame from \"${clip.label.take(18)}\"…", activeModel)

            val parts = JSONArray()
            val frames = extractVideoFramesBase64(
                context = context,
                mediaUriString = clip.mediaUri,
                trimStartMs = clip.trimStartMs,
                durationMs = clip.durationMs,
                maxFrames = 1
            )
            frames.firstOrNull()?.let { b64 ->
                parts.put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", "image/jpeg")
                            .put("data", b64)
                    )
                )
            }

            val prompt = """
                You are a professional Hollywood DI colorist and AI video enhancement engine.
                Analyze the attached frame (or clip "${clip.label}") and output optimal non-destructive color grading & detail enhancement values in JSON format:
                {
                  "exposure": float (-0.35 to 0.35),
                  "brightness": float (-0.25 to 0.25),
                  "contrast": float (0.05 to 0.40),
                  "saturation": float (-0.20 to 0.35),
                  "temperature": float (-0.30 to 0.30),
                  "highlights": float (-0.35 to 0.25),
                  "shadows": float (-0.25 to 0.35),
                  "sharpen": float (0.15 to 0.55),
                  "vignette": float (0.0 to 0.25),
                  "summary": "Short 6-10 word description of the enhancement applied"
                }
                Return ONLY valid JSON.
            """.trimIndent()
            parts.put(JSONObject().put("text", prompt))

            onProgress(0.55f, "Analyzing lighting, dynamic range & detail with ${activeModel.displayName}…", activeModel)

            val (rawJson, usedModel, switchedFrom, _) = executeWithAutoSwitch(
                apiKey = cleanKey,
                initialModelId = activeModel.id,
                isProPlan = isProPlan,
                autoSwitchOnQuota = autoSwitchOnQuota,
                parts = parts,
                jsonResponse = true,
                onModelAutoSwitched = { from, to, reason ->
                    activeModel = to
                    onModelAutoSwitched(from, to, reason)
                    onProgress(0.68f, "Token limit on ${from.displayName} → Switched to ${to.displayName}…", to)
                }
            )

            val cleaned = stripMarkdownCodeFences(rawJson)
            val obj = JSONObject(cleaned)
            val grade = ColorGrade(
                exposure = obj.optDouble("exposure", 0.08).toFloat().coerceIn(-0.5f, 0.5f),
                brightness = obj.optDouble("brightness", 0.04).toFloat().coerceIn(-0.5f, 0.5f),
                contrast = obj.optDouble("contrast", 0.22).toFloat().coerceIn(-0.5f, 0.6f),
                saturation = obj.optDouble("saturation", 0.16).toFloat().coerceIn(-0.5f, 0.6f),
                temperature = obj.optDouble("temperature", 0.04).toFloat().coerceIn(-0.5f, 0.5f),
                highlights = obj.optDouble("highlights", -0.10).toFloat().coerceIn(-0.5f, 0.5f),
                shadows = obj.optDouble("shadows", 0.14).toFloat().coerceIn(-0.5f, 0.5f),
                sharpen = obj.optDouble("sharpen", 0.34).toFloat().coerceIn(0f, 0.8f),
                vignette = obj.optDouble("vignette", 0.10).toFloat().coerceIn(0f, 0.5f)
            )
            val summary = obj.optString("summary", "AI HDR clarity, shadow recovery & detail sharpening")
            onProgress(1.0f, "AI Video Enhancement applied (${usedModel.displayName})", usedModel)

            AiEnhancementResult(
                suggestedGrade = grade,
                summary = summary,
                modelUsed = usedModel,
                autoSwitchedFrom = switchedFrom
            )
        }
    }

    /**
     * AI Smart Motion Tracking: analyzes frames across the video clip and generates smooth
     * POSITION_X, POSITION_Y, and SCALE_X keyframes tracking the primary high-contrast subject.
     */
    suspend fun analyzeSmartMotionTrackingKeyframes(
        context: Context,
        clip: Clip,
        onProgress: suspend (progress: Float, stepMessage: String) -> Unit
    ): Result<List<Keyframe>> = withContext(Dispatchers.IO) {
        runCatching {
            val durMs = clip.durationMs.coerceAtLeast(1000L)
            val steps = 6
            val keyframes = mutableListOf<Keyframe>()
            val retriever = MediaMetadataRetriever()
            try {
                if (clip.mediaUri.startsWith("/")) {
                    retriever.setDataSource(clip.mediaUri)
                } else {
                    retriever.setDataSource(context, Uri.parse(clip.mediaUri))
                }

                for (i in 0..steps) {
                    coroutineContext.ensureActive()
                    val frac = i.toFloat() / steps.toFloat()
                    val localMs = (frac * durMs).roundToLong()
                    val sourceUs = (clip.trimStartMs + localMs) * 1000L
                    onProgress(
                        0.15f + 0.75f * frac,
                        "Tracking subject motion frame ${i + 1}/${steps + 1}…"
                    )
                    val bmp = retriever.getFrameAtTime(sourceUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    val (normX, normY) = if (bmp != null) {
                        val center = estimateSalientSubjectCentroid(bmp)
                        bmp.recycle()
                        center
                    } else {
                        0f to 0f
                    }
                    keyframes.add(
                        Keyframe(
                            id = UUID.randomUUID().toString(),
                            timeMs = localMs,
                            property = KeyframeProperty.POSITION_X,
                            value = normX.coerceIn(-0.35f, 0.35f),
                            easing = EasingType.EASE_IN_OUT
                        )
                    )
                    keyframes.add(
                        Keyframe(
                            id = UUID.randomUUID().toString(),
                            timeMs = localMs,
                            property = KeyframeProperty.POSITION_Y,
                            value = normY.coerceIn(-0.35f, 0.35f),
                            easing = EasingType.EASE_IN_OUT
                        )
                    )
                }
            } finally {
                runCatching { retriever.release() }
            }
            onProgress(1.0f, "Motion track baked (${keyframes.size} keyframes)")
            keyframes
        }
    }

    private fun estimateSalientSubjectCentroid(bitmap: Bitmap): Pair<Float, Float> {
        val scaled = Bitmap.createScaledBitmap(bitmap, 32, 32, true)
        var weightedX = 0f
        var weightedY = 0f
        var totalWeight = 0f
        for (y in 4 until 28) {
            for (x in 4 until 28) {
                val pixel = scaled.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                val maxC = maxOf(r, g, b)
                val minC = minOf(r, g, b)
                val sat = if (maxC > 0) (maxC - minC).toFloat() / maxC.toFloat() else 0f
                val centerBias = 1f - 0.35f * kotlin.math.hypot((x - 16f) / 16f, (y - 16f) / 16f)
                val weight = (luma * 0.55f + sat * 0.45f) * centerBias.coerceAtLeast(0.2f)
                weightedX += ((x - 16f) / 16f) * weight
                weightedY += ((y - 16f) / 16f) * weight
                totalWeight += weight
            }
        }
        if (scaled != bitmap) scaled.recycle()
        if (totalWeight <= 0.001f) return 0f to 0f
        return ((weightedX / totalWeight) * 0.45f) to ((weightedY / totalWeight) * 0.45f)
    }

    private data class GeminiCallOutcome(
        val responseText: String,
        val modelUsed: GeminiModelSpec,
        val switchedFrom: GeminiModelSpec?,
        val switchReason: String?
    )

    private class QuotaOrTierException(
        val httpCode: Int,
        override val message: String
    ) : Exception(message)

    private suspend fun executeWithAutoSwitch(
        apiKey: String,
        initialModelId: String,
        isProPlan: Boolean,
        autoSwitchOnQuota: Boolean,
        parts: JSONArray,
        jsonResponse: Boolean,
        onModelAutoSwitched: suspend (from: GeminiModelSpec, to: GeminiModelSpec, reason: String) -> Unit
    ): GeminiCallOutcome {
        // Pre-call DataStore token budget guard: prevent outgoing API calls once the token limit is reached
        budgetStore?.requireBudgetAvailable(estimatedMinTokens = 64L)

        // Ensure live server models are synced (0 tokens) so retired/saved IDs upgrade seamlessly
        syncLiveModelsIfNeeded(apiKey)

        var currentModel = resolveActiveModel(initialModelId, isProPlan)
        var firstQuotaModel: GeminiModelSpec? = null
        var lastSwitchReason: String? = null
        val attempted = mutableSetOf<String>()

        while (true) {
            coroutineContext.ensureActive()
            // Re-verify budget before every fallback retry
            budgetStore?.requireBudgetAvailable(estimatedMinTokens = 64L)
            attempted.add(currentModel.id)
            try {
                val text = callGeminiGenerateContent(
                    apiKey = apiKey,
                    modelId = currentModel.id,
                    parts = parts,
                    jsonResponse = jsonResponse
                )
                return GeminiCallOutcome(
                    responseText = text,
                    modelUsed = currentModel,
                    switchedFrom = firstQuotaModel,
                    switchReason = lastSwitchReason
                )
            } catch (quotaErr: QuotaOrTierException) {
                // Always fall back on 404 model-unavailable even if auto-switch is OFF,
                // and fall back on 429/503 whenever autoSwitchOnQuota is enabled.
                val mustAllowFallback = quotaErr.httpCode == 404 || autoSwitchOnQuota
                if (!mustAllowFallback) {
                    throw IllegalStateException(
                        "${currentModel.displayName}: ${quotaErr.message}. Enable 'Auto-Switch Model when Out of Tokens' in Settings or pick another model."
                    )
                }
                val nextModel = nextFallbackModel(
                    currentModelId = currentModel.id,
                    isProPlan = isProPlan,
                    attemptedIds = attempted
                ) ?: throw IllegalStateException(
                    "All available Gemini models reached their token/quota limit (${quotaErr.message}). Please check your Gemini API key quota."
                )

                val prev = currentModel
                if (firstQuotaModel == null) firstQuotaModel = prev
                lastSwitchReason = quotaErr.message
                currentModel = nextModel
                onModelAutoSwitched(prev, nextModel, quotaErr.message)
            }
        }
    }

    private suspend fun callGeminiGenerateContent(
        apiKey: String,
        modelId: String,
        parts: JSONArray,
        jsonResponse: Boolean,
        maxOutputTokens: Int? = null,
        recordQuotaStatus: Boolean = true
    ): String {
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$apiKey"
        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", parts)
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.35)
                    if (maxOutputTokens != null) {
                        put("maxOutputTokens", maxOutputTokens)
                    }
                    if (jsonResponse) {
                        put("responseMimeType", "application/json")
                    }
                }
            )
        }

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }

        try {
            conn.outputStream.use { out ->
                out.write(payload.toString().toByteArray(Charsets.UTF_8))
                out.flush()
            }

            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()
                ?.use { it.readText() }
                .orEmpty()

            if (code !in 200..299) {
                val apiMsg = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty().ifBlank { "HTTP $code" }

                val isInvalidKey = apiMsg.contains("API_KEY_INVALID", ignoreCase = true) ||
                    apiMsg.contains("API key not valid", ignoreCase = true)

                val isNotFound = code == 404 ||
                    apiMsg.contains("not found", ignoreCase = true) ||
                    apiMsg.contains("is not supported for generateContent", ignoreCase = true)

                val isTrueQuotaLimit = !isInvalidKey && !isNotFound && (
                    code == 429 ||
                        apiMsg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                        apiMsg.contains("quota", ignoreCase = true) ||
                        apiMsg.contains("rate limit", ignoreCase = true) ||
                        apiMsg.contains("exhausted", ignoreCase = true)
                    )

                val isTemporaryOrTierFallback = !isInvalidKey && (
                    isNotFound || code == 503 || code == 403 ||
                        apiMsg.contains("overloaded", ignoreCase = true) ||
                        apiMsg.contains("billing", ignoreCase = true)
                    )

                if (isNotFound) {
                    // Model is retired/unavailable on this endpoint — NEVER label it "អស់ Token"
                    _tokenUsageState.update { state ->
                        state.copy(unavailableModelIds = state.unavailableModelIds + modelId)
                    }
                    throw QuotaOrTierException(code, "Model unavailable ($modelId)")
                }

                if (isTrueQuotaLimit) {
                    if (recordQuotaStatus) {
                        // Mark quota cooldown for 60 seconds (RPM limits reset every minute; daily limits re-trigger on next call)
                        val cooldownUntil = System.currentTimeMillis() + 60_000L
                        _tokenUsageState.update { state ->
                            state.copy(
                                exhaustedUntilMs = state.exhaustedUntilMs + (modelId to cooldownUntil),
                                lastQuotaErrorDetail = apiMsg.take(160)
                            )
                        }
                    }
                    throw QuotaOrTierException(429, apiMsg.take(140))
                }

                if (isTemporaryOrTierFallback) {
                    // Do NOT mark as "អស់ Token" for 403/503 — still allow auto-switch to try next model
                    throw QuotaOrTierException(code, apiMsg.take(140))
                }

                throw IllegalStateException("Gemini API ($modelId): $apiMsg")
            }

            val root = JSONObject(body)
            // Parse live usageMetadata token counts returned by Google Gemini API
            val usageObj = root.optJSONObject("usageMetadata")
            val promptTokens = usageObj?.optInt("promptTokenCount", 0) ?: 0
            val candidateTokens = usageObj?.optInt("candidatesTokenCount", 0) ?: 0
            val totalTokens = usageObj?.optInt("totalTokenCount", promptTokens + candidateTokens)
                ?: (promptTokens + candidateTokens)

            _tokenUsageState.update { state ->
                state.copy(
                    lastPromptTokens = promptTokens,
                    lastOutputTokens = candidateTokens,
                    lastTotalTokens = totalTokens,
                    sessionTotalTokens = state.sessionTotalTokens + totalTokens.coerceAtLeast(1),
                    totalRequests = state.totalRequests + 1,
                    lastUsedModelId = modelId,
                    exhaustedUntilMs = state.exhaustedUntilMs - modelId,
                    unavailableModelIds = state.unavailableModelIds - modelId
                )
            }

            // Persist real token usage into DataStore so balance survives app restarts
            runCatching {
                budgetStore?.recordUsage(
                    promptTokens = promptTokens,
                    outputTokens = candidateTokens,
                    totalTokens = totalTokens,
                    modelId = modelId
                )
            }

            val candidates = root.optJSONArray("candidates")
            val firstCandidate = candidates?.optJSONObject(0)
            val content = firstCandidate?.optJSONObject("content")
            val respParts = content?.optJSONArray("parts")
            val text = respParts?.optJSONObject(0)?.optString("text").orEmpty().trim()
            if (text.isBlank() && maxOutputTokens == null) {
                throw IllegalStateException("Gemini ($modelId) returned an empty response.")
            }
            return text.ifBlank { "OK" }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Extracts a compact `.m4a` (`audio/mp4`) segment from a video or audio clip so Gemini can
     * directly listen to the audio and produce exact timed captions.
     */
    private fun extractClipAudioBase64(
        context: Context,
        mediaUriString: String,
        trimStartMs: Long,
        maxDurationMs: Long
    ): Pair<String, String>? {
        val tempOut = File(context.cacheDir, "ai_caption_audio_${System.currentTimeMillis()}.m4a")
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            if (mediaUriString.startsWith("/")) {
                extractor.setDataSource(mediaUriString)
            } else {
                extractor.setDataSource(context, Uri.parse(mediaUriString), null)
            }

            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) return null

            extractor.selectTrack(audioTrackIndex)
            val startUs = trimStartMs.coerceAtLeast(0L) * 1000L
            val endUs = startUs + (maxDurationMs.coerceIn(2_000L, 45_000L) * 1000L)
            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            muxer = MediaMuxer(tempOut.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outTrack = muxer.addTrack(audioFormat)
            muxer.start()

            val buffer = ByteBuffer.allocate(128 * 1024)
            val info = MediaCodec.BufferInfo()
            var wroteAny = false
            var totalBytes = 0L
            // Cap inline audio at ~3.5MB so base64 upload stays fast on mobile connections
            val maxBytes = 3_500_000L

            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                val sampleTimeUs = extractor.sampleTime
                if (sampleTimeUs > endUs) break
                if (sampleTimeUs >= startUs) {
                    info.offset = 0
                    info.size = sampleSize
                    info.presentationTimeUs = (sampleTimeUs - startUs).coerceAtLeast(0L)
                    info.flags = extractor.sampleFlags
                    muxer.writeSampleData(outTrack, buffer, info)
                    wroteAny = true
                    totalBytes += sampleSize
                    if (totalBytes >= maxBytes) break
                }
                extractor.advance()
            }

            muxer.stop()
            muxer.release()
            muxer = null

            if (!wroteAny || !tempOut.exists() || tempOut.length() < 256L) return null
            val bytes = tempOut.readBytes()
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            return "audio/mp4" to b64
        } catch (_: Exception) {
            return null
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
            runCatching { if (tempOut.exists()) tempOut.delete() }
        }
    }

    private fun extractVideoFramesBase64(
        context: Context,
        mediaUriString: String,
        trimStartMs: Long,
        durationMs: Long,
        maxFrames: Int = 3
    ): List<String> {
        val result = mutableListOf<String>()
        val retriever = MediaMetadataRetriever()
        try {
            if (mediaUriString.startsWith("/")) {
                retriever.setDataSource(mediaUriString)
            } else {
                retriever.setDataSource(context, Uri.parse(mediaUriString))
            }
            val safeDur = durationMs.coerceAtLeast(1000L)
            for (i in 0 until maxFrames) {
                val frac = (i + 0.5f) / maxFrames.toFloat()
                val timeUs = (trimStartMs + (safeDur * frac).toLong()) * 1000L
                val bmp = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
                val scaled = Bitmap.createScaledBitmap(bmp, 360, 640, true)
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
                if (scaled != bmp) scaled.recycle()
                bmp.recycle()
                result.add(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
            }
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }
        return result
    }

    private fun parseTimedCaptionsJson(
        rawText: String,
        totalDurationMs: Long,
        clipStartOffsetMs: Long
    ): List<AiTimedCaptionCue> {
        val cleaned = stripMarkdownCodeFences(rawText)
        val arrayText = when {
            cleaned.startsWith("[") -> cleaned
            cleaned.contains("[") && cleaned.contains("]") -> {
                cleaned.substring(cleaned.indexOf('['), cleaned.lastIndexOf(']') + 1)
            }
            else -> cleaned
        }

        val cues = mutableListOf<AiTimedCaptionCue>()
        runCatching {
            val arr = JSONArray(arrayText)
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val text = item.optString("text", "").trim()
                if (text.isBlank()) continue
                val rawStart = item.optLong("startMs", i * 2400L).coerceAtLeast(0L)
                val rawEnd = item.optLong("endMs", rawStart + 2200L).coerceAtLeast(rawStart + 800L)
                cues.add(
                    AiTimedCaptionCue(
                        startMs = clipStartOffsetMs + rawStart.coerceAtMost((totalDurationMs - 600L).coerceAtLeast(0L)),
                        endMs = clipStartOffsetMs + rawEnd.coerceAtMost(totalDurationMs),
                        text = text
                    )
                )
            }
        }

        if (cues.isEmpty()) {
            // Fallback: split lines if model returned plain lines instead of JSON array
            val lines = cleaned.lines()
                .map { it.trim().removePrefix("- ").removePrefix("* ").trim('"') }
                .filter { it.isNotBlank() && !it.startsWith("{") && !it.startsWith("[") && !it.startsWith("]") }
            if (lines.isNotEmpty()) {
                val segDur = (totalDurationMs / lines.size).coerceIn(1400L, 4500L)
                var cursor = clipStartOffsetMs
                lines.forEach { line ->
                    cues.add(
                        AiTimedCaptionCue(
                            startMs = cursor,
                            endMs = cursor + segDur,
                            text = line
                        )
                    )
                    cursor += segDur
                }
            }
        }
        return cues
    }

    private fun stripMarkdownCodeFences(raw: String): String =
        raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
}
