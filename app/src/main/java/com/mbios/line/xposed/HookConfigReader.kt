package com.mbios.line.xposed

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.mbios.line.core.ProviderContract
import com.mbios.line.data.schema.ConfigSchema
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Reads ConfigSchema safely inside hooked processes using modern libxposed API 101/102 channels:
 * 1) Framework-managed RemotePreferences (read-only inside target process, zero permission drops)
 * 2) Controller ContentProvider fallback (for local/debug environments)
 * 3) Deterministic ConfigSchema.default()
 */
object HookConfigReader {
    const val PREFS_NAME = ProviderContract.REMOTE_PREFS_GROUP
    const val PREFS_KEY_JSON = ProviderContract.REMOTE_KEY_CONFIG_JSON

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

    fun parseJsonStrictly(rawJson: String?): ConfigSchema? {
        if (rawJson.isNullOrBlank()) return null
        if (rawJson.toByteArray(Charsets.UTF_8).size > ProviderContract.INAPP_OVERRIDE_MAX_JSON_BYTES) {
            return null
        }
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
        }.getOrNull()
    }

    /**
     * Selects whichever config snapshot has the newer positive revision timestamp.
     * Ties prefer the controller-pushed RemotePreferences snapshot.
     */
    fun selectEffectiveConfig(
        remote: Pair<ConfigSchema, Long>?,
        inAppOverride: Pair<ConfigSchema, Long>?,
    ): Pair<ConfigSchema, Long> {
        return when {
            remote != null && inAppOverride != null -> {
                if (inAppOverride.second > remote.second) inAppOverride else remote
            }
            inAppOverride != null -> inAppOverride
            remote != null -> remote
            else -> ConfigSchema.default() to 0L
        }
    }

    fun readFromRemotePrefs(prefs: SharedPreferences?): Pair<ConfigSchema, Long>? {
        if (prefs == null) return null
        return runCatching {
            val raw = prefs.getString(PREFS_KEY_JSON, null)
            if (raw.isNullOrBlank()) return@runCatching null
            val rev = prefs.getLong(ProviderContract.REMOTE_KEY_CONFIG_REVISION, 0L)
            parseJsonSafely(raw) to rev
        }.getOrNull()
    }

    fun readInAppOverride(context: Context?): Pair<ConfigSchema, Long>? {
        if (context == null) return null
        return runCatching {
            val prefs = context.getSharedPreferences(
                ProviderContract.INAPP_OVERRIDE_PREFS,
                Context.MODE_PRIVATE,
            )
            val raw = prefs.getString(PREFS_KEY_JSON, null)
            if (raw.isNullOrBlank()) return@runCatching null
            val parsed = parseJsonStrictly(raw) ?: return@runCatching null
            val rev = prefs.getLong(ProviderContract.REMOTE_KEY_CONFIG_REVISION, 0L)
            parsed to rev
        }.getOrNull()
    }

    fun writeInAppOverride(context: Context, config: ConfigSchema, revision: Long): Boolean {
        return runCatching {
            val prefs = context.getSharedPreferences(
                ProviderContract.INAPP_OVERRIDE_PREFS,
                Context.MODE_PRIVATE,
            )
            prefs.edit()
                .putString(PREFS_KEY_JSON, ConfigSchema.encode(config.normalized()))
                .putLong(ProviderContract.REMOTE_KEY_CONFIG_REVISION, revision)
                .apply()
            true
        }.getOrDefault(false)
    }

    fun clearInAppOverride(context: Context) {
        runCatching {
            context.getSharedPreferences(
                ProviderContract.INAPP_OVERRIDE_PREFS,
                Context.MODE_PRIVATE,
            ).edit().clear().apply()
        }
    }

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

    fun loadBestEffort(
        context: Context?,
        remotePrefs: SharedPreferences? = null,
    ): ConfigSchema {
        readFromRemotePrefs(remotePrefs)?.let { return it.first }
        if (context != null) {
            readFromProvider(context)?.let { return it }
        }
        return ConfigSchema.default()
    }
}
