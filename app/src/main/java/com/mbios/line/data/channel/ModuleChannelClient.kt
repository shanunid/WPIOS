package com.mbios.line.data.channel

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.RemoteException
import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.ProviderContract
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import com.mbios.line.data.schema.ConfigSchema

interface ProviderGateway {
    fun call(method: String, arg: String?, extras: Bundle?): Bundle?
}

class AndroidProviderGateway(private val context: Context) : ProviderGateway {
    private val authorityUri: Uri = Uri.parse(ProviderContract.CONTENT_URI_STRING)

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? =
        context.contentResolver.call(authorityUri, method, arg, extras)
}

data class ProviderCallOutcome(
    val ok: Boolean,
    val bundle: Bundle? = null,
    val errorCode: String? = null,
    val transitionReason: String? = null,
)

/**
 * Single-attempt ContentProvider client with explicit failure mapping into stable ErrorCodes.
 * Never loops retries on the provider channel.
 */
class ModuleChannelClient(
    private val gateway: ProviderGateway,
    private val fallbackChannel: FallbackFileChannel? = null,
) {
    private var activeChannel: ActiveChannel = ActiveChannel.PROVIDER
    private var lastReason: String = "initialized"

    fun currentChannel(): ActiveChannel = activeChannel
    fun lastTransitionReason(): String = lastReason

    fun sendConfig(
        configJson: String,
        correlationId: String,
        rootOptedIn: Boolean,
    ): ProviderCallOutcome {
        val extras = Bundle().apply {
            putString(ProviderContract.EXTRA_CORRELATION_ID, correlationId)
            putString(ProviderContract.KEY_JSON, configJson)
        }
        val outcome = invokeSingleAttempt(ProviderContract.METHOD_SET_CONFIG, configJson, extras, correlationId)
        if (outcome.ok) {
            if (activeChannel != ActiveChannel.PROVIDER) {
                transitionTo(ActiveChannel.PROVIDER, "provider_recovered", correlationId)
            }
            return outcome
        }

        val reason = outcome.errorCode ?: ErrorCodes.CHANNEL_PROVIDER_NULL
        transitionTo(ActiveChannel.FALLBACK_FILE, reason, correlationId)
        val fallback = fallbackChannel?.publish(configJson, rootOptedIn, correlationId)
        if (fallback != null && fallback.channelUsed == ActiveChannel.FALLBACK_ROOT && fallback.ok) {
            transitionTo(ActiveChannel.FALLBACK_ROOT, "root_copy_succeeded", correlationId)
        }
        return ProviderCallOutcome(
            ok = fallback?.ok == true,
            errorCode = fallback?.errorCode ?: outcome.errorCode,
            transitionReason = reason,
        )
    }

    fun checkSchemaCompatibility(correlationId: String): ProviderCallOutcome {
        val outcome = invokeSingleAttempt(ProviderContract.METHOD_GET_SCHEMA_VERSION, null, null, correlationId)
        if (!outcome.ok) return outcome
        val remoteVersion = outcome.bundle?.getInt(ProviderContract.KEY_VERSION, -1) ?: -1
        if (remoteVersion != ConfigSchema.CURRENT_SCHEMA_VERSION) {
            AppLog.e(
                tag = LogTag.CHANNEL,
                message = "schema version mismatch controller=${ConfigSchema.CURRENT_SCHEMA_VERSION} module=$remoteVersion",
                code = ErrorCodes.CHANNEL_SCHEMA_MISMATCH,
                correlationId = correlationId,
            )
            return ProviderCallOutcome(ok = false, errorCode = ErrorCodes.CHANNEL_SCHEMA_MISMATCH)
        }
        return outcome
    }

    fun queryHotReloadCapability(correlationId: String): Boolean {
        val outcome = invokeSingleAttempt(ProviderContract.METHOD_GET_CAPABILITIES, null, null, correlationId)
        if (!outcome.ok) return false
        val hotReload = outcome.bundle?.getBoolean(ProviderContract.KEY_HOT_RELOAD, false) ?: false
        ModuleStateHub.setHotReloadSupported(hotReload)
        return hotReload
    }

    fun invokeSingleAttempt(
        method: String,
        arg: String?,
        extras: Bundle?,
        correlationId: String,
    ): ProviderCallOutcome {
        val startMs = System.currentTimeMillis()
        return try {
            val result = gateway.call(method, arg, extras)
            val durationMs = System.currentTimeMillis() - startMs
            if (result == null) {
                AppLog.w(
                    tag = LogTag.CHANNEL,
                    message = "provider.call returned null method=$method durationMs=$durationMs",
                    code = ErrorCodes.CHANNEL_PROVIDER_NULL,
                    correlationId = correlationId,
                )
                ProviderCallOutcome(ok = false, errorCode = ErrorCodes.CHANNEL_PROVIDER_NULL)
            } else {
                val explicitOk = if (result.containsKey(ProviderContract.KEY_OK)) {
                    result.getBoolean(ProviderContract.KEY_OK, true)
                } else {
                    true
                }
                if (explicitOk) {
                    AppLog.i(
                        tag = LogTag.CHANNEL,
                        message = "provider.call ok method=$method durationMs=$durationMs",
                        correlationId = correlationId,
                    )
                    ProviderCallOutcome(ok = true, bundle = result)
                } else {
                    val err = result.getString(ProviderContract.KEY_ERROR).orEmpty()
                    AppLog.w(
                        tag = LogTag.CHANNEL,
                        message = "provider.call rejected method=$method durationMs=$durationMs reason=$err",
                        code = ErrorCodes.CHANNEL_PROVIDER_NULL,
                        correlationId = correlationId,
                    )
                    ProviderCallOutcome(ok = false, bundle = result, errorCode = ErrorCodes.CHANNEL_PROVIDER_NULL)
                }
            }
        } catch (err: SecurityException) {
            val durationMs = System.currentTimeMillis() - startMs
            AppLog.e(
                tag = LogTag.CHANNEL,
                message = "provider.call security failure method=$method durationMs=$durationMs",
                throwable = err,
                code = ErrorCodes.CHANNEL_PROVIDER_SECURITY,
                correlationId = correlationId,
            )
            ProviderCallOutcome(ok = false, errorCode = ErrorCodes.CHANNEL_PROVIDER_SECURITY)
        } catch (err: RemoteException) {
            val durationMs = System.currentTimeMillis() - startMs
            AppLog.e(
                tag = LogTag.CHANNEL,
                message = "provider.call remote failure method=$method durationMs=$durationMs",
                throwable = err,
                code = ErrorCodes.CHANNEL_PROVIDER_REMOTE,
                correlationId = correlationId,
            )
            ProviderCallOutcome(ok = false, errorCode = ErrorCodes.CHANNEL_PROVIDER_REMOTE)
        }
    }

    private fun transitionTo(next: ActiveChannel, reason: String, correlationId: String) {
        val prev = activeChannel
        activeChannel = next
        lastReason = reason
        AppLog.w(
            tag = LogTag.CHANNEL,
            message = "channel transition from=${prev.label} to=${next.label} reason=$reason",
            correlationId = correlationId,
        )
    }
}
