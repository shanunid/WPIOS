package com.mbios.line.hook.notif

import java.util.Locale

enum class NotificationSuppressionAction {
    ALLOW_NORMAL,
    ALLOW_REDACTED_SUMMARY,
    SUPPRESS_COMPLETELY,
}

data class NotificationEventDescriptor(
    val chatDigests: Set<String>,
    val isGroupSummary: Boolean = false,
    val hasDirectReplyAction: Boolean = false,
    val mirrorsToWearOrAuto: Boolean = false,
    val contributesToBadgeCount: Boolean = true,
)

data class NotificationPolicyDecision(
    val action: NotificationSuppressionAction,
    val stripPreviewText: Boolean,
    val blockHeadsUpAndLockscreen: Boolean,
    val blockDirectReply: Boolean,
    val blockWearAutoMirroring: Boolean,
    val excludeFromBadgeCount: Boolean,
    val visibleChatDigests: Set<String>,
)

/**
 * Pure-JVM hidden-chat & App Lock notification guard (#18, #19).
 *
 * Operates strictly on SHA-256 hex contact digests inside com.whatsapp's UID.
 * Never touches Android Keystore, plaintext PINs/patterns, or plaintext JIDs.
 */
object HiddenChatNotificationPolicy {
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

    fun evaluate(
        appLockActiveAndLocked: Boolean,
        hiddenChatDigests: Set<String>,
        event: NotificationEventDescriptor,
    ): NotificationPolicyDecision {
        val rawHidden = hiddenChatDigests.map { it.trim().lowercase(Locale.ROOT) }
        if (rawHidden.any { !SHA256_REGEX.matches(it) }) {
            // Fail closed: corrupted or plaintext hidden-chat allowlist must never downgrade to ALLOW_NORMAL.
            return suppressCompletely()
        }
        val normalizedHidden = rawHidden.toSet()
        val rawEventDigests = event.chatDigests.map { it.trim().lowercase(Locale.ROOT) }
        val hasMalformedDigest = rawEventDigests.any { !SHA256_REGEX.matches(it) }
        if (hasMalformedDigest && (normalizedHidden.isNotEmpty() || appLockActiveAndLocked)) {
            // Fail closed: never allow malformed/plaintext identifiers to bypass hidden-chat suppression.
            return suppressCompletely()
        }
        val eventDigests = rawEventDigests
            .filter { SHA256_REGEX.matches(it) }
            .toSet()

        // Fail-closed: if App Lock is locked, strip previews, direct reply, and Wear mirroring everywhere.
        val hasHidden = eventDigests.any { it in normalizedHidden }
        val nonHidden = eventDigests.filterNot { it in normalizedHidden }.toSet()

        if (event.isGroupSummary) {
            return when {
                eventDigests.isEmpty() && (appLockActiveAndLocked || normalizedHidden.isNotEmpty()) -> NotificationPolicyDecision(
                    action = NotificationSuppressionAction.ALLOW_REDACTED_SUMMARY,
                    stripPreviewText = true,
                    blockHeadsUpAndLockscreen = true,
                    blockDirectReply = true,
                    blockWearAutoMirroring = true,
                    excludeFromBadgeCount = normalizedHidden.isNotEmpty(),
                    visibleChatDigests = emptySet(),
                )
                hasHidden && nonHidden.isEmpty() -> suppressCompletely()
                hasHidden || appLockActiveAndLocked -> NotificationPolicyDecision(
                    action = NotificationSuppressionAction.ALLOW_REDACTED_SUMMARY,
                    stripPreviewText = true,
                    blockHeadsUpAndLockscreen = hasHidden || appLockActiveAndLocked,
                    blockDirectReply = true,
                    blockWearAutoMirroring = true,
                    excludeFromBadgeCount = hasHidden,
                    visibleChatDigests = nonHidden,
                )
                else -> allowNormal(eventDigests)
            }
        }

        if (hasHidden) {
            return suppressCompletely()
        }

        if (eventDigests.isEmpty() && normalizedHidden.isNotEmpty()) {
            // Fail-closed: unattributed notification while hidden chats exist cannot reveal preview/reply/badge.
            return NotificationPolicyDecision(
                action = NotificationSuppressionAction.ALLOW_REDACTED_SUMMARY,
                stripPreviewText = true,
                blockHeadsUpAndLockscreen = true,
                blockDirectReply = true,
                blockWearAutoMirroring = true,
                excludeFromBadgeCount = true,
                visibleChatDigests = emptySet(),
            )
        }

        if (appLockActiveAndLocked) {
            return NotificationPolicyDecision(
                action = NotificationSuppressionAction.ALLOW_REDACTED_SUMMARY,
                stripPreviewText = true,
                blockHeadsUpAndLockscreen = true,
                blockDirectReply = true,
                blockWearAutoMirroring = true,
                excludeFromBadgeCount = false,
                visibleChatDigests = eventDigests,
            )
        }

        return allowNormal(eventDigests)
    }

    private fun suppressCompletely() = NotificationPolicyDecision(
        action = NotificationSuppressionAction.SUPPRESS_COMPLETELY,
        stripPreviewText = true,
        blockHeadsUpAndLockscreen = true,
        blockDirectReply = true,
        blockWearAutoMirroring = true,
        excludeFromBadgeCount = true,
        visibleChatDigests = emptySet(),
    )

    private fun allowNormal(digests: Set<String>) = NotificationPolicyDecision(
        action = NotificationSuppressionAction.ALLOW_NORMAL,
        stripPreviewText = false,
        blockHeadsUpAndLockscreen = false,
        blockDirectReply = false,
        blockWearAutoMirroring = false,
        excludeFromBadgeCount = false,
        visibleChatDigests = digests,
    )
}
