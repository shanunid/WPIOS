package com.mbios.line.hook

import com.mbios.line.contract.ConfigSnapshotContract
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.SnapshotEncodeResult
import com.mbios.line.contract.WpiosConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigReaderTest {
    private val nonce1 = "11112222333344445555666677778888"
    private val nonce2 = "aaaabbbbccccddddeeeeffff00001111"

    @Test
    fun coldCorruptReadFailsSafeWithMasterOff() {
        val reader = ConfigReader()
        val outcome = reader.readFromRaw("{broken")
        assertTrue(outcome is ConfigReadOutcome.Fallback)
        val fb = outcome as ConfigReadOutcome.Fallback
        assertFalse(fb.config.masterEnabled)
        assertEquals(ErrorCode.SNAPSHOT_PARSE_ERROR, fb.errorCode)
    }

    @Test
    fun keepsLastVerifiedConfigOnCorruptionOrRevisionRegression() {
        val reader = ConfigReader()
        val v5 = ConfigSnapshotContract.encode(
            WpiosConfig.default().copy(masterEnabled = true),
            revision = 5L,
            nonce = nonce1,
            issuedAtEpochMs = 1_000L,
        ) as SnapshotEncodeResult.Success
        assertTrue(reader.readFromRaw(v5.json) is ConfigReadOutcome.Accepted)

        val corrupt = reader.readFromRaw("not-json") as ConfigReadOutcome.Fallback
        assertTrue(corrupt.config.masterEnabled)
        assertEquals(ErrorCode.SNAPSHOT_PARSE_ERROR, corrupt.errorCode)

        val v4 = ConfigSnapshotContract.encode(
            WpiosConfig.default().copy(masterEnabled = false),
            revision = 4L,
            nonce = nonce2,
            issuedAtEpochMs = 2_000L,
        ) as SnapshotEncodeResult.Success
        val regressed = reader.readFromRaw(v4.json) as ConfigReadOutcome.Fallback
        assertTrue(regressed.config.masterEnabled)
        assertEquals(ErrorCode.SNAPSHOT_REVISION_REGRESSION, regressed.errorCode)

        // Same revision with different nonce/payload must be rejected (equivocation guard).
        val conflictingV5 = ConfigSnapshotContract.encode(
            WpiosConfig.default().copy(masterEnabled = false),
            revision = 5L,
            nonce = nonce2,
            issuedAtEpochMs = 3_000L,
        ) as SnapshotEncodeResult.Success
        val conflict = reader.readFromRaw(conflictingV5.json) as ConfigReadOutcome.Fallback
        assertTrue(conflict.config.masterEnabled)
        assertEquals(ErrorCode.SNAPSHOT_REVISION_REGRESSION, conflict.errorCode)
    }

    @Test
    fun nullPreferencesReportsUnavailable() {
        val outcome = ConfigReader().readFromPreferences(null) as ConfigReadOutcome.Fallback
        assertEquals(ErrorCode.IPC_REMOTE_PREFS_UNAVAILABLE, outcome.errorCode)
    }
}
