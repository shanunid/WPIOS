package com.mbios.line.xposed

import android.content.Context
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import com.mbios.line.data.schema.ConfigSchema

/**
 * Publishes config JSON into libxposed RemotePreferences when Vector/LSPosed service is bound.
 * Replaces legacy deprecated MODE_WORLD_READABLE XSharedPreferences.
 */
object XposedConfigMirror {
    fun write(
        @Suppress("UNUSED_PARAMETER") context: Context,
        configJson: String,
        revision: Long = System.currentTimeMillis(),
        correlationId: String = "mirror",
    ): Boolean {
        val result = LibxposedServiceBridge.writeRemoteConfig(
            configJson = configJson,
            schemaVersion = ConfigSchema.CURRENT_SCHEMA_VERSION,
            revision = revision,
            correlationId = correlationId,
        )
        return result.getOrElse {
            AppLog.d(LogTag.CHANNEL, "libxposed remote prefs unavailable; fallback channel active")
            false
        }
    }
}
