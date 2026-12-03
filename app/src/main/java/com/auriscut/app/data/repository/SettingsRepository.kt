package com.auriscut.app.data.repository

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.auriscut.app.data.model.AppTheme
import com.auriscut.app.data.model.AspectRatio
import com.auriscut.app.data.model.CaptionStylePreset
import com.auriscut.app.data.model.FrameRate
import com.auriscut.app.data.model.Resolution
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

private val Context.dataStore by preferencesDataStore(name = "auriscut_settings")

data class AppSettings(
    val defaultResolution: Resolution = Resolution.HD_1080,
    val defaultFrameRate: FrameRate = FrameRate.FPS_30,
    val defaultAspectRatio: AspectRatio = AspectRatio.VERTICAL_9_16,
    val snappingEnabled: Boolean = true,
    val autosaveEnabled: Boolean = true,
    val hapticFeedback: Boolean = true,
    val showSafeZones: Boolean = false,
    val appTheme: AppTheme = AppTheme.FOREST,
    val reducedMotion: Boolean = false,
    val glassBlurRadius: Float = 22f,
    val liquidRefractionEnabled: Boolean = true,
    val feedbackCardShownCount: Int = 0,
    val feedbackCardDismissed: Boolean = false,
    val captionLanguage: String = "English",
    val savedCaptionPresets: List<CaptionStylePreset> = emptyList(),
    val hasSeenOnboarding: Boolean = false,
    val geminiApiKey: String = "",
    val geminiApiKeyVerified: Boolean = false,
    val geminiProPlanEnabled: Boolean = false,
    val selectedGeminiModelId: String = "gemini-2.5-flash",
    val autoSwitchGeminiModel: Boolean = true
) {
    /**
     * True STRICTLY when the user has entered a non-empty Gemini API Key AND it has been verified
     * against the real Google Gemini API (`geminiApiKeyVerified == true`).
     * Unverified or invalid tokens keep all AI features hidden.
     */
    val hasGeminiApiKey: Boolean
        get() = geminiApiKey.trim().isNotEmpty() && geminiApiKeyVerified
}

class SettingsRepository(private val context: Context) {

    private val gson = Gson()

    // Preserve all existing DataStore keys exactly
    private object Keys {
        val DEFAULT_RES = stringPreferencesKey("default_resolution")
        val DEFAULT_FPS = stringPreferencesKey("default_fps")
        val DEFAULT_RATIO = stringPreferencesKey("default_ratio")
        val SNAPPING = booleanPreferencesKey("snapping_enabled")
        val AUTOSAVE = booleanPreferencesKey("autosave_enabled")
        val HAPTICS = booleanPreferencesKey("haptic_feedback")
        val SAFE_ZONES = booleanPreferencesKey("show_safe_zones")
        val APP_THEME = stringPreferencesKey("app_theme")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val GLASS_BLUR_RADIUS = floatPreferencesKey("glass_blur_radius")
        val LIQUID_REFRACTION = booleanPreferencesKey("liquid_refraction_enabled")
        val FEEDBACK_CARD_SHOWN_COUNT = intPreferencesKey("feedback_card_shown_count")
        val FEEDBACK_CARD_DISMISSED = booleanPreferencesKey("feedback_card_dismissed")
        val CAPTION_LANGUAGE = stringPreferencesKey("caption_language")
        val SAVED_CAPTION_PRESETS = stringPreferencesKey("saved_caption_presets")
        val HAS_SEEN_ONBOARDING = booleanPreferencesKey("has_seen_onboarding")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_API_KEY_VERIFIED = booleanPreferencesKey("gemini_api_key_verified")
        val GEMINI_PRO_PLAN_ENABLED = booleanPreferencesKey("gemini_pro_plan_enabled")
        val SELECTED_GEMINI_MODEL_ID = stringPreferencesKey("selected_gemini_model_id")
        val AUTO_SWITCH_GEMINI_MODEL = booleanPreferencesKey("auto_switch_gemini_model")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val presetsJson = prefs[Keys.SAVED_CAPTION_PRESETS]
        val presets: List<CaptionStylePreset> = if (!presetsJson.isNullOrBlank()) {
            runCatching {
                val type = object : TypeToken<List<CaptionStylePreset>>() {}.type
                gson.fromJson<List<CaptionStylePreset>>(presetsJson, type) ?: emptyList()
            }.getOrDefault(emptyList())
        } else emptyList()

