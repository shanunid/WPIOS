package com.mbios.line.automation

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

enum class ScheduledMessageStatus {
    PENDING,
    CLAIMED,
    AWAITING_CROSS_PROCESS_ACK,
    SENT,
    FAILED_RETRYABLE,
    PAUSED_AEROPLANE_MODE,
    PAUSED_MISSED_WINDOW,
    CANCELLED,
}

enum class ScheduleStrategy {
    EXACT_ALARM,
    WORK_MANAGER_INEXACT_FALLBACK,
}

data class AlarmPermissionState(
    val exactAlarmGranted: Boolean,
    val batteryOptimized: Boolean,
    val directBootUnlocked: Boolean,
)

data class ScheduledMessage(
    val id: String,
    val recipientDigest: String,
    val encryptedBodyRef: String,
    val scheduledAtUtcMs: Long,
    val timeZoneId: String,
    val localWallTimeIso: String,
    val strategy: ScheduleStrategy,
    val status: ScheduledMessageStatus,
    val idempotencyKey: String,
    val attemptCount: Int = 0,
    val maxAttempts: Int = 3,
    val claimToken: String? = null,
    val caveatNote: String = "",
)

interface SchedulePersistenceStore {
    fun loadAll(): List<ScheduledMessage>
    fun saveAll(items: List<ScheduledMessage>)
}

class InMemoryScheduleStore : SchedulePersistenceStore {
    private var snapshot: List<ScheduledMessage> = emptyList()
    override fun loadAll(): List<ScheduledMessage> = snapshot
    override fun saveAll(items: List<ScheduledMessage>) {
        snapshot = items.toList()
    }
}

fun interface AutomationClock {
    fun nowEpochMs(): Long
    companion object {
        val SYSTEM: AutomationClock = AutomationClock { System.currentTimeMillis() }
    }
}

/** Explicit cross-process send trigger (never marks SENT until verified ACK returns). */
sealed interface CrossProcessSendResult {
    data object DispatchedAwaitingAck : CrossProcessSendResult
    data class FailedRetryable(val reason: String) : CrossProcessSendResult
    data class BlockedAeroplaneMode(val reason: String) : CrossProcessSendResult
}

fun interface CrossProcessSendTrigger {
    fun trigger(item: ScheduledMessage): CrossProcessSendResult
}

sealed interface ScheduleCreateResult {
    data class Created(val item: ScheduledMessage, val warnings: List<String>) : ScheduleCreateResult
    data class Rejected(val reason: String) : ScheduleCreateResult
}

sealed interface ScheduleClaimResult {
    data class Claimed(val item: ScheduledMessage) : ScheduleClaimResult
    data class AlreadyHandled(val currentStatus: ScheduledMessageStatus) : ScheduleClaimResult
    data class Paused(val currentStatus: ScheduledMessageStatus, val reason: String) : ScheduleClaimResult
    data object NotFound : ScheduleClaimResult
}

/**
 * Thread-safe repository & state machine for #24 Message Scheduler.
 *
 * Guarantees:
 * - Atomic claim CAS prevents double-send under duplicate alarms or WorkManager retries.
 * - Handles SCHEDULE_EXACT_ALARM revocation via explicit WorkManager inexact fallback.
 * - Detects DST gaps/overlaps and records honest Doze / force-stop / Direct-Boot caveats.
 * - Coordinates with #17 Aeroplane Mode (pauses rather than burning retries).
 */
