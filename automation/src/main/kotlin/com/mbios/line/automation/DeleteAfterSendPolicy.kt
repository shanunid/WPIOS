package com.mbios.line.automation

enum class DeleteScope {
    DELETE_FOR_ME,
    DELETE_FOR_EVERYONE,
}

enum class DeleteAfterSendState {
    QUEUED,
    WAITING_SERVER_ACK,
    READY_DELETE_FOR_EVERYONE,
    READY_DELETE_FOR_ME,
    WINDOW_EXPIRED_ME_ONLY,
    CANCELLED,
    COMPLETED,
}

data class DeleteAfterSendRecord(
    val messageKey: String,
    val scope: DeleteScope,
    val delayAfterAckMs: Long,
    val serverAckEpochMs: Long?,
    val serverMessageIdPresent: Boolean,
    val state: DeleteAfterSendState,
    val note: String,
)

/**
 * Explicit state machine for #23 Delete after send.
 *
 * Guarantees Delete-for-everyone never fires before server ACK confirms the message ID
 * and clearly distinguishes Delete-for-me from Delete-for-everyone window limits.
 */
object DeleteAfterSendPolicy {
    // Conservative configurable default; actual server revoke window on WA 2.27.1.71 is UNVERIFIED.
    const val DEFAULT_REVOKE_WINDOW_MS: Long = 2L * 24L * 60L * 60L * 1_000L
    const val WINDOW_CAVEAT: String =
        "Delete-for-everyone depends on WhatsApp server revoke window; expired or unacked messages fall back safely."

    fun evaluate(
        record: DeleteAfterSendRecord,
        nowEpochMs: Long,
        revokeWindowMs: Long = DEFAULT_REVOKE_WINDOW_MS,
    ): DeleteAfterSendRecord {
        if (record.state == DeleteAfterSendState.CANCELLED || record.state == DeleteAfterSendState.COMPLETED) {
            return record
        }
        val ackTime = record.serverAckEpochMs
        if (ackTime == null || ackTime <= 0L || !record.serverMessageIdPresent) {
            return record.copy(
                state = DeleteAfterSendState.WAITING_SERVER_ACK,
                note = "Awaiting server ACK and message ID before scheduling delete",
            )
        }
        if (nowEpochMs < ackTime) {
            return record.copy(
                state = DeleteAfterSendState.QUEUED,
                note = "Waiting configured post-ACK delay (clock skew detected)",
            )
        }
        val elapsedSinceAck = nowEpochMs - ackTime
        if (elapsedSinceAck < record.delayAfterAckMs.coerceAtLeast(0L)) {
            return record.copy(
                state = DeleteAfterSendState.QUEUED,
                note = "Waiting configured post-ACK delay (${record.delayAfterAckMs - elapsedSinceAck}ms remaining)",
            )
        }
        return when (record.scope) {
            DeleteScope.DELETE_FOR_ME -> record.copy(
                state = DeleteAfterSendState.READY_DELETE_FOR_ME,
                note = "Eligible for local Delete-for-me (recipient still keeps their copy)",
            )
            DeleteScope.DELETE_FOR_EVERYONE -> {
                if (elapsedSinceAck > revokeWindowMs) {
                    record.copy(
                        state = DeleteAfterSendState.WINDOW_EXPIRED_ME_ONLY,
                        note = "$WINDOW_CAVEAT Fallback: Delete-for-me only.",
                    )
                } else {
                    record.copy(
                        state = DeleteAfterSendState.READY_DELETE_FOR_EVERYONE,
                        note = "Eligible for Delete-for-everyone request (subject to server confirmation)",
                    )
                }
            }
        }
    }
}
