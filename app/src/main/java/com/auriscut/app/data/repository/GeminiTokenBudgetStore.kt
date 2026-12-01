package com.auriscut.app.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

private val Context.geminiTokenBudgetDataStore by preferencesDataStore(
    name = "auriscut_gemini_token_budget"
)

/**
 * Thrown before a network request is sent when the user's configured Gemini API token budget
 * has been exhausted and [GeminiTokenBudgetSnapshot.enforceLimitGuard] is enabled.
 */
class GeminiTokenLimitReachedException(
    val remainingTokens: Long,
    val tokenLimit: Long,
    val usedTokens: Long
) : IllegalStateException(
    "Gemini token limit reached (${GeminiTokenBudgetStore.formatTokenCount(usedTokens)} / " +
        "${GeminiTokenBudgetStore.formatTokenCount(tokenLimit)} used · 0 remaining). " +
        "Reset usage or raise your token limit in Settings to continue."
)

/**
 * Persistent snapshot of Gemini API token allowance, consumption, and guard configuration.
 */
data class GeminiTokenBudgetSnapshot(
    val tokenLimit: Long = GeminiTokenBudgetStore.DEFAULT_FREE_TOKEN_LIMIT,
    val usedTokens: Long = 0L,
    val usedPromptTokens: Long = 0L,
    val usedOutputTokens: Long = 0L,
    val requestCount: Int = 0,
    val lastUsedModelId: String = "",
    val enforceLimitGuard: Boolean = true,
    val autoDailyResetEnabled: Boolean = true,
    val periodDayKey: String = "",
    val lastUpdatedEpochMs: Long = 0L
) {
    /** Remaining Gemini API tokens available in the current budget period. */
    val remainingTokens: Long
        get() = (tokenLimit - usedTokens).coerceAtLeast(0L)

    /** Consumed ratio in [0f, 1f]. */
    val usageFraction: Float
        get() = if (tokenLimit <= 0L) 1f else (usedTokens.toFloat() / tokenLimit.toFloat()).coerceIn(0f, 1f)

    /** Remaining percentage in [0, 100]. */
    val remainingPercent: Int
        get() = ((1f - usageFraction) * 100f).toInt().coerceIn(0, 100)

    /** True when the guard is active and no tokens remain in the configured budget. */
    val isLimitReached: Boolean
        get() = enforceLimitGuard && tokenLimit > 0L && remainingTokens <= 0L

    /** True when <= 15% of the token balance remains (warning threshold). */
    val isLowBalance: Boolean
        get() = tokenLimit > 0L && remainingPercent <= 15 && !isLimitReached

    /** Checks whether a call needing at least [estimatedMinTokens] is allowed. */
    fun allowsCall(estimatedMinTokens: Long = 1L): Boolean {
        if (!enforceLimitGuard || tokenLimit <= 0L) return true
        return remainingTokens >= estimatedMinTokens.coerceAtLeast(1L)
    }
}

/**
 * DataStore-backed utility class that persists Gemini API token usage and remaining token balance
 * across app restarts, with optional UTC daily reset and pre-call limit enforcement so API calls
 * are prevented automatically once the configured token limit is reached.
 */
class GeminiTokenBudgetStore private constructor(context: Context) {

    private val appContext = context.applicationContext

    private object Keys {
        val TOKEN_LIMIT = longPreferencesKey("gemini_token_limit")
        val USED_TOKENS = longPreferencesKey("gemini_used_tokens")
        val USED_PROMPT_TOKENS = longPreferencesKey("gemini_used_prompt_tokens")
        val USED_OUTPUT_TOKENS = longPreferencesKey("gemini_used_output_tokens")
        val REQUEST_COUNT = intPreferencesKey("gemini_request_count")
        val LAST_USED_MODEL_ID = stringPreferencesKey("gemini_last_used_model_id")
        val ENFORCE_LIMIT_GUARD = booleanPreferencesKey("gemini_enforce_limit_guard")
        val AUTO_DAILY_RESET = booleanPreferencesKey("gemini_auto_daily_reset")
        val PERIOD_DAY_KEY = stringPreferencesKey("gemini_period_day_key")
        val LAST_UPDATED_EPOCH_MS = longPreferencesKey("gemini_last_updated_epoch_ms")
        val USER_CUSTOMIZED_LIMIT = booleanPreferencesKey("gemini_user_customized_limit")
    }

