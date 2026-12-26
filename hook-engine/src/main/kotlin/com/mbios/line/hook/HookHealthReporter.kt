package com.mbios.line.hook

import com.mbios.line.contract.ConfigSnapshotContract
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.FailurePolicy
import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.HookHealthEntry
import com.mbios.line.contract.HookStatus
import com.mbios.line.contract.Redaction

/**
 * Local-only diagnostic reporter (zero outbound telemetry).
 *
 * Enforces:
 * - One-shot status reporting per (hookId, status) to eliminate toast/log spam.
 * - Per-hook failure policy: cosmetic misses report MISSING (safe disable);
 *   privacy/security misses report DEGRADED/FAILED (never silent Active).
 * - Mandatory PII redaction before buffering or exporting into ConfigAckPayload.
 */
class HookHealthReporter(
    private val clock: Clock = Clock.SYSTEM,
    private val logger: HookLogger? = null,
) {
    private val entries = linkedMapOf<String, HookHealthEntry>()
    private val eventBuffer = ArrayDeque<String>(MAX_BUFFERED_EVENTS)

    @Synchronized
    fun reportActive(hookId: String, featureId: FeatureId, detail: String = "") {
        update(hookId, featureId, HookStatus.ACTIVE, null, detail, incrementFailure = false)
    }

    @Synchronized
    fun reportUnverified(hookId: String, featureId: FeatureId, evidenceRef: String) {
        update(
            hookId = hookId,
            featureId = featureId,
            status = HookStatus.UNVERIFIED_ANCHOR,
            failureCode = ErrorCode.HOOK_ANCHOR_MISSING,
            detail = "Anchor unverified pending RE: $evidenceRef",
            incrementFailure = false,
        )
    }

    @Synchronized
    fun reportAnchorMiss(
        hookId: String,
        featureId: FeatureId,
        category: HookFailureCategory,
        detail: String,
    ) {
        val status = when (category) {
            HookFailureCategory.COSMETIC -> HookStatus.MISSING
            HookFailureCategory.PRIVACY_SECURITY, HookFailureCategory.CORE -> HookStatus.DEGRADED
        }
        val code = when (category) {
            HookFailureCategory.COSMETIC -> ErrorCode.HOOK_ANCHOR_MISSING
            HookFailureCategory.PRIVACY_SECURITY, HookFailureCategory.CORE -> ErrorCode.HOOK_ANCHOR_DEGRADED
        }
        update(hookId, featureId, status, code, detail, incrementFailure = true)
    }

    @Synchronized
    fun reportFailure(
        hookId: String,
        featureId: FeatureId,
        category: HookFailureCategory,
        code: ErrorCode,
        detail: String,
        error: Throwable? = null,
    ) {
        val status = if (category == HookFailureCategory.COSMETIC) {
            HookStatus.MISSING
        } else {
            HookStatus.FAILED
        }
        update(hookId, featureId, status, code, detail, incrementFailure = true, error = error)
    }

    @Synchronized
    fun reportSafeModeDisabled(hookId: String, featureId: FeatureId, reason: String) {
        update(
            hookId = hookId,
            featureId = featureId,
            status = HookStatus.SAFE_MODE_DISABLED,
            failureCode = ErrorCode.HOOK_SAFE_MODE_ACTIVE,
            detail = reason,
            incrementFailure = false,
        )
    }

    @Synchronized
    fun reportGlobalSafeMode(code: ErrorCode, reason: String) {
        update(
            hookId = "runtime.global",
            featureId = FeatureId.ANTI_BAN_POSTURE,
            status = HookStatus.SAFE_MODE_DISABLED,
            failureCode = code,
            detail = reason,
            incrementFailure = true,
        )
    }

    @Synchronized
    fun snapshotEntries(): List<HookHealthEntry> =
        entries.values.take(ConfigSnapshotContract.MAX_HEALTH_ENTRIES).toList()

    @Synchronized
    fun recentEvents(): List<String> = eventBuffer.toList()

    @Synchronized
    fun totalFailureCount(): Int = entries.values.sumOf(HookHealthEntry::failureCount)

    @Synchronized
    fun hasPrivacyAlert(): Boolean = entries.values.any { entry ->
        val feature = FeatureId.fromKey(entry.featureId)
        feature != null &&
            (feature.failurePolicy == FailurePolicy.PRIVACY_FAIL_ALERT ||
                feature.failurePolicy == FailurePolicy.FAIL_CLOSED_LOCK) &&
            (entry.status == HookStatus.DEGRADED ||
                entry.status == HookStatus.FAILED ||
                entry.status == HookStatus.UNVERIFIED_ANCHOR ||
                entry.status == HookStatus.MISSING)
    }

    @Synchronized
    fun clear() {
        entries.clear()
        eventBuffer.clear()
    }

    private fun update(
        hookId: String,
        featureId: FeatureId,
        status: HookStatus,
        failureCode: ErrorCode?,
        detail: String,
        incrementFailure: Boolean,
        error: Throwable? = null,
    ) {
        val redactedDetail = Redaction.redact(detail)
        val prev = entries[hookId]
        val nextCount = (prev?.failureCount ?: 0) + if (incrementFailure) 1 else 0
        val now = clock.nowEpochMs()

        entries[hookId] = HookHealthEntry(
            featureId = featureId.key,
            hookId = hookId,
            status = status,
            failureCode = failureCode,
            detail = redactedDetail,
            failureCount = nextCount,
            lastUpdatedEpochMs = now,
        )

        // Emit log/buffer event only on status transitions (prevents "nav not found" spam).
        if (prev?.status != status) {
            val event = "[$status] $hookId (${featureId.key}) ${failureCode ?: "OK"}: $redactedDetail"
            if (eventBuffer.size >= MAX_BUFFERED_EVENTS) {
                eventBuffer.removeFirst()
            }
            eventBuffer.addLast(event)
            val level = when (status) {
                HookStatus.ACTIVE -> HookLogger.LEVEL_INFO
                HookStatus.MISSING, HookStatus.UNVERIFIED_ANCHOR, HookStatus.SAFE_MODE_DISABLED -> HookLogger.LEVEL_WARN
                HookStatus.DEGRADED, HookStatus.FAILED -> HookLogger.LEVEL_ERROR
            }
            logger?.log(level, TAG, event, error)
        }
    }

    companion object {
        private const val TAG = "WpiosHookHealth"
        const val MAX_BUFFERED_EVENTS: Int = 128
    }
}
