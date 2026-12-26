package com.mbios.line.data.storage

import android.content.Context
import android.content.SharedPreferences
import com.mbios.line.contract.ConfigMigration
import com.mbios.line.contract.SupportedLocale
import com.mbios.line.contract.ThemeMode
import com.mbios.line.contract.WpiosConfig
import com.mbios.line.hook.ui.LauncherAliasGuard
import java.util.Base64
import java.util.Locale

data class ControllerUiPrefs(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val reduceMotion: Boolean = false,
    val locale: SupportedLocale = SupportedLocale.ENGLISH,
    val activeThemeId: String = WpiosConfig.DEFAULT_THEME_ID,
    val activeAlias: String = LauncherAliasGuard.DEFAULT_ALIAS,
    val onboardingCompleted: Boolean = false,
)

/**
 * Controller-private metadata preferences (wpios_controller_meta).
 * Never stores plaintext PINs, patterns, recovery answers, or hidden-chat JIDs.
 */
class ControllerPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadUiPrefs(systemLocaleFallback: SupportedLocale = fromBcp47Tag(Locale.getDefault().toLanguageTag())): ControllerUiPrefs {
        val themeMode = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.name) ?: ThemeMode.DARK.name)
        }.getOrDefault(ThemeMode.DARK)
        val localeTag = prefs.getString(KEY_LOCALE_TAG, null)
        val locale = if (localeTag != null) {
            fromBcp47Tag(localeTag)
        } else {
            systemLocaleFallback
        }
        val alias = prefs.getString(KEY_ACTIVE_ALIAS, LauncherAliasGuard.DEFAULT_ALIAS)
            ?.takeIf { it in LauncherAliasGuard.KNOWN_ALIASES }
            ?: LauncherAliasGuard.DEFAULT_ALIAS
        return ControllerUiPrefs(
            themeMode = themeMode,
            reduceMotion = prefs.getBoolean(KEY_REDUCE_MOTION, false),
            locale = locale,
            activeThemeId = prefs.getString(KEY_ACTIVE_THEME_ID, WpiosConfig.DEFAULT_THEME_ID)
                ?: WpiosConfig.DEFAULT_THEME_ID,
            activeAlias = alias,
            onboardingCompleted = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false),
        )
    }

    fun hasExplicitLocaleSelection(): Boolean = prefs.contains(KEY_LOCALE_TAG)

    fun saveThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    fun saveReduceMotion(reduceMotion: Boolean) {
        prefs.edit().putBoolean(KEY_REDUCE_MOTION, reduceMotion).apply()
    }

    fun saveLocale(locale: SupportedLocale) {
        prefs.edit().putString(KEY_LOCALE_TAG, locale.bcp47Tag).apply()
    }

    fun saveActiveThemeId(themeId: String) {
        prefs.edit().putString(KEY_ACTIVE_THEME_ID, themeId).apply()
    }

    fun saveActiveAlias(alias: String) {
        if (alias in LauncherAliasGuard.KNOWN_ALIASES) {
            prefs.edit().putString(KEY_ACTIVE_ALIAS, alias).apply()
        }
    }

    fun saveOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, completed).apply()
    }

    fun loadLastVerifiedConfig(): WpiosConfig {
        val raw = prefs.getString(KEY_LAST_VERIFIED_CONFIG, null) ?: return WpiosConfig.default()
        return runCatching {
            ConfigMigration.strictJson.decodeFromString(WpiosConfig.serializer(), raw)
                .takeIf { it.validate().isEmpty() }
                ?: WpiosConfig.default()
        }.getOrDefault(WpiosConfig.default())
    }

    fun saveLastVerifiedConfig(config: WpiosConfig) {
        val encoded = ConfigMigration.strictJson.encodeToString(
            WpiosConfig.serializer(),
            config.canonicalized(),
        )
        prefs.edit().putString(KEY_LAST_VERIFIED_CONFIG, encoded).apply()
    }

    /**
     * Stores only the AES-GCM encrypted biometric sentinel (iv + ciphertext bytes, never plaintext).
     */
    fun saveBiometricEnvelope(scopeKey: String, ivBytes: ByteArray, ciphertextBytes: ByteArray) {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        prefs.edit()
            .putString(bioIvKey(scopeKey), encoder.encodeToString(ivBytes))
            .putString(bioCtKey(scopeKey), encoder.encodeToString(ciphertextBytes))
            .apply()
    }

    fun loadBiometricEnvelope(scopeKey: String): Pair<ByteArray, ByteArray>? {
        val ivB64 = prefs.getString(bioIvKey(scopeKey), null) ?: return null
        val ctB64 = prefs.getString(bioCtKey(scopeKey), null) ?: return null
        return runCatching {
            val decoder = Base64.getUrlDecoder()
            decoder.decode(ivB64) to decoder.decode(ctB64)
        }.getOrNull()
    }

    fun clearBiometricEnvelope(scopeKey: String) {
        prefs.edit()
            .remove(bioIvKey(scopeKey))
            .remove(bioCtKey(scopeKey))
            .apply()
    }

    companion object {
        const val PREFS_NAME: String = "wpios_controller_meta"
        const val KEY_LOCALE_TAG: String = "selected_locale_tag"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_REDUCE_MOTION = "reduce_motion"
        private const val KEY_ACTIVE_THEME_ID = "active_theme_id"
        private const val KEY_ACTIVE_ALIAS = "active_launcher_alias"
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
        private const val KEY_LAST_VERIFIED_CONFIG = "last_verified_config_json"

        private fun bioIvKey(scopeKey: String) = "bio_iv_$scopeKey"
        private fun bioCtKey(scopeKey: String) = "bio_ct_$scopeKey"

        fun fromBcp47Tag(rawTag: String?): SupportedLocale {
            val lang = rawTag
                ?.trim()
                ?.lowercase(Locale.ROOT)
                ?.substringBefore('-')
                ?.substringBefore('_')
                .orEmpty()
            return when (lang) {
                "id", "in" -> SupportedLocale.INDONESIAN
                "es" -> SupportedLocale.SPANISH
                "hi" -> SupportedLocale.HINDI
                "ar" -> SupportedLocale.ARABIC
                else -> SupportedLocale.ENGLISH
            }
        }
    }
}
