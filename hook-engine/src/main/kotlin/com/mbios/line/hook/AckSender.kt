package com.mbios.line.hook

import android.content.Context
import android.net.Uri
import android.os.Bundle
import com.mbios.line.contract.ConfigAckPayload
import com.mbios.line.contract.ConfigSnapshotContract
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.Redaction
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Sends UID-verified ConfigAckPayload back to :app's ConfigAckProvider.
 *
 * RemotePreferences is read-only inside com.whatsapp; ACK delivery uses an explicit
 * ContentProvider.call back-channel off the main thread. On Android 11+, package visibility
 * between com.whatsapp and com.mbios.line MUST be verified on physical device (Gate B).
 */
class AckSender(
    private val modulePackageName: String,
    private val logger: HookLogger,
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "wpios-ack-sender").apply { isDaemon = true }
    },
) {
    fun sendAsync(context: Context, ack: ConfigAckPayload) {
        if (executor.isShutdown) return
        val appContext = context.applicationContext ?: context
        val authority = "$modulePackageName.ack"
        val uri = Uri.parse("content://$authority")
        val payloadJson = ConfigSnapshotContract.encodeAck(ack)

        runCatching {
            executor.execute {
                runCatching {
                    val extras = Bundle().apply {
                        putString(ConfigSnapshotContract.EXTRA_ACK_JSON, payloadJson)
                    }
                    val reply = appContext.contentResolver.call(
                        uri,
                        ConfigSnapshotContract.METHOD_REPORT_ACK,
                        null,
                        extras,
                    )
                    if (reply == null) {
                        logger.log(
                            HookLogger.LEVEL_WARN,
                            TAG,
                            "${ErrorCode.IPC_SERVICE_UNAVAILABLE}: ACK provider returned null for $authority",
                        )
                    } else {
                        val accepted = reply.getBoolean("accepted", false)
                        val errCode = reply.getString("error_code")
                        logger.log(
                            if (accepted) HookLogger.LEVEL_INFO else HookLogger.LEVEL_WARN,
                            TAG,
                            "ACK rev=${ack.revision} proc=${ack.processName} accepted=$accepted err=${errCode ?: "none"}",
                        )
                    }
                }.onFailure { err ->
                    logger.log(
                        HookLogger.LEVEL_WARN,
                        TAG,
                        "${ErrorCode.IPC_SERVICE_UNAVAILABLE}: ${Redaction.redact(err.message)}",
                    )
                }
            }
        }
    }

    fun shutdown() {
        executor.shutdown()
    }

    companion object {
        private const val TAG = "WpiosAckSender"
    }
}
