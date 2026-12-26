package com.mbios.line.automation.experimental

data class UnlimitedForwardHelperConfig(
    val enabled: Boolean = false,
    val riskAcknowledged: Boolean = false,
    val pacingDelaySeconds: Int = DEFAULT_PACING_DELAY_SECONDS,
) {
    init {
        require(pacingDelaySeconds in MIN_PACING_DELAY_SECONDS..MAX_PACING_DELAY_SECONDS) {
            "pacingDelaySeconds out of safe bounds"
        }
    }

    companion object {
        const val MIN_PACING_DELAY_SECONDS: Int = 5
        const val DEFAULT_PACING_DELAY_SECONDS: Int = 10
        const val MAX_PACING_DELAY_SECONDS: Int = 120
    }
}

sealed interface ForwardRiskWarning {
    data class WithinOfficialCap(
        val recipientCount: Int,
        val serverCap: Int,
        val note: String,
    ) : ForwardRiskWarning

    data class BlockedDefaultOff(
        val serverCap: Int,
        val spamBanWarning: String,
    ) : ForwardRiskWarning

    data class BlockedRequiresAck(
        val serverCap: Int,
        val spamBanWarning: String,
    ) : ForwardRiskWarning

    data class ExceedsCapAssistedBatch(
        val recipientCount: Int,
        val serverCap: Int,
        val plannedBatches: Int,
        val pacingDelaySeconds: Int,
        val spamBanWarning: String,
        val hardCapApplied: Boolean,
    ) : ForwardRiskWarning
}

/**
 * Honest forward-limit disclosure & default-OFF batch helper for Feature #38.
 *
 * Official WhatsApp server baseline (faq.whatsapp.com, 2026-12-25):
 * - Standard forward: up to 5 chats.
 * - Frequently forwarded messages: up to 1 group.
 * Client code cannot bypass server-side forwarding enforcement.
 */
object ForwardLimitAdvisor {
    const val MAX_STANDARD_FORWARD_CHATS: Int = 5
    const val MAX_FREQUENTLY_FORWARDED_GROUPS: Int = 1
    const val ASSISTED_BATCH_HARD_STOP: Int = 15

    const val SPAM_BAN_WARNING: String =
        "WhatsApp server strictly enforces forward caps (5 chats; 1 group if frequently forwarded). Attempting mass forwarding risks spam restriction or account ban."

    fun defaultConfig(): UnlimitedForwardHelperConfig = UnlimitedForwardHelperConfig()

    fun evaluateBatchForward(
        requestedRecipients: Int,
        isFrequentlyForwarded: Boolean,
        helperConfig: UnlimitedForwardHelperConfig = defaultConfig(),
    ): ForwardRiskWarning {
        val safeCount = requestedRecipients.coerceAtLeast(0)
        val serverCap = if (isFrequentlyForwarded) {
            MAX_FREQUENTLY_FORWARDED_GROUPS
        } else {
            MAX_STANDARD_FORWARD_CHATS
        }
        if (safeCount <= serverCap) {
            return ForwardRiskWarning.WithinOfficialCap(
                recipientCount = safeCount,
                serverCap = serverCap,
                note = "Within official WhatsApp forward cap ($serverCap).",
            )
        }
        if (!helperConfig.enabled) {
            return ForwardRiskWarning.BlockedDefaultOff(
                serverCap = serverCap,
                spamBanWarning = SPAM_BAN_WARNING,
            )
        }
        if (!helperConfig.riskAcknowledged) {
            return ForwardRiskWarning.BlockedRequiresAck(
                serverCap = serverCap,
                spamBanWarning = SPAM_BAN_WARNING,
            )
        }
        val capped = safeCount.coerceAtMost(ASSISTED_BATCH_HARD_STOP)
        val batches = (capped + serverCap - 1) / serverCap
        return ForwardRiskWarning.ExceedsCapAssistedBatch(
            recipientCount = capped,
            serverCap = serverCap,
            plannedBatches = batches,
            pacingDelaySeconds = helperConfig.pacingDelaySeconds,
            spamBanWarning = SPAM_BAN_WARNING,
            hardCapApplied = safeCount > ASSISTED_BATCH_HARD_STOP,
        )
    }
}