class SchedulerRepository(
    private val store: SchedulePersistenceStore = InMemoryScheduleStore(),
    private val clock: AutomationClock = AutomationClock.SYSTEM,
    private val maxMissedWindowMs: Long = DEFAULT_MISSED_WINDOW_MS,
) {
    private val items = linkedMapOf<String, ScheduledMessage>()

    init {
        store.loadAll().forEach { items[it.id] = it }
    }

    @Synchronized
    fun scheduleLocal(
        recipientDigest: String,
        encryptedBodyRef: String,
        localDateTime: LocalDateTime,
        zoneId: ZoneId,
        permissionState: AlarmPermissionState,
        idempotencyKey: String = UUID.randomUUID().toString(),
    ): ScheduleCreateResult {
        if (!DIGEST_REGEX.matches(recipientDigest)) {
            return ScheduleCreateResult.Rejected("recipientDigest must be lowercase 64-char SHA-256 hex")
        }
        if (encryptedBodyRef.isBlank() || encryptedBodyRef.length > 128) {
            return ScheduleCreateResult.Rejected("encryptedBodyRef must be non-blank <= 128 chars")
        }
        if (idempotencyKey.isBlank() || idempotencyKey.length > 128 || idempotencyKey.any(Char::isISOControl)) {
            return ScheduleCreateResult.Rejected("idempotencyKey must be non-blank <= 128 printable chars")
        }
        items.values.firstOrNull { it.idempotencyKey == idempotencyKey && it.status != ScheduledMessageStatus.CANCELLED }
            ?.let { existing ->
                return ScheduleCreateResult.Created(existing, listOf("Deduplicated by idempotencyKey"))
            }
        val activeCount = items.values.count {
            it.status != ScheduledMessageStatus.SENT && it.status != ScheduledMessageStatus.CANCELLED
        }
        if (activeCount >= MAX_SCHEDULED_ITEMS) {
            return ScheduleCreateResult.Rejected("Maximum active scheduled items ($MAX_SCHEDULED_ITEMS) reached")
        }

        val rules = zoneId.rules
        val transition = rules.getTransition(localDateTime)
        val validOffsets = rules.getValidOffsets(localDateTime)
        val warnings = mutableListOf<String>()
        val zoned = when {
            transition != null && transition.isGap -> {
                warnings += "DST gap detected for $localDateTime in ${zoneId.id}; shifted forward safely."
                localDateTime.atZone(zoneId)
            }
            validOffsets.size > 1 -> {
                warnings += "DST overlap detected for $localDateTime in ${zoneId.id}; using earlier offset."
                localDateTime.atZone(zoneId).withEarlierOffsetAtOverlap()
            }
            else -> localDateTime.atZone(zoneId)
        }
        val targetMs = zoned.toInstant().toEpochMilli()
        val now = clock.nowEpochMs()
        if (targetMs <= now + MIN_LEAD_TIME_MS) {
            return ScheduleCreateResult.Rejected("Scheduled time must be at least ${MIN_LEAD_TIME_MS / 1000}s in the future")
        }

        val strategy = if (permissionState.exactAlarmGranted) {
            ScheduleStrategy.EXACT_ALARM
        } else {
            warnings += "SCHEDULE_EXACT_ALARM revoked/denied; falling back to inexact WorkManager."
            ScheduleStrategy.WORK_MANAGER_INEXACT_FALLBACK
        }
        if (permissionState.batteryOptimized) {
            warnings += "Battery optimization/Doze may delay delivery."
        }
        if (!permissionState.directBootUnlocked) {
            warnings += "Locked Direct-Boot state pauses dispatch until user unlocks device."
        }
        warnings += "Force-stop clears pending alarms until WPIOS is opened again."

        val item = ScheduledMessage(
            id = UUID.randomUUID().toString(),
            recipientDigest = recipientDigest,
            encryptedBodyRef = encryptedBodyRef,
            scheduledAtUtcMs = targetMs,
            timeZoneId = zoneId.id,
            localWallTimeIso = localDateTime.toString(),
            strategy = strategy,
            status = ScheduledMessageStatus.PENDING,
            idempotencyKey = idempotencyKey,
            caveatNote = warnings.joinToString(" | "),
        )
        val prevSnapshot = items.toMap()
        items[item.id] = item
        pruneTerminalHistoryLocked()
        commitOrRollbackLocked(prevSnapshot)
        return ScheduleCreateResult.Created(item, warnings)
    }

    @Synchronized
    fun claimForDispatch(
        id: String,
        aeroplaneModeActive: Boolean,
        directBootUnlocked: Boolean,
    ): ScheduleClaimResult {
        val current = items[id] ?: return ScheduleClaimResult.NotFound
        if (current.status == ScheduledMessageStatus.SENT ||
            current.status == ScheduledMessageStatus.CANCELLED ||
            current.status == ScheduledMessageStatus.CLAIMED ||
            current.status == ScheduledMessageStatus.AWAITING_CROSS_PROCESS_ACK
        ) {
            return ScheduleClaimResult.AlreadyHandled(current.status)
        }
        if (current.attemptCount >= current.maxAttempts) {
            val prevSnapshot = items.toMap()
            val exhausted = current.copy(
                status = ScheduledMessageStatus.PAUSED_MISSED_WINDOW,
                claimToken = null,
                caveatNote = "Max dispatch attempts (${current.maxAttempts}) reached; requires user review",
            )
            items[id] = exhausted
            commitOrRollbackLocked(prevSnapshot)
            return ScheduleClaimResult.Paused(exhausted.status, exhausted.caveatNote)
        }
        if (!directBootUnlocked) {
            return ScheduleClaimResult.Paused(current.status, "Device still in Direct-Boot lock")
        }
        if (aeroplaneModeActive) {
            val prevSnapshot = items.toMap()
            val paused = current.copy(
                status = ScheduledMessageStatus.PAUSED_AEROPLANE_MODE,
                caveatNote = "Paused while #17 Aeroplane Mode is active",
            )
            items[id] = paused
            commitOrRollbackLocked(prevSnapshot)
            return ScheduleClaimResult.Paused(paused.status, paused.caveatNote)
        }
        val now = clock.nowEpochMs()
        if (now < current.scheduledAtUtcMs) {
            return ScheduleClaimResult.Paused(current.status, "Scheduled time has not arrived yet")
        }
        if (now - current.scheduledAtUtcMs > maxMissedWindowMs) {
            val prevSnapshot = items.toMap()
            val missed = current.copy(
                status = ScheduledMessageStatus.PAUSED_MISSED_WINDOW,
                caveatNote = "Missed delivery window beyond ${maxMissedWindowMs / 1000}s; requires user confirmation",
            )
            items[id] = missed
            commitOrRollbackLocked(prevSnapshot)
            return ScheduleClaimResult.Paused(missed.status, missed.caveatNote)
        }
        val prevSnapshot = items.toMap()
        val claimed = current.copy(
            status = ScheduledMessageStatus.CLAIMED,
            attemptCount = current.attemptCount + 1,
            claimToken = UUID.randomUUID().toString(),
        )
        items[id] = claimed
        commitOrRollbackLocked(prevSnapshot)
        return ScheduleClaimResult.Claimed(claimed)
    }

    /**
     * Claims atomically, executes the external [trigger] outside the monitor lock to prevent
     * callback deadlocks, then verifies the claimToken before persisting the next state.
     */
    fun dispatchWithTrigger(
        id: String,
        aeroplaneModeActive: Boolean,
        directBootUnlocked: Boolean,
        trigger: CrossProcessSendTrigger,
    ): ScheduledMessage? {
        val claim = claimForDispatch(id, aeroplaneModeActive, directBootUnlocked)
        if (claim !is ScheduleClaimResult.Claimed) {
            return synchronized(this) { items[id] }
        }
        val triggerResult = runCatching { trigger.trigger(claim.item) }.getOrElse { err ->
            CrossProcessSendResult.FailedRetryable(err.message ?: err.javaClass.simpleName)
        }
        return synchronized(this) {
            val latest = items[id]
            if (latest == null ||
                latest.status != ScheduledMessageStatus.CLAIMED ||
                latest.claimToken != claim.item.claimToken
            ) {
                return@synchronized latest
            }
            val updated = when (val res = triggerResult) {
                CrossProcessSendResult.DispatchedAwaitingAck ->
                    latest.copy(status = ScheduledMessageStatus.AWAITING_CROSS_PROCESS_ACK)
                is CrossProcessSendResult.BlockedAeroplaneMode ->
                    latest.copy(
                        status = ScheduledMessageStatus.PAUSED_AEROPLANE_MODE,
                        claimToken = null,
                        caveatNote = res.reason,
                    )
                is CrossProcessSendResult.FailedRetryable ->
                    latest.copy(
                        status = if (latest.attemptCount >= latest.maxAttempts) {
                            ScheduledMessageStatus.PAUSED_MISSED_WINDOW
                        } else {
                            ScheduledMessageStatus.FAILED_RETRYABLE
                        },
                        claimToken = null,
                        caveatNote = res.reason,
                    )
            }
            val prevSnapshot = items.toMap()
            items[id] = updated
            commitOrRollbackLocked(prevSnapshot)
            updated
        }
    }

    @Synchronized
    fun confirmCrossProcessAck(id: String, claimToken: String): Boolean {
        val current = items[id] ?: return false
        if (current.status != ScheduledMessageStatus.AWAITING_CROSS_PROCESS_ACK) return false
        if (current.claimToken == null || current.claimToken != claimToken) return false
        val prevSnapshot = items.toMap()
        items[id] = current.copy(
            status = ScheduledMessageStatus.SENT,
            claimToken = null,
            caveatNote = "Confirmed sent at ${Instant.ofEpochMilli(clock.nowEpochMs())}",
        )
        commitOrRollbackLocked(prevSnapshot)
        return true
    }

    @Synchronized
    fun cancel(id: String): Boolean {
        val current = items[id] ?: return false
        if (current.status == ScheduledMessageStatus.SENT ||
            current.status == ScheduledMessageStatus.AWAITING_CROSS_PROCESS_ACK
        ) {
            return false
        }
        val prevSnapshot = items.toMap()
        items[id] = current.copy(status = ScheduledMessageStatus.CANCELLED, claimToken = null)
        commitOrRollbackLocked(prevSnapshot)
        return true
    }

    @Synchronized
    fun resumeFromAeroplaneMode(): Int {
        val prevSnapshot = items.toMap()
        var count = 0
        for ((id, item) in items.toMap()) {
            if (item.status == ScheduledMessageStatus.PAUSED_AEROPLANE_MODE) {
                items[id] = item.copy(status = ScheduledMessageStatus.PENDING, claimToken = null)
                count++
            }
        }
        if (count > 0) commitOrRollbackLocked(prevSnapshot)
        return count
    }

    @Synchronized
    fun get(id: String): ScheduledMessage? = items[id]

    @Synchronized
    fun listAll(): List<ScheduledMessage> = items.values.toList()

    private fun pruneTerminalHistoryLocked() {
        while (items.size > MAX_HISTORY_ITEMS) {
            val eldestTerminal = items.entries.firstOrNull {
                it.value.status == ScheduledMessageStatus.SENT || it.value.status == ScheduledMessageStatus.CANCELLED
            }?.key ?: break
            items.remove(eldestTerminal)
        }
    }

    private fun commitOrRollbackLocked(previous: Map<String, ScheduledMessage>) {
        try {
            store.saveAll(items.values.toList())
        } catch (err: Throwable) {
            items.clear()
            items.putAll(previous)
            throw err
        }
    }

    companion object {
        const val MIN_LEAD_TIME_MS: Long = 10_000L
        const val DEFAULT_MISSED_WINDOW_MS: Long = 30L * 60L * 1_000L
        const val MAX_SCHEDULED_ITEMS: Int = 200
        const val MAX_HISTORY_ITEMS: Int = 500
        private val DIGEST_REGEX = Regex("^[0-9a-f]{64}$")
    }
}
