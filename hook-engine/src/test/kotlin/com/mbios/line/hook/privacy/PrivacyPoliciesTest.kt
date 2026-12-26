package com.mbios.line.hook.privacy

import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.HookStatus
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
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyPoliciesTest {
    private val digestA = "a".repeat(64)
    private val digestB = "b".repeat(64)

    @Test
    fun receiptPolicyCoversAllScopesAndBlueTickAfterReplyOrdering() {
        var now = 1_000_000L
        val tracker = RepliedJidTracker(maxEntries = 2, ttlMs = 10_000L, clock = Clock { now })
        val config = PrivacyConfig(
            masterEnabled = true,
            hideBlueTickScopes = setOf(ChatScope.DIRECT, ChatScope.GROUP, ChatScope.BROADCAST),
            hideSecondTickScopes = setOf(ChatScope.DIRECT, ChatScope.BROADCAST),
            blueTickAfterReply = true,
            hideViewStatus = true,
            hideTypingAndRecording = true,
            hideOnline = true,
            disableForwardTag = true,
        )

        // Before reply: all message scopes suppressed; status suppressed independently.
        assertEquals(
            ReceiptDecision.SUPPRESS_BLUE_TICK,
            ReceiptPolicy.evaluateReadReceipt(config, ChatScope.DIRECT, digestA, tracker),
        )
        assertEquals(
            ReceiptDecision.SUPPRESS_BLUE_TICK,
            ReceiptPolicy.evaluateReadReceipt(config, ChatScope.GROUP, digestA, tracker),
        )
        assertEquals(
            ReceiptDecision.SUPPRESS_BLUE_TICK,
            ReceiptPolicy.evaluateReadReceipt(config, ChatScope.BROADCAST, digestA, tracker),
        )
        assertEquals(
            ReceiptDecision.SUPPRESS_STATUS_VIEW,
            ReceiptPolicy.evaluateReadReceipt(config, ChatScope.STATUS, digestA, tracker),
        )

        // After reply: DIRECT and GROUP unlock, BROADCAST and STATUS stay suppressed.
        tracker.markRepliedDigest(digestA)
        assertEquals(
            ReceiptDecision.ALLOW_AFTER_REPLY,
            ReceiptPolicy.evaluateReadReceipt(config, ChatScope.DIRECT, digestA, tracker),
        )
        assertEquals(
            ReceiptDecision.ALLOW_AFTER_REPLY,
            ReceiptPolicy.evaluateReadReceipt(config, ChatScope.GROUP, digestA, tracker),
        )
        assertEquals(
            ReceiptDecision.SUPPRESS_BLUE_TICK,
            ReceiptPolicy.evaluateReadReceipt(config, ChatScope.BROADCAST, digestA, tracker),
        )
        assertEquals(
            ReceiptDecision.SUPPRESS_STATUS_VIEW,
            ReceiptPolicy.evaluateReadReceipt(config, ChatScope.STATUS, digestA, tracker),
        )

        // Delivery receipt scopes & typing/online/forward tag.
        assertEquals(ReceiptDecision.SUPPRESS_SECOND_TICK_RETRY_RISK, ReceiptPolicy.evaluateDeliveryReceipt(config, ChatScope.DIRECT))
        assertEquals(ReceiptDecision.ALLOW, ReceiptPolicy.evaluateDeliveryReceipt(config, ChatScope.GROUP))
        assertEquals(PresenceDecision.SUPPRESS_ONLINE, ReceiptPolicy.evaluatePresence(config, PresenceSignalKind.ONLINE))
        assertEquals(PresenceDecision.SUPPRESS_TYPING_OR_RECORDING, ReceiptPolicy.evaluatePresence(config, PresenceSignalKind.COMPOSING_TEXT))
        assertEquals(PresenceDecision.SUPPRESS_TYPING_OR_RECORDING, ReceiptPolicy.evaluatePresence(config, PresenceSignalKind.RECORDING_AUDIO))
        assertTrue(ReceiptPolicy.evaluateForwardTag(config).stripClientTag)
        assertTrue(ReceiptPolicy.evaluateForwardTag(config).serverMayRestamp)

        // Persistence + TTL expiry + malformed line rejection.
        val encoded = tracker.serialize()
        val restored = RepliedJidTracker(maxEntries = 2, ttlMs = 10_000L, clock = Clock { now + 5_000L })
        restored.restore("$encoded\nnot-a-digest:123\n$digestB:${now + 999_999_999L}")
        assertTrue(restored.hasRepliedDigest(digestA))
        assertFalse(restored.hasRepliedDigest(digestB))
        now += 15_000L
        assertFalse(tracker.hasRepliedDigest(digestA))
    }

    @Test
    fun lastSeenModesRespectPerContactAllowlistAndMasterSwitch() {
        val allowOnly = PrivacyConfig(
            masterEnabled = true,
            freezeLastSeen = true,
            lastSeenMode = LastSeenMode.ALLOW_ONLY_ALLOWLISTED,
            perContactDigestAllowlist = setOf(digestA),
        )
        assertFalse(LastSeenPolicy.evaluate(allowOnly, digestA).suppressOutgoingUpdate)
        assertTrue(LastSeenPolicy.evaluate(allowOnly, digestB).suppressOutgoingUpdate)

        val freezeOnly = allowOnly.copy(lastSeenMode = LastSeenMode.FREEZE_ONLY_ALLOWLISTED)
        assertTrue(LastSeenPolicy.evaluate(freezeOnly, digestA).suppressOutgoingUpdate)
        assertFalse(LastSeenPolicy.evaluate(freezeOnly, digestB).suppressOutgoingUpdate)

        val disabledMaster = allowOnly.copy(masterEnabled = false)
        assertFalse(LastSeenPolicy.evaluate(disabledMaster, digestB).suppressOutgoingUpdate)
    }

    @Test
    fun antiRevokeDistinguishesEditRevokeViewOnceAndIsolatesHiddenChats() {
        val cfg = PrivacyConfig(masterEnabled = true, antiRevokeMessages = true, antiRevokeKeepViewOnce = false)
        assertEquals(RevokeHandlingDecision.UPDATE_EXISTING_AS_EDITED, AntiRevokePolicy.evaluate(cfg, MessageEventKind.EDIT, isHiddenChat = false))
        assertEquals(RevokeHandlingDecision.PRESERVE_REVOKED_MARKER, AntiRevokePolicy.evaluate(cfg, MessageEventKind.REVOKE_EVERYONE, isHiddenChat = false))
        assertEquals(RevokeHandlingDecision.HONOR_LOCAL_DELETE, AntiRevokePolicy.evaluate(cfg, MessageEventKind.REVOKE_LOCAL, isHiddenChat = false))
        assertEquals(RevokeHandlingDecision.DO_NOT_RETAIN_VIEW_ONCE, AntiRevokePolicy.evaluate(cfg, MessageEventKind.VIEW_ONCE, isHiddenChat = false))
        assertEquals(RevokeHandlingDecision.BLOCKED_HIDDEN_CHAT_ISOLATION, AntiRevokePolicy.evaluate(cfg, MessageEventKind.REVOKE_EVERYONE, isHiddenChat = true))
        assertEquals(RevokeHandlingDecision.BLOCKED_HIDDEN_CHAT_ISOLATION, AntiRevokePolicy.evaluate(cfg.copy(antiRevokeKeepViewOnce = true), MessageEventKind.VIEW_ONCE, isHiddenChat = true))
    }

    @Test
    fun archiveQuotaEvictsExpiredAndOldestAndBlocksHiddenRecords() {
        var now = 10_000L
        val quota = ArchiveQuotaPolicy(maxEntries = 2, maxTotalBytes = 100L, ttlMs = 5_000L, clock = Clock { now })

        val hidden = quota.admit(ArchivedRecord("h1", digestA, now, 10L, isHiddenChat = true))
        assertFalse(hidden.admitted)

        assertTrue(quota.admit(ArchivedRecord("r1", digestA, 10_000L, 40L, isHiddenChat = false)).admitted)
        assertTrue(quota.admit(ArchivedRecord("r2", digestB, 11_000L, 40L, isHiddenChat = false)).admitted)
        val r3 = quota.admit(ArchivedRecord("r3", digestA, 12_000L, 40L, isHiddenChat = false))
        assertTrue(r3.admitted)
        assertEquals(listOf("r1"), r3.evictedIds)
        assertEquals(80L, quota.currentBytes())

        // Purging by chat digest removes only matching chat.
        assertEquals(listOf("r3"), quota.purgeByChatDigest(digestA))
        assertEquals(1, quota.count())

        // TTL expiry clears stale item.
        now = 20_000L
        assertEquals(0, quota.count())
        assertEquals(0L, quota.currentBytes())
    }

    @Test
    fun statusSaverRejectsHiddenMimeAndSizeViolations() {
        val valid = StatusArchiveMetadata("1", digestA, digestB, "image/webp", 1000L, 5000L, 2048L, isHiddenChat = false)
        assertTrue(StatusSaverExportPolicy.planExport(valid) is StatusExportPlan.Allowed)
        assertTrue(StatusSaverExportPolicy.planExport(valid.copy(isHiddenChat = true)) is StatusExportPlan.Rejected)
        assertTrue(StatusSaverExportPolicy.planExport(valid.copy(isHiddenChat = true), explicitVaultUnlocked = true) is StatusExportPlan.Allowed)
        assertTrue(StatusSaverExportPolicy.planExport(valid.copy(mimeType = "application/octet-stream")) is StatusExportPlan.Rejected)
        assertTrue(StatusSaverExportPolicy.planExport(valid.copy(statusIdDigest = "../evil")) is StatusExportPlan.Rejected)
    }

    @Test
    fun callGuardAeroplaneAndGalleryHideRespectPrecedenceAndRollback() {
        val cfg = PrivacyConfig(
            masterEnabled = true,
            whoCanCallMeEnabled = true,
            callPolicyMode = CallPolicyMode.ALLOWLIST_ONLY,
            callRejectInsteadOfDrop = false,
            perContactDigestAllowlist = setOf(digestA),
            aeroplaneMode = true,
        )
        assertEquals(CallAction.ALLOW, CallGuardPolicy.evaluateIncomingCall(cfg, digestB, isSavedContact = false, isEmergencyOrSystemCall = true).action)
        assertEquals(CallAction.ALLOW, CallGuardPolicy.evaluateIncomingCall(cfg, digestB, isSavedContact = false, isAlreadyConnectedCall = true).action)
        assertEquals(CallAction.ALLOW, CallGuardPolicy.evaluateIncomingCall(cfg, digestA, isSavedContact = false).action)
        assertEquals(CallAction.SILENT_DROP, CallGuardPolicy.evaluateIncomingCall(cfg, digestB, isSavedContact = true).action)
        assertEquals(CallAction.REJECT, CallGuardPolicy.evaluateIncomingCall(cfg.copy(callRejectInsteadOfDrop = true), digestB, isSavedContact = true).action)

        // Aeroplane preserves local IPC/loopback and warns Cronet bypass & automation pause.
        assertEquals(AeroplaneDecisionKind.ALLOW_LOCAL_IPC, AeroplanePolicy.evaluateRequest(cfg, isControllerIpc = true, isLoopback = false).kind)
        val blocked = AeroplanePolicy.evaluateRequest(cfg, isControllerIpc = false, isLoopback = false)
        assertEquals(AeroplaneDecisionKind.BLOCK_JVM_REQUEST, blocked.kind)
        assertTrue(blocked.nativeCronetBypassPossible)
        assertTrue(AeroplanePolicy.shouldPauseAutomation(cfg))

        // Gallery hide rejects traversal/outside dirs and produces exact rollback.
        assertTrue(GalleryHidePolicy.buildPlan(hide = true, targetDirs = setOf("DCIM/Camera")) is GalleryHidePlanResult.Rejected)
        assertTrue(GalleryHidePolicy.buildPlan(hide = true, targetDirs = setOf("WhatsApp/Media/../DCIM")) is GalleryHidePlanResult.Rejected)
        val plan = GalleryHidePolicy.buildPlan(hide = true, targetDirs = setOf("WhatsApp/Media/WhatsApp Images")) as GalleryHidePlanResult.Ready
        val rollback = GalleryHidePolicy.buildRollbackPlan(plan.actions)
        assertEquals(NomediaOperation.REMOVE_NOMEDIA, rollback.single().operation)
    }

    @Test
    fun all14PrivacyHookModulesRemainUnverifiedWithZeroFabricatedAnchors() {
        val enabledFeatures = PrivacyHookModules.TRACKED_FEATURES.associate { it.key to true }
        val config = WpiosConfig.default().copy(masterEnabled = true, featureStates = enabledFeatures)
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
        val modules = PrivacyHookModules.createAll()
        assertEquals(14, modules.size)
        val registry = HookRegistry(modules)
        registry.installAll(ctx, safeModeActive = false)

        // Never claim ACTIVE or fabricate handles for unverified WhatsApp anchors.
        assertEquals(0, registry.activeHandleCount())
        assertTrue(reporter.hasPrivacyAlert())
        val state = PrivacyHealthSnapshotBuilder.build(config, reporter)
        assertEquals(14, state.count)
        assertTrue(state.hasActiveLeakRisk)
        assertTrue(state.features.all { it.status == HookStatus.UNVERIFIED_ANCHOR || it.status == HookStatus.DEGRADED })
    }

    @Test
    fun regressionChecksForStandaloneBlueTickAfterReplyUppercaseAllowlistOverflowAndAuthorDigest() {
        var now = 10_000L
        val tracker = RepliedJidTracker(maxEntries = 2, ttlMs = 10_000L, clock = Clock { now })
        val replyOnlyCfg = PrivacyConfig(
            masterEnabled = true,
            hideBlueTickScopes = emptySet(),
            blueTickAfterReply = true,
        )
        assertEquals(
            ReceiptDecision.SUPPRESS_BLUE_TICK,
            ReceiptPolicy.evaluateReadReceipt(replyOnlyCfg, ChatScope.DIRECT, digestA, tracker),
        )
        assertEquals(
            ReceiptDecision.ALLOW,
            ReceiptPolicy.evaluateReadReceipt(replyOnlyCfg, ChatScope.BROADCAST, digestA, tracker),
        )
        tracker.markRepliedDigest(digestA)
        assertEquals(
            ReceiptDecision.ALLOW_AFTER_REPLY,
            ReceiptPolicy.evaluateReadReceipt(replyOnlyCfg, ChatScope.DIRECT, digestA, tracker),
        )

        val upperAllowlist = PrivacyConfig(
            masterEnabled = true,
            freezeLastSeen = true,
            lastSeenMode = LastSeenMode.FREEZE_ONLY_ALLOWLISTED,
            whoCanCallMeEnabled = true,
            callPolicyMode = CallPolicyMode.ALLOWLIST_ONLY,
            perContactDigestAllowlist = setOf(digestA.uppercase()),
        )
        assertTrue(LastSeenPolicy.evaluate(upperAllowlist, digestA).suppressOutgoingUpdate)
        assertEquals(CallAction.ALLOW, CallGuardPolicy.evaluateIncomingCall(upperAllowlist, digestA, isSavedContact = false).action)

        // Overflow-safe ArchiveQuotaPolicy with Long.MAX_VALUE cap.
        val hugeCap = ArchiveQuotaPolicy(maxEntries = 2, maxTotalBytes = Long.MAX_VALUE, ttlMs = 5_000L, clock = Clock { now })
        assertTrue(hugeCap.admit(ArchivedRecord("big1", digestA, now, Long.MAX_VALUE - 10L, isHiddenChat = false)).admitted)
        val big2 = hugeCap.admit(ArchivedRecord("big2", digestB, now, 20L, isHiddenChat = false))
        assertTrue(big2.admitted)
        assertEquals(listOf("big1"), big2.evictedIds)

        // StatusSaverExportPolicy rejects plaintext JID in authorDigest and blank recordId.
        val badAuthor = StatusArchiveMetadata("1", "628123@s.whatsapp.net", digestB, "image/webp", 1000L, 5000L, 2048L, isHiddenChat = false)
        assertTrue(StatusSaverExportPolicy.planExport(badAuthor) is StatusExportPlan.Rejected)
        assertTrue(StatusSaverExportPolicy.planExport(badAuthor.copy(recordId = " ", authorDigest = digestA)) is StatusExportPlan.Rejected)
    }
}
