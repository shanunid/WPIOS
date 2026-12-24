package com.mbios.line.data.channel

import android.content.Context
import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.ProviderContract
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import com.mbios.line.data.root.RootBridge
import java.io.File

data class FallbackResult(
    val channelUsed: ActiveChannel,
    val ok: Boolean,
    val errorCode: String? = null,
)

/**
 * Fallback config publisher used when the ContentProvider call fails.
 * Writes filesDir/module_config.json and, if RootBridge is opted in, copies it into module shared_prefs.
 */
class FallbackFileChannel(
    private val context: Context,
    private val rootBridge: RootBridge,
) {
    fun publish(configJson: String, rootOptedIn: Boolean, correlationId: String): FallbackResult {
        val file = File(context.filesDir, ProviderContract.FALLBACK_FILE_NAME)
        val writeOk = runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(configJson, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(configJson, Charsets.UTF_8)
                tmp.delete()
            }
        }.onFailure { err ->
            AppLog.e(
                tag = LogTag.CHANNEL,
                message = "fallback file write failed",
                throwable = err,
                code = ErrorCodes.CHANNEL_FALLBACK_FILE_WRITE,
                correlationId = correlationId,
            )
        }.isSuccess

        if (!writeOk) {
            return FallbackResult(
                channelUsed = ActiveChannel.FALLBACK_FILE,
                ok = false,
                errorCode = ErrorCodes.CHANNEL_FALLBACK_FILE_WRITE,
            )
        }

        AppLog.w(
            tag = LogTag.CHANNEL,
            message = "config written to fallback file bytes=${file.length()}",
            correlationId = correlationId,
        )

        if (!rootOptedIn) {
            return FallbackResult(channelUsed = ActiveChannel.FALLBACK_FILE, ok = true)
        }

        val copyOk = rootBridge.copyFallbackConfig(
            sourcePath = file.absolutePath,
            optedIn = true,
            correlationId = correlationId,
        )
        return if (copyOk) {
            FallbackResult(channelUsed = ActiveChannel.FALLBACK_ROOT, ok = true)
        } else {
            FallbackResult(
                channelUsed = ActiveChannel.FALLBACK_FILE,
                ok = false,
                errorCode = ErrorCodes.CHANNEL_FALLBACK_ROOT_COPY,
            )
        }
    }
}
