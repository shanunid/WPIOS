package com.mbios.line.data.channel

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.ProviderContract
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import com.mbios.line.xposed.HookHealthParser
import com.mbios.line.xposed.HookHealthSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * In-process bridge matching incoming ACTION_MODULE_STATE broadcasts to pending correlation IDs.
 * Enforces active-waiter correlation matching so unsolicited external broadcasts cannot spoof ACKs.
 */
object ModuleStateHub {
    private val waiters = ConcurrentHashMap<String, CompletableDeferred<ModuleAck>>()

    private val _lastState = MutableStateFlow("unknown")
    val lastState: StateFlow<String> = _lastState.asStateFlow()

    private val _lastReason = MutableStateFlow<String?>(null)
    val lastReason: StateFlow<String?> = _lastReason.asStateFlow()

    private val _hookHealth = MutableStateFlow(HookHealthSnapshot())
    val hookHealth: StateFlow<HookHealthSnapshot> = _hookHealth.asStateFlow()

    private val _hotReloadSupported = MutableStateFlow(true)
    val hotReloadSupported: StateFlow<Boolean> = _hotReloadSupported.asStateFlow()

    private val recentAckKeys = ArrayDeque<String>(64)

    fun registerWaiter(correlationId: String): CompletableDeferred<ModuleAck> =
        CompletableDeferred<ModuleAck>().also { waiters[correlationId] = it }

    fun hasPendingWaiter(correlationId: String): Boolean =
        correlationId.isNotBlank() && waiters.containsKey(correlationId)

    fun removeWaiter(correlationId: String) {
        waiters.remove(correlationId)
    }

    fun setHotReloadSupported(supported: Boolean) {
        _hotReloadSupported.value = supported
    }

    @Synchronized
    fun markAndCheckDuplicateAck(correlationId: String, state: String): Boolean {
        if (correlationId.isBlank()) return false
        val key = "$correlationId:$state"
        if (key in recentAckKeys) return true
        if (recentAckKeys.size >= 64) recentAckKeys.removeFirst()
        recentAckKeys.addLast(key)
        return false
    }

    fun onModuleAck(ack: ModuleAck) {
        _lastState.value = ack.state
        _lastReason.value = ack.reason
        if (!ack.reason.isNullOrBlank()) {
            _hookHealth.value = HookHealthParser.parse(ack.reason)
        }
        waiters.remove(ack.correlationId)?.complete(ack)
    }
}

class ModuleStateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ProviderContract.ACTION_MODULE_STATE) return
        val state = intent.getStringExtra(ProviderContract.EXTRA_STATE)?.trim().orEmpty()
        val reason = intent.getStringExtra(ProviderContract.EXTRA_REASON)
        val correlationId = intent.getStringExtra(ProviderContract.EXTRA_CORRELATION_ID).orEmpty()

        if (state !in ProviderContract.VALID_STATES) {
            AppLog.w(
                tag = LogTag.CHANNEL,
                message = "ignored invalid module state=$state",
                code = ErrorCodes.CHANNEL_ACK_UNSUPPORTED,
                correlationId = correlationId.ifBlank { null },
            )
            return
        }

        // Only accept unprivileged dynamic replies that match an active in-flight correlationId.
        if (correlationId.isNotBlank() && !ModuleStateHub.hasPendingWaiter(correlationId)) {
            return
        }

        if (ModuleStateHub.markAndCheckDuplicateAck(correlationId, state)) {
            return
        }

        if (state == ProviderContract.STATE_UNSUPPORTED) {
            AppLog.e(
                tag = LogTag.APPLY,
                message = "module reported unsupported state=$state",
                code = ErrorCodes.CHANNEL_ACK_UNSUPPORTED,
                correlationId = correlationId.ifBlank { null },
                moduleReason = reason,
            )
        } else if (state == ProviderContract.STATE_ERROR) {
            AppLog.e(
                tag = LogTag.APPLY,
                message = "module reported error state=$state",
                code = ErrorCodes.CHANNEL_PROVIDER_REMOTE,
                correlationId = correlationId.ifBlank { null },
                moduleReason = reason,
            )
        } else {
            AppLog.i(
                tag = LogTag.APPLY,
                message = "module ack received state=$state",
                correlationId = correlationId.ifBlank { null },
            )
        }

        ModuleStateHub.onModuleAck(ModuleAck(state = state, reason = reason, correlationId = correlationId))
    }
}
