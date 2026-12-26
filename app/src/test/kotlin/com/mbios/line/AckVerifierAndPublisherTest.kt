package com.mbios.line

import com.mbios.line.contract.ConfigAckPayload
import com.mbios.line.contract.ConfigSnapshotContract
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.ObservedTargetInfo
import com.mbios.line.contract.TargetVersion
import com.mbios.line.contract.WpiosConfig
import com.mbios.line.data.ipc.AckVerifier
import com.mbios.line.data.ipc.ConfigPublisher
import com.mbios.line.data.ipc.PendingSnapshot
import com.mbios.line.data.ipc.PublishOutcome
import com.mbios.line.data.ipc.RemotePrefsGateway
import com.mbios.line.data.ipc.RevisionStore
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AckVerifierAndPublisherTest {
    private val nonce = "fedcba9876543210fedcba9876543210"
    private val validCaller = ObservedTargetInfo(
        packageName = TargetVersion.PACKAGE_NAME,
        versionName = TargetVersion.VERSION_NAME,
        longVersionCode = TargetVersion.LONG_VERSION_CODE,
        deviceApiLevel = 37,
        signingCertSha256List = listOf(TargetVersion.API_33_PLUS_CERT_SHA256),
    )

    private class FakeGateway(
        override val isBound: Boolean,
        override val supportsRemotePrefs: Boolean,
        private val writeOk: Boolean = true,
    ) : RemotePrefsGateway {
        var lastWrittenJson: String? = null
        override fun writeSnapshotJson(group: String, key: String, value: String): Boolean {
            if (!writeOk) return false
            lastWrittenJson = value
            return true
        }
    }

    private class SeqRevisionStore(private var rev: Long = 0L) : RevisionStore {
        override fun nextRevision(): Long = ++rev
    }

    @Test
    fun rejectsWrongCallerCertReplayAndExpiredWindow() {
        val verifier = AckVerifier()
        val cfg = WpiosConfig.default().copy(masterEnabled = true)
        val hash = ConfigSnapshotContract.computeConfigHash(cfg)
        verifier.registerPending(PendingSnapshot(1L, nonce, hash, deadlineEpochMs = 10_000L))

        val ackJson = ConfigSnapshotContract.encodeAck(
            ConfigAckPayload(
                revision = 1L,
                nonce = nonce,
                appliedHash = hash,
                processName = TargetVersion.PACKAGE_NAME,
                targetVersionName = TargetVersion.VERSION_NAME,
                targetVersionCode = TargetVersion.LONG_VERSION_CODE,
                safeModeActive = false,
                reportedAtEpochMs = 5_000L,
            ),
        )

        val badCaller = verifier.verifySubmission(arrayOf("com.evil.app"), validCaller, ackJson, 5_000L)
        assertEquals(ErrorCode.CHANNEL_ACK_INVALID_CALLER, badCaller.code)

        val badCert = verifier.verifySubmission(
            arrayOf(TargetVersion.PACKAGE_NAME),
            validCaller.copy(signingCertSha256List = listOf("0".repeat(64))),
            ackJson,
            5_000L,
        )
        assertEquals(ErrorCode.CERT_MISMATCH, badCert.code)

        val accepted = verifier.verifySubmission(arrayOf(TargetVersion.PACKAGE_NAME), validCaller, ackJson, 5_000L)
        assertTrue(accepted.accepted)

        // Pending was cleared on main process ACK; re-registering same nonce must hit replay cache.
        verifier.registerPending(PendingSnapshot(1L, nonce, hash, deadlineEpochMs = 10_000L))
        val replay = verifier.verifySubmission(arrayOf(TargetVersion.PACKAGE_NAME), validCaller, ackJson, 6_000L)
        assertFalse(replay.accepted)
        assertEquals(ErrorCode.CHANNEL_ACK_REPLAY, replay.code)

        verifier.registerPending(PendingSnapshot(2L, "0123456789abcdef0123456789abcdef", hash, deadlineEpochMs = 1_000L))
        val expired = verifier.verifySubmission(arrayOf(TargetVersion.PACKAGE_NAME), validCaller, ackJson, 2_000L)
        assertEquals(ErrorCode.CHANNEL_ACK_TIMEOUT, expired.code)
    }

    @Test
    fun acceptsSecondaryProcessAckWithoutClearingMainPending() {
        val verifier = AckVerifier()
        val cfg = WpiosConfig.default()
        val hash = ConfigSnapshotContract.computeConfigHash(cfg)
        verifier.registerPending(PendingSnapshot(3L, nonce, hash, deadlineEpochMs = 10_000L))

        val secondaryJson = ConfigSnapshotContract.encodeAck(
            ConfigAckPayload(
                revision = 3L,
                nonce = nonce,
                appliedHash = hash,
                processName = "com.whatsapp:npci",
                targetVersionName = TargetVersion.VERSION_NAME,
                targetVersionCode = TargetVersion.LONG_VERSION_CODE,
                safeModeActive = false,
                reportedAtEpochMs = 1_000L,
            ),
        )
        val mainJson = secondaryJson.replace("com.whatsapp:npci", TargetVersion.PACKAGE_NAME)

        assertTrue(verifier.verifySubmission(arrayOf(TargetVersion.PACKAGE_NAME), validCaller, secondaryJson, 1_000L).accepted)
        assertTrue(verifier.verifySubmission(arrayOf(TargetVersion.PACKAGE_NAME), validCaller, mainJson, 1_100L).accepted)
    }

    @Test
    fun rejectsBadSecondaryProcessNameAndMismatchedAckTargetVersion() {
        val verifier = AckVerifier()
        val cfg = WpiosConfig.default()
        val hash = ConfigSnapshotContract.computeConfigHash(cfg)
        verifier.registerPending(PendingSnapshot(4L, nonce, hash, deadlineEpochMs = 10_000L))

        val badProc = ConfigSnapshotContract.encodeAck(
            ConfigAckPayload(
                revision = 4L,
                nonce = nonce,
                appliedHash = hash,
                processName = "com.whatsapp:",
                targetVersionName = TargetVersion.VERSION_NAME,
                targetVersionCode = TargetVersion.LONG_VERSION_CODE,
                safeModeActive = false,
                reportedAtEpochMs = 1_000L,
            ),
        )
        assertEquals(
            ErrorCode.CHANNEL_ACK_INVALID_CALLER,
            verifier.verifySubmission(arrayOf(TargetVersion.PACKAGE_NAME), validCaller, badProc, 1_000L).code,
        )

        val badVer = ConfigSnapshotContract.encodeAck(
            ConfigAckPayload(
                revision = 4L,
                nonce = nonce,
                appliedHash = hash,
                processName = TargetVersion.PACKAGE_NAME,
                targetVersionName = "2.99.9.99",
                targetVersionCode = TargetVersion.LONG_VERSION_CODE,
                safeModeActive = false,
                reportedAtEpochMs = 1_000L,
            ),
        )
        assertEquals(
            ErrorCode.VERSION_MISMATCH,
            verifier.verifySubmission(arrayOf(TargetVersion.PACKAGE_NAME), validCaller, badVer, 1_000L).code,
        )
    }

    @Test
    fun publisherReportsUnboundRemoteMissingTimeoutAndVerifiedAck() = runTest {
        val verifier = AckVerifier()
        val cfg = WpiosConfig.default().copy(masterEnabled = true)

        val unbound = ConfigPublisher(FakeGateway(isBound = false, supportsRemotePrefs = false), verifier, revisionStore = SeqRevisionStore())
        assertEquals(
            ErrorCode.IPC_SERVICE_UNAVAILABLE,
            (unbound.publishAndAwaitAck(cfg, timeoutMs = 50L) as PublishOutcome.Failed).code,
        )

        val noRemote = ConfigPublisher(FakeGateway(isBound = true, supportsRemotePrefs = false), verifier, revisionStore = SeqRevisionStore())
        assertEquals(
            ErrorCode.IPC_REMOTE_PREFS_UNAVAILABLE,
            (noRemote.publishAndAwaitAck(cfg, timeoutMs = 50L) as PublishOutcome.Failed).code,
        )

        val timeoutPub = ConfigPublisher(FakeGateway(isBound = true, supportsRemotePrefs = true), verifier, revisionStore = SeqRevisionStore())
        assertEquals(
            ErrorCode.CHANNEL_ACK_TIMEOUT,
            (timeoutPub.publishAndAwaitAck(cfg, timeoutMs = 50L) as PublishOutcome.Failed).code,
        )

        val okGateway = FakeGateway(isBound = true, supportsRemotePrefs = true)
        val okPub = ConfigPublisher(
            serviceBridge = okGateway,
            ackVerifier = verifier,
            revisionStore = SeqRevisionStore(),
            clockMs = { 1_000L },
            nonceGenerator = { nonce },
        )
        val hash = ConfigSnapshotContract.computeConfigHash(cfg)
        val ackJson = ConfigSnapshotContract.encodeAck(
            ConfigAckPayload(
                revision = 1L,
                nonce = nonce,
                appliedHash = hash,
                processName = TargetVersion.PACKAGE_NAME,
                targetVersionName = TargetVersion.VERSION_NAME,
                targetVersionCode = TargetVersion.LONG_VERSION_CODE,
                safeModeActive = false,
                reportedAtEpochMs = 1_010L,
            ),
        )
        launch {
            kotlinx.coroutines.delay(10L)
            verifier.verifySubmission(arrayOf(TargetVersion.PACKAGE_NAME), validCaller, ackJson, 1_010L)
        }
        val outcome = okPub.publishAndAwaitAck(cfg, timeoutMs = 500L)
        assertTrue(outcome is PublishOutcome.VerifiedAck)
        assertEquals(hash, (outcome as PublishOutcome.VerifiedAck).ack.appliedHash)
    }
}