        val rawKey = prefs[Keys.GEMINI_API_KEY]?.trim().orEmpty()
        val keyVerified = (prefs[Keys.GEMINI_API_KEY_VERIFIED] ?: false) && rawKey.isNotEmpty()
        val proPlan = (prefs[Keys.GEMINI_PRO_PLAN_ENABLED] ?: false) && keyVerified
        val rawModelId = prefs[Keys.SELECTED_GEMINI_MODEL_ID]?.trim().orEmpty()
        val resolvedModelId = rawModelId.ifBlank { com.auriscut.app.engine.GeminiAiEngine.DEFAULT_MODEL_ID }

        AppSettings(
            defaultResolution = prefs[Keys.DEFAULT_RES]?.let { runCatching { Resolution.valueOf(it) }.getOrNull() } ?: Resolution.HD_1080,
            defaultFrameRate = prefs[Keys.DEFAULT_FPS]?.let { runCatching { FrameRate.valueOf(it) }.getOrNull() } ?: FrameRate.FPS_30,
            defaultAspectRatio = prefs[Keys.DEFAULT_RATIO]?.let { runCatching { AspectRatio.valueOf(it) }.getOrNull() } ?: AspectRatio.VERTICAL_9_16,
            snappingEnabled = prefs[Keys.SNAPPING] ?: true,
            autosaveEnabled = prefs[Keys.AUTOSAVE] ?: true,
            hapticFeedback = prefs[Keys.HAPTICS] ?: true,
            showSafeZones = prefs[Keys.SAFE_ZONES] ?: false,
            appTheme = prefs[Keys.APP_THEME]?.let { runCatching { AppTheme.valueOf(it) }.getOrNull() } ?: AppTheme.FOREST,
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            glassBlurRadius = (prefs[Keys.GLASS_BLUR_RADIUS] ?: 22f).coerceIn(0f, 40f),
            liquidRefractionEnabled = prefs[Keys.LIQUID_REFRACTION] ?: true,
            feedbackCardShownCount = prefs[Keys.FEEDBACK_CARD_SHOWN_COUNT] ?: 0,
            feedbackCardDismissed = prefs[Keys.FEEDBACK_CARD_DISMISSED] ?: false,
            captionLanguage = prefs[Keys.CAPTION_LANGUAGE] ?: "English",
            savedCaptionPresets = presets,
            hasSeenOnboarding = prefs[Keys.HAS_SEEN_ONBOARDING] ?: false,
            geminiApiKey = rawKey,
            geminiApiKeyVerified = keyVerified,
            geminiProPlanEnabled = proPlan,
            selectedGeminiModelId = resolvedModelId,
            autoSwitchGeminiModel = prefs[Keys.AUTO_SWITCH_GEMINI_MODEL] ?: true
        )
    }

    suspend fun setGeminiApiKey(apiKey: String) {
        val clean = apiKey.trim()
        context.dataStore.edit { prefs ->
            val oldKey = prefs[Keys.GEMINI_API_KEY]?.trim().orEmpty()
            prefs[Keys.GEMINI_API_KEY] = clean
            if (clean.isEmpty() || clean != oldKey) {
                prefs[Keys.GEMINI_API_KEY_VERIFIED] = false
                prefs[Keys.GEMINI_PRO_PLAN_ENABLED] = false
            }
        }
    }

    suspend fun setVerifiedGeminiKeyResult(
        apiKey: String,
        isVerified: Boolean,
        isProPlan: Boolean,
        activeModelId: String
    ) {
        val clean = apiKey.trim()
        context.dataStore.edit { prefs ->
            prefs[Keys.GEMINI_API_KEY] = clean
            prefs[Keys.GEMINI_API_KEY_VERIFIED] = isVerified && clean.isNotEmpty()
            prefs[Keys.GEMINI_PRO_PLAN_ENABLED] = isVerified && isProPlan
            val validModel = com.auriscut.app.engine.GeminiAiEngine.resolveActiveModel(
                activeModelId,
                isVerified && isProPlan
            )
            prefs[Keys.SELECTED_GEMINI_MODEL_ID] = validModel.id
        }
    }

