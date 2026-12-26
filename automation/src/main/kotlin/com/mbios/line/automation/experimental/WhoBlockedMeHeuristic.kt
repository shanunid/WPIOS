package com.mbios.line.automation.experimental

import java.util.Locale

enum class HeuristicSignalState {
    OBSERVED,
    NOT_OBSERVED,
    UNKNOWN,
}

data class PassiveBlockSignals(
    val contactDigest: String,
    val userConsentGiven: Boolean,
    val profilePhotoMissing: HeuristicSignalState = HeuristicSignalState.UNKNOWN,
    val aboutMissing: HeuristicSignalState = HeuristicSignalState.UNKNOWN,
    val lastSeenHidden: HeuristicSignalState = HeuristicSignalState.UNKNOWN,
    val messagesStayedSingleTick: HeuristicSignalState = HeuristicSignalState.UNKNOWN,
    val callNeverConnected: HeuristicSignalState = HeuristicSignalState.UNKNOWN,
    val privacySettingsLikelyRestricted: Boolean = false,
    val accountPossiblyDeletedOrInactive: Boolean = false,
    val ownAeroplaneModeActive: Boolean = false,
    val poorOrOfflineNetwork: Boolean = false,
)

enum class BlockedIndicationLevel {
    CONSENT_REQUIRED,
    INVALID_INPUT,
    INSUFFICIENT_DATA,
    LOW_INDICATION,
    MODERATE_INDICATION,
    MULTIPLE_SIGNALS_PRESENT,
}

data class BlockedHeuristicReport(
    val contactDigest: String,
    val indicationLevel: BlockedIndicationLevel,
    val label: String,
    val observedSignalCount: Int,
    val knownSignalCount: Int,
    val falsePositiveFactors: List<String>,
    val activeProbingPerformed: Boolean,
    val confidenceCaveat: String,
)

/**
 * Passive heuristic scorecard for Feature #26 ("Who Blocked Me?").
 *
 * Strictly forbids silent active probing (never sends test messages, calls, or profile queries).
 * Never declares a contact "blocked" with 100% certainty.
 */
object WhoBlockedMeHeuristic {
    const val ACTIVE_PROBING_ALLOWED: Boolean = false
    const val HONEST_LABEL: String = "Indikasi heuristik — tidak dapat memastikan blokir 100%"
    const val CONFIDENCE_CAVEAT: String =
        "WhatsApp server intentionally hides block state. Missing photo, Last Seen, or single tick can result from privacy settings, deleted accounts, Doze/offline states, or aeroplane mode."

    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

    fun evaluate(signals: PassiveBlockSignals): BlockedHeuristicReport {
        val digest = signals.contactDigest.trim().lowercase(Locale.ROOT)
        if (!SHA256_REGEX.matches(digest)) {
            return BlockedHeuristicReport(
                contactDigest = "",
                indicationLevel = BlockedIndicationLevel.INVALID_INPUT,
                label = HONEST_LABEL,
                observedSignalCount = 0,
                knownSignalCount = 0,
                falsePositiveFactors = emptyList(),
                activeProbingPerformed = ACTIVE_PROBING_ALLOWED,
                confidenceCaveat = "Contact identifier must be a lowercase 64-char SHA-256 hex digest.",
            )
        }
        if (!signals.userConsentGiven) {
            return BlockedHeuristicReport(
                contactDigest = digest,
                indicationLevel = BlockedIndicationLevel.CONSENT_REQUIRED,
                label = HONEST_LABEL,
                observedSignalCount = 0,
                knownSignalCount = 0,
                falsePositiveFactors = emptyList(),
                activeProbingPerformed = ACTIVE_PROBING_ALLOWED,
                confidenceCaveat = "Explicit user consent is required before reviewing passive indicators.",
            )
        }

        // If user's own device is offline or in Aeroplane Mode, do not infer anything from delivery/call signals.
        val deliveryUnreliable = signals.ownAeroplaneModeActive || signals.poorOrOfflineNetwork
        val strongCounterIndicator = !deliveryUnreliable && (
            signals.messagesStayedSingleTick == HeuristicSignalState.NOT_OBSERVED ||
                signals.callNeverConnected == HeuristicSignalState.NOT_OBSERVED
            )
        val falsePositives = buildList {
            if (signals.privacySettingsLikelyRestricted) {
                add("Contact privacy settings may hide photo, About, or Last Seen from everyone or non-contacts.")
            }
            if (signals.accountPossiblyDeletedOrInactive) {
                add("Account may be deleted, banned, or uninstalled.")
            }
            if (signals.ownAeroplaneModeActive) {
                add("Your app-scoped Aeroplane Mode is active; outgoing/incoming delivery signals are paused.")
            }
            if (signals.poorOrOfflineNetwork) {
                add("Device is offline or experiencing poor connectivity.")
            }
            if (strongCounterIndicator) {
                add("A delivered message (double tick) or connected call strongly indicates you are not blocked.")
            }
        }
        val allSignals = listOf(
            signals.profilePhotoMissing,
            signals.aboutMissing,
            signals.lastSeenHidden,
            if (deliveryUnreliable) HeuristicSignalState.UNKNOWN else signals.messagesStayedSingleTick,
            if (deliveryUnreliable) HeuristicSignalState.UNKNOWN else signals.callNeverConnected,
        )
        val known = allSignals.count { it != HeuristicSignalState.UNKNOWN }
        val observed = allSignals.count { it == HeuristicSignalState.OBSERVED }

        val level = when {
            known < 2 || deliveryUnreliable -> BlockedIndicationLevel.INSUFFICIENT_DATA
            strongCounterIndicator -> BlockedIndicationLevel.LOW_INDICATION
            observed == 0 -> BlockedIndicationLevel.LOW_INDICATION
            observed == 1 || (observed == 2 && falsePositives.isNotEmpty()) -> BlockedIndicationLevel.LOW_INDICATION
            observed == 2 || (observed >= 3 && falsePositives.isNotEmpty()) -> BlockedIndicationLevel.MODERATE_INDICATION
            else -> BlockedIndicationLevel.MULTIPLE_SIGNALS_PRESENT
        }

        return BlockedHeuristicReport(
            contactDigest = digest,
            indicationLevel = level,
            label = HONEST_LABEL,
            observedSignalCount = observed,
            knownSignalCount = known,
            falsePositiveFactors = falsePositives,
            activeProbingPerformed = ACTIVE_PROBING_ALLOWED,
            confidenceCaveat = CONFIDENCE_CAVEAT,
        )
    }
}
