package com.tuanji.bookkeeping.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tuanji.bookkeeping.domain.AiSendScope
import com.tuanji.bookkeeping.domain.AiSendScopes
import com.tuanji.bookkeeping.data.model.AppThemeId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "tuanji_settings")

data class UserAppPrefs(
    val themeId: AppThemeId = AppThemeId.YUNXIU_JADE,
    val lastPaymentAccountId: Long? = null,
    val nestNickname: String = "清欢账本",
    val lastBackupAtMillis: Long? = null,
    val lastBackupTxCount: Int? = null,
    val hideAssetAmounts: Boolean = false,
    val aiReminders: Boolean = false,
    val floatingBallEnabled: Boolean = false,
    val appLockEnabled: Boolean = false,
    val biometricUnlockEnabled: Boolean = false,
    val blockScreenshotsEnabled: Boolean = false,
    val hideInRecentsEnabled: Boolean = false,
    val hasCompletedOnboarding: Boolean = false,
    val pinnedSessionIds: Set<Long> = emptySet(),
    val aiSendScopes: AiSendScopes = AiSendScopes()
)

internal fun ledgerNickname(stored: String?): String =
    stored?.trim()?.takeUnless { it.isEmpty() || it == "我的记账小窝" } ?: "清欢账本"

class ThemePreferences(private val context: Context) {
    private val themeKey = stringPreferencesKey("app_theme_id")
    private val lastAccountKey = longPreferencesKey("last_payment_account_id")
    private val nestNicknameKey = stringPreferencesKey("nest_nickname")
    private val lastBackupKey = longPreferencesKey("last_backup_at_millis")
    private val lastBackupTxCountKey = stringPreferencesKey("last_backup_tx_count")
    private val aiRemindersKey = booleanPreferencesKey("ai_reminders")
    private val hideAssetAmountsKey = booleanPreferencesKey("hide_asset_amounts")
    private val floatingBallKey = booleanPreferencesKey("floating_ball_enabled")
    private val appLockKey = booleanPreferencesKey("app_lock_enabled")
    private val biometricUnlockKey = booleanPreferencesKey("biometric_unlock_enabled")
    private val blockScreenshotsKey = booleanPreferencesKey("block_screenshots_enabled")
    private val hideInRecentsKey = booleanPreferencesKey("hide_in_recents_enabled")
    private val onboardingCompletedKey = booleanPreferencesKey("onboarding_completed_v2")
    private val pinnedSessionIdsKey = stringSetPreferencesKey("pinned_chat_session_ids")
    private val aiSendHistoryKey = booleanPreferencesKey("ai_send_history")
    private val aiSendCategoriesKey = booleanPreferencesKey("ai_send_categories")
    private val aiSendMerchantsKey = booleanPreferencesKey("ai_send_merchants")
    private val aiSendLedgersKey = booleanPreferencesKey("ai_send_ledgers")
    private val aiSendPlatformsKey = booleanPreferencesKey("ai_send_platforms")
    private val aiSendAccountsKey = booleanPreferencesKey("ai_send_accounts")
    private val aiSendPeopleKey = booleanPreferencesKey("ai_send_people")
    private val aiSendAnalysisExtrasKey = booleanPreferencesKey("ai_send_analysis_extras")
    private val aiSendImagesKey = booleanPreferencesKey("ai_send_images")

    val userPrefs: Flow<UserAppPrefs> = context.dataStore.data.map { prefs ->
        val rawTheme = prefs[themeKey]
        val theme = AppThemeId.entries.firstOrNull { it.name == rawTheme } ?: AppThemeId.YUNXIU_JADE
        UserAppPrefs(
            themeId = theme,
            lastPaymentAccountId = prefs[lastAccountKey],
            nestNickname = ledgerNickname(prefs[nestNicknameKey]),
            lastBackupAtMillis = prefs[lastBackupKey],
            lastBackupTxCount = prefs[lastBackupTxCountKey]?.toIntOrNull(),
            hideAssetAmounts = prefs[hideAssetAmountsKey] ?: false,
            aiReminders = prefs[aiRemindersKey] ?: false,
            floatingBallEnabled = prefs[floatingBallKey] ?: false,
            appLockEnabled = prefs[appLockKey] ?: false,
            biometricUnlockEnabled = prefs[biometricUnlockKey] ?: false,
            blockScreenshotsEnabled = prefs[blockScreenshotsKey] ?: false,
            hideInRecentsEnabled = prefs[hideInRecentsKey] ?: false,
            hasCompletedOnboarding = prefs[onboardingCompletedKey] ?: false,
            pinnedSessionIds = prefs[pinnedSessionIdsKey].orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
            aiSendScopes = AiSendScopes(
                sendHistory = prefs[aiSendHistoryKey] ?: true,
                sendCategories = prefs[aiSendCategoriesKey] ?: true,
                sendMerchants = prefs[aiSendMerchantsKey] ?: true,
                sendLedgers = prefs[aiSendLedgersKey] ?: true,
                sendPlatforms = prefs[aiSendPlatformsKey] ?: true,
                sendAccounts = prefs[aiSendAccountsKey] ?: true,
                sendPeople = prefs[aiSendPeopleKey] ?: false,
                sendAnalysisExtras = prefs[aiSendAnalysisExtrasKey] ?: true,
                sendImages = prefs[aiSendImagesKey] ?: true
            )
        )
    }