    suspend fun setGeminiProPlanEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.GEMINI_PRO_PLAN_ENABLED] = enabled
            val currentModel = prefs[Keys.SELECTED_GEMINI_MODEL_ID] ?: "gemini-2.5-flash"
            val validModel = com.auriscut.app.engine.GeminiAiEngine.resolveActiveModel(currentModel, enabled)
            prefs[Keys.SELECTED_GEMINI_MODEL_ID] = validModel.id
        }
    }

    suspend fun setSelectedGeminiModelId(modelId: String) {
        context.dataStore.edit { prefs ->
            val proPlan = prefs[Keys.GEMINI_PRO_PLAN_ENABLED] ?: false
            val validModel = com.auriscut.app.engine.GeminiAiEngine.resolveActiveModel(modelId, proPlan)
            prefs[Keys.SELECTED_GEMINI_MODEL_ID] = validModel.id
        }
    }

    suspend fun setAutoSwitchGeminiModel(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SWITCH_GEMINI_MODEL] = enabled }
    }

    suspend fun setOnboardingCompleted(completed: Boolean = true) {
        context.dataStore.edit { it[Keys.HAS_SEEN_ONBOARDING] = completed }
    }

    suspend fun setDefaultResolution(res: Resolution) {
        context.dataStore.edit { it[Keys.DEFAULT_RES] = res.name }
    }

    suspend fun setDefaultFrameRate(fps: FrameRate) {
        context.dataStore.edit { it[Keys.DEFAULT_FPS] = fps.name }
    }

    suspend fun setDefaultAspectRatio(ratio: AspectRatio) {
        context.dataStore.edit { it[Keys.DEFAULT_RATIO] = ratio.name }
    }

    suspend fun setSnapping(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SNAPPING] = enabled }
    }

    suspend fun setAutosave(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTOSAVE] = enabled }
    }

    suspend fun setHaptics(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    suspend fun setSafeZones(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SAFE_ZONES] = enabled }
    }

    suspend fun setAppTheme(theme: AppTheme) {
        context.dataStore.edit { it[Keys.APP_THEME] = theme.name }
    }

    suspend fun setReducedMotion(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REDUCED_MOTION] = enabled }
    }

    suspend fun setGlassBlurRadius(radius: Float) {
        context.dataStore.edit { it[Keys.GLASS_BLUR_RADIUS] = radius.coerceIn(0f, 40f) }
    }

    suspend fun setLiquidRefractionEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LIQUID_REFRACTION] = enabled }
    }

    suspend fun setCaptionLanguage(language: String) {
        context.dataStore.edit { it[Keys.CAPTION_LANGUAGE] = language }
    }

    suspend fun saveCaptionStylePreset(preset: CaptionStylePreset) {
        context.dataStore.edit { prefs ->
            val existing: List<CaptionStylePreset> = prefs[Keys.SAVED_CAPTION_PRESETS]?.let { json ->
                runCatching {
                    val type = object : TypeToken<List<CaptionStylePreset>>() {}.type
                    gson.fromJson<List<CaptionStylePreset>>(json, type)
                }.getOrNull()
            } ?: emptyList()
            val updated = (existing.filterNot { it.name.equals(preset.name, ignoreCase = true) } + preset).takeLast(12)
            prefs[Keys.SAVED_CAPTION_PRESETS] = gson.toJson(updated)
        }
    }

    suspend fun deleteCaptionStylePreset(presetId: String) {
        context.dataStore.edit { prefs ->
            val existing: List<CaptionStylePreset> = prefs[Keys.SAVED_CAPTION_PRESETS]?.let { json ->
                runCatching {
                    val type = object : TypeToken<List<CaptionStylePreset>>() {}.type
                    gson.fromJson<List<CaptionStylePreset>>(json, type)
                }.getOrNull()
            } ?: emptyList()
            prefs[Keys.SAVED_CAPTION_PRESETS] = gson.toJson(existing.filterNot { it.id == presetId })
        }
    }

    suspend fun recordFeedbackCardImpression() {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.FEEDBACK_CARD_SHOWN_COUNT] ?: 0
            if (current < 10) {
                prefs[Keys.FEEDBACK_CARD_SHOWN_COUNT] = current + 1
            }
        }
    }

    suspend fun dismissFeedbackCard() {
        context.dataStore.edit { prefs ->
            prefs[Keys.FEEDBACK_CARD_DISMISSED] = true
        }
    }

    fun getCacheSizeBytes(): Long {
        fun dirSize(dir: File?): Long =
            dir?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        return dirSize(context.cacheDir) + dirSize(context.externalCacheDir)
    }

    fun clearCache() {
        context.cacheDir?.deleteRecursively()
        context.externalCacheDir?.deleteRecursively()
    }
}
