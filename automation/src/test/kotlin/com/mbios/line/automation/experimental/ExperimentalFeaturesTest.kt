package com.mbios.line.automation.experimental

import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.TargetVerificationResult
import com.mbios.line.contract.TargetVersion
import com.mbios.line.contract.WpiosConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExperimentalFeaturesTest {
    private val digestA = "a".repeat(64)

    @Test
    fun whoBlockedMeRequiresConsentUsesHonestLabelAndHandlesFalsePositives() {
        assertFalse(WhoBlockedMeHeuristic.ACTIVE_PROBING_ALLOWED)

        val noConsent = WhoBlockedMeHeuristic.evaluate(
            PassiveBlockSignals(contactDigest = digestA, userConsentGiven = false),
        )
        assertEquals(BlockedIndicationLevel.CONSENT_REQUIRED, noConsent.indicationLevel)
        assertEquals(WhoBlockedMeHeuristic.HONEST_LABEL, noConsent.label)
        assertFalse(noConsent.activeProbingPerformed)

        val badDigest = WhoBlockedMeHeuristic.evaluate(
            PassiveBlockSignals(contactDigest = "62812@s.whatsapp.net", userConsentGiven = true),
        )
        assertEquals(BlockedIndicationLevel.INVALID_INPUT, badDigest.indicationLevel)

        // Aeroplane mode / offline forces INSUFFICIENT_DATA instead of blaming block.
        val offline = WhoBlockedMeHeuristic.evaluate(
            PassiveBlockSignals(
                contactDigest = digestA,
                userConsentGiven = true,
                profilePhotoMissing = HeuristicSignalState.OBSERVED,
                messagesStayedSingleTick = HeuristicSignalState.OBSERVED,
                callNeverConnected = HeuristicSignalState.OBSERVED,
                ownAeroplaneModeActive = true,
            ),
        )
        assertEquals(BlockedIndicationLevel.INSUFFICIENT_DATA, offline.indicationLevel)
        assertTrue(offline.falsePositiveFactors.any { it.contains("Aeroplane", ignoreCase = true) })

        // Multiple signals with confounders stays capped at MODERATE_INDICATION (never 100% blocked).
        val confounded = WhoBlockedMeHeuristic.evaluate(
            PassiveBlockSignals(
                contactDigest = digestA,
                userConsentGiven = true,
                profilePhotoMissing = HeuristicSignalState.OBSERVED,
                aboutMissing = HeuristicSignalState.OBSERVED,
                lastSeenHidden = HeuristicSignalState.OBSERVED,
                privacySettingsLikelyRestricted = true,
                accountPossiblyDeletedOrInactive = true,
            ),
        )
        assertEquals(BlockedIndicationLevel.MODERATE_INDICATION, confounded.indicationLevel)
        assertEquals(2, confounded.falsePositiveFactors.size)
        assertFalse(confounded.label.contains("100% blokir", ignoreCase = true))
        assertTrue(confounded.label.contains("Indikasi heuristik"))

        // Delivered message or connected call caps indication at LOW_INDICATION.
        val counterIndicated = WhoBlockedMeHeuristic.evaluate(
            PassiveBlockSignals(
                contactDigest = digestA,
                userConsentGiven = true,
                profilePhotoMissing = HeuristicSignalState.OBSERVED,
                aboutMissing = HeuristicSignalState.OBSERVED,
                lastSeenHidden = HeuristicSignalState.OBSERVED,
                messagesStayedSingleTick = HeuristicSignalState.NOT_OBSERVED,
            ),
        )
        assertEquals(BlockedIndicationLevel.LOW_INDICATION, counterIndicated.indicationLevel)
        assertTrue(counterIndicated.falsePositiveFactors.any { it.contains("not blocked", ignoreCase = true) })
    }

    @Test
    fun dualAccountHelperDetectsProfilesAndDisablesApkCloningOrSpoofing() {
        val single = DualAccountHelper.detectStatus(
            currentUserId = 0,
            profiles = listOf(AndroidProfileInfo(0, whatsappInstalled = true)),
        )
        assertEquals(DualAccountMode.SINGLE_PROFILE_ONLY, single.mode)
        assertFalse(single.apkCloningSupported)
        assertFalse(single.signatureSpoofingSupported)

        val work = DualAccountHelper.detectStatus(
            currentUserId = 0,
            profiles = listOf(
                AndroidProfileInfo(0, whatsappInstalled = true),
                AndroidProfileInfo(10, isWorkProfile = true, whatsappInstalled = true),
            ),
        )
        assertEquals(DualAccountMode.MULTIPLE_PROFILES_ACTIVE, work.mode)
        assertEquals(listOf(0, 10), work.profilesWithWhatsapp)
        assertTrue(work.userIdScopingDisclosure.contains("userId"))
        assertTrue(work.setupGuidanceSteps.any { it.contains(":account_switching") })
    }

    @Test
    fun safetyPostureDashboardReportsHonestTiersWithoutFakePercentages() {
        val cleanCfg = WpiosConfig.default().copy(masterEnabled = true)
        val verified = TargetVerificationResult.Verified(TargetVersion.API_33_PLUS_CERT_SHA256)

        val baseline = SafetyPostureDashboard.evaluate(
            SafetyPostureInput(
                config = cleanCfg,
                targetVerification = verified,
                safeModeActive = false,
                hookExceptionCount = 0,
                degradedPrivacyHookCount = 0,
                rateLimitCapacity = 30,
                rateLimitDeniedCount = 0L,
                autoReplyLoopTrips = 0,
            ),
        )
        assertEquals(SafetyPostureTier.CONSERVATIVE_BASELINE, baseline.tier)
        assertTrue(baseline.stockCertMatch)
        assertFalse(baseline.isAttestationBypass)
        assertTrue(baseline.tosWarning.contains("ban risk", ignoreCase = true))

        val certFail = SafetyPostureDashboard.evaluate(
            SafetyPostureInput(
                config = cleanCfg,
                targetVerification = TargetVerificationResult.Rejected(com.mbios.line.contract.ErrorCode.CERT_MISMATCH, "mismatch"),
                safeModeActive = false,
                hookExceptionCount = 0,
                degradedPrivacyHookCount = 0,
                rateLimitCapacity = 30,
                rateLimitDeniedCount = 0L,
                autoReplyLoopTrips = 0,
            ),
        )
        assertEquals(SafetyPostureTier.STOPPED_SAFE_MODE, certFail.tier)
        assertNull(certFail.matchedCertPrefix)

        val riskyCfg = cleanCfg.copy(
            featureStates = cleanCfg.featureStates + mapOf(
                FeatureId.AEROPLANE_MODE.key to true,
                FeatureId.UNLIMITED_CHATS_FORWARD.key to true,
            ),
        )
        val highRisk = SafetyPostureDashboard.evaluate(
            SafetyPostureInput(
                config = riskyCfg,
                targetVerification = verified,
                safeModeActive = false,
                hookExceptionCount = 1,
                degradedPrivacyHookCount = 0,
                rateLimitCapacity = 30,
                rateLimitDeniedCount = 2L,
                autoReplyLoopTrips = 1,
            ),
        )
        assertEquals(SafetyPostureTier.HIGH_RISK_EXPOSURE, highRisk.tier)
        assertEquals(2, highRisk.enabledHighRiskFeatures.size)
    }

    @Test
    fun forwardLimitAdvisorDefaultsOffEnforcesOfficialCapsAndSpamWarning() {
        val defaultCfg = ForwardLimitAdvisor.defaultConfig()
        assertFalse(defaultCfg.enabled)
        assertFalse(defaultCfg.riskAcknowledged)

        // Within standard cap (5) and frequently-forwarded cap (1).
        assertTrue(
            ForwardLimitAdvisor.evaluateBatchForward(5, isFrequentlyForwarded = false, defaultCfg)
                is ForwardRiskWarning.WithinOfficialCap,
        )
        assertTrue(
            ForwardLimitAdvisor.evaluateBatchForward(1, isFrequentlyForwarded = true, defaultCfg)
                is ForwardRiskWarning.WithinOfficialCap,
        )

        // Above cap with default OFF -> BlockedDefaultOff.
        assertTrue(
            ForwardLimitAdvisor.evaluateBatchForward(6, isFrequentlyForwarded = false, defaultCfg)
                is ForwardRiskWarning.BlockedDefaultOff,
        )
        assertTrue(
            ForwardLimitAdvisor.evaluateBatchForward(2, isFrequentlyForwarded = true, defaultCfg)
                is ForwardRiskWarning.BlockedDefaultOff,
        )

        // Enabled without explicit risk acknowledgement -> BlockedRequiresAck.
        assertTrue(
            ForwardLimitAdvisor.evaluateBatchForward(
                8,
                isFrequentlyForwarded = false,
                helperConfig = UnlimitedForwardHelperConfig(enabled = true, riskAcknowledged = false),
            ) is ForwardRiskWarning.BlockedRequiresAck,
        )

        // Enabled + acknowledged -> assisted batches with hard cap & spam warning.
        val assisted = ForwardLimitAdvisor.evaluateBatchForward(
            requestedRecipients = 30,
            isFrequentlyForwarded = false,
            helperConfig = UnlimitedForwardHelperConfig(enabled = true, riskAcknowledged = true, pacingDelaySeconds = 15),
        ) as ForwardRiskWarning.ExceedsCapAssistedBatch
        assertTrue(assisted.hardCapApplied)
        assertEquals(ForwardLimitAdvisor.ASSISTED_BATCH_HARD_STOP, assisted.recipientCount)
        assertEquals(3, assisted.plannedBatches)
        assertEquals(15, assisted.pacingDelaySeconds)
    }
}
