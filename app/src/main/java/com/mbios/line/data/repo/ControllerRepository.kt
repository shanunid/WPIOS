package com.mbios.line.data.repo

import android.content.Context
import android.content.Intent
import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.ProviderContract
import com.mbios.line.core.TargetVersion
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
import com.mbios.line.xposed.LibxposedServiceBridge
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

    private val _signatureStatus = MutableStateFlow(SignatureStatus.UNIFIED_MODULE)
    val signatureStatus: StateFlow<SignatureStatus> = _signatureStatus.asStateFlow()

    private val _moduleEnablement = MutableStateFlow(ModuleEnablement.UNKNOWN)
    val moduleEnablement: StateFlow<ModuleEnablement> = _moduleEnablement.asStateFlow()

    suspend fun refreshDiagnostics(optedIn: Boolean): TargetVersionReport = withContext(Dispatchers.IO) {
        val versionReport = versionChecker.inspect(logAttempt = true)
        _signatureStatus.value = SignatureVerifier.verifyModuleSignature(context)
        val xposedStatus = LibxposedServiceBridge.refreshStatus()
        if (xposedStatus.bound && xposedStatus.supportsRemotePrefs) {
            _activeChannel.value = ActiveChannel.LIBXPOSED_REMOTE_PREFS
            _channelReason.value = "remote_prefs_ready"
        }
        val enablement = when {
            xposedStatus.bound && xposedStatus.isTargetInScope -> ModuleEnablement.ENABLED
            xposedStatus.bound && !xposedStatus.isTargetInScope -> ModuleEnablement.DISABLED
            optedIn -> rootBridge.isModuleEnabled(optedIn = true, modulePackage = context.packageName)
            else -> ModuleEnablement.UNKNOWN
        }
        _moduleEnablement.value = enablement
        if (enablement == ModuleEnablement.DISABLED) {
            prefsStore.setModuleDisabledInLsposed(true)
        } else if (enablement == ModuleEnablement.ENABLED) {
            prefsStore.setModuleDisabledInLsposed(false)
        }
        versionReport
    }

    suspend fun resumePendingApplyIfNeeded() = withContext(Dispatchers.IO) {
        if (!pendingMarkerFile.exists()) return@withContext
        val marker = runCatching {
            ConfigSchema.jsonCodec.decodeFromString<PendingApplyMarker>(
                pendingMarkerFile.readText(Charsets.UTF_8),
            )
        }.getOrNull() ?: run {
            pendingMarkerFile.delete()
            return@withContext
        }

        if (marker.resumedOnce) {
            pendingMarkerFile.delete()
            _applyState.value = ApplyState.Idle
            return@withContext
        }

        val liveStatus = LibxposedServiceBridge.snapshot()
        if (liveStatus.bound && liveStatus.supportsRemotePrefs) {
            pendingMarkerFile.delete()
            _applyState.value = ApplyState.AppliedRemoteSaved(
                correlationId = marker.correlationId,
                durationMs = 0L,
                channelLabel = ActiveChannel.LIBXPOSED_REMOTE_PREFS.label,
                detail = "remote_prefs_persisted",
            )
            return@withContext
        }

        writePendingMarker(marker.copy(resumedOnce = true))
        _applyState.value = ApplyState.Waiting(marker.correlationId, 0)
        waitForAck(marker.correlationId, marker.startedAtMillis, isResume = true, remoteSynced = false)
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
        val revision = System.currentTimeMillis()
        val startMs = System.currentTimeMillis()
        val prefs = prefsStore.snapshot()

        _applyState.value = ApplyState.Waiting(correlationId, changes.size)
        AppLog.i(
            tag = LogTag.APPLY,
            message = "apply started changed=${changes.size} rev=$revision",
            correlationId = correlationId,
        )
        changes.forEach { change ->
            AppLog.d(tag = LogTag.CONFIG, message = change.toLogLine(), correlationId = correlationId)
        }

        _signatureStatus.value = SignatureVerifier.verifyModuleSignature(context)

        val normalized = draft.normalized()
        configStore.writeApplied(normalized)
        val encoded = ConfigSchema.encode(normalized)

        // Apply root-backed .nomedia hide-from-gallery rule cleanly when opted in.
        if (prefs.rootOptedIn && previous.normalized().privacy?.hideMediaFromGallery != normalized.privacy?.hideMediaFromGallery ||
            prefs.rootOptedIn && normalized.privacy?.hideMediaFromGallery == true
        ) {
            val filter = normalized.privacy?.hideMediaFilter ?: com.mbios.line.data.schema.HideMediaFilter()
            rootBridge.applyGalleryHideNomedia(
                optedIn = true,
                hide = normalized.privacy?.hideMediaFromGallery == true,
                filter = filter,
            )
        }

        // Primary channel: libxposed API 101/102 RemotePreferences (zero permission drops, live listener).
        val xposedStatus = LibxposedServiceBridge.refreshStatus()
        val remoteWriteResult = if (xposedStatus.bound && xposedStatus.supportsRemotePrefs) {
            LibxposedServiceBridge.writeRemoteConfig(
                configJson = encoded,
                schemaVersion = normalized.schemaVersion,
                revision = revision,
                correlationId = correlationId,
            )
        } else {
            Result.failure(IllegalStateException("libxposed_unbound"))
        }

        if (remoteWriteResult.getOrDefault(false)) {
            _activeChannel.value = ActiveChannel.LIBXPOSED_REMOTE_PREFS
            _channelReason.value = if (xposedStatus.isTargetInScope) "remote_prefs_synced" else "scope_missing"
            prefsStore.setChannelStatus(
                channelName = ActiveChannel.LIBXPOSED_REMOTE_PREFS.label,
                reason = _channelReason.value,
            )

            // If target is not running or not yet scoped, succeed cleanly without a fake timeout.
            if (!xposedStatus.isTargetInScope) {
                val durationMs = System.currentTimeMillis() - startMs
                AppLog.w(LogTag.APPLY, "remote_prefs saved; target scope missing durationMs=$durationMs", correlationId = correlationId)
                return@withContext ApplyState.AppliedRemoteSaved(
                    correlationId = correlationId,
                    durationMs = durationMs,
                    channelLabel = ActiveChannel.LIBXPOSED_REMOTE_PREFS.label,
                    detail = "enable_scope_in_vector_lsposed",
                ).also { _applyState.value = it }
            }

            if (xposedStatus.supportsHotReload && !xposedStatus.isTargetRunning) {
                val durationMs = System.currentTimeMillis() - startMs
                AppLog.i(LogTag.APPLY, "apply ok state=remote_saved_not_running durationMs=$durationMs", correlationId = correlationId)
                return@withContext ApplyState.AppliedRemoteSaved(
                    correlationId = correlationId,
                    durationMs = durationMs,
                    channelLabel = ActiveChannel.LIBXPOSED_REMOTE_PREFS.label,
                    detail = "target_not_running_ready_on_launch",
                ).also { _applyState.value = it }
            }

            // Target is running (or API 101 cannot inspect running targets): send content-free ping for live hook telemetry.
            writePendingMarker(PendingApplyMarker(correlationId, startMs, resumedOnce = false))
            val waiter = ModuleStateHub.registerWaiter(correlationId)
            sendReloadPing(normalized.schemaVersion, revision, correlationId)
            val ack = try {
                withTimeoutOrNull(ProviderContract.LIVE_PING_TIMEOUT_MS) { waiter.await() }
            } finally {
                ModuleStateHub.removeWaiter(correlationId)
            }
            pendingMarkerFile.delete()
            val durationMs = System.currentTimeMillis() - startMs
            return@withContext if (ack != null) {
                if (ack.state == ProviderContract.STATE_UNSUPPORTED) {
                    ApplyState.Failed(ErrorCodes.CHANNEL_ACK_UNSUPPORTED, correlationId, ack.reason)
                } else {
                    AppLog.i(LogTag.APPLY, "apply ok state=applied live_ack durationMs=$durationMs", correlationId = correlationId)
                    ApplyState.Applied(correlationId, durationMs, hookSummary = ack.reason)
                }
            } else {
                // Config IS persisted in framework RemotePreferences; target may be cached/dozed in Android 17.
                AppLog.i(LogTag.APPLY, "apply ok state=remote_saved_no_live_ack durationMs=$durationMs", correlationId = correlationId)
                ApplyState.AppliedRemoteSaved(
                    correlationId = correlationId,
                    durationMs = durationMs,
                    channelLabel = ActiveChannel.LIBXPOSED_REMOTE_PREFS.label,
                    detail = "remote_prefs_synced",
                )
            }.also { _applyState.value = it }
        }

        // Secondary fallback channel: ContentProvider + FallbackFileChannel.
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
        val ackState = waitForAck(correlationId, startMs, isResume = false, remoteSynced = false)
        if (ackState is ApplyState.Applied && !hotReload) {
            return@withContext ApplyState.RestartRequired(correlationId, "hotReload=false")
                .also { _applyState.value = it }
        }
        ackState
    }

    private fun sendReloadPing(schemaVersion: Int, revision: Long, correlationId: String) {
        val intent = Intent(ProviderContract.ACTION_CONFIG_UPDATED).apply {
            `package` = TargetVersion.TARGET_PACKAGE
            putExtra(ProviderContract.EXTRA_SCHEMA_VERSION, schemaVersion)
            putExtra(ProviderContract.EXTRA_CONFIG_REVISION, revision)
            putExtra(ProviderContract.EXTRA_CORRELATION_ID, correlationId)
        }
        runCatching { context.sendBroadcast(intent) }
    }

    private suspend fun waitForAck(
        correlationId: String,
        startMs: Long,
        isResume: Boolean,
        remoteSynced: Boolean,
    ): ApplyState {
        val waiter = ModuleStateHub.registerWaiter(correlationId)
        val ack = try {
            withTimeoutOrNull(ProviderContract.ACK_TIMEOUT_MS) { waiter.await() }
        } finally {
            ModuleStateHub.removeWaiter(correlationId)
        }

        val durationMs = System.currentTimeMillis() - startMs
        if (ack == null) {
            pendingMarkerFile.delete()
            if (remoteSynced) {
                return ApplyState.AppliedRemoteSaved(
                    correlationId = correlationId,
                    durationMs = durationMs,
                    channelLabel = ActiveChannel.LIBXPOSED_REMOTE_PREFS.label,
                    detail = "remote_prefs_synced",
                ).also { _applyState.value = it }
            }
            return if (isResume) {
                AppLog.e(
                    tag = LogTag.APPLY,
                    message = "apply ack timeout after resume durationMs=$durationMs",
                    code = ErrorCodes.CHANNEL_ACK_TIMEOUT,
                    correlationId = correlationId,
                )
                ApplyState.Failed(ErrorCodes.CHANNEL_ACK_TIMEOUT, correlationId)
                    .also { _applyState.value = it }
            } else {
                AppLog.w(
                    tag = LogTag.APPLY,
                    message = "apply saved locally; awaiting Vector/LSPosed hook ACK durationMs=$durationMs",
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
                ApplyState.Applied(correlationId, durationMs, hookSummary = ack.reason)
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
