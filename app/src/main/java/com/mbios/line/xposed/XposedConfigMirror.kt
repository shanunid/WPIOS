package com.mbios.line.xposed

import android.annotation.SuppressLint
import android.content.Context
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag

/**
 * Mirrors config JSON into MODE_WORLD_READABLE prefs when LSPosed/Vector enables xposedsharedprefs.
 * Falls back silently when running outside an Xposed-enabled environment.
 */
object XposedConfigMirror {
    // Required for LSPosed/Vector xposedsharedprefs; holds non-sensitive feature flags only.
    @SuppressLint("WorldReadableFiles")
    fun write(context: Context, configJson: String): Boolean = runCatching {
        @Suppress("DEPRECATION")
        val prefs = context.getSharedPreferences(HookConfigReader.PREFS_NAME, Context.MODE_WORLD_READABLE)
        prefs.edit().putString(HookConfigReader.PREFS_KEY_JSON, configJson).apply()
        true
    }.getOrElse {
        AppLog.d(LogTag.CHANNEL, "xposedsharedprefs unavailable; using provider/file channel")
        false
    }
}
