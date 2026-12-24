package com.mbios.line.core

import android.annotation.SuppressLint
import com.mbios.line.BuildConfig

/**
 * Single source of truth for the controller <-> libxposed API 101/102 module IPC contract.
 */
object ProviderContract {
    const val CONTROLLER_PACKAGE = "com.mbios.line"

    /**
     * Unified single-APK module package id (matches BuildConfig.APPLICATION_ID at runtime).
     */
    val UNIFIED_MODULE_PACKAGE: String
        get() = BuildConfig.APPLICATION_ID

    /**
     * Optional legacy standalone companion LSPosed module package kept for backward compatibility.
     */
    const val MODULE_PACKAGE = "com.mbios.line.module"

    const val TARGET_PACKAGE = TargetVersion.TARGET_PACKAGE

    const val CANONICAL_AUTHORITY = "com.mbios.line.config"
    val AUTHORITY: String
        get() = "${BuildConfig.APPLICATION_ID}.config"

    val FILE_PROVIDER_AUTHORITY: String
        get() = "${BuildConfig.APPLICATION_ID}.fileprovider"

    val CONTENT_URI_STRING: String
        get() = "content://$AUTHORITY/config"

    val MODULE_PROVIDER_AUTHORITY: String
        get() = "$MODULE_PACKAGE.state"

    const val PERMISSION_READ_CONFIG = "com.mbios.line.permission.READ_MODULE_CONFIG"
    const val PERMISSION_WRITE_CONFIG = "com.mbios.line.permission.WRITE_MODULE_CONFIG"

    // libxposed RemotePreferences group & keys (primary trusted cross-process IPC)
    const val REMOTE_PREFS_GROUP = "wpios_module_config"
    const val REMOTE_KEY_CONFIG_JSON = "config_json"
    const val REMOTE_KEY_SCHEMA_VERSION = "schema_version"
    const val REMOTE_KEY_CONFIG_REVISION = "config_revision"
    const val REMOTE_KEY_CORRELATION_ID = "correlation_id"
    const val REMOTE_KEY_UPDATED_AT = "updated_at_ms"
    const val REMOTE_KEY_SYNC_TOKEN = "sync_token"

    // Provider cursor columns
    const val COLUMN_JSON = "json"
    const val COLUMN_SCHEMA_VERSION = "schema_version"

    // ContentProvider.call methods
    const val METHOD_GET_SCHEMA_VERSION = "get_schema_version"
    const val METHOD_SET_CONFIG = "set_config"
    const val METHOD_GET_MODULE_STATE = "get_module_state"
    const val METHOD_GET_CAPABILITIES = "get_capabilities"

    // Call Bundle keys
    const val KEY_VERSION = "version"
    const val KEY_OK = "ok"
    const val KEY_ERROR = "error"
    const val KEY_JSON = "json"
    const val KEY_HOT_RELOAD = "hotReload"
    const val KEY_STATE = "state"
    const val KEY_REASON = "reason"

    // Broadcast actions (content-free reload pings & correlated ACKs)
    const val ACTION_CONFIG_UPDATED = "com.mbios.line.action.CONFIG_UPDATED"
    const val ACTION_MODULE_STATE = "com.mbios.line.action.MODULE_STATE"

    // Broadcast extras
    const val EXTRA_SCHEMA_VERSION = "com.mbios.line.extra.SCHEMA_VERSION"
    const val EXTRA_CONFIG_REVISION = "com.mbios.line.extra.CONFIG_REVISION"
    const val EXTRA_CORRELATION_ID = "com.mbios.line.extra.CORRELATION_ID"
    const val EXTRA_STATE = "com.mbios.line.extra.STATE"
    const val EXTRA_REASON = "com.mbios.line.extra.REASON"
    const val EXTRA_INAPP_CONFIG_JSON = "com.mbios.line.extra.INAPP_CONFIG_JSON"
    const val EXTRA_INAPP_SYNC_TOKEN = "com.mbios.line.extra.INAPP_SYNC_TOKEN"

    // In-WhatsApp control menu local override prefs (merged by revision against RemotePreferences)
    const val INAPP_OVERRIDE_PREFS = "wpios_inapp_overrides"
    const val INAPP_OVERRIDE_MAX_JSON_BYTES = 32_768

    // Module-reported state values
    const val STATE_APPLIED = "applied"
    const val STATE_UNSUPPORTED = "unsupported"
    const val STATE_RESTART_REQUIRED = "restart_required"
    const val STATE_ERROR = "error"

    val VALID_STATES: Set<String> = setOf(
        STATE_APPLIED,
        STATE_UNSUPPORTED,
        STATE_RESTART_REQUIRED,
        STATE_ERROR,
    )

    // Fallback storage paths
    const val FALLBACK_FILE_NAME = "module_config.json"
    const val PENDING_APPLY_FILE_NAME = "pending_apply.json"

    // Companion module private path used strictly by the rooted fallback copy command.
    @SuppressLint("SdCardPath")
    const val MODULE_FALLBACK_PREFS_PATH = "/data/data/$MODULE_PACKAGE/shared_prefs/module_config.xml"
    const val ACK_TIMEOUT_MS = 5_000L
    const val LIVE_PING_TIMEOUT_MS = 2_000L

    @SuppressLint("SdCardPath")
    fun buildRootCopyCommand(sourceAbsolutePath: String): String {
        val prefsDir = "/data/data/$MODULE_PACKAGE/shared_prefs"
        return buildString {
            append("mkdir -p ")
            append(shellQuote(prefsDir))
            append(" && cp ")
            append(shellQuote(sourceAbsolutePath))
            append(" ")
            append(shellQuote(MODULE_FALLBACK_PREFS_PATH))
            append(" && chmod 0660 ")
            append(shellQuote(MODULE_FALLBACK_PREFS_PATH))
            append(" && (restorecon ")
            append(shellQuote(MODULE_FALLBACK_PREFS_PATH))
            append(" || chcon u:object_r:app_data_file:s0 ")
            append(shellQuote(MODULE_FALLBACK_PREFS_PATH))
            append(")")
        }
    }

    internal fun shellQuote(value: String): String =
        "'${value.replace("'", "'\"'\"'")}'"
}
