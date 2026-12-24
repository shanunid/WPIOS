package com.mbios.line.core

import android.annotation.SuppressLint
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

object LocaleHelper {
    val SUPPORTED_TAGS = listOf("system", "in", "en", "es", "hi", "ar")

    fun applyLanguage(context: Context, languageTag: String) {
        val normalized = normalizeTag(languageTag)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = context.getSystemService(LocaleManager::class.java)
            if (localeManager != null) {
                localeManager.applicationLocales = if (normalized == "system") {
                    LocaleList.getEmptyLocaleList()
                } else {
                    LocaleList.forLanguageTags(normalized)
                }
                return
            }
        }
        val locales = if (normalized == "system") {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(normalized)
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }

    // Offline APK with language splitting disabled; Play Core split-install is intentionally unused.
    @SuppressLint("AppBundleLocaleChanges")
    fun wrapContext(base: Context, languageTag: String): Context {
        val normalized = normalizeTag(languageTag)
        if (normalized == "system" || Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return base
        }
        val locale = Locale.forLanguageTag(normalized)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    fun isRtl(languageTag: String): Boolean = normalizeTag(languageTag) == "ar"

    fun normalizeTag(raw: String?): String {
        val tag = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            tag == "id" || tag == "in" -> "in"
            tag in SUPPORTED_TAGS -> tag
            else -> "system"
        }
    }
}
