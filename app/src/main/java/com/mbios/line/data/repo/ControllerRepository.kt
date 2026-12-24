package com.mbios.line.data.repo

import android.content.Context
import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.ProviderContract
import com.mbios.line.data.channel.ActiveChannel
import com.mbios.line.data.channel.AndroidProviderGateway
import com.mbios.line.data.channel.ApplyState
import com.mbios.line.data.channel.FallbackFileChannel
import com.mbios.line.data.channel.ModuleChannelClient
import com.mbios.line.data.channel.ModuleStateHub
import com.mbios.line.data.channel.PendingApplyMarker
import com.mbios.line.data.channel.SignatureStatus
import com.mbios.line.data.channel.SignatureVerifier
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import com.mbios.line.data.root.ModuleEnablement
import com.mbios.line.data.root.RootBridge
import com.mbios.line.data.schema.ConfigDiff
import com.mbios.line.data.schema.ConfigSchema
import com.mbios.line.data.storage.AppPrefsStore
import com.mbios.line.data.storage.ConfigStore
import com.mbios.line.data.version.TargetVersionChecker
import com.mbios.line.data.version.TargetVersionReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.UUID

class ControllerRepository(
    private val context: Context,
    val configStore: ConfigStore,
    val prefsStore: AppPrefsStore,
    val rootBridge: RootBridge,
    val versionChecker: TargetVersionChecker,
) {
    private val fallbackChannel = FallbackFileChannel(context, rootBridge)
    private val channelClient = ModuleChannelClient(AndroidProviderGateway(context), fallbackChannel)
    private val pendingMarkerFile = File(context.filesDir, ProviderContract.PENDING_APPLY_FILE_NAME)

    private val _applyState = MutableStateFlow<ApplyState>(ApplyState.Idle)
    val applyState: StateFlow<ApplyState> = _applyState.asStateFlow()

    private val _activeChannel = MutableStateFlow(ActiveChannel.PROVIDER)
    val activeChannel: StateFlow<ActiveChannel> = _activeChannel.asStateFlow()

    private val _channelReason = MutableStateFlow("initialized")
    val channelReason: StateFlow<String> = _channelReason.asStateFlow()

    private val _signatureStatus = MutableStateFlow(SignatureStatus.MODULE_NOT_INSTALLED)
    val signatureStatus: StateFlow<SignatureStatus> = _signatureStatus.asStateFlow()

    private val _moduleEnablement = MutableStateFlow(ModuleEnablement.UNKNOWN)
    val moduleEnablement: StateFlow<ModuleEnablement> = _moduleEnablement.asStateFlow()

    suspend fun refreshDiagnostics(optedIn: Boolean): TargetVersionReport = withContext(Dispatchers.IO) {
        val versionReport = versionChecker.inspect(logAttempt = true)
        _signatureStatus.value = SignatureVerifier.verifyModuleSignature(context)
        if (optedIn) {
            val enablement = rootBridge.isModuleEnabled(optedIn = true)
            _moduleEnablement.value = enablement
            if (enablement == ModuleEnablement.DISABLED) {
                prefsStore.setModuleDisabledInLsposed(true)
            } else if (enablement == ModuleEnablement.ENABLED) {
                prefsStore.setModuleDisabledInLsposed(false)
            }
        }
        versionReport
    }

    suspend fun resumePendingApplyIfNeeded() = withContext(Dispatchers.IO) {
        if (!pendingMarkerFile.exists()) return@withContext
        val marker = runCatching {
            ConfigSchema.jsonCodec.decodeFromString<PendingApplyMarker>(
                pendingMarkerFile.readText(Charsets.UTF_8)
            )
        }.getOrNull() ?: run {
            pendingMarkerFile.delete()
            return@withContext
        }

        if (marker.resumedOnce) {
            pendingMarkerFile.delete()
            AppLog.e(
                tag = LogTag.APPLY,
                message = "pending apply timed out across restart",
                code = ErrorCodes.CHANNEL_ACK_TIMEOUT,
                correlationId = marker.correlationId,
            )
            _applyState.value = ApplyState.Failed(
                errorCode = ErrorCodes.CHANNEL_ACK_TIMEOUT,
                correlationId = marker.correlationId,
            )
            return@withContext
        }

        writePendingMarker(marker.copy(resumedOnce = true))
        _applyState.value = ApplyState.Waiting(marker.correlationId, 0)
        waitForAck(marker.correlationId, marker.startedAtMillis, isResume = true)
    }

    suspend fun applyConfig(draft: ConfigSchema): ApplyState = withContext(Dispatchers.IO) {
        val versionReport = versionChecker.inspect(logAttempt = true)
        if (!versionReport.canActivate) {
            val err = versionReport.errorCode ?: ErrorCodes.VERSION_TARGET_MISMATCH
            return@withContext ApplyState.Failed(err).also { _applyState.value = it }
        }

        val previous = configStore.readApplied()
        val changes = ConfigDiff.compute(previous, draft)
        val correlationId = UUID.randomUUID().toString()
        val startMs = System.currentTimeMillis()
        val prefs = prefsStore.snapshot()

        _applyState.value = ApplyState.Waiting(correlationId, changes.size)
        AppLog.i(
            tag = LogTag.APPLY,
            message = "apply started changed=${changes.size}",
            correlationId = correlationId,
        )
        changes.forEach { change ->
            AppLog.d(tag = LogTag.CONFIG, message = change.toLogLine(), correlationId = correlationId)
        }

        val sigStatus = SignatureVerifier.verifyModuleSignature(context)
        _signatureStatus.value = sigStatus

        configStore.writeApplied(draft)
        val encoded = ConfigSchema.encode(draft.normalized())
        // Also mirror to New XSharedPreferences when LSPosed/Vector enables xposedsharedprefs.
        com.mbios.line.xposed.XposedConfigMirror.write(context, encoded)
        writePendingMarker(PendingApplyMarker(correlationId, startMs, resumedOnce = false))

        val sendOutcome = channelClient.sendConfig(encoded, correlationId, prefs.rootOptedIn)
        _activeChannel.value = channelClient.currentChannel()
        _channelReason.value = channelClient.lastTransitionReason()
        prefsStore.setChannelStatus(
            channelName = channelClient.currentChannel().label,
            reason = channelClient.lastTransitionReason(),
        )

        if (!sendOutcome.ok) {
            pendingMarkerFile.delete()
            val code = sendOutcome.errorCode ?: ErrorCodes.CHANNEL_PROVIDER_NULL
            return@withContext ApplyState.Failed(code, correlationId).also { _applyState.value = it }
        }

        val hotReload = channelClient.queryHotReloadCapability(correlationId)
        val ackState = waitForAck(correlationId, startMs, isResume = false)
        if (ackState is ApplyState.Applied && !hotReload) {
            return@withContext ApplyState.RestartRequired(correlationId, "hotReload=false")
                .also { _applyState.value = it }
        }
        ackState
    }

    private suspend fun waitForAck(
        correlationId: String,
        startMs: Long,
        isResume: Boolean,
    ): ApplyState {
        val waiter = ModuleStateHub.registerWaiter(correlationId)
        val ack = try {
            withTimeoutOrNull(ProviderContract.ACK_TIMEOUT_MS) { waiter.await() }
        } finally {
            ModuleStateHub.removeWaiter(correlationId)
        }

        val durationMs = System.currentTimeMillis() - startMs
        if (ack == null) {
            return if (isResume) {
                pendingMarkerFile.delete()
                AppLog.e(
                    tag = LogTag.APPLY,
                    message = "apply ack timeout after resume durationMs=$durationMs",
                    code = ErrorCodes.CHANNEL_ACK_TIMEOUT,
                    correlationId = correlationId,
                )
                ApplyState.Failed(ErrorCodes.CHANNEL_ACK_TIMEOUT, correlationId)
                    .also { _applyState.value = it }
            } else {
                AppLog.e(
                    tag = LogTag.APPLY,
                    message = "apply ack timeout durationMs=$durationMs",
                    code = ErrorCodes.CHANNEL_ACK_TIMEOUT,
                    correlationId = correlationId,
                )
                ApplyState.Pending(correlationId)
                    .also { _applyState.value = it }
            }
        }

        pendingMarkerFile.delete()
        val finalState = when (ack.state) {
            ProviderContract.STATE_APPLIED -> {
                AppLog.i(
                    tag = LogTag.APPLY,
                    message = "apply ok state=applied durationMs=$durationMs",
                    correlationId = correlationId,
                )
                ApplyState.Applied(correlationId, durationMs)
            }
            ProviderContract.STATE_RESTART_REQUIRED -> {
                AppLog.i(
                    tag = LogTag.APPLY,
                    message = "apply ok state=restart_required durationMs=$durationMs",
                    correlationId = correlationId,
                )
                ApplyState.RestartRequired(correlationId, ack.reason)
            }
            ProviderContract.STATE_UNSUPPORTED -> {
                ApplyState.Failed(ErrorCodes.CHANNEL_ACK_UNSUPPORTED, correlationId, ack.reason)
            }
            else -> {
                ApplyState.Failed(ErrorCodes.CHANNEL_PROVIDER_REMOTE, correlationId, ack.reason)
            }
        }
        _applyState.value = finalState
        return finalState
    }

    private fun writePendingMarker(marker: PendingApplyMarker) {
        runCatching {
            pendingMarkerFile.parentFile?.mkdirs()
            pendingMarkerFile.writeText(ConfigSchema.jsonCodec.encodeToString(marker), Charsets.UTF_8)
        }
    }
}