    /**
     * Cold Flow emitting the live [GeminiTokenBudgetSnapshot] whenever usage or limits change.
     * Automatically reflects a clean zero balance if [autoDailyResetEnabled] is on and a new UTC day began.
     */
    val budgetFlow: Flow<GeminiTokenBudgetSnapshot> = appContext.geminiTokenBudgetDataStore.data.map { prefs ->
        val today = currentUtcDayKey()
        val autoDailyReset = prefs[Keys.AUTO_DAILY_RESET] ?: true
        val storedDay = prefs[Keys.PERIOD_DAY_KEY].orEmpty()
        val isNewDayReset = autoDailyReset && storedDay.isNotBlank() && storedDay != today

        GeminiTokenBudgetSnapshot(
            tokenLimit = (prefs[Keys.TOKEN_LIMIT] ?: DEFAULT_FREE_TOKEN_LIMIT).coerceAtLeast(MIN_TOKEN_LIMIT),
            usedTokens = if (isNewDayReset) 0L else (prefs[Keys.USED_TOKENS] ?: 0L).coerceAtLeast(0L),
            usedPromptTokens = if (isNewDayReset) 0L else (prefs[Keys.USED_PROMPT_TOKENS] ?: 0L).coerceAtLeast(0L),
            usedOutputTokens = if (isNewDayReset) 0L else (prefs[Keys.USED_OUTPUT_TOKENS] ?: 0L).coerceAtLeast(0L),
            requestCount = if (isNewDayReset) 0 else (prefs[Keys.REQUEST_COUNT] ?: 0).coerceAtLeast(0),
            lastUsedModelId = prefs[Keys.LAST_USED_MODEL_ID].orEmpty(),
            enforceLimitGuard = prefs[Keys.ENFORCE_LIMIT_GUARD] ?: true,
            autoDailyResetEnabled = autoDailyReset,
            periodDayKey = if (isNewDayReset || storedDay.isBlank()) today else storedDay,
            lastUpdatedEpochMs = prefs[Keys.LAST_UPDATED_EPOCH_MS] ?: 0L
        )
    }

    /** Returns the latest persisted snapshot, applying a daily rollover if needed. */
    suspend fun getSnapshot(): GeminiTokenBudgetSnapshot {
        rolloverDailyPeriodIfNeeded()
        return budgetFlow.first()
    }

    /** Returns true if the remaining token balance permits a new Gemini API request. */
    suspend fun canMakeApiCall(estimatedMinTokens: Long = 1L): Boolean {
        val snapshot = getSnapshot()
        return snapshot.allowsCall(estimatedMinTokens)
    }

    /**
     * Pre-call guard: throws [GeminiTokenLimitReachedException] if the guard is enabled and
     * the remaining token balance is exhausted (or below [estimatedMinTokens]).
     */
    suspend fun requireBudgetAvailable(estimatedMinTokens: Long = 1L): GeminiTokenBudgetSnapshot {
        val snapshot = getSnapshot()
        if (!snapshot.allowsCall(estimatedMinTokens)) {
            throw GeminiTokenLimitReachedException(
                remainingTokens = snapshot.remainingTokens,
                tokenLimit = snapshot.tokenLimit,
                usedTokens = snapshot.usedTokens
            )
        }
        return snapshot
    }

