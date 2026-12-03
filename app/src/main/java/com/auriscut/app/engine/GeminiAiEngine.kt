package com.auriscut.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.math.roundToLong
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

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

enum class AiCaptionTrendMode(val label: String, val subtitle: String) {
    VIRAL_TREND("Viral Trend", "2–4 word TikTok/Reels karaoke bursts"),
    EXACT_LYRICS("Song / Lyrics", "Exact vocal & lyric sync for music"),
    CLEAN_SUBTITLE("Clean Sub", "4–7 word readable speech subtitles"),
    VIRAL_HOOK("Viral Hook", "Scroll-stopping hook + story captions")
}

enum class AiCaptionAudioSource(val label: String) {
    AUTO("Auto Sound"),
    AUDIO_TRACK("Audio / Music Track"),
    VIDEO_AUDIO("Video Voice")
}

data class AiTimedCaptionCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val speakerId: Int = 1,
    val speakerLabel: String = "",
    val emphasisWords: List<String> = emptyList()
)

data class AiCaptionGenerationResult(
    val cues: List<AiTimedCaptionCue>,
    val modelUsed: GeminiModelSpec,
    val autoSwitchedFrom: GeminiModelSpec? = null,
    val switchReason: String? = null,
    val audioSourceSummary: String = ""
)

