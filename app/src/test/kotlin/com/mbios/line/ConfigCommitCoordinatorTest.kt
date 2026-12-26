package com.mbios.line.ui.state

import com.mbios.line.automation.security.VaultState
import com.mbios.line.contract.ConfigAckPayload
import com.mbios.line.contract.ConfigSnapshotContract
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.HookHealthEntry
import com.mbios.line.contract.HookStatus
import com.mbios.line.contract.TargetVersion
import com.mbios.line.contract.WpiosConfig
import com.mbios.line.data.ipc.PublishOutcome
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigCommitCoordinatorTest {
    @Test
    fun masterToggleCommitsOnlyAfterVerifiedMatchingAck() = runTest {
        val coordinator = ConfigCommitCoordinator(
            initialConfig = WpiosConfig.default(),
            publisher = { candidate ->
                PublishOutcome.VerifiedAck(validAckFor(candidate, revision = 1L))
            },
        )
        val result = coordinator.toggleMaster(true)
        assertTrue(result is PublishOutcome.VerifiedAck)
        assertTrue(coordinator.committedConfig.value.masterEnabled)
        assertNotNull(coordinator.lastAck.value)
        assertNull(coordinator.lastFailure.value)
        assertFalse(coordinator.masterPending.value)
    }

    @Test
    fun channelAckTimeoutRevertsOptimisticToggleAndRecordsError() = runTest {
        val coordinator = ConfigCommitCoordinator(
            initialConfig = WpiosConfig.default(),
            publisher = {
                PublishOutcome.Failed(ErrorCode.CHANNEL_ACK_TIMEOUT, "timeout")
            },
        )
        val result = coordinator.toggleMaster(true)
        assertTrue(result is PublishOutcome.Failed)
        assertEquals(ErrorCode.CHANNEL_ACK_TIMEOUT, (result as PublishOutcome.Failed).code)
        assertFalse(coordinator.committedConfig.value.masterEnabled)
        assertEquals(ErrorCode.CHANNEL_ACK_TIMEOUT, coordinator.lastFailure.value?.code)
        assertFalse(coordinator.masterPending.value)
    }

    @Test
    fun mismatchedAckHashIsRejectedFailClosed() = runTest {
        val coordinator = ConfigCommitCoordinator(
            initialConfig = WpiosConfig.default().copy(masterEnabled = true),
            publisher = { candidate ->
                PublishOutcome.VerifiedAck(
                    validAckFor(candidate, revision = 2L).copy(
                        appliedHash = "0".repeat(64),
                    ),
                )
            },
        )
        val result = coordinator.toggleFeature(FeatureId.HIDE_BLUE_TICK, true)
        assertTrue(result is PublishOutcome.Failed)
        assertEquals(ErrorCode.CHANNEL_ACK_HASH_MISMATCH, (result as PublishOutcome.Failed).code)
        assertFalse(coordinator.committedConfig.value.isFeatureEnabled(FeatureId.HIDE_BLUE_TICK))
        assertTrue(coordinator.pendingFeatureKeys.value.isEmpty())
    }

    @Test
    fun unlimitedForwardRequiresExplicitRiskAcknowledgement() = runTest {
        var calls = 0
        val coordinator = ConfigCommitCoordinator(
            initialConfig = WpiosConfig.default().copy(masterEnabled = true),
            publisher = { candidate ->
                calls++
                PublishOutcome.VerifiedAck(validAckFor(candidate, revision = 3L))
            },
        )
        val blocked = coordinator.toggleFeature(FeatureId.UNLIMITED_CHATS_FORWARD, true)
        assertTrue(blocked is PublishOutcome.Failed)
        assertEquals(0, calls)

        val accepted = coordinator.toggleFeature(
            FeatureId.UNLIMITED_CHATS_FORWARD,
            enabled = true,
            forwardLimitAckAccepted = true,
        )
        assertTrue(accepted is PublishOutcome.VerifiedAck)
        assertEquals(1, calls)
        assertTrue(coordinator.committedConfig.value.isFeatureEnabled(FeatureId.UNLIMITED_CHATS_FORWARD))
    }

    @Test
    fun privacyAlertDetectsDegradedPrivacyHookOnly() {
        val degradedPrivacy = listOf(
            HookHealthEntry(
                featureId = FeatureId.HIDE_BLUE_TICK.key,
                hookId = "privacy.blue_tick",
                status = HookStatus.DEGRADED,
                failureCode = ErrorCode.HOOK_ANCHOR_DEGRADED,
            ),
        )
        val missingCosmetic = listOf(
            HookHealthEntry(
                featureId = FeatureId.IOS_UI_STYLE.key,
                hookId = "ui.home_nav",
                status = HookStatus.MISSING,
                failureCode = ErrorCode.HOOK_ANCHOR_MISSING,
            ),
        )
        assertTrue(ConfigCommitCoordinator.hasPrivacyAlert(degradedPrivacy))
        assertFalse(ConfigCommitCoordinator.hasPrivacyAlert(missingCosmetic))
    }

    @Test
    fun onboardingGatesStayFailClosedInReleaseAndAllowExplicitDebugBypassOnlyInDebug() {
        val incomplete = OnboardingGateStatus(
            targetPassed = true,
            rootPassed = true,
            xposedPassed = false,
            ackPassed = false,
        )
        assertFalse(ConfigCommitCoordinator.canCompleteOnboarding(incomplete, debugBypassAllowedByVariant = false, userRequestedDebugBypass = true))
        assertFalse(ConfigCommitCoordinator.canCompleteOnboarding(incomplete, debugBypassAllowedByVariant = true, userRequestedDebugBypass = false))
        assertTrue(ConfigCommitCoordinator.canCompleteOnboarding(incomplete, debugBypassAllowedByVariant = true, userRequestedDebugBypass = true))

        val complete = OnboardingGateStatus(
            targetPassed = true,
            rootPassed = true,
            xposedPassed = true,
            ackPassed = true,
        )
        assertTrue(ConfigCommitCoordinator.canCompleteOnboarding(complete, debugBypassAllowedByVariant = false, userRequestedDebugBypass = false))
    }

    @Test
    fun vaultCredentialModificationStaysFailClosedWhileLockedOrCorrupted() {
        assertTrue(
            ConfigCommitCoordinator.canModifyVaultCredentials(
                vaultState = VaultState.NOT_CONFIGURED,
                isLocked = false,
                recoveryVerified = false,
            ),
        )
        assertFalse(
            ConfigCommitCoordinator.canModifyVaultCredentials(
                vaultState = VaultState.CONFIGURED,
                isLocked = true,
                recoveryVerified = false,
            ),
        )
        assertTrue(
            ConfigCommitCoordinator.canModifyVaultCredentials(
                vaultState = VaultState.CONFIGURED,
                isLocked = true,
                recoveryVerified = true,
            ),
        )
        assertTrue(
            ConfigCommitCoordinator.canModifyVaultCredentials(
                vaultState = VaultState.CONFIGURED,
                isLocked = false,
                recoveryVerified = false,
            ),
        )
        assertFalse(
            ConfigCommitCoordinator.canModifyVaultCredentials(
                vaultState = VaultState.CORRUPTED_LOCKED,
                isLocked = true,
                recoveryVerified = true,
            ),
        )
    }

    @Test
    fun filteredFeaturesCoversAll39AndFiltersCorrectly() {
        val state = ControllerUiState()
        assertEquals(39, state.filteredFeatures().size)
        val byNumber = state.copy(featureSearchQuery = "39").filteredFeatures()
        assertEquals(listOf(FeatureId.MULTILINGUAL), byNumber)
        val p3 = state.copy(featureFilter = FeatureFilter.P3).filteredFeatures()
        assertTrue(p3.isNotEmpty())
        assertTrue(p3.all { it.priority == com.mbios.line.contract.FeaturePriority.P3 })
    }

    private fun validAckFor(candidate: WpiosConfig, revision: Long): ConfigAckPayload =
        ConfigAckPayload(
            revision = revision,
            nonce = "0123456789abcdef0123456789abcdef",
            appliedHash = ConfigSnapshotContract.computeConfigHash(candidate),
            processName = TargetVersion.PACKAGE_NAME,
            targetVersionName = TargetVersion.VERSION_NAME,
            targetVersionCode = TargetVersion.LONG_VERSION_CODE,
            safeModeActive = false,
            hookHealthSummary = emptyList(),
            reportedAtEpochMs = 1_700_000_000_000L,
        )
}
