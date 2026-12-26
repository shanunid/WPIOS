package com.mbios.line.automation.experimental

import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.TargetVerificationResult
import com.mbios.line.contract.WpiosConfig

enum class SafetyPostureTier {
    STOPPED_SAFE_MODE,
    HIGH_RISK_EXPOSURE,
    ELEVATED_RISK,
    CONSERVATIVE_BASELINE,
}

data class SafetyPostureInput(
    val config: WpiosConfig,
    val targetVerification: TargetVerificationResult,
    val safeModeActive: Boolean,
    val hookExceptionCount: Int,
    val degradedPrivacyHookCount: Int,
    val rateLimitCapacity: Int,
    val rateLimitDeniedCount: Long,
    val autoReplyLoopTrips: Int,
)

data class SafetyPostureSnapshot(
    val tier: SafetyPostureTier,
    val stockCertMatch: Boolean,
    val matchedCertPrefix: String?,
    val isAttestationBypass: Boolean,
    val integrityApiObservedNote: String,
    val safeModeActive: Boolean,
    val hookExceptionCount: Int,
    val degradedPrivacyHookCount: Int,
    val rateLimitCapacity: Int,
    val rateLimitDeniedCount: Long,
    val autoReplyLoopTrips: Int,
    val enabledHighRiskFeatures: List<String>,
    val tosWarning: String,
)

/**
 * Honest Anti-Ban Posture Dashboard evaluator for Feature #28.
 *
 * Security & honesty invariants:
 * - Zero fake safety percentages (no "99% safe" or "ban-proof" output).
 * - Stock cert verification checks com.whatsapp signing identity ONLY (never bypasses Play Integrity).
 * - Always displays Meta/WhatsApp ToS & account-ban risk warning.
 */
object SafetyPostureDashboard {
    const val TOS_WARNING: String =
        "Modifying runtime behavior of WhatsApp carries Terms of Service and account-ban risk. No tool or posture setting can guarantee ban immunity; test on a secondary account."
    const val INTEGRITY_NOTE: String =
        "Stock WhatsApp 2.27.1.71 ships play/core/integrity 1.4.0 (docs/rea-evidence.md). WPIOS does NOT bypass attestation or Integrity API checks."

    fun evaluate(input: SafetyPostureInput): SafetyPostureSnapshot {
        val certVerified = input.targetVerification as? TargetVerificationResult.Verified
        val stockCertMatch = certVerified != null
        val safeExceptions = input.hookExceptionCount.coerceAtLeast(0)
        val safeDegraded = input.degradedPrivacyHookCount.coerceAtLeast(0)
        val safeDenied = input.rateLimitDeniedCount.coerceAtLeast(0L)
        val safeLoopTrips = input.autoReplyLoopTrips.coerceAtLeast(0)

        val riskyEnabled = FeatureId.entries
            .filter { it.highRiskDefaultOff && input.config.isFeatureEnabled(it) }
            .map(FeatureId::key)
            .sorted()

        val tier = when {
            !stockCertMatch || input.safeModeActive -> SafetyPostureTier.STOPPED_SAFE_MODE
            riskyEnabled.size >= 2 || safeExceptions >= 3 || safeLoopTrips > 0 ->
                SafetyPostureTier.HIGH_RISK_EXPOSURE
            riskyEnabled.isNotEmpty() || safeExceptions > 0 || safeDegraded > 0 || safeDenied > 0L ->
                SafetyPostureTier.ELEVATED_RISK
            else -> SafetyPostureTier.CONSERVATIVE_BASELINE
        }

        return SafetyPostureSnapshot(
            tier = tier,
            stockCertMatch = stockCertMatch,
            matchedCertPrefix = certVerified?.matchedCertSha256?.take(12),
            isAttestationBypass = false,
            integrityApiObservedNote = INTEGRITY_NOTE,
            safeModeActive = input.safeModeActive,
            hookExceptionCount = safeExceptions,
            degradedPrivacyHookCount = safeDegraded,
            rateLimitCapacity = input.rateLimitCapacity.coerceAtLeast(0),
            rateLimitDeniedCount = safeDenied,
            autoReplyLoopTrips = safeLoopTrips,
            enabledHighRiskFeatures = riskyEnabled,
            tosWarning = TOS_WARNING,
        )
    }
}