data class AiVoiceoverResult(
    val audioFilePath: String,
    val durationMs: Long,
    val scriptText: String,
    val cues: List<AiTimedCaptionCue>,
    val modelUsed: GeminiModelSpec,
    val autoSwitchedFrom: GeminiModelSpec? = null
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
     * Generates timed running video captions (អក្សររត់តាមវីដេអូ) from the active project's sound/audio
     * and video tracks using the user's Gemini API key, with universal codec decoding (MP3/Opus/WebM/WAV/AAC),
     * Viral Trend / Song Lyrics modes, JSON responseSchema enforcement, and automatic model fallback.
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
        trendMode: AiCaptionTrendMode = AiCaptionTrendMode.VIRAL_TREND,
        audioSource: AiCaptionAudioSource = AiCaptionAudioSource.AUTO,
        wordByWord: Boolean = false,
        removeFillerWords: Boolean = true,
        detectSpeakers: Boolean = false,
        silenceDetection: Boolean = true,
        autoPunctuation: Boolean = true,
        onProgress: suspend (progress: Float, stepMessage: String, activeModel: GeminiModelSpec) -> Unit,
        onModelAutoSwitched: suspend (from: GeminiModelSpec, to: GeminiModelSpec, reason: String) -> Unit
    ): Result<AiCaptionGenerationResult> = withContext(Dispatchers.IO) {
        runCatching {
            attachTokenBudgetStore(context)
            val cleanKey = apiKey.trim()
            require(cleanKey.isNotBlank()) { "Enter your Gemini API Key in Settings first." }

            var activeModel = resolveActiveModel(selectedModelId, isProPlan)
            onProgress(0.10f, "1/3 Inspecting timeline sound & video tracks…", activeModel)

            val allClips = project.tracks.flatMap { it.clips }
            val activeAudioClips = allClips
                .filter { it.type == ClipType.AUDIO && it.mediaUri.isNotBlank() && !it.isMuted && it.volume > 0.02f }
                .sortedBy { it.startTimeMs }
            val anyAudioClip = activeAudioClips.firstOrNull()
                ?: allClips.firstOrNull { it.type == ClipType.AUDIO && it.mediaUri.isNotBlank() }
            val activeVideoClips = allClips
                .filter { it.type == ClipType.VIDEO && it.mediaUri.isNotBlank() }
                .sortedBy { it.startTimeMs }
            val primaryVideoClip = selectedClip?.takeIf { it.type == ClipType.VIDEO && it.mediaUri.isNotBlank() }
                ?: activeVideoClips.firstOrNull()
            val primaryAudioClip = selectedClip?.takeIf { it.type == ClipType.AUDIO && it.mediaUri.isNotBlank() }
                ?: anyAudioClip

            // Smart audio source priority:
            // - AUDIO_TRACK: prioritize Audio/Music track first
            // - VIDEO_AUDIO: prioritize Video track audio first
            // - AUTO: if an Audio clip is selected, OR if the video is muted/silent and an Audio/Music track exists,
            //   transcribe the Audio/Music track first; otherwise try Video audio and fall back to Audio track!
            val candidateOrder: List<Clip> = when (audioSource) {
                AiCaptionAudioSource.AUDIO_TRACK -> listOfNotNull(primaryAudioClip, primaryVideoClip)
                AiCaptionAudioSource.VIDEO_AUDIO -> listOfNotNull(primaryVideoClip, primaryAudioClip)
                AiCaptionAudioSource.AUTO -> {
                    when {
                        selectedClip?.type == ClipType.AUDIO && selectedClip.mediaUri.isNotBlank() ->
                            listOfNotNull(selectedClip, primaryVideoClip)
                        primaryAudioClip != null && (primaryVideoClip == null || primaryVideoClip.isMuted || primaryVideoClip.volume <= 0.05f) ->
                            listOfNotNull(primaryAudioClip, primaryVideoClip)
                        primaryAudioClip != null && primaryVideoClip != null ->
                            // If a separate song/voiceover clip exists alongside video, try unmuted video first;
                            // if video audio is silent or absent, automatically fall back to the audio clip.
                            listOf(primaryVideoClip, primaryAudioClip)
                        else -> listOfNotNull(primaryVideoClip, primaryAudioClip)
                    }
                }
            }.distinctBy { it.id }

            var chosenAudioClip: Clip? = null
            var extractedAudio: Pair<String, String>? = null

            for (cand in candidateOrder) {
                coroutineContext.ensureActive()
                val durCap = cand.durationMs.coerceIn(2_000L, 90_000L)
                onProgress(
                    0.24f,
                    "1/3 Decoding real sound from \"${cand.label.ifBlank { "Audio" }.take(20)}\"…",
                    activeModel
                )
                val decoded = extractClipAudioBase64(
                    context = context,
                    mediaUriString = cand.mediaUri,
                    trimStartMs = cand.trimStartMs,
                    maxDurationMs = durCap,
                    preferDirectAudioFile = cand.type == ClipType.AUDIO
                )
                if (decoded != null) {
                    chosenAudioClip = cand
                    extractedAudio = decoded
                    break
                }
            }

            val anchorClip = chosenAudioClip ?: candidateOrder.firstOrNull()
            val totalDurationMs = (anchorClip?.durationMs ?: project.duration).coerceIn(3_000L, 180_000L)
            val clipStartOffsetMs = anchorClip?.startTimeMs ?: 0L

            val parts = JSONArray()
            var attachedMediaDescription = "Timeline duration: ${totalDurationMs}ms."
            var audioSourceSummary = "Visual Frames"

            if (extractedAudio != null && chosenAudioClip != null) {
                parts.put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", extractedAudio.first)
                            .put("data", extractedAudio.second)
                    )
                )
                audioSourceSummary = if (chosenAudioClip.type == ClipType.AUDIO) {
                    "Audio Track (${chosenAudioClip.label.take(16)})"
                } else {
                    "Video Sound (${chosenAudioClip.label.take(16)})"
                }
                attachedMediaDescription =
                    "Attached REAL decoded audio (${extractedAudio.first}) from \"${chosenAudioClip.label}\" " +
                        "covering 0ms to ${totalDurationMs.coerceAtMost(90_000L)}ms (full clip duration: ${totalDurationMs}ms)."
            }

            // Attach 3 visual keyframes from the video clip (even when audio is present) so Gemini has full visual context
            if (primaryVideoClip != null && primaryVideoClip.mediaUri.isNotBlank()) {
                onProgress(0.36f, "1/3 Sampling video keyframes for visual trend context…", activeModel)
                val frameBase64List = extractVideoFramesBase64(
                    context = context,
                    mediaUriString = primaryVideoClip.mediaUri,
                    trimStartMs = primaryVideoClip.trimStartMs,
                    durationMs = primaryVideoClip.durationMs.coerceAtLeast(1000L),
                    maxFrames = if (extractedAudio != null) 2 else 4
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
                if (extractedAudio == null && frameBase64List.isNotEmpty()) {
                    attachedMediaDescription =
                        "No audible speech track found; attached ${frameBase64List.size} video frames from \"${primaryVideoClip.label}\" (duration ${totalDurationMs}ms)."
                }
            }

            coroutineContext.ensureActive()
            onProgress(
                0.50f,
                "2/3 Generating ${trendMode.label} captions ($language) with ${activeModel.displayName}…",
                activeModel
            )

            val modeInstructions = when (trendMode) {
                AiCaptionTrendMode.VIRAL_TREND -> """
                    STYLE: VIRAL TIKTOK / REELS / CAPCUT TREND CAPTIONS
                    - Listen carefully to the EXACT spoken words / lyrics in the attached audio and align EVERY cue's startMs and endMs tightly to when those exact words are actually spoken or sung!
                    - Break speech/lyrics into fast, high-retention 2 to 4 word bursts (0.7s to 2.0s per cue) so captions run smoothly like trending TikTok/CapCut karaoke subtitles.
                    - Preserve natural Khmer script if language is Khmer (never transliterate Khmer into Latin letters unless English words are spoken).
                    - Only add subtle expressive punctuation or 1 relevant emoji on peak hook lines when natural.
                    - Do NOT invent random unrelated sentences when real speech or song vocals are audible.
                """.trimIndent()

                AiCaptionTrendMode.EXACT_LYRICS -> """
                    STYLE: EXACT SONG LYRICS & VOCAL SYNC
                    - Listen closely to the singing vocals and rhythm in the attached audio.
                    - Transcribe the EXACT sung lyrics line-by-line or phrase-by-phrase with tight millisecond timestamps matching vocal onset (startMs) and release (endMs).
                    - Skip long purely instrumental intros/breaks instead of filling silence with fake text.
                    - Output clean, poetic lyric lines (3 to 7 words per cue) in $language.
                """.trimIndent()

                AiCaptionTrendMode.CLEAN_SUBTITLE -> """
                    STYLE: CLEAN PROFESSIONAL SUBTITLES
                    - Accurately transcribe the spoken audio in $language with clean punctuation and natural phrasing (4 to 8 words per cue).
                    - Match startMs and endMs precisely to the speaker's actual voice timing.
                """.trimIndent()

                AiCaptionTrendMode.VIRAL_HOOK -> """
                    STYLE: VIRAL HOOK + TRENDING STORYTELLING
                    - Start with a scroll-stopping 0–2s hook caption, then deliver punchy 2 to 5 word trending creator captions synced to the audio beat and video scenes in $language.
                    - Keep every line energetic, modern, and native-sounding for TikTok/Reels/Shorts audiences.
                """.trimIndent()
            }

            val promptText = buildString {
                appendLine("You are AURIScut's Studio-Grade AI Audio-to-Caption Engine (អក្សររត់តាមវីដេអូ).")
                appendLine(attachedMediaDescription)
                appendLine("Target caption language: $language (supports authentic Khmer Unicode ភាសាខ្មែរ and English).")
                if (scriptHint.isNotBlank()) {
                    appendLine("Creator topic / lyrics hint: $scriptHint")
                }
                appendLine()
                appendLine(modeInstructions)
                if (wordByWord) {
                    appendLine("- WORD-BY-WORD MODE: Output ultra-short 1 to 2 word cues tightly locked to each word's exact vocal timing.")
                } else {
                    appendLine("- SENTENCE / PHRASE MODE: Group words into natural readable phrases with automatic line breaks.")
                }
                if (removeFillerWords) {
                    appendLine("- AUTO REMOVE FILLER WORDS: Omit hesitation filler sounds like 'um', 'uh', 'erm', 'ah', 'អឺ', 'អឹម'.")
                }
                if (silenceDetection) {
                    appendLine("- SILENCE DETECTION: Leave silent gaps untouched; never stretch a caption across long pauses or silence.")
                }
                if (autoPunctuation) {
                    appendLine("- AUTOMATIC PUNCTUATION: Add clean, natural punctuation (or Khmer ។) and clean line breaks.")
                }
                if (detectSpeakers) {
                    appendLine("- SPEAKER DETECTION: Identify voice changes and assign speakerId (1, 2, 3...) for each speaker.")
                }
                appendLine()
                appendLine("STRICT JSON OUTPUT RULES:")
                appendLine("1. Return ONLY a JSON array of caption objects: [{\"startMs\": 0, \"endMs\": 1400, \"text\": \"...\", \"speakerId\": 1, \"emphasisWord\": \"...\"}, ...].")
                appendLine("2. startMs and endMs MUST be INTEGER MILLISECONDS within 0..$totalDurationMs, strictly increasing, non-overlapping, with endMs > startMs.")
                appendLine("3. Every cue must contain real words heard in the audio (or matched to the visual scenes if the clip is purely instrumental/silent).")
            }
            parts.put(JSONObject().put("text", promptText))

            val captionResponseSchema = JSONObject().apply {
                put("type", "ARRAY")
                put(
                    "items",
                    JSONObject().apply {
                        put("type", "OBJECT")
                        put(
                            "properties",
                            JSONObject()
                                .put("startMs", JSONObject().put("type", "INTEGER"))
                                .put("endMs", JSONObject().put("type", "INTEGER"))
                                .put("text", JSONObject().put("type", "STRING"))
                                .put("speakerId", JSONObject().put("type", "INTEGER"))
                                .put("emphasisWord", JSONObject().put("type", "STRING"))
                        )
                        put("required", JSONArray().put("startMs").put("endMs").put("text"))
                    }
                )
            }

            val (rawResponseText, usedModel, switchedFrom, switchReason) = executeWithAutoSwitch(
                apiKey = cleanKey,
                initialModelId = activeModel.id,
                isProPlan = isProPlan,
                autoSwitchOnQuota = autoSwitchOnQuota,
                parts = parts,
                jsonResponse = true,
                responseSchema = captionResponseSchema,
                temperature = if (trendMode == AiCaptionTrendMode.VIRAL_HOOK) 0.45 else 0.15,
                onModelAutoSwitched = { from, to, reason ->
                    activeModel = to
                    onModelAutoSwitched(from, to, reason)
                    onProgress(
                        0.66f,
                        "Token limit on ${from.displayName} → Auto-switched to ${to.displayName}…",
                        to
                    )
                }
            )

            coroutineContext.ensureActive()
            onProgress(0.88f, "3/3 Synchronizing ${trendMode.label} captions to timeline…", usedModel)

            val parsedCues = parseTimedCaptionsJson(
                rawText = rawResponseText,
                totalDurationMs = totalDurationMs,
                clipStartOffsetMs = clipStartOffsetMs,
                splitForViralTrend = (trendMode == AiCaptionTrendMode.VIRAL_TREND),
                wordByWord = wordByWord,
                removeFillerWords = removeFillerWords,
                detectSpeakers = detectSpeakers,
                isKhmerLanguage = language.equals("Khmer", ignoreCase = true)
            )
            require(parsedCues.isNotEmpty()) {
                "Gemini returned no captions for this clip. Try switching Audio Source or adding a short topic hint."
            }

            onProgress(
                1.0f,
                "Generated ${parsedCues.size} ${trendMode.label} captions from $audioSourceSummary",
                usedModel
            )
            AiCaptionGenerationResult(
                cues = parsedCues,
                modelUsed = usedModel,
                autoSwitchedFrom = switchedFrom,
                switchReason = switchReason,
                audioSourceSummary = audioSourceSummary
            )
        }
    }

    /**
     * AI Trend Voiceover Sound + Synced Captions Generator:
     * 1. Analyzes the video frames + optional topic prompt with Gemini to write a punchy viral voiceover script.
     * 2. Synthesizes a real `.wav` voiceover audio track via Android TextToSpeech (`synthesizeToFile`).
     * 3. Measures exact `.wav` duration and builds millisecond-synced viral trend captions matching the voiceover.
     */
    suspend fun generateAiVoiceoverAndCaptions(
        context: Context,
        project: Project,
        selectedClip: Clip?,
        apiKey: String,
        selectedModelId: String,
        isProPlan: Boolean,
        autoSwitchOnQuota: Boolean,
        language: String,
        topicHint: String,
        speechRate: Float = 1.05f,
        onProgress: suspend (progress: Float, stepMessage: String, activeModel: GeminiModelSpec) -> Unit,
        onModelAutoSwitched: suspend (from: GeminiModelSpec, to: GeminiModelSpec, reason: String) -> Unit
    ): Result<AiVoiceoverResult> = withContext(Dispatchers.IO) {
        runCatching {
            attachTokenBudgetStore(context)
            val cleanKey = apiKey.trim()
            require(cleanKey.isNotBlank()) { "Enter your Gemini API Key in Settings first." }

            var activeModel = resolveActiveModel(selectedModelId, isProPlan)
            onProgress(0.14f, "1/3 Analyzing video scenes to craft viral voiceover script…", activeModel)

            val allClips = project.tracks.flatMap { it.clips }
            val videoClip = selectedClip?.takeIf { it.type == ClipType.VIDEO && it.mediaUri.isNotBlank() }
                ?: allClips.firstOrNull { it.type == ClipType.VIDEO && it.mediaUri.isNotBlank() }
            val targetDurationSec = ((videoClip?.durationMs ?: project.duration).coerceIn(5_000L, 45_000L) / 1000L).toInt()
            val targetWords = (targetDurationSec * 2.4f).toInt().coerceIn(10, 95)

            val parts = JSONArray()
            if (videoClip != null) {
                val frames = extractVideoFramesBase64(
                    context = context,
                    mediaUriString = videoClip.mediaUri,
                    trimStartMs = videoClip.trimStartMs,
                    durationMs = videoClip.durationMs.coerceAtLeast(1000L),
                    maxFrames = 3
                )
                frames.forEach { b64 ->
                    parts.put(
                        JSONObject().put(
                            "inline_data",
                            JSONObject()
                                .put("mime_type", "image/jpeg")
                                .put("data", b64)
                        )
                    )
                }
            }

            val prompt = buildString {
                appendLine("You are a viral TikTok/Reels scriptwriter & voiceover director.")
                appendLine("Target language: $language.")
                appendLine("Target spoken duration: ~$targetDurationSec seconds (roughly $targetWords words).")
                if (topicHint.isNotBlank()) {
                    appendLine("Creator topic / style prompt: $topicHint")
                }
                appendLine("Task: Write a natural, high-retention, trending spoken voiceover script that matches the video scenes and topic.")
                appendLine("Return ONLY valid JSON: {\"script\": \"full spoken voiceover text without emojis or stage directions\", \"phrases\": [\"short 2-4 word viral caption burst 1\", \"burst 2\", ...]}")
                appendLine("Rules:")
                appendLine("1. Do NOT put emojis, brackets, or [music] cues in \"script\" so Text-to-Speech reads it smoothly.")
                appendLine("2. \"phrases\" must cover the exact words of \"script\" split into punchy 2-4 word caption bursts in order.")
            }
            parts.put(JSONObject().put("text", prompt))

            val voSchema = JSONObject().apply {
                put("type", "OBJECT")
                put(
                    "properties",
                    JSONObject()
                        .put("script", JSONObject().put("type", "STRING"))
                        .put(
                            "phrases",
                            JSONObject()
                                .put("type", "ARRAY")
                                .put("items", JSONObject().put("type", "STRING"))
                        )
                )
                put("required", JSONArray().put("script").put("phrases"))
            }

            onProgress(0.38f, "2/3 Writing trending $language voiceover with ${activeModel.displayName}…", activeModel)
            val (rawJson, usedModel, switchedFrom, _) = executeWithAutoSwitch(
                apiKey = cleanKey,
                initialModelId = activeModel.id,
                isProPlan = isProPlan,
                autoSwitchOnQuota = autoSwitchOnQuota,
                parts = parts,
                jsonResponse = true,
                responseSchema = voSchema,
                temperature = 0.55,
                onModelAutoSwitched = { from, to, reason ->
                    activeModel = to
                    onModelAutoSwitched(from, to, reason)
                    onProgress(0.50f, "Switched to ${to.displayName}…", to)
                }
            )

            val cleaned = stripMarkdownCodeFences(rawJson)
            val obj = runCatching { JSONObject(cleaned) }.getOrNull()
            val scriptText = obj?.optString("script", "")?.trim().orEmpty()
                .ifBlank { cleaned.take(400).trim() }
            require(scriptText.isNotBlank()) { "Gemini did not return a voiceover script." }

            val phrases = mutableListOf<String>()
            val phrasesArr = obj?.optJSONArray("phrases")
            if (phrasesArr != null) {
                for (i in 0 until phrasesArr.length()) {
                    val line = phrasesArr.optString(i, "").trim()
                    if (line.isNotBlank()) phrases.add(line)
                }
            }
            if (phrases.isEmpty()) {
                val words = scriptText.split(Regex("\\s+")).filter { it.isNotBlank() }
                words.chunked(3).forEach { chunk -> phrases.add(chunk.joinToString(" ")) }
            }

            coroutineContext.ensureActive()
            onProgress(0.68f, "3/3 Synthesizing crisp voiceover sound (.wav)…", usedModel)

            val outDir = File(context.filesDir, "ai_voiceovers").apply { mkdirs() }
            val outFile = File(outDir, "ai_voiceover_${System.currentTimeMillis()}.wav")
            val synthesized = synthesizeSpeechToWav(
                context = context,
                text = scriptText,
                language = language,
                speechRate = speechRate.coerceIn(0.75f, 1.45f),
                outputFile = outFile
            )
            require(synthesized && outFile.exists() && outFile.length() > 1024L) {
                "Could not synthesize voiceover sound on this device. Check that Android Text-to-Speech is installed."
            }

            val actualDurationMs = measureAudioDurationMs(outFile.absolutePath)
                .coerceIn(1_500L, 120_000L)

            // Build proportional millisecond-synced viral trend caption cues matching exact audio length
            val weights = phrases.map { p -> p.length.coerceAtLeast(3).toDouble() }
            val totalWeight = weights.sum().coerceAtLeast(1.0)
            val startOffsetMs = videoClip?.startTimeMs ?: 0L
            var cursorMs = startOffsetMs
            val syncedCues = phrases.mapIndexed { idx, phrase ->
                val sliceMs = if (idx == phrases.lastIndex) {
                    (startOffsetMs + actualDurationMs - cursorMs).coerceAtLeast(400L)
                } else {
                    ((weights[idx] / totalWeight) * actualDurationMs).roundToLong().coerceAtLeast(380L)
                }
                val cueStart = cursorMs
                val cueEnd = (cueStart + sliceMs).coerceAtMost(startOffsetMs + actualDurationMs)
                cursorMs = cueEnd
                AiTimedCaptionCue(
                    startMs = cueStart,
                    endMs = cueEnd.coerceAtLeast(cueStart + 350L),
                    text = phrase
                )
            }

            onProgress(1.0f, "Generated voiceover sound + ${syncedCues.size} synced captions", usedModel)
            AiVoiceoverResult(
                audioFilePath = outFile.absolutePath,
                durationMs = actualDurationMs,
                scriptText = scriptText,
                cues = syncedCues,
                modelUsed = usedModel,
                autoSwitchedFrom = switchedFrom
            )
        }
    }

    private suspend fun synthesizeSpeechToWav(
        context: Context,
        text: String,
        language: String,
        speechRate: Float,
        outputFile: File
    ): Boolean = withTimeoutOrNull(35_000L) {
        suspendCancellableCoroutine { cont ->
            var ttsRef: TextToSpeech? = null
            val utteranceId = "auris_vo_${System.currentTimeMillis()}"
            ttsRef = TextToSpeech(context.applicationContext) { status ->
                val engine = ttsRef
                if (status != TextToSpeech.SUCCESS || engine == null) {
                    runCatching { engine?.shutdown() }
                    if (cont.isActive) cont.resume(false)
                    return@TextToSpeech
                }
                val desiredLocale = when (language.lowercase()) {
                    "khmer" -> Locale("km", "KH")
                    "thai" -> Locale("th", "TH")
                    "vietnamese" -> Locale("vi", "VN")
                    "japanese" -> Locale.JAPANESE
                    "korean" -> Locale.KOREAN
                    "chinese" -> Locale.SIMPLIFIED_CHINESE
                    "french" -> Locale.FRENCH
                    "spanish" -> Locale("es", "ES")
                    else -> Locale.US
                }
                val langSupport = engine.setLanguage(desiredLocale)
                if (langSupport == TextToSpeech.LANG_MISSING_DATA || langSupport == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale.US)
                }
                engine.setSpeechRate(speechRate)
                engine.setPitch(1.02f)
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        runCatching { engine.shutdown() }
                        if (cont.isActive) cont.resume(outputFile.exists() && outputFile.length() > 1024L)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        runCatching { engine.shutdown() }
                        if (cont.isActive) cont.resume(false)
                    }
                    override fun onError(id: String?, errorCode: Int) {
                        runCatching { engine.shutdown() }
                        if (cont.isActive) cont.resume(false)
                    }
                })
                val res = engine.synthesizeToFile(text, Bundle(), outputFile, utteranceId)
                if (res != TextToSpeech.SUCCESS) {
                    runCatching { engine.shutdown() }
                    if (cont.isActive) cont.resume(false)
                }
            }
            cont.invokeOnCancellation {
                runCatching { ttsRef?.stop() }
                runCatching { ttsRef?.shutdown() }
            }
        }
    } ?: false

    private fun measureAudioDurationMs(filePath: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5_000L
        } catch (_: Exception) {
            5_000L
        } finally {
            runCatching { retriever.release() }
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
        responseSchema: JSONObject? = null,
        temperature: Double = 0.25,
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
                    jsonResponse = jsonResponse,
                    responseSchema = responseSchema,
                    temperature = temperature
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
        recordQuotaStatus: Boolean = true,
        responseSchema: JSONObject? = null,
        temperature: Double = 0.25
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
                    put("temperature", temperature)
                    if (maxOutputTokens != null) {
                        put("maxOutputTokens", maxOutputTokens)
                    }
                    if (jsonResponse) {
                        put("responseMimeType", "application/json")
                        if (responseSchema != null) {
                            put("responseSchema", responseSchema)
                        }
                    }
                }
            )
        }

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 25_000
            readTimeout = 90_000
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
            // Gemini 2.5 / 3.0 thinking models may put chain-of-thought in parts[0] with "thought": true;
            // always prefer non-thought text parts so JSON responses are never truncated or lost!
            val nonThoughtTexts = mutableListOf<String>()
            val fallbackTexts = mutableListOf<String>()
            if (respParts != null) {
                for (i in 0 until respParts.length()) {
                    val partObj = respParts.optJSONObject(i) ?: continue
                    val partText = partObj.optString("text", "").trim()
                    if (partText.isBlank()) continue
                    if (partObj.optBoolean("thought", false)) {
                        fallbackTexts.add(partText)
                    } else {
                        nonThoughtTexts.add(partText)
                    }
                }
            }
            val text = nonThoughtTexts.joinToString("\n").trim()
                .ifBlank { fallbackTexts.lastOrNull().orEmpty().trim() }
            if (text.isBlank() && maxOutputTokens == null) {
                throw IllegalStateException("Gemini ($modelId) returned an empty response.")
            }
            return text.ifBlank { "OK" }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Universal Android audio extractor for Gemini multimodal audio transcription:
     * 1. Direct read for compact native audio files (MP3, M4A, AAC, WAV, OGG, FLAC, WebM) when untrimmed.
     * 2. Fast AAC pass-through `.m4a` muxer with normalized keyframe flags.
     * 3. Universal `MediaCodec` decoder -> 16kHz Mono 16-bit PCM WAV (`audio/wav`) fallback so MP3, Opus,
     *    Vorbis, YouTube/TikTok downloads, and non-AAC videos ALWAYS produce crystal-clear audio for Gemini.
     */
    private fun extractClipAudioBase64(
        context: Context,
        mediaUriString: String,
        trimStartMs: Long,
        maxDurationMs: Long,
        preferDirectAudioFile: Boolean = false
    ): Pair<String, String>? {
        // Path 1: Fast direct read for standalone audio files under 4.5MB when starting near 0ms
        if (preferDirectAudioFile && trimStartMs <= 250L) {
            val direct = readDirectAudioIfCompact(context, mediaUriString, maxBytes = 4_500_000L)
            if (direct != null) return direct
        }

        // Path 2: Fast AAC pass-through muxing (only when track is actually AAC / audio/mp4a-latm)
        val aacMuxed = extractAacPassThroughBase64(context, mediaUriString, trimStartMs, maxDurationMs)
        if (aacMuxed != null) return aacMuxed

        // Path 3: Universal MediaCodec PCM -> 16kHz Mono WAV decoder (works for MP3, Opus, OGG, WAV, WebM, etc.)
        return decodeClipTo16kMonoWavBase64(context, mediaUriString, trimStartMs, maxDurationMs)
    }

    private fun readDirectAudioIfCompact(
        context: Context,
        mediaUriString: String,
        maxBytes: Long
    ): Pair<String, String>? {
        return try {
            val lower = mediaUriString.lowercase()
            val guessedMime = when {
                lower.endsWith(".mp3") -> "audio/mp3"
                lower.endsWith(".wav") -> "audio/wav"
                lower.endsWith(".ogg") || lower.endsWith(".opus") -> "audio/ogg"
                lower.endsWith(".flac") -> "audio/flac"
                lower.endsWith(".aac") -> "audio/aac"
                lower.endsWith(".m4a") || lower.endsWith(".mp4") -> "audio/mp4"
                lower.endsWith(".webm") -> "audio/webm"
                else -> null
            }
            if (mediaUriString.startsWith("/")) {
                val file = File(mediaUriString)
                if (!file.exists() || file.length() < 512L || file.length() > maxBytes) return null
                val mime = guessedMime ?: return null
                mime to Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            } else {
                val uri = Uri.parse(mediaUriString)
                val resolvedMime = context.contentResolver.getType(uri)
                    ?.takeIf { it.startsWith("audio/") }
                    ?: guessedMime
                    ?: return null
                val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > maxBytes) return null
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                } ?: return null
                if (bytes.size < 512) return null
                val normalizedMime = if (resolvedMime == "audio/mpeg") "audio/mp3" else resolvedMime
                normalizedMime to Base64.encodeToString(bytes, Base64.NO_WRAP)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractAacPassThroughBase64(
        context: Context,
        mediaUriString: String,
        trimStartMs: Long,
        maxDurationMs: Long
    ): Pair<String, String>? {
        val tempOut = File(context.cacheDir, "ai_caption_aac_${System.currentTimeMillis()}.m4a")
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
                if (mime.equals(MediaFormat.MIMETYPE_AUDIO_AAC, ignoreCase = true)) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) return null

            extractor.selectTrack(audioTrackIndex)
            val startUs = trimStartMs.coerceAtLeast(0L) * 1000L
            val endUs = startUs + (maxDurationMs.coerceIn(2_000L, 90_000L) * 1000L)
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
            var lastPtsUs = -1L
            val maxBytes = 4_200_000L

            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                val sampleTimeUs = extractor.sampleTime
                if (sampleTimeUs > endUs) break
                if (sampleTimeUs >= startUs) {
                    val pts = (sampleTimeUs - startUs).coerceAtLeast(0L)
                    if (pts >= lastPtsUs) {
                        info.offset = 0
                        info.size = sampleSize
                        info.presentationTimeUs = pts
                        info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }
                        muxer.writeSampleData(outTrack, buffer, info)
                        lastPtsUs = pts
                        wroteAny = true
                        totalBytes += sampleSize
                        if (totalBytes >= maxBytes) break
                    }
                }
                extractor.advance()
            }

            muxer.stop()
            muxer.release()
            muxer = null

            if (!wroteAny || !tempOut.exists() || tempOut.length() < 512L) return null
            val bytes = tempOut.readBytes()
            return "audio/mp4" to Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            return null
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
            runCatching { if (tempOut.exists()) tempOut.delete() }
        }
    }

    /**
     * Decodes ANY Android-supported audio codec (MP3, Opus, Vorbis, WebM, WAV, FLAC, AMR, AAC)
     * into a compact 16kHz Mono 16-bit PCM WAV file (`audio/wav`) and skips completely silent tracks.
     */
    private fun decodeClipTo16kMonoWavBase64(
        context: Context,
        mediaUriString: String,
        trimStartMs: Long,
        maxDurationMs: Long
    ): Pair<String, String>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            if (mediaUriString.startsWith("/")) {
                extractor.setDataSource(mediaUriString)
            } else {
                extractor.setDataSource(context, Uri.parse(mediaUriString), null)
            }

            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            var audioMime = ""
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    audioMime = mime
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null || audioMime.isBlank()) return null

            extractor.selectTrack(audioTrackIndex)
            val startUs = trimStartMs.coerceAtLeast(0L) * 1000L
            val endUs = startUs + (maxDurationMs.coerceIn(2_000L, 90_000L) * 1000L)
            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            var srcSampleRate = audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
            var srcChannels = audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
            val targetSampleRate = 16_000
            val maxPcmBytes = 3_000_000 // ~93 seconds of 16kHz 16-bit mono PCM

            codec = MediaCodec.createDecoderByType(audioMime).apply {
                configure(audioFormat, null, null, 0)
                start()
            }

            val pcmOut = ByteArrayOutputStream(256 * 1024)
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var resampleAcc = 0.0
            var peakAmplitude = 0
            var idleCycles = 0

            while (!outputDone && pcmOut.size() < maxPcmBytes && idleCycles < 200) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            val sampleTimeUs = extractor.sampleTime
                            if (sampleSize < 0 || sampleTimeUs > endUs) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, sampleTimeUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 8_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            srcSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            srcChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                        }
                    }
                    outIdx >= 0 -> {
                        idleCycles = 0
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0 && bufferInfo.presentationTimeUs >= startUs - 50_000L) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortBuf = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val frameCount = shortBuf.remaining() / srcChannels
                            val step = srcSampleRate.toDouble() / targetSampleRate.toDouble()

                            var f = 0
                            while (f < frameCount && pcmOut.size() < maxPcmBytes) {
                                var sum = 0
                                for (c in 0 until srcChannels) {
                                    sum += shortBuf.get(f * srcChannels + c).toInt()
                                }
                                val mono = (sum / srcChannels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                                val absVal = kotlin.math.abs(mono)
                                if (absVal > peakAmplitude) peakAmplitude = absVal

                                resampleAcc += 1.0
                                if (resampleAcc >= step) {
                                    resampleAcc -= step
                                    pcmOut.write(mono and 0xFF)
                                    pcmOut.write((mono shr 8) and 0xFF)
                                }
                                f++
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                    else -> {
                        idleCycles++
                    }
                }
            }

            val pcmBytes = pcmOut.toByteArray()
            // Skip completely silent tracks so AUTO mode can seamlessly fall back to the Audio/Music track!
            if (pcmBytes.size < 4_000 || peakAmplitude < 120) return null

            val wavBytes = wrapPcmAsWav(pcmBytes, sampleRate = targetSampleRate, channels = 1, bitsPerSample = 16)
            return "audio/wav" to Base64.encodeToString(wavBytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun wrapPcmAsWav(pcm: ByteArray, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val dataSize = pcm.size
        val chunkSize = 36 + dataSize
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(chunkSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1.toShort()) // PCM
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()
        return ByteArray(44 + dataSize).also { out ->
            System.arraycopy(header, 0, out, 0, 44)
            System.arraycopy(pcm, 0, out, 44, dataSize)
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

    private fun parseFlexibleTimestampMs(item: JSONObject, keys: List<String>, fallback: Long): Long {
        for (key in keys) {
            if (!item.has(key) || item.isNull(key)) continue
            val raw = item.opt(key) ?: continue
            when (raw) {
                is Number -> return raw.toDouble().roundToLong().coerceAtLeast(0L)
                is String -> {
                    val trimmed = raw.trim()
                    trimmed.toDoubleOrNull()?.let { return it.roundToLong().coerceAtLeast(0L) }
                    // Parse MM:SS.mmm or HH:MM:SS.mmm
                    if (trimmed.contains(":")) {
                        val segs = trimmed.split(":")
                        val parsedSec = when (segs.size) {
                            2 -> (segs[0].toDoubleOrNull() ?: 0.0) * 60.0 + (segs[1].toDoubleOrNull() ?: 0.0)
                            3 -> (segs[0].toDoubleOrNull() ?: 0.0) * 3600.0 + (segs[1].toDoubleOrNull() ?: 0.0) * 60.0 + (segs[2].toDoubleOrNull() ?: 0.0)
                            else -> null
                        }
                        if (parsedSec != null) return (parsedSec * 1000.0).roundToLong().coerceAtLeast(0L)
                    }
                }
            }
        }
        return fallback
    }

    private val FILLER_WORD_REGEX = Regex(
        """\b(um+|uh+|erm+|hmm+|ah+|er+)\b[,.]?""",
        RegexOption.IGNORE_CASE
    )

    private fun cleanCaptionText(raw: String, removeFillerWords: Boolean): String {
        var out = raw.trim()
        if (removeFillerWords) {
            out = out.replace(FILLER_WORD_REGEX, "")
                .replace("អឺ...", "")
                .replace("អឹម...", "")
                .replace(Regex("\\s{2,}"), " ")
                .trim()
        }
        return out
    }

    private data class RawParsedCue(
        val startMs: Long,
        val endMs: Long,
        val text: String,
        val speakerId: Int,
        val emphasisWord: String
    )

    private fun parseTimedCaptionsJson(
        rawText: String,
        totalDurationMs: Long,
        clipStartOffsetMs: Long,
        splitForViralTrend: Boolean = false,
        wordByWord: Boolean = false,
        removeFillerWords: Boolean = true,
        detectSpeakers: Boolean = false,
        isKhmerLanguage: Boolean = false
    ): List<AiTimedCaptionCue> {
        val cleaned = stripMarkdownCodeFences(rawText)

        // Extract JSONArray whether model returned a bare [...] array or {"captions": [...]} wrapper
        val parsedArray: JSONArray? = runCatching {
            when {
                cleaned.startsWith("[") -> JSONArray(cleaned)
                cleaned.startsWith("{") -> {
                    val obj = JSONObject(cleaned)
                    obj.optJSONArray("captions")
                        ?: obj.optJSONArray("cues")
                        ?: obj.optJSONArray("subtitles")
                        ?: obj.optJSONArray("items")
                }
                cleaned.contains("[") && cleaned.contains("]") -> {
                    JSONArray(cleaned.substring(cleaned.indexOf('['), cleaned.lastIndexOf(']') + 1))
                }
                else -> null
            }
        }.getOrNull()

        val rawCues = mutableListOf<RawParsedCue>()
        if (parsedArray != null) {
            for (i in 0 until parsedArray.length()) {
                val item = parsedArray.optJSONObject(i) ?: continue
                val rawCueText = (item.optString("text", "").ifBlank { item.optString("caption", "") }).trim()
                val text = cleanCaptionText(rawCueText, removeFillerWords)
                if (text.isBlank()) continue
                val startVal = parseFlexibleTimestampMs(
                    item,
                    listOf("startMs", "start_ms", "start", "fromMs", "from"),
                    fallback = i * 1600L
                )
                val endVal = parseFlexibleTimestampMs(
                    item,
                    listOf("endMs", "end_ms", "end", "toMs", "to"),
                    fallback = startVal + 1400L
                )
                val speakerId = item.optInt("speakerId", 1).coerceIn(1, 6)
                val emphasisWord = item.optString("emphasisWord", "").trim()
                rawCues.add(RawParsedCue(startVal, endVal, text, speakerId, emphasisWord))
            }
        }

        // Auto-detect if Gemini returned timestamps in seconds instead of milliseconds
        val maxObservedEnd = rawCues.maxOfOrNull { maxOf(it.startMs, it.endMs) } ?: 0L
        val scaleFactor = if (rawCues.size >= 2 && totalDurationMs >= 3_000L && maxObservedEnd in 1L..((totalDurationMs / 1000L) + 10L)) {
            1000L
        } else {
            1L
        }

        val normalized = mutableListOf<AiTimedCaptionCue>()
        val sortedRaw = rawCues.sortedBy { it.startMs }
        var prevEndLocal = 0L
        for (cue in sortedRaw) {
            val sScaled = (cue.startMs * scaleFactor).coerceIn(0L, (totalDurationMs - 320L).coerceAtLeast(0L))
            val sFinal = maxOf(sScaled, prevEndLocal).coerceAtMost((totalDurationMs - 280L).coerceAtLeast(0L))
            val eScaled = (cue.endMs * scaleFactor).coerceAtMost(totalDurationMs)
            val eFinal = maxOf(eScaled, sFinal + 340L).coerceAtMost(totalDurationMs)
            prevEndLocal = eFinal

            val speakerLabel = if (detectSpeakers) {
                if (isKhmerLanguage) "អ្នកនិយាយទី ${cue.speakerId}" else "Speaker ${cue.speakerId}"
            } else ""

            val words = cue.text.split(Regex("\\s+")).filter { it.isNotBlank() }
            val inferredEmphasis = buildList {
                if (cue.emphasisWord.isNotBlank()) add(cue.emphasisWord)
                words.filter { w -> w.length >= 5 && (w == w.uppercase() || w.endsWith("!") || w.endsWith("?")) }
                    .forEach { add(it.trim(',', '.', '!', '?')) }
                if (isEmpty() && words.isNotEmpty()) {
                    add(words.maxByOrNull { it.length }?.trim(',', '.', '!', '?').orEmpty())
                }
            }.filter { it.isNotBlank() }.distinct()

            when {
                wordByWord && words.size >= 2 && (eFinal - sFinal) >= 500L -> {
                    val chunks = words.chunked(1)
                    val chunkDur = ((eFinal - sFinal) / chunks.size).coerceAtLeast(240L)
                    var cur = sFinal
                    chunks.forEachIndexed { idx, chunkWords ->
                        val chunkEnd = if (idx == chunks.lastIndex) eFinal else (cur + chunkDur).coerceAtMost(eFinal)
                        normalized.add(
                            AiTimedCaptionCue(
                                startMs = clipStartOffsetMs + cur,
                                endMs = clipStartOffsetMs + chunkEnd.coerceAtLeast(cur + 220L),
                                text = chunkWords.joinToString(" "),
                                speakerId = cue.speakerId,
                                speakerLabel = speakerLabel,
                                emphasisWords = inferredEmphasis
                            )
                        )
                        cur = chunkEnd
                    }
                }
                splitForViralTrend && words.size >= 7 && (eFinal - sFinal) >= 1_400L -> {
                    val chunks = words.chunked(3)
                    val chunkDur = ((eFinal - sFinal) / chunks.size).coerceAtLeast(420L)
                    var cur = sFinal
                    chunks.forEachIndexed { idx, chunkWords ->
                        val chunkEnd = if (idx == chunks.lastIndex) eFinal else (cur + chunkDur).coerceAtMost(eFinal)
                        normalized.add(
                            AiTimedCaptionCue(
                                startMs = clipStartOffsetMs + cur,
                                endMs = clipStartOffsetMs + chunkEnd.coerceAtLeast(cur + 350L),
                                text = chunkWords.joinToString(" "),
                                speakerId = cue.speakerId,
                                speakerLabel = speakerLabel,
                                emphasisWords = inferredEmphasis
                            )
                        )
                        cur = chunkEnd
                    }
                }
                else -> {
                    normalized.add(
                        AiTimedCaptionCue(
                            startMs = clipStartOffsetMs + sFinal,
                            endMs = clipStartOffsetMs + eFinal,
                            text = cue.text,
                            speakerId = cue.speakerId,
                            speakerLabel = speakerLabel,
                            emphasisWords = inferredEmphasis
                        )
                    )
                }
            }
        }

        if (normalized.isEmpty()) {
            val lines = cleaned.lines()
                .map { cleanCaptionText(it.trim().removePrefix("- ").removePrefix("* ").trim('"'), removeFillerWords) }
                .filter { it.isNotBlank() && !it.startsWith("{") && !it.startsWith("[") && !it.startsWith("]") }
            if (lines.isNotEmpty()) {
                val segDur = (totalDurationMs / lines.size).coerceIn(900L, 3_500L)
                var cursor = clipStartOffsetMs
                lines.forEach { line ->
                    normalized.add(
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
        return normalized
    }

    private fun stripMarkdownCodeFences(raw: String): String =
        raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
}
