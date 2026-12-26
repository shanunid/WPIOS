package com.mbios.line.contract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigSnapshotContractTest {
    private val validNonce = "a1b2c3d4e5f60718293a4b5c6d7e8f90"

    @Test
    fun roundTripEncodeDecodeAndAckVerification() {
        val cfg = WpiosConfig.default().copy(
            masterEnabled = true,
            featureStates = WpiosConfig.defaultFeatureStates() + (FeatureId.STATUS_BLUR.key to true),
        )
        val enc = ConfigSnapshotContract.encode(cfg, revision = 5L, nonce = validNonce, issuedAtEpochMs = 1_000L)
        assertTrue(enc is SnapshotEncodeResult.Success)
        val ok = enc as SnapshotEncodeResult.Success

        val dec = ConfigSnapshotContract.decodeAndVerify(ok.json, lastAcceptedRevision = 4L)
        assertTrue(dec is SnapshotVerificationResult.Valid)
        val valid = dec as SnapshotVerificationResult.Valid
        assertEquals(5L, valid.envelope.revision)

        // Same revision is allowed for idempotent re-read.
        val sameRev = ConfigSnapshotContract.decodeAndVerify(ok.json, lastAcceptedRevision = 5L)
        assertTrue(sameRev is SnapshotVerificationResult.Valid)

        val ack = ConfigAckPayload(
            revision = valid.envelope.revision,
            nonce = valid.envelope.nonce,
            appliedHash = valid.envelope.payloadHash,
            processName = "com.whatsapp",
            targetVersionName = TargetVersion.VERSION_NAME,
            targetVersionCode = TargetVersion.LONG_VERSION_CODE,
            safeModeActive = false,
            reportedAtEpochMs = 1_050L,
        )
        val verify = ConfigSnapshotContract.verifyAck(
            ack = ack,
            expectedRevision = 5L,
            expectedNonce = validNonce,
            expectedHash = valid.envelope.payloadHash,
        )
        assertTrue(verify is AckVerificationResult.Valid)
    }

    @Test
    fun rejectsTamperedHashRegressionOversizedAndBadNonce() {
        val cfg = WpiosConfig.default().copy(masterEnabled = true)
        val ok = ConfigSnapshotContract.encode(cfg, 10L, validNonce, 100L) as SnapshotEncodeResult.Success

        val tampered = ok.json.replace("\"masterEnabled\":true", "\"masterEnabled\":false")
        val hashFail = ConfigSnapshotContract.decodeAndVerify(tampered, lastAcceptedRevision = 9L)
        assertEquals(ErrorCode.SNAPSHOT_HASH_MISMATCH, (hashFail as SnapshotVerificationResult.Invalid).code)

        val regressed = ConfigSnapshotContract.decodeAndVerify(ok.json, lastAcceptedRevision = 11L)
        assertEquals(ErrorCode.SNAPSHOT_REVISION_REGRESSION, (regressed as SnapshotVerificationResult.Invalid).code)

        val badNonce = ConfigSnapshotContract.encode(cfg, 1L, "short", 100L)
        assertEquals(ErrorCode.VALIDATION_ERROR, (badNonce as SnapshotEncodeResult.Failure).code)

        val huge = "x".repeat(ConfigSnapshotContract.MAX_SNAPSHOT_BYTES + 1)
        val oversized = ConfigSnapshotContract.decodeAndVerify(huge)
        assertEquals(ErrorCode.SNAPSHOT_OVERSIZED, (oversized as SnapshotVerificationResult.Invalid).code)
    }

    @Test
    fun ackRejectsMismatchedNonceOrHash() {
        val hash = "0".repeat(64)
        val ack = ConfigAckPayload(
            revision = 2L,
            nonce = validNonce,
            appliedHash = hash,
            processName = "com.whatsapp",
            targetVersionName = TargetVersion.VERSION_NAME,
            targetVersionCode = TargetVersion.LONG_VERSION_CODE,
            safeModeActive = false,
            reportedAtEpochMs = 500L,
        )
        val wrongNonce = ConfigSnapshotContract.verifyAck(ack, 2L, "z".repeat(32), hash)
        assertEquals(ErrorCode.CHANNEL_ACK_HASH_MISMATCH, (wrongNonce as AckVerificationResult.Invalid).code)

        val wrongHash = ConfigSnapshotContract.verifyAck(ack, 2L, validNonce, "1".repeat(64))
        assertEquals(ErrorCode.CHANNEL_ACK_HASH_MISMATCH, (wrongHash as AckVerificationResult.Invalid).code)
    }
}