    val selectedTheme: Flow<AppThemeId> = userPrefs.map { it.themeId }

    suspend fun setTheme(themeId: AppThemeId) {
        context.dataStore.edit { prefs ->
            prefs[themeKey] = themeId.name
        }
    }

    suspend fun setLastPaymentAccountId(accountId: Long?) {
        context.dataStore.edit { prefs ->
            if (accountId == null) prefs.remove(lastAccountKey) else prefs[lastAccountKey] = accountId
        }
    }

    suspend fun setNestNickname(name: String) {
        context.dataStore.edit { prefs ->
            prefs[nestNicknameKey] = ledgerNickname(name)
        }
    }

    suspend fun setLastBackupSnapshot(millis: Long, transactionCount: Int) {
        context.dataStore.edit { prefs ->
            prefs[lastBackupKey] = millis
            prefs[lastBackupTxCountKey] = transactionCount.toString()
        }
    }

    suspend fun setAiReminders(enabled: Boolean) {
        context.dataStore.edit { it[aiRemindersKey] = enabled }
    }

    suspend fun setHideAssetAmounts(hide: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[hideAssetAmountsKey] = hide
        }
    }

    suspend fun setFloatingBallEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[floatingBallKey] = enabled
        }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[appLockKey] = enabled
        }
    }

    suspend fun setBiometricUnlockEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[biometricUnlockKey] = enabled
        }
    }

    suspend fun setBlockScreenshotsEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[blockScreenshotsKey] = enabled
        }
    }

    suspend fun setHideInRecentsEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[hideInRecentsKey] = enabled
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[onboardingCompletedKey] = completed
        }
    }

    suspend fun togglePinnedSession(sessionId: Long) {
        context.dataStore.edit { prefs ->
            val current = prefs[pinnedSessionIdsKey].orEmpty().toMutableSet()
            val key = sessionId.toString()
            if (!current.remove(key)) current.add(key)
            prefs[pinnedSessionIdsKey] = current
        }
    }

    suspend fun removePinnedSession(sessionId: Long) {
        context.dataStore.edit { prefs ->
            val current = prefs[pinnedSessionIdsKey].orEmpty().toMutableSet()
            if (current.remove(sessionId.toString())) {
                prefs[pinnedSessionIdsKey] = current
            }
        }
    }

    suspend fun setAiSendScope(scope: AiSendScope, enabled: Boolean) {
        val key = when (scope) {
            AiSendScope.HISTORY -> aiSendHistoryKey
            AiSendScope.CATEGORIES -> aiSendCategoriesKey
            AiSendScope.MERCHANTS -> aiSendMerchantsKey
            AiSendScope.LEDGERS -> aiSendLedgersKey
            AiSendScope.PLATFORMS -> aiSendPlatformsKey
            AiSendScope.ACCOUNTS -> aiSendAccountsKey
            AiSendScope.PEOPLE -> aiSendPeopleKey
            AiSendScope.ANALYSIS_EXTRAS -> aiSendAnalysisExtrasKey
            AiSendScope.IMAGES -> aiSendImagesKey
        }
        context.dataStore.edit { prefs ->
            prefs[key] = enabled
        }
    }

    suspend fun setAiContextScopesEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[aiSendHistoryKey] = enabled
            prefs[aiSendCategoriesKey] = enabled
            prefs[aiSendMerchantsKey] = enabled
            prefs[aiSendLedgersKey] = enabled
            prefs[aiSendPlatformsKey] = enabled
            prefs[aiSendAccountsKey] = enabled
            prefs[aiSendAnalysisExtrasKey] = enabled
        }
    }
}
