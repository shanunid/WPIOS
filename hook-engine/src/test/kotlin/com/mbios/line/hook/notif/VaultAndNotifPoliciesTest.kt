package com.mbios.line.hook.notif

import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.WpiosConfig
import com.mbios.line.hook.AnchorResolver
import com.mbios.line.hook.ClassLookup
import com.mbios.line.hook.Clock
import com.mbios.line.hook.ExecutableDescriptor
import com.mbios.line.hook.HookHealthReporter
import com.mbios.line.hook.HookInstallContext
import com.mbios.line.hook.HookLogger
import com.mbios.line.hook.HookRegistry
import com.mbios.line.hook.RateLimiter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultAndNotifPoliciesTest {
    private val hiddenDigest = "a".repeat(64)
    private val normalDigest = "b".repeat(64)
    private val thirdDigest = "c".repeat(64)

    @Test
    fun hiddenChatNotificationsSuppressPreviewsRepliesBadgesAndWearMirroring() {
        val hiddenOnly = HiddenChatNotificationPolicy.evaluate(
            appLockActiveAndLocked = false,
            hiddenChatDigests = setOf(hiddenDigest),
            event = NotificationEventDescriptor(
                chatDigests = setOf(hiddenDigest),
                hasDirectReplyAction = true,
                mirrorsToWearOrAuto = true,
            ),
        )
        assertEquals(NotificationSuppressionAction.SUPPRESS_COMPLETELY, hiddenOnly.action)
        assertTrue(hiddenOnly.stripPreviewText)
        assertTrue(hiddenOnly.blockHeadsUpAndLockscreen)
        assertTrue(hiddenOnly.blockDirectReply)
        assertTrue(hiddenOnly.blockWearAutoMirroring)
        assertTrue(hiddenOnly.excludeFromBadgeCount)
        assertTrue(hiddenOnly.visibleChatDigests.isEmpty())

        // Mixed group summary hides the hidden chat and redacts summary text.
        val mixedSummary = HiddenChatNotificationPolicy.evaluate(
            appLockActiveAndLocked = false,
            hiddenChatDigests = setOf(hiddenDigest),
            event = NotificationEventDescriptor(chatDigests = setOf(hiddenDigest, normalDigest), isGroupSummary = true),
        )
        assertEquals(NotificationSuppressionAction.ALLOW_REDACTED_SUMMARY, mixedSummary.action)
        assertEquals(setOf(normalDigest), mixedSummary.visibleChatDigests)
        assertTrue(mixedSummary.blockDirectReply)
        assertTrue(mixedSummary.blockWearAutoMirroring)

        // When App Lock is engaged, even non-hidden chats are redacted and direct reply blocked.
        val lockedNormal = HiddenChatNotificationPolicy.evaluate(
            appLockActiveAndLocked = true,
            hiddenChatDigests = emptySet(),
            event = NotificationEventDescriptor(chatDigests = setOf(normalDigest)),
        )
        assertEquals(NotificationSuppressionAction.ALLOW_REDACTED_SUMMARY, lockedNormal.action)
        assertTrue(lockedNormal.stripPreviewText)
        assertTrue(lockedNormal.blockDirectReply)

        // Unlocked non-hidden chat behaves normally.
        val unlocked = HiddenChatNotificationPolicy.evaluate(
            appLockActiveAndLocked = false,
            hiddenChatDigests = setOf(hiddenDigest),
            event = NotificationEventDescriptor(chatDigests = setOf(normalDigest)),
        )
        assertEquals(NotificationSuppressionAction.ALLOW_NORMAL, unlocked.action)
        assertFalse(unlocked.stripPreviewText)

        // Malformed plaintext JID fails closed instead of silently bypassing hidden-chat guard.
        val malformed = HiddenChatNotificationPolicy.evaluate(
            appLockActiveAndLocked = false,
            hiddenChatDigests = setOf(hiddenDigest),
            event = NotificationEventDescriptor(chatDigests = setOf("62812@s.whatsapp.net")),
        )
        assertEquals(NotificationSuppressionAction.SUPPRESS_COMPLETELY, malformed.action)
        assertTrue(malformed.blockDirectReply)
        assertTrue(malformed.excludeFromBadgeCount)

        // Malformed hidden-chat config itself fails closed even when no valid digest remains.
        val malformedConfig = HiddenChatNotificationPolicy.evaluate(
            appLockActiveAndLocked = false,
            hiddenChatDigests = setOf("corrupted-plaintext-jid"),
            event = NotificationEventDescriptor(chatDigests = setOf(normalDigest)),
        )
        assertEquals(NotificationSuppressionAction.SUPPRESS_COMPLETELY, malformedConfig.action)

        // Unattributed event while hidden chats exist fails closed to redacted summary.
        val unattributed = HiddenChatNotificationPolicy.evaluate(
            appLockActiveAndLocked = false,
            hiddenChatDigests = setOf(hiddenDigest),
            event = NotificationEventDescriptor(chatDigests = emptySet()),
        )
        assertEquals(NotificationSuppressionAction.ALLOW_REDACTED_SUMMARY, unattributed.action)
        assertTrue(unattributed.stripPreviewText)
        assertTrue(unattributed.excludeFromBadgeCount)
    }

    @Test
    fun perContactNotificationManagerVersionsImmutableChannelsEvictsLruAndGuardsAndroid17Memory() {
        var now = 1_000L
        val manager = PerContactNotificationManager(maxActiveChannels = 2, clock = Clock { now })

        val first = manager.upsertChannel(ContactNotificationSpec(hiddenDigest, 4, true, true, "chime_1"))!!
        assertEquals(1, first.activeChannel.version)
        assertFalse(first.fellBackToLightweightLayout)

        // Updating sound/vibration rotates channel ID and retires old immutable ID.
        now += 100L
        val updated = manager.upsertChannel(ContactNotificationSpec(hiddenDigest, 3, false, true, "chime_2"))!!
        assertEquals(2, updated.activeChannel.version)
        assertNotEquals(first.activeChannel.channelId, updated.activeChannel.channelId)
        assertEquals(listOf(first.activeChannel.channelId), updated.retiredChannelIdsToDelete)

        // Add second and third contact -> oldest evicted under LRU cap.
        now += 100L
        manager.upsertChannel(ContactNotificationSpec(normalDigest, 3, true, false))
        now += 100L
        val third = manager.upsertChannel(
            ContactNotificationSpec(
                contactDigest = thirdDigest,
                importanceLevel = 4,
                vibrateEnabled = true,
                lightsEnabled = false,
                customViewBitmapBytes = PerContactNotificationManager.MAX_CUSTOM_VIEW_BITMAP_BYTES + 1,
                customViewWidthPx = 1024,
                customViewHeightPx = 1024,
            ),
        )!!
        assertEquals(2, manager.activeCount())
        assertEquals(listOf(hiddenDigest), third.evictedContactDigests)
        assertTrue(third.fellBackToLightweightLayout)
        assertNotNull(third.rejectedReason)
        assertEquals(2, manager.drainRetiredChannelIds().size)

        val badSound = manager.upsertChannel(
            ContactNotificationSpec(hiddenDigest, 3, false, false, verifiedCopiedSoundId = "../evil.ogg"),
        )!!
        assertNull(badSound.activeChannel.soundId)
        assertNotNull(badSound.rejectedReason)
    }

    @Test
    fun vaultAndNotifHookModulesStayEvidenceGatedAndAlertOnPrivacyAnchorMiss() {
        val enabled = VaultAndNotifHookModules.TRACKED_FEATURES.associate { it.key to true }
        val config = WpiosConfig.default().copy(masterEnabled = true, featureStates = enabled)
        val reporter = HookHealthReporter()
        val ctx = HookInstallContext(
            config = config,
            processName = "com.whatsapp",
            classLookup = object : ClassLookup {
                override fun findClass(name: String): Class<*>? = null
                override fun declaredExecutables(className: String): List<ExecutableDescriptor> = emptyList()
            },
            anchorResolver = AnchorResolver(),
            healthReporter = reporter,
            rateLimiter = RateLimiter(10, 10, 1000L),
            logger = object : HookLogger {
                override fun log(level: Int, tag: String, message: String, error: Throwable?) = Unit
            },
        )
        val registry = HookRegistry(VaultAndNotifHookModules.createAll())
        registry.installAll(ctx, safeModeActive = false)

        assertEquals(0, registry.activeHandleCount())
        assertTrue(reporter.hasPrivacyAlert())
        assertEquals(3, reporter.snapshotEntries().size)
    }
}
