package com.mbios.line.data.channel

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import com.mbios.line.core.ProviderContract
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import com.mbios.line.data.schema.ConfigSchema
import com.mbios.line.data.storage.ConfigStore
import java.util.UUID

/**
 * Signature-protected ContentProvider owned by the controller package.
 * Exposes current config JSON via query() and RPC methods via call().
 */
class ConfigProvider : ContentProvider() {
    private val configStore: ConfigStore by lazy {
        ConfigStore(requireNotNull(context) { "ConfigProvider context unavailable" })
    }

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val current = configStore.readApplied()
        val cursor = MatrixCursor(arrayOf(ProviderContract.COLUMN_JSON, ProviderContract.COLUMN_SCHEMA_VERSION))
        cursor.addRow(arrayOf(ConfigSchema.encode(current), current.schemaVersion))
        return cursor
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val result = Bundle()
        when (method) {
            ProviderContract.METHOD_GET_SCHEMA_VERSION -> {
                result.putInt(ProviderContract.KEY_VERSION, ConfigSchema.CURRENT_SCHEMA_VERSION)
            }

            ProviderContract.METHOD_SET_CONFIG -> {
                val payload = arg ?: extras?.getString(ProviderContract.KEY_JSON).orEmpty()
                val correlationId = extras?.getString(ProviderContract.EXTRA_CORRELATION_ID)
                    ?: UUID.randomUUID().toString()
                if (payload.isBlank()) {
                    result.putBoolean(ProviderContract.KEY_OK, false)
                    result.putString(ProviderContract.KEY_ERROR, "empty_config_payload")
                    return result
                }
                val saved = configStore.saveRawValidated(payload)
                if (saved.isSuccess) {
                    val schema = saved.getOrThrow()
                    broadcastConfigUpdated(schema.schemaVersion, correlationId)
                    result.putBoolean(ProviderContract.KEY_OK, true)
                } else {
                    result.putBoolean(ProviderContract.KEY_OK, false)
                    result.putString(ProviderContract.KEY_ERROR, saved.exceptionOrNull()?.message ?: "invalid_config")
                }
            }

            ProviderContract.METHOD_GET_MODULE_STATE -> {
                result.putString(ProviderContract.KEY_STATE, ModuleStateHub.lastState.value)
                result.putString(ProviderContract.KEY_REASON, ModuleStateHub.lastReason.value)
            }

            ProviderContract.METHOD_GET_CAPABILITIES -> {
                result.putBoolean(ProviderContract.KEY_HOT_RELOAD, ModuleStateHub.hotReloadSupported.value)
            }

            else -> {
                result.putBoolean(ProviderContract.KEY_OK, false)
                result.putString(ProviderContract.KEY_ERROR, "unknown_method:$method")
            }
        }
        return result
    }

    private fun broadcastConfigUpdated(schemaVersion: Int, correlationId: String) {
        val ctx = context ?: return
        // Content-free reload ping: hooked WhatsApp always re-reads trusted config from RemotePreferences.
        // Do not attach signature-level READ_MODULE_CONFIG here or Android drops the delivery to com.whatsapp.
        listOf(
            com.mbios.line.core.TargetVersion.TARGET_PACKAGE,
            ProviderContract.MODULE_PACKAGE,
            ctx.packageName,
        ).distinct().forEach { targetPkg ->
            val intent = Intent(ProviderContract.ACTION_CONFIG_UPDATED).apply {
                `package` = targetPkg
                putExtra(ProviderContract.EXTRA_SCHEMA_VERSION, schemaVersion)
                putExtra(ProviderContract.EXTRA_CORRELATION_ID, correlationId)
            }
            ctx.sendBroadcast(intent)
        }
        AppLog.d(
            tag = LogTag.CHANNEL,
            message = "broadcast ACTION_CONFIG_UPDATED dispatched schemaVersion=$schemaVersion",
            correlationId = correlationId,
        )
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.item/vnd.${ProviderContract.CANONICAL_AUTHORITY}"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}