    /**
     * Atomically records token consumption returned by Gemini's `usageMetadata` and returns the
     * updated [GeminiTokenBudgetSnapshot].
     */
    suspend fun recordUsage(
        promptTokens: Int,
        outputTokens: Int,
        totalTokens: Int,
        modelId: String
    ): GeminiTokenBudgetSnapshot {
        val safePrompt = promptTokens.coerceAtLeast(0).toLong()
        val safeOutput = outputTokens.coerceAtLeast(0).toLong()
        val safeTotal = totalTokens.toLong().coerceAtLeast(safePrompt + safeOutput).coerceAtLeast(1L)
        val today = currentUtcDayKey()
        val now = System.currentTimeMillis()

        appContext.geminiTokenBudgetDataStore.edit { prefs ->
            val autoDailyReset = prefs[Keys.AUTO_DAILY_RESET] ?: true
            val storedDay = prefs[Keys.PERIOD_DAY_KEY].orEmpty()
            val shouldResetDay = autoDailyReset && storedDay.isNotBlank() && storedDay != today

            val baseUsed = if (shouldResetDay) 0L else (prefs[Keys.USED_TOKENS] ?: 0L).coerceAtLeast(0L)
            val basePrompt = if (shouldResetDay) 0L else (prefs[Keys.USED_PROMPT_TOKENS] ?: 0L).coerceAtLeast(0L)
            val baseOutput = if (shouldResetDay) 0L else (prefs[Keys.USED_OUTPUT_TOKENS] ?: 0L).coerceAtLeast(0L)
            val baseRequests = if (shouldResetDay) 0 else (prefs[Keys.REQUEST_COUNT] ?: 0).coerceAtLeast(0)

            if (prefs[Keys.TOKEN_LIMIT] == null) {
                prefs[Keys.TOKEN_LIMIT] = DEFAULT_FREE_TOKEN_LIMIT
            }
            prefs[Keys.USED_TOKENS] = baseUsed + safeTotal
            prefs[Keys.USED_PROMPT_TOKENS] = basePrompt + safePrompt
            prefs[Keys.USED_OUTPUT_TOKENS] = baseOutput + safeOutput
            prefs[Keys.REQUEST_COUNT] = baseRequests + 1
            prefs[Keys.LAST_USED_MODEL_ID] = modelId
            prefs[Keys.PERIOD_DAY_KEY] = today
            prefs[Keys.LAST_UPDATED_EPOCH_MS] = now
        }
        return budgetFlow.first()
    }

    /** Updates the maximum token allowance for the current budget period. */
    suspend fun setTokenLimit(newLimit: Long) {
        val clamped = newLimit.coerceIn(MIN_TOKEN_LIMIT, MAX_TOKEN_LIMIT)
        appContext.geminiTokenBudgetDataStore.edit { prefs ->
            prefs[Keys.TOKEN_LIMIT] = clamped
            prefs[Keys.USER_CUSTOMIZED_LIMIT] = true
            prefs[Keys.LAST_UPDATED_EPOCH_MS] = System.currentTimeMillis()
        }
    }

    /** Applies the recommended tier default limit unless the user explicitly customized it. */
    suspend fun applyTierDefaultLimitIfUnset(isProPlan: Boolean) {
        appContext.geminiTokenBudgetDataStore.edit { prefs ->
            val customized = prefs[Keys.USER_CUSTOMIZED_LIMIT] ?: false
            if (!customized) {
                prefs[Keys.TOKEN_LIMIT] = if (isProPlan) DEFAULT_PRO_TOKEN_LIMIT else DEFAULT_FREE_TOKEN_LIMIT
            }
        }
    }

    /** Enables or disables pre-call API blocking when the token limit is reached. */
    suspend fun setEnforceLimitGuard(enabled: Boolean) {
        appContext.geminiTokenBudgetDataStore.edit { prefs ->
            prefs[Keys.ENFORCE_LIMIT_GUARD] = enabled
            prefs[Keys.LAST_UPDATED_EPOCH_MS] = System.currentTimeMillis()
        }
    }

