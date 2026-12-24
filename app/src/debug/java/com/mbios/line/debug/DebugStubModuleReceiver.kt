package com.mbios.line.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.mbios.line.core.ProviderContract
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import com.mbios.line.data.schema.ConfigSchema

/**
 * Debug-only stub simulating the companion LSPosed module's side of the provider + broadcast channel.
 * Excluded from release builds.
 */
class DebugStubModuleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ProviderContract.ACTION_CONFIG_UPDATED) return
        val correlationId = intent.getStringExtra(ProviderContract.EXTRA_CORRELATION_ID).orEmpty()
        val incomingSchema = intent.getIntExtra(ProviderContract.EXTRA_SCHEMA_VERSION, -1)

        val uri = Uri.parse(ProviderContract.CONTENT_URI_STRING)
        val readOk = runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use false
                val jsonIdx = cursor.getColumnIndex(ProviderContract.COLUMN_JSON)
                val verIdx = cursor.getColumnIndex(ProviderContract.COLUMN_SCHEMA_VERSION)
                if (jsonIdx < 0 || verIdx < 0) return@use false
                val payload = cursor.getString(jsonIdx)
                val version = cursor.getInt(verIdx)
                ConfigSchema.decode(payload)
                version == ConfigSchema.CURRENT_SCHEMA_VERSION
            } ?: false
        }.getOrDefault(false)

        val state = when {
            incomingSchema != ConfigSchema.CURRENT_SCHEMA_VERSION -> ProviderContract.STATE_UNSUPPORTED
            !readOk -> ProviderContract.STATE_ERROR
            else -> ProviderContract.STATE_APPLIED
        }
        val reason = when (state) {
            ProviderContract.STATE_UNSUPPORTED -> "schema_mismatch:$incomingSchema"
            ProviderContract.STATE_ERROR -> "debug_stub_query_failed"
            else -> null
        }

        AppLog.d(
            tag = LogTag.CHANNEL,
            message = "debug stub replying state=$state",
            correlationId = correlationId.ifBlank { null },
        )

        val reply = Intent(ProviderContract.ACTION_MODULE_STATE).apply {
            `package` = context.packageName
            putExtra(ProviderContract.EXTRA_STATE, state)
            putExtra(ProviderContract.EXTRA_REASON, reason)
            putExtra(ProviderContract.EXTRA_CORRELATION_ID, correlationId)
        }
        context.sendBroadcast(reply, ProviderContract.PERMISSION_WRITE_CONFIG)
    }
}
