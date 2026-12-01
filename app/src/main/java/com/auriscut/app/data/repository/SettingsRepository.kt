package com.auriscut.app.data.repository

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.auriscut.app.data.model.AppTheme
import com.auriscut.app.data.model.AspectRatio
import com.auriscut.app.data.model.FrameRate
import com.auriscut.app.data.model.Resolution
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
    val appTheme: AppTheme = AppTheme.AURORA,
    val reducedMotion: Boolean = false,
    val feedbackCardShownCount: Int = 0,
    val feedbackCardDismissed: Boolean = false
)

class SettingsRepository(private val context: Context) {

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
        val FEEDBACK_CARD_SHOWN_COUNT = intPreferencesKey("feedback_card_shown_count")
        val FEEDBACK_CARD_DISMISSED = booleanPreferencesKey("feedback_card_dismissed")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            defaultResolution = prefs[Keys.DEFAULT_RES]?.let { runCatching { Resolution.valueOf(it) }.getOrNull() } ?: Resolution.HD_1080,
            defaultFrameRate = prefs[Keys.DEFAULT_FPS]?.let { runCatching { FrameRate.valueOf(it) }.getOrNull() } ?: FrameRate.FPS_30,
            defaultAspectRatio = prefs[Keys.DEFAULT_RATIO]?.let { runCatching { AspectRatio.valueOf(it) }.getOrNull() } ?: AspectRatio.VERTICAL_9_16,
            snappingEnabled = prefs[Keys.SNAPPING] ?: true,
            autosaveEnabled = prefs[Keys.AUTOSAVE] ?: true,
            hapticFeedback = prefs[Keys.HAPTICS] ?: true,
            showSafeZones = prefs[Keys.SAFE_ZONES] ?: false,
            appTheme = prefs[Keys.APP_THEME]?.let { runCatching { AppTheme.valueOf(it) }.getOrNull() } ?: AppTheme.AURORA,
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            feedbackCardShownCount = prefs[Keys.FEEDBACK_CARD_SHOWN_COUNT] ?: 0,
            feedbackCardDismissed = prefs[Keys.FEEDBACK_CARD_DISMISSED] ?: false
        )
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
