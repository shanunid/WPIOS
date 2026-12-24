package com.mbios.line.data.storage

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.SecureRandom
import java.util.Locale

private val Context.controllerPrefsDataStore by preferencesDataStore(name = "controller_prefs")

data class ControllerPrefs(
    val onboardingCompleted: Boolean = false,
    val rootOptedIn: Boolean = false,
    val moduleDisabledInLsposed: Boolean = false,
    val lastChannelTransitionReason: String = "initialized",
    val activeChannelName: String = "provider",
    val languageTag: String = "system",
    val darkMode: Boolean = true,
    val reduceMotion: Boolean = false,
    val hideChatAttemptCount: Int = 0,
    val appLockAttemptCount: Int = 0,
)

/**
 * Controller-local UI/runtime preferences. Feature config itself lives in ConfigStore/ConfigProvider.
 */
class AppPrefsStore(private val context: Context) {
    private object Keys {
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val ROOT_OPTED_IN = booleanPreferencesKey("root_opted_in")
        val MODULE_DISABLED_LSPOSED = booleanPreferencesKey("module_disabled_in_lsposed")
        val LAST_CHANNEL_REASON = stringPreferencesKey("last_channel_reason")
        val ACTIVE_CHANNEL = stringPreferencesKey("active_channel")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val DARK_DEFAULT_MIGRATED_V203 = booleanPreferencesKey("dark_default_migrated_v203")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val INAPP_SYNC_TOKEN = stringPreferencesKey("inapp_sync_token")
    }

    val prefsFlow: Flow<ControllerPrefs> = context.controllerPrefsDataStore.data.map { p ->
        val darkMigrated = p[Keys.DARK_DEFAULT_MIGRATED_V203] ?: false
        ControllerPrefs(
            onboardingCompleted = p[Keys.ONBOARDING_DONE] ?: false,
            rootOptedIn = p[Keys.ROOT_OPTED_IN] ?: false,
            moduleDisabledInLsposed = p[Keys.MODULE_DISABLED_LSPOSED] ?: false,
            lastChannelTransitionReason = p[Keys.LAST_CHANNEL_REASON] ?: "initialized",
            activeChannelName = p[Keys.ACTIVE_CHANNEL] ?: "provider",
            languageTag = p[Keys.LANGUAGE_TAG] ?: "system",
            darkMode = if (darkMigrated) (p[Keys.DARK_MODE] ?: true) else true,
            reduceMotion = p[Keys.REDUCE_MOTION] ?: false,
        )
    }

    suspend fun ensureDarkDefaultMigrated() {
        context.controllerPrefsDataStore.edit { p ->
            if (p[Keys.DARK_DEFAULT_MIGRATED_V203] != true) {
                p[Keys.DARK_MODE] = true
                p[Keys.DARK_DEFAULT_MIGRATED_V203] = true
            }
        }
    }

    suspend fun snapshot(): ControllerPrefs = prefsFlow.first()

    suspend fun setOnboardingCompleted(done: Boolean) {
        context.controllerPrefsDataStore.edit { it[Keys.ONBOARDING_DONE] = done }
    }

    suspend fun setRootOptedIn(optedIn: Boolean) {
        context.controllerPrefsDataStore.edit { it[Keys.ROOT_OPTED_IN] = optedIn }
    }

    suspend fun setModuleDisabledInLsposed(disabled: Boolean) {
        context.controllerPrefsDataStore.edit { it[Keys.MODULE_DISABLED_LSPOSED] = disabled }
    }

    suspend fun setChannelStatus(channelName: String, reason: String) {
        context.controllerPrefsDataStore.edit {
            it[Keys.ACTIVE_CHANNEL] = channelName
            it[Keys.LAST_CHANNEL_REASON] = reason
        }
    }

    suspend fun setLanguageTag(tag: String) {
        context.controllerPrefsDataStore.edit { it[Keys.LANGUAGE_TAG] = tag }
    }

    suspend fun setDarkMode(dark: Boolean) {
        context.controllerPrefsDataStore.edit {
            it[Keys.DARK_MODE] = dark
            it[Keys.DARK_DEFAULT_MIGRATED_V203] = true
        }
    }

    suspend fun setReduceMotion(reduce: Boolean) {
        context.controllerPrefsDataStore.edit { it[Keys.REDUCE_MOTION] = reduce }
    }

    suspend fun getOrCreateInAppSyncToken(): String {
        var resolved = ""
        context.controllerPrefsDataStore.edit { p ->
            val existing = p[Keys.INAPP_SYNC_TOKEN].orEmpty()
            if (existing.length >= 32) {
                resolved = existing
            } else {
                val bytes = ByteArray(16)
                SecureRandom().nextBytes(bytes)
                val fresh = bytes.joinToString(separator = "") { b ->
                    String.format(Locale.ROOT, "%02x", b)
                }
                p[Keys.INAPP_SYNC_TOKEN] = fresh
                resolved = fresh
            }
        }
        return resolved
    }
}
