package com.mbios.line.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class AutomationPoliciesTest {
    private val digestA = "a".repeat(64)
    private val digestB = "b".repeat(64)

    @Test
    fun e164NormalizerHandlesLocalPrefixEmergencyAndWorkProfile() {
        val local = E164Normalizer.normalizeAndBuildUrl("0812-3456-7890", defaultCountryCode = "62", prefillText = "halo dunia!", hasWorkProfile = true) as E164Result.Valid
        assertEquals("+6281234567890", local.e164)
        assertEquals("https://wa.me/6281234567890?text=halo%20dunia%21", local.waMeUrl)
        assertTrue(local.workProfileFallbackRecommended)

        val intl00 = E164Normalizer.normalizeAndBuildUrl("00 62 812 3456 7890") as E164Result.Valid
        assertEquals("+6281234567890", intl00.e164)

        val premium = E164Normalizer.normalizeAndBuildUrl("+1 900 555 1234") as E164Result.Valid
        assertTrue(premium.premiumOrTollFreeWarning)

        val emergency = E164Normalizer.normalizeAndBuildUrl("112") as E164Result.Invalid
        assertEquals(PhoneValidationError.EMERGENCY_OR_SHORT_CODE, emergency.error)

        assertTrue(E164Normalizer.normalizeAndBuildUrl("abc") is E164Result.Invalid)
        assertTrue(SelfChatHelper.buildSelfChatUrl("+628111222333") is E164Result.Valid)
    }

    @Test
    fun deleteAfterSendWaitsForAckAndHandlesExpiredRevokeWindow() {
        val unacked = DeleteAfterSendRecord("m1", DeleteScope.DELETE_FOR_EVERYONE, 5_000L, null, false, DeleteAfterSendState.QUEUED, "")
        assertEquals(DeleteAfterSendState.WAITING_SERVER_ACK, DeleteAfterSendPolicy.evaluate(unacked, 10_000L).state)

        val acked = unacked.copy(serverAckEpochMs = 1_000L, serverMessageIdPresent = true)
        assertEquals(DeleteAfterSendState.QUEUED, DeleteAfterSendPolicy.evaluate(acked, 3_000L).state)
        assertEquals(DeleteAfterSendState.READY_DELETE_FOR_EVERYONE, DeleteAfterSendPolicy.evaluate(acked, 10_000L).state)
        assertEquals(
            DeleteAfterSendState.WINDOW_EXPIRED_ME_ONLY,
            DeleteAfterSendPolicy.evaluate(acked, 1_000L + DeleteAfterSendPolicy.DEFAULT_REVOKE_WINDOW_MS + 1L).state,
        )
        assertEquals(
            DeleteAfterSendState.READY_DELETE_FOR_ME,
            DeleteAfterSendPolicy.evaluate(acked.copy(scope = DeleteScope.DELETE_FOR_ME), 10_000L).state,
        )
    }

    @Test
    fun schedulerPreventsDoubleSendHandlesRevokedExactAlarmAndAeroplanePause() {
        var now = Instant.parse("2026-12-25T10:00:00Z").toEpochMilli()
        val repo = SchedulerRepository(clock = AutomationClock { now })
        val created = repo.scheduleLocal(
            recipientDigest = digestA,
            encryptedBodyRef = "vault-ref-1",
            localDateTime = LocalDateTime.of(2026, 12, 25, 10, 5),
            zoneId = ZoneId.of("UTC"),
            permissionState = AlarmPermissionState(exactAlarmGranted = false, batteryOptimized = true, directBootUnlocked = true),
            idempotencyKey = "idem-1",
        ) as ScheduleCreateResult.Created
        assertEquals(ScheduleStrategy.WORK_MANAGER_INEXACT_FALLBACK, created.item.strategy)
        assertTrue(created.warnings.any { it.contains("SCHEDULE_EXACT_ALARM") })

        // Duplicate idempotencyKey returns existing item instead of scheduling twice.
        val dup = repo.scheduleLocal(
            recipientDigest = digestA,
            encryptedBodyRef = "vault-ref-1",
            localDateTime = LocalDateTime.of(2026, 12, 25, 10, 5),
            zoneId = ZoneId.of("UTC"),
            permissionState = AlarmPermissionState(exactAlarmGranted = false, batteryOptimized = true, directBootUnlocked = true),
            idempotencyKey = "idem-1",
        ) as ScheduleCreateResult.Created
        assertEquals(created.item.id, dup.item.id)

        // Aeroplane pauses without claiming.
        now = Instant.parse("2026-12-25T10:05:01Z").toEpochMilli()
        val paused = repo.claimForDispatch(created.item.id, aeroplaneModeActive = true, directBootUnlocked = true)
        assertTrue(paused is ScheduleClaimResult.Paused)
        assertEquals(1, repo.resumeFromAeroplaneMode())

        // Dispatch triggers once; second claim sees AWAITING_CROSS_PROCESS_ACK (double-send guard).
        var triggerCalls = 0
        val dispatched = repo.dispatchWithTrigger(created.item.id, aeroplaneModeActive = false, directBootUnlocked = true) {
            triggerCalls++
            CrossProcessSendResult.DispatchedAwaitingAck
        }
        assertEquals(ScheduledMessageStatus.AWAITING_CROSS_PROCESS_ACK, dispatched?.status)
        assertEquals(1, triggerCalls)
        assertTrue(repo.claimForDispatch(created.item.id, aeroplaneModeActive = false, directBootUnlocked = true) is ScheduleClaimResult.AlreadyHandled)
        assertFalse(repo.confirmCrossProcessAck(created.item.id, "wrong-token"))
        assertTrue(repo.confirmCrossProcessAck(created.item.id, dispatched?.claimToken.orEmpty()))
        assertEquals(ScheduledMessageStatus.SENT, repo.get(created.item.id)?.status)
    }

    @Test
    fun autoReplyGuardsExclusionsCooldownLoopStormAndRedos() {
        var now = 1_000_000L
        val engine = AutoReplyEngine(
            clock = AutomationClock { now },
            maxPerContactPerHour = 2,
            maxGlobalPerHour = 10,
            maxBurstPerMinute = 5,
            maxMessageAgeMs = 120_000L,
            maxConsecutiveRepliesPerSender = 3,
        )
        val rule = AutoReplyRule("r1", AutoReplyMatchMode.BOUNDED_WILDCARD, "halo*admin", "Saya sedang sibuk", cooldownSeconds = 30)

        // Safe wildcard rejects > 8 stars & matches normal wildcard quickly.
        assertFalse(SafePatternMatcher.isPatternSafe(AutoReplyMatchMode.BOUNDED_WILDCARD, "*".repeat(9)))
        assertTrue(SafePatternMatcher.matches(AutoReplyMatchMode.BOUNDED_WILDCARD, "halo*admin", "halo kak admin"))

        val base = IncomingAutoReplyEvent(
            senderDigest = digestA,
            chatKind = AutoReplyChatKind.DIRECT_CONTACT,
            bodyText = "halo admin",
            messageTimestampEpochMs = now,
        )
        assertTrue(engine.evaluateAndRecord(listOf(rule), base.copy(isHiddenChat = true)) is AutoReplyDecision.Skip)
        assertTrue(engine.evaluateAndRecord(listOf(rule), base.copy(isSelf = true)) is AutoReplyDecision.Skip)
        assertTrue(engine.evaluateAndRecord(listOf(rule), base.copy(isAeroplaneModeActive = true)) is AutoReplyDecision.Skip)
        assertTrue(engine.evaluateAndRecord(listOf(rule), base.copy(messageTimestampEpochMs = now - 300_000L)) is AutoReplyDecision.Skip)

        val first = engine.evaluateAndRecord(listOf(rule), base)
        assertTrue(first is AutoReplyDecision.Reply)

        // Cooldown suppresses immediate repeat.
        assertTrue(engine.evaluateAndRecord(listOf(rule), base) is AutoReplyDecision.Skip)

        // Echoing our own reply text trips loop circuit breaker.
        now += 35_000L
        val echo = engine.evaluateAndRecord(listOf(rule), base.copy(bodyText = "Saya sedang sibuk", messageTimestampEpochMs = now))
        assertTrue(echo is AutoReplyDecision.TripLoopBreaker)
        assertTrue(engine.evaluateAndRecord(listOf(rule), base.copy(messageTimestampEpochMs = now)) is AutoReplyDecision.Skip)

        // Another sender still hits normal cap when global allows.
        val other = engine.evaluateAndRecord(listOf(rule), base.copy(senderDigest = digestB, messageTimestampEpochMs = now))
        assertTrue(other is AutoReplyDecision.Reply)
    }

    @Test
    fun stickerParserAndPackStoreValidateMagicBytesDimensionsAndCaps() {
        val trayBytes = makeVp8xWebp(width = 96, height = 96, animated = false)
        val stickerBytes = makeVp8xWebp(width = 512, height = 512, animated = false)
        val parsed = WebpHeaderParser.parse(stickerBytes)
        assertNotNull(parsed)
        assertEquals(512, parsed?.width)
        assertEquals(512, parsed?.height)
        assertFalse(parsed?.isAnimated ?: true)
        assertNull(WebpHeaderParser.parse("not-a-webp".encodeToByteArray()))

        val store = StickerPackStore()
        val validPack = StickerPackInput(
            packId = "wpios_pack_1",
            name = "Clean Icons",
            publisher = "WPIOS",
            imageDataVersion = "1",
            trayIconFileName = "tray.webp",
            trayIconBytes = trayBytes,
            animatedPack = false,
            stickers = listOf(
                StickerAssetInput("s1.webp", stickerBytes, listOf("😀")),
                StickerAssetInput("s2.webp", stickerBytes, listOf("👍")),
                StickerAssetInput("s3.webp", stickerBytes, listOf("✨")),
            ),
        )
        assertTrue(store.register(validPack) is StickerPackValidationResult.Valid)

        val spoofed = validPack.copy(
            packId = "bad_pack",
            stickers = validPack.stickers.mapIndexed { idx, s -> if (idx == 0) s.copy(bytes = ByteArray(40)) else s },
        )
        assertTrue(store.validate(spoofed) is StickerPackValidationResult.Invalid)
    }

    @Test
    fun avatarMediaCalibrationAndStatusSplitterEnforceHonestBounds() {
        val search = AvatarIntentHelper.buildWebSearchIntent("minimal cat icon") as AvatarIntentResult.ExternalHttpsUrl
        assertTrue(search.url.startsWith("https://"))
        assertTrue(search.url.contains("minimal%20cat%20icon"))
        assertTrue(AvatarIntentHelper.buildWebSearchIntent("intent://evil/#Intent") is AvatarIntentResult.Rejected)
        assertTrue(AvatarIntentHelper.buildWebSearchIntent("http://example.com") is AvatarIntentResult.Rejected)

        val within = MediaLimitPolicy.assess(requestedBatchCount = 90, requestedVideoMb = 50)
        assertEquals(MediaCalibrationOutcome.WITHIN_OFFICIAL_BASELINE, within.outcome)
        val exceeds = MediaLimitPolicy.assess(requestedBatchCount = 120, requestedVideoMb = 150)
        assertEquals(MediaCalibrationOutcome.EXCEEDS_OFFICIAL_SERVER_CAP, exceeds.outcome)
        assertEquals(100, exceeds.effectiveBatchCount)
        assertEquals(100, exceeds.effectiveVideoMb)

        assertTrue(StatusSplitterPlan.checkTextStatus("a".repeat(250)).withinTarget250)
        assertFalse(StatusSplitterPlan.checkTextStatus("a".repeat(251)).withinTarget250)

        assertTrue(
            StatusSplitterPlan.planVideo("j1", 90_000L, 10_000_000L, "video/avc", 500_000_000L, 100_000_000L, autoSplitEnabled = false)
                is StatusSplitterResult.DirectUpload,
        )
        val split = StatusSplitterPlan.planVideo("j2", 250_000L, 40_000_000L, "video/avc", 500_000_000L, 100_000_000L, autoSplitEnabled = true)
            as StatusSplitterResult.SplitPlanned
        assertEquals(3, split.segments.size)
        assertEquals(3, split.tempCleanupPaths.size)
        assertTrue(
            StatusSplitterPlan.planVideo("j3", 421_000L, 40_000_000L, "video/avc", 500_000_000L, 100_000_000L, autoSplitEnabled = true)
                is StatusSplitterResult.Rejected,
        )
    }

    @Test
    fun regressionChecksForUnicodeDigitsPatternEdgeCasesWebpPolyglotAvatarAndSchedulerSafety() {
        // Unicode digits normalize to ASCII for wa.me and emergency blocking.
        val arabicLocal = E164Normalizer.normalizeAndBuildUrl("٠٨١٢٣٤٥٦٧٨٩٠", defaultCountryCode = "62") as E164Result.Valid
        assertEquals("+6281234567890", arabicLocal.e164)
        assertEquals("https://wa.me/6281234567890", arabicLocal.waMeUrl)
        val arabicEmergency = E164Normalizer.normalizeAndBuildUrl("١١٢") as E164Result.Invalid
        assertEquals(PhoneValidationError.EMERGENCY_OR_SHORT_CODE, arabicEmergency.error)

        // Blank patterns rejected and long wildcard matches succeed without step-cap false negative.
        assertFalse(SafePatternMatcher.isPatternSafe(AutoReplyMatchMode.CONTAINS, "   "))
        assertTrue(SafePatternMatcher.matches(AutoReplyMatchMode.BOUNDED_WILDCARD, "*" + "a".repeat(60) + "b", "a".repeat(2000) + "b"))

        // Auto-reply echo breaker is sender-scoped and rejects far-future timestamps.
        var now = 1_000_000L
        val engine = AutoReplyEngine(clock = AutomationClock { now }, maxPerContactPerHour = 5, maxGlobalPerHour = 20, maxBurstPerMinute = 10)
        val rule = AutoReplyRule("r1", AutoReplyMatchMode.CONTAINS, "halo", "ok", cooldownSeconds = 10)
        val evA = IncomingAutoReplyEvent(digestA, AutoReplyChatKind.DIRECT_CONTACT, "halo", now)
        assertTrue(engine.evaluateAndRecord(listOf(rule), evA) is AutoReplyDecision.Reply)
        assertTrue(engine.evaluateAndRecord(listOf(rule), evA.copy(messageTimestampEpochMs = now + 10 * 60_000L)) is AutoReplyDecision.Skip)
        now += 15_000L
        // Unrelated sender sending "ok" does not falsely trip the loop breaker.
        assertTrue(engine.evaluateAndRecord(listOf(rule), evA.copy(senderDigest = digestB, bodyText = "ok", messageTimestampEpochMs = now)) is AutoReplyDecision.Skip)

        // Avatar search blocks scheme smuggling without //.
        assertTrue(AvatarIntentHelper.buildWebSearchIntent("intent:#Intent;package=evil;end") is AvatarIntentResult.Rejected)
        assertTrue(AvatarIntentHelper.buildWebSearchIntent("file:/etc/passwd") is AvatarIntentResult.Rejected)
        assertTrue(AvatarIntentHelper.buildWebSearchIntent("foo https://evil.com") is AvatarIntentResult.Rejected)
        assertTrue(AvatarIntentHelper.buildWebSearchIntent("//evil.com") is AvatarIntentResult.Rejected)

        // WebP parser rejects header-only stub and trailing polyglot bytes.
        assertNull(WebpHeaderParser.parse(ByteArray(30)))
        val validStatic = makeVp8xWebp(width = 512, height = 512, animated = false)
        assertNull(WebpHeaderParser.parse(validStatic + "PK\u0003\u0004evil".encodeToByteArray()))
        val validAnim = makeVp8xWebp(width = 512, height = 512, animated = true)
        assertTrue(WebpHeaderParser.parse(validAnim)?.isAnimated == true)

        // Scheduler refuses premature claim and does not deadlock when trigger reads repo.
        var schedNow = Instant.parse("2026-12-25T10:00:00Z").toEpochMilli()
        val repo = SchedulerRepository(clock = AutomationClock { schedNow })
        val item = (repo.scheduleLocal(
            recipientDigest = digestA,
            encryptedBodyRef = "vault-ref-2",
            localDateTime = LocalDateTime.of(2026, 12, 25, 10, 5),
            zoneId = ZoneId.of("UTC"),
            permissionState = AlarmPermissionState(exactAlarmGranted = true, batteryOptimized = false, directBootUnlocked = true),
            idempotencyKey = "idem-2",
        ) as ScheduleCreateResult.Created).item
        assertTrue(repo.claimForDispatch(item.id, aeroplaneModeActive = false, directBootUnlocked = true) is ScheduleClaimResult.Paused)
        schedNow = Instant.parse("2026-12-25T10:05:01Z").toEpochMilli()
        val dispatched = repo.dispatchWithTrigger(item.id, aeroplaneModeActive = false, directBootUnlocked = true) { claimed ->
            assertEquals(ScheduledMessageStatus.CLAIMED, repo.get(claimed.id)?.status)
            CrossProcessSendResult.DispatchedAwaitingAck
        }
        assertEquals(ScheduledMessageStatus.AWAITING_CROSS_PROCESS_ACK, dispatched?.status)
    }

    private fun makeVp8xWebp(width: Int, height: Int, animated: Boolean): ByteArray {
        val payload = if (animated) {
            // ANIM (8 + 6 = 14) + ANMF (8 + 16 = 24)
            ByteArray(38).also { p ->
                "ANIM".encodeToByteArray().copyInto(p, 0)
                writeU32LE(p, 4, 6L)
                "ANMF".encodeToByteArray().copyInto(p, 14)
                writeU32LE(p, 18, 16L)
            }
        } else {
            // VP8L (8 + 6 = 14)
            ByteArray(14).also { p ->
                "VP8L".encodeToByteArray().copyInto(p, 0)
                writeU32LE(p, 4, 6L)
                p[8] = 0x2F
            }
        }
        val bytes = ByteArray(30 + payload.size)
        "RIFF".encodeToByteArray().copyInto(bytes, 0)
        writeU32LE(bytes, 4, (bytes.size - 8).toLong())
        "WEBP".encodeToByteArray().copyInto(bytes, 8)
        "VP8X".encodeToByteArray().copyInto(bytes, 12)
        writeU32LE(bytes, 16, 10L)
        bytes[20] = if (animated) 0x02 else 0x00
        writeU24LE(bytes, 24, width - 1)
        writeU24LE(bytes, 27, height - 1)
        payload.copyInto(bytes, 30)
        return bytes
    }

    private fun writeU24LE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 2] = ((value ushr 16) and 0xFF).toByte()
    }

    private fun writeU32LE(buf: ByteArray, offset: Int, value: Long) {
        buf[offset] = (value and 0xFFL).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFFL).toByte()
        buf[offset + 2] = ((value ushr 16) and 0xFFL).toByte()
        buf[offset + 3] = ((value ushr 24) and 0xFFL).toByte()
    }
}
