package com.mbios.line

import com.mbios.line.data.schema.ConfigSchema
import com.mbios.line.xposed.ReceiptPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptPolicyTest {
    @Test
    fun classifiesAllWhatsAppJidSuffixes() {
        assertEquals(ReceiptPolicy.JidKind.STATUS, ReceiptPolicy.classifyJid("status@broadcast"))
        assertEquals(ReceiptPolicy.JidKind.GROUP, ReceiptPolicy.classifyJid("120363012345@g.us"))
        assertEquals(ReceiptPolicy.JidKind.BROADCAST, ReceiptPolicy.classifyJid("1600000000@broadcast"))
        assertEquals(ReceiptPolicy.JidKind.CONTACT, ReceiptPolicy.classifyJid("6281234567890@s.whatsapp.net"))
        assertEquals(ReceiptPolicy.JidKind.CONTACT, ReceiptPolicy.classifyJid("1234567890123@lid"))
        assertEquals(ReceiptPolicy.JidKind.UNKNOWN, ReceiptPolicy.classifyJid(""))
        assertEquals(ReceiptPolicy.JidKind.UNKNOWN, ReceiptPolicy.classifyJid(null))
    }

    @Test
    fun neverSuppressesWhenMasterSwitchDisabled() {
        val cfg = ConfigSchema.default().copy(
            masterEnabled = false,
            privacy = ConfigSchema.default().privacy!!.copy(
                hideBlueTickContacts = true,
                hideViewStatus = true,
                whoCanCallMe = "nobody",
            ),
        )
        assertFalse(ReceiptPolicy.shouldSuppressReadReceipt(cfg, "6281@s.whatsapp.net", "read", false))
        assertFalse(ReceiptPolicy.shouldSuppressReadReceipt(cfg, "status@broadcast", "read", false))
        assertFalse(ReceiptPolicy.shouldSuppressPlayedReceipt(cfg, "6281@s.whatsapp.net", false))
        assertFalse(ReceiptPolicy.shouldSuppressStatusViewReceipt(cfg))
        assertFalse(ReceiptPolicy.shouldBlockIncomingCall(cfg, isOutgoing = false))
    }

    @Test
    fun respectsPerScopeBlueSecondAndSelfSyncRules() {
        val base = ConfigSchema.default()
        val cfg = base.copy(
            masterEnabled = true,
            privacy = base.privacy!!.copy(
                hideBlueTickContacts = true,
                hideBlueTickGroups = false,
                hideSecondTickGroups = true,
                hideBlueTickBroadcasts = true,
                hideViewStatus = true,
                showBlueTickAfterReply = true,
            ),
        )
        // Contact read suppressed until replied
        assertTrue(ReceiptPolicy.shouldSuppressReadReceipt(cfg, "6281@s.whatsapp.net", "read", hasRepliedRecently = false))
        assertFalse(ReceiptPolicy.shouldSuppressReadReceipt(cfg, "6281@s.whatsapp.net", "read", hasRepliedRecently = true))
        // Self-sync never suppressed
        assertFalse(ReceiptPolicy.shouldSuppressReadReceipt(cfg, "6281@s.whatsapp.net", "read-self", hasRepliedRecently = false))
        // Group read allowed, inactive/delivery suppressed
        assertFalse(ReceiptPolicy.shouldSuppressReadReceipt(cfg, "999@g.us", "read", hasRepliedRecently = false))
        assertTrue(ReceiptPolicy.shouldSuppressReadReceipt(cfg, "999@g.us", "inactive", hasRepliedRecently = false))
        // Status view always suppressed regardless of reply state
        assertTrue(ReceiptPolicy.shouldSuppressReadReceipt(cfg, "status@broadcast", "read", hasRepliedRecently = true))
        assertTrue(ReceiptPolicy.shouldSuppressStatusViewReceipt(cfg))
        // Allowlist overrides suppression
        assertFalse(ReceiptPolicy.shouldSuppressReadReceipt(cfg, "6281@s.whatsapp.net", "read", false, allowlisted = true))
        // Played receipt matches group/contact blue tick flags
        assertTrue(ReceiptPolicy.shouldSuppressPlayedReceipt(cfg, "6281@s.whatsapp.net", false))
        assertFalse(ReceiptPolicy.shouldSuppressPlayedReceipt(cfg, "6281@s.whatsapp.net", false, playedSelfFromPeer = true))
    }

    @Test
    fun incomingCallGuardNeverBlocksOutgoingCalls() {
        val cfg = ConfigSchema.default().copy(
            masterEnabled = true,
            privacy = ConfigSchema.default().privacy!!.copy(whoCanCallMe = "nobody"),
        )
        assertTrue(ReceiptPolicy.shouldBlockIncomingCall(cfg, isOutgoing = false))
        assertFalse(ReceiptPolicy.shouldBlockIncomingCall(cfg, isOutgoing = true))
    }
}
