package com.mbios.line.xposed

import android.content.Context
import android.net.Uri
import com.mbios.line.core.ProviderContract
import com.mbios.line.data.schema.ConfigSchema
import de.robv.android.xposed.XSharedPreferences
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Reads ConfigSchema safely inside hooked processes with fallback order:
 * 1) Controller ContentProvider (release & debug authorities)
 * 2) LSPosed New XSharedPreferences mirror
 * 3) Deterministic ConfigSchema.default()
 */
object HookConfigReader {
    const val PREFS_NAME = "wpios_module_config"
    const val PREFS_KEY_JSON = "config_json"

    fun parseJsonSafely(rawJson: String?): ConfigSchema {
        if (rawJson.isNullOrBlank()) return ConfigSchema.default()
        return runCatching {
            val obj = ConfigSchema.jsonCodec.parseToJsonElement(rawJson).jsonObject
            val version = obj["schemaVersion"]?.jsonPrimitive?.intOrNull
                ?: ConfigSchema.CURRENT_SCHEMA_VERSION
            val migrated = if (version != ConfigSchema.CURRENT_SCHEMA_VERSION) {
                ConfigSchema.migrate(obj, version)
            } else {
                obj
            }
            ConfigSchema.decode(migrated.toString())
        }.getOrDefault(ConfigSchema.default())
    }

    fun readFromXSharedPrefs(): ConfigSchema? = runCatching {
        val candidatePackages = listOf(
            ProviderContract.CONTROLLER_PACKAGE,
            "${ProviderContract.CONTROLLER_PACKAGE}.debug",
        )
        for (pkg in candidatePackages) {
            val prefs = XSharedPreferences(pkg, PREFS_NAME)
            prefs.reload()
            val raw = prefs.getString(PREFS_KEY_JSON, null)
            if (!raw.isNullOrBlank()) {
                return@runCatching parseJsonSafely(raw)
            }
        }
        null
    }.getOrNull()

    fun readFromProvider(context: Context): ConfigSchema? = runCatching {
        val authorities = listOf(
            ProviderContract.CANONICAL_AUTHORITY,
            "${ProviderContract.CONTROLLER_PACKAGE}.debug.config",
        )
        for (authority in authorities) {
            val uri = Uri.parse("content://$authority/config")
            val payload = runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    val idx = cursor.getColumnIndex(ProviderContract.COLUMN_JSON)
                    if (idx >= 0) cursor.getString(idx) else null
                }
            }.getOrNull()
            if (!payload.isNullOrBlank()) {
                return@runCatching parseJsonSafely(payload)
            }
        }
        null
    }.getOrNull()

    fun loadBestEffort(context: Context?): ConfigSchema {
        if (context != null) {
            readFromProvider(context)?.let { return it }
        }
        readFromXSharedPrefs()?.let { return it }
        return ConfigSchema.default()
    }
}