    /** Enables or disables automatic UTC midnight usage resets. */
    suspend fun setAutoDailyReset(enabled: Boolean) {
        appContext.geminiTokenBudgetDataStore.edit { prefs ->
            prefs[Keys.AUTO_DAILY_RESET] = enabled
            prefs[Keys.PERIOD_DAY_KEY] = currentUtcDayKey()
            prefs[Keys.LAST_UPDATED_EPOCH_MS] = System.currentTimeMillis()
        }
    }

    /** Resets current token usage to 0 while preserving the user's configured limit and guard settings. */
    suspend fun resetUsage() {
        appContext.geminiTokenBudgetDataStore.edit { prefs ->
            prefs[Keys.USED_TOKENS] = 0L
            prefs[Keys.USED_PROMPT_TOKENS] = 0L
            prefs[Keys.USED_OUTPUT_TOKENS] = 0L
            prefs[Keys.REQUEST_COUNT] = 0
            prefs[Keys.PERIOD_DAY_KEY] = currentUtcDayKey()
            prefs[Keys.LAST_UPDATED_EPOCH_MS] = System.currentTimeMillis()
        }
    }

    /** Clears usage and restores default limits (called when the user removes their Gemini API key). */
    suspend fun resetAll() {
        appContext.geminiTokenBudgetDataStore.edit { prefs ->
            prefs.clear()
        }
    }

    private suspend fun rolloverDailyPeriodIfNeeded() {
        val today = currentUtcDayKey()
        appContext.geminiTokenBudgetDataStore.edit { prefs ->
            val autoDailyReset = prefs[Keys.AUTO_DAILY_RESET] ?: true
            val storedDay = prefs[Keys.PERIOD_DAY_KEY].orEmpty()
            if (autoDailyReset && storedDay.isNotBlank() && storedDay != today) {
                prefs[Keys.USED_TOKENS] = 0L
                prefs[Keys.USED_PROMPT_TOKENS] = 0L
                prefs[Keys.USED_OUTPUT_TOKENS] = 0L
                prefs[Keys.REQUEST_COUNT] = 0
                prefs[Keys.PERIOD_DAY_KEY] = today
                prefs[Keys.LAST_UPDATED_EPOCH_MS] = System.currentTimeMillis()
            } else if (storedDay.isBlank()) {
                prefs[Keys.PERIOD_DAY_KEY] = today
            }
        }
    }

    private fun currentUtcDayKey(): String = LocalDate.now(ZoneOffset.UTC).toString()

    companion object {
        const val MIN_TOKEN_LIMIT = 1_000L
        const val MAX_TOKEN_LIMIT = 50_000_000L
        const val DEFAULT_FREE_TOKEN_LIMIT = 250_000L
        const val DEFAULT_PRO_TOKEN_LIMIT = 2_000_000L

        val BUDGET_PRESETS: List<Pair<String, Long>> = listOf(
            "50K" to 50_000L,
            "250K" to 250_000L,
            "1M" to 1_000_000L,
            "2M" to 2_000_000L
        )

        @Volatile
        private var instance: GeminiTokenBudgetStore? = null

        fun getInstance(context: Context): GeminiTokenBudgetStore =
            instance ?: synchronized(this) {
                instance ?: GeminiTokenBudgetStore(context.applicationContext).also { instance = it }
            }

        fun formatTokenCount(count: Long): String {
            val safe = count.coerceAtLeast(0L)
            return when {
                safe >= 1_000_000L -> String.format(Locale.US, "%.2fM", safe / 1_000_000.0)
                    .replace(".00M", "M")
                    .replace(Regex("(\\.\\d)0M"), "$1M")
                safe >= 1_000L -> String.format(Locale.US, "%.1fK", safe / 1_000.0)
                    .replace(".0K", "K")
                else -> safe.toString()
            }
        }
    }
}
