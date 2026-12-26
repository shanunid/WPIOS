package com.mbios.line.hook

import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.TargetVerificationResult
import com.mbios.line.contract.WpiosConfig
import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe token-bucket rate limiter backed by a monotonic nanosecond clock.
 */
class RateLimiter(
    private val capacity: Int,
    private val refillTokens: Int,
    private val refillPeriodMs: Long,
    private val monotonicClock: MonotonicClock = MonotonicClock.SYSTEM,
) {
    private val refillPeriodNanos: Long = refillPeriodMs * 1_000_000L
    private var tokens: Double = capacity.toDouble()
    private var lastRefillNanos: Long = monotonicClock.nanoTime()
    private val deniedCount = AtomicLong(0L)

    init {
        require(capacity >= 1) { "capacity must be >= 1" }
        require(refillTokens >= 1) { "refillTokens must be >= 1" }
        require(refillPeriodMs in 1L..(Long.MAX_VALUE / 1_000_000L)) { "refillPeriodMs out of safe nanosecond range" }
    }

    @Synchronized
    fun tryAcquire(cost: Int = 1): Boolean {
        require(cost >= 1) { "cost must be >= 1" }
        refillLocked()
        return if (tokens >= cost) {
            tokens -= cost
            true
        } else {
            deniedCount.incrementAndGet()
            false
        }
    }

    fun deniedCount(): Long = deniedCount.get()

    private fun refillLocked() {
        val now = monotonicClock.nanoTime()
        val elapsed = now - lastRefillNanos
        if (elapsed <= 0L) return
        val added = (elapsed.toDouble() / refillPeriodNanos.toDouble()) * refillTokens.toDouble()
        tokens = minOf(capacity.toDouble(), tokens + added)
        lastRefillNanos = now
    }
}

enum class RiskPostureLevel {
    CONSERVATIVE,
    ELEVATED,
    SAFE_MODE_STOPPED,
}

data class AntiBanPosture(
    val level: RiskPostureLevel,
    val stockSignatureVerified: Boolean,
    val safeModeActive: Boolean,
    val activeHighRiskFeatures: List<String>,
    val rateLimitDenials: Long,
    val hookFailureCount: Int,
    val disclosure: String,
)

/**
 * Honest anti-ban hygiene evaluator. Never promises ban immunity and never outputs a fake
 * safety percentage.
 */
object AntiBanHygiene {
    const val HONEST_DISCLOSURE: String =
        "Runtime hooking on WhatsApp carries ToS/ban risk; no module can guarantee ban immunity."

    fun evaluate(
        config: WpiosConfig,
        targetResult: TargetVerificationResult,
        safeModeActive: Boolean,
        rateLimiter: RateLimiter,
        hookFailureCount: Int,
    ): AntiBanPosture {
        val verified = targetResult is TargetVerificationResult.Verified
        val activeHighRisk = FeatureId.entries
            .filter { it.highRiskDefaultOff && config.isFeatureEnabled(it) }
            .map(FeatureId::key)
            .sorted()

        val level = when {
            !verified || safeModeActive -> RiskPostureLevel.SAFE_MODE_STOPPED
            activeHighRisk.isNotEmpty() || hookFailureCount > 0 -> RiskPostureLevel.ELEVATED
            else -> RiskPostureLevel.CONSERVATIVE
        }

        return AntiBanPosture(
            level = level,
            stockSignatureVerified = verified,
            safeModeActive = safeModeActive,
            activeHighRiskFeatures = activeHighRisk,
            rateLimitDenials = rateLimiter.deniedCount(),
            hookFailureCount = hookFailureCount,
            disclosure = HONEST_DISCLOSURE,
        )
    }
}
