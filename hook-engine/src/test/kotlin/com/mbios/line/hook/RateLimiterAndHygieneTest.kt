package com.mbios.line.hook

import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.TargetVerificationResult
import com.mbios.line.contract.TargetVersion
import com.mbios.line.contract.WpiosConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RateLimiterAndHygieneTest {
    @Test
    fun enforcesTokenBucketBurstAndRefill() {
        var nanos = 0L
        val limiter = RateLimiter(
            capacity = 2,
            refillTokens = 1,
            refillPeriodMs = 1_000L,
            monotonicClock = MonotonicClock { nanos },
        )

        assertTrue(limiter.tryAcquire())
        assertTrue(limiter.tryAcquire())
        assertFalse(limiter.tryAcquire())
        assertEquals(1L, limiter.deniedCount())

        nanos += 1_000L * 1_000_000L
        assertTrue(limiter.tryAcquire())
        assertFalse(limiter.tryAcquire())
        assertEquals(2L, limiter.deniedCount())
    }

    @Test
    fun hygieneReflectsHighRiskFlagsAndNeverClaimsImmunity() {
        val limiter = RateLimiter(capacity = 5, refillTokens = 5, refillPeriodMs = 1_000L)
        val safeCfg = WpiosConfig.default().copy(masterEnabled = true)
        val verified = TargetVerificationResult.Verified(TargetVersion.API_33_PLUS_CERT_SHA256)

        val conservative = AntiBanHygiene.evaluate(safeCfg, verified, false, limiter, hookFailureCount = 0)
        assertEquals(RiskPostureLevel.CONSERVATIVE, conservative.level)
        assertTrue(conservative.disclosure.contains("ban risk", ignoreCase = true))

        val riskyCfg = safeCfg.copy(
            featureStates = safeCfg.featureStates + (FeatureId.UNLIMITED_CHATS_FORWARD.key to true),
            forwardLimitAckAccepted = true,
        )
        val elevated = AntiBanHygiene.evaluate(riskyCfg, verified, false, limiter, hookFailureCount = 0)
        assertEquals(RiskPostureLevel.ELEVATED, elevated.level)
        assertTrue(FeatureId.UNLIMITED_CHATS_FORWARD.key in elevated.activeHighRiskFeatures)

        val mismatch = TargetVerificationResult.Rejected(ErrorCode.CERT_MISMATCH, "mismatch")
        val stopped = AntiBanHygiene.evaluate(safeCfg, mismatch, false, limiter, hookFailureCount = 0)
        assertEquals(RiskPostureLevel.SAFE_MODE_STOPPED, stopped.level)
    }
}
