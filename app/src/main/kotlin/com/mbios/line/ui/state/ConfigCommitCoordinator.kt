package com.mbios.line.ui.state

import com.mbios.line.automation.security.VaultState
import com.mbios.line.contract.ConfigAckPayload
import com.mbios.line.contract.ConfigSnapshotContract
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.FailurePolicy
import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.HookHealthEntry
import com.mbios.line.contract.HookStatus
import com.mbios.line.contract.TargetVersion
import com.mbios.line.contract.WpiosConfig
import com.mbios.line.data.ipc.PublishOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Pure JVM-testable non-optimistic state coordinator enforcing:
 * - No optimistic green toggles: committedConfig updates ONLY after a verified ACK whose
 *   appliedHash matches the canonical SHA-256 hash of the candidate config.
 * - Explicit CHANNEL_ACK_TIMEOUT rollback and error reporting.
 * - Fail-closed onboarding gate enforcement (debug stub restricted to caller flag from
 *   DebugOnboardingBypass in src/debug or src/androidTest).
 */
class ConfigCommitCoordinator(
    initialConfig: WpiosConfig,
    private val publisher: suspend (WpiosConfig) -> PublishOutcome,
    private val onVerifiedAck: (ConfigAckPayload, WpiosConfig) -> Unit = { _, _ -> },
    private val onFailure: (PublishOutcome.Failed) -> Unit = {},
) {
    private val _committedConfig = MutableStateFlow(initialConfig.canonicalized())
    val committedConfig: StateFlow<WpiosConfig> = _committedConfig.asStateFlow()

    private val _pendingFeatureKeys = MutableStateFlow<Set<String>>(emptySet())
    val pendingFeatureKeys: StateFlow<Set<String>> = _pendingFeatureKeys.asStateFlow()

    private val _masterPending = MutableStateFlow(false)
    val masterPending: StateFlow<Boolean> = _masterPending.asStateFlow()

    private val _lastAck = MutableStateFlow<ConfigAckPayload?>(null)
    val lastAck: StateFlow<ConfigAckPayload?> = _lastAck.asStateFlow()

    private val _lastFailure = MutableStateFlow<PublishOutcome.Failed?>(null)
    val lastFailure: StateFlow<PublishOutcome.Failed?> = _lastFailure.asStateFlow()

    suspend fun toggleMaster(enabled: Boolean): PublishOutcome {
        val current = _committedConfig.value
        val candidate = current.copy(masterEnabled = enabled).canonicalized()
        _masterPending.value = true
        return try {
            commitCandidate(candidate)
        } finally {
            _masterPending.value = false
        }
    }

    suspend fun toggleFeature(
        featureId: FeatureId,
        enabled: Boolean,
        forwardLimitAckAccepted: Boolean? = null,
    ): PublishOutcome {
        val current = _committedConfig.value
        val updatedStates = current.featureStates.toMutableMap()
        updatedStates[featureId.key] = enabled
        val candidate = current.copy(
            featureStates = updatedStates,
            forwardLimitAckAccepted = forwardLimitAckAccepted ?: current.forwardLimitAckAccepted,
        ).canonicalized()
        val issues = candidate.validate()
        if (issues.isNotEmpty()) {
            val fail = PublishOutcome.Failed(issues.first().code, issues.first().message)
            _lastFailure.value = fail
            onFailure(fail)
            return fail
        }
        _pendingFeatureKeys.update { it + featureId.key }
        return try {
            commitCandidate(candidate)
        } finally {
            _pendingFeatureKeys.update { it - featureId.key }
        }
    }

    suspend fun sendLiveAckProbe(): PublishOutcome {
        _masterPending.value = true
        return try {
            commitCandidate(_committedConfig.value)
        } finally {
            _masterPending.value = false
        }
    }

    suspend fun updateConfigField(transform: (WpiosConfig) -> WpiosConfig): PublishOutcome {
        val candidate = transform(_committedConfig.value).canonicalized()
        val issues = candidate.validate()
        if (issues.isNotEmpty()) {
            val fail = PublishOutcome.Failed(issues.first().code, issues.first().message)
            _lastFailure.value = fail
            onFailure(fail)
            return fail
        }
        _masterPending.value = true
        return try {
            commitCandidate(candidate)
        } finally {
            _masterPending.value = false
        }
    }

    private suspend fun commitCandidate(candidate: WpiosConfig): PublishOutcome {
        val expectedHash = ConfigSnapshotContract.computeConfigHash(candidate)
        val outcome = publisher(candidate)
        return when (outcome) {
            is PublishOutcome.VerifiedAck -> {
                if (!TargetVersion.constantTimeEquals(expectedHash, outcome.ack.appliedHash)) {
                    val mismatch = PublishOutcome.Failed(
                        ErrorCode.CHANNEL_ACK_HASH_MISMATCH,
                        "ACK appliedHash did not match candidate snapshot hash",
                    )
                    _lastFailure.value = mismatch
                    onFailure(mismatch)
                    mismatch
                } else {
                    _committedConfig.value = candidate
                    _lastAck.value = outcome.ack
                    _lastFailure.value = null
                    onVerifiedAck(outcome.ack, candidate)
                    outcome
                }
            }
            is PublishOutcome.Failed -> {
                // Keep committedConfig unchanged (revert UI switch cleanly — zero optimistic green).
                _lastFailure.value = outcome
                onFailure(outcome)
                outcome
            }
        }
    }

    companion object {
        fun indexHookHealth(entries: List<HookHealthEntry>): Map<String, HookHealthEntry> =
            entries.associateBy { it.featureId }

        fun hasPrivacyAlert(entries: List<HookHealthEntry>): Boolean = entries.any { entry ->
            val feature = FeatureId.fromKey(entry.featureId)
            feature != null &&
                (feature.failurePolicy == FailurePolicy.PRIVACY_FAIL_ALERT ||
                    feature.failurePolicy == FailurePolicy.FAIL_CLOSED_LOCK) &&
                (entry.status == HookStatus.DEGRADED ||
                    entry.status == HookStatus.FAILED ||
                    entry.status == HookStatus.SAFE_MODE_DISABLED)
        }

        fun canCompleteOnboarding(
            gates: OnboardingGateStatus,
            debugBypassAllowedByVariant: Boolean,
            userRequestedDebugBypass: Boolean,
        ): Boolean {
            if (gates.allProductionGatesPassed) return true
            return debugBypassAllowedByVariant && userRequestedDebugBypass
        }

        /**
         * Fail-closed guard preventing unauthenticated PIN overwrites or biometric re-binding
         * while an existing vault is locked or corrupted.
         */
        fun canModifyVaultCredentials(
            vaultState: VaultState,
            isLocked: Boolean,
            recoveryVerified: Boolean,
        ): Boolean = when (vaultState) {
            VaultState.NOT_CONFIGURED -> true
            VaultState.CONFIGURED -> !isLocked || recoveryVerified
            VaultState.CORRUPTED_LOCKED -> false
        }
    }
}
