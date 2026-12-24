package com.mbios.line.xposed

import com.mbios.line.data.schema.ConfigSchema

/**
 * Pure-Kotlin JID classifier and receipt suppression policy.
 * Grounded in WhatsApp JID suffix conventions (@s.whatsapp.net, @lid, @g.us, @broadcast).
 * Contains zero Android/libxposed dependencies so it is exhaustively unit-testable.
 */
object ReceiptPolicy {
    const val STATUS_BROADCAST_JID = "status@broadcast"

    enum class JidKind {
        STATUS,
        GROUP,
        BROADCAST,
        CONTACT,
        UNKNOWN,
    }

    fun classifyJid(rawJid: String?): JidKind {
        val jid = rawJid?.trim()?.lowercase().orEmpty()
        if (jid.isEmpty()) return JidKind.UNKNOWN
        return when {
            jid == STATUS_BROADCAST_JID -> JidKind.STATUS
            jid.endsWith("@g.us") -> JidKind.GROUP
            jid.endsWith("@broadcast") -> JidKind.BROADCAST
            jid.endsWith("@s.whatsapp.net") || jid.endsWith("@lid") -> JidKind.CONTACT
            else -> JidKind.UNKNOWN
        }
    }

    /**
     * Evaluates whether an outgoing SendReadReceiptJob should be suppressed.
     * Never suppresses if master switch is disabled or if receipt is a local self-sync ("read-self")
     * when the user only hid remote blue ticks.
     */
    fun shouldSuppressReadReceipt(
        config: ConfigSchema,
        rawJid: String?,
        receiptClass: String?,
        hasRepliedRecently: Boolean,
        allowlisted: Boolean = false,
    ): Boolean {
        val norm = config.normalized()
        if (norm.masterEnabled != true) return false
        val priv = norm.privacy ?: return false
        if (allowlisted) return false

        val cls = receiptClass?.trim()?.lowercase().orEmpty()
        val isSelfSync = cls == "read-self"
        if (isSelfSync) return false

        val kind = classifyJid(rawJid)
        if (kind == JidKind.STATUS || cls == "status") {
            return priv.hideViewStatus == true
        }

        if (hasRepliedRecently && priv.showBlueTickAfterReply == true) {
            return false
        }

        val isInactiveOrDelivered = cls == "inactive" || cls.isEmpty() || cls == "delivery"
        return when (kind) {
            JidKind.CONTACT -> {
                priv.hideBlueTickContacts == true ||
                    (isInactiveOrDelivered && priv.hideSecondTickContacts == true)
            }
            JidKind.GROUP -> {
                priv.hideBlueTickGroups == true ||
                    (isInactiveOrDelivered && priv.hideSecondTickGroups == true)
            }
            JidKind.BROADCAST -> {
                priv.hideBlueTickBroadcasts == true ||
                    (isInactiveOrDelivered && priv.hideSecondTickBroadcasts == true)
            }
            JidKind.UNKNOWN -> false
            JidKind.STATUS -> priv.hideViewStatus == true
        }
    }

    /**
     * Evaluates whether a voice-note / media played receipt (SendPlayedReceiptJobV2) should be dropped.
     */
    fun shouldSuppressPlayedReceipt(
        config: ConfigSchema,
        toRawJid: String?,
        hasRepliedRecently: Boolean,
        playedSelfFromPeer: Boolean = false,
    ): Boolean {
        val norm = config.normalized()
        if (norm.masterEnabled != true || playedSelfFromPeer) return false
        val priv = norm.privacy ?: return false
        if (hasRepliedRecently && priv.showBlueTickAfterReply == true) return false

        return when (classifyJid(toRawJid)) {
            JidKind.STATUS -> priv.hideViewStatus == true
            JidKind.GROUP -> priv.hideBlueTickGroups == true
            JidKind.BROADCAST -> priv.hideBlueTickBroadcasts == true
            JidKind.CONTACT -> priv.hideBlueTickContacts == true
            JidKind.UNKNOWN -> false
        }
    }

    /**
     * Evaluates whether an outgoing delivery receipt (double grey tick via X.12s.A0e / A0f)
     * should be suppressed.
     */
    fun shouldSuppressDeliveryReceipt(config: ConfigSchema, rawJid: String?): Boolean {
        val norm = config.normalized()
        if (norm.masterEnabled != true) return false
        val priv = norm.privacy ?: return false
        return when (classifyJid(rawJid)) {
            JidKind.CONTACT -> priv.hideSecondTickContacts == true
            JidKind.GROUP -> priv.hideSecondTickGroups == true
            JidKind.BROADCAST, JidKind.STATUS -> priv.hideSecondTickBroadcasts == true
            JidKind.UNKNOWN -> false
        }
    }

    /**
     * Evaluates whether an incoming revoke (delete-for-everyone via X.1CK.A02) should be ignored.
     * Never blocks the user's own revokes (`fromMe == true`).
     */
    fun shouldSuppressRevoke(
        config: ConfigSchema,
        rawJid: String?,
        fromMe: Boolean,
    ): Boolean {
        if (fromMe) return false
        val norm = config.normalized()
        if (norm.masterEnabled != true) return false
        val priv = norm.privacy ?: return false
        return if (classifyJid(rawJid) == JidKind.STATUS) {
            priv.antiDeleteStatus == true
        } else {
            priv.antiDeleteMessages == true
        }
    }

    /**
     * Evaluates whether newsletter/channel status view receipts should be suppressed.
     */
    fun shouldSuppressStatusViewReceipt(config: ConfigSchema): Boolean {
        val norm = config.normalized()
        return norm.masterEnabled == true && norm.privacy?.hideViewStatus == true
    }

    /**
     * Checks whether incoming VoIP call UI should be blocked based on whoCanCallMe policy.
     */
    fun shouldBlockIncomingCall(config: ConfigSchema, isOutgoing: Boolean): Boolean {
        if (isOutgoing) return false
        val norm = config.normalized()
        if (norm.masterEnabled != true) return false
        return norm.privacy?.whoCanCallMe == "nobody"
    }
}
