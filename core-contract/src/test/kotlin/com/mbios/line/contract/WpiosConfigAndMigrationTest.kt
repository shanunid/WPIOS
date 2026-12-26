package com.mbios.line.contract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WpiosConfigAndMigrationTest {
    @Test
    fun canonicalHashIsOrderIndependent() {
        val digestA = "a".repeat(64)
        val digestB = "b".repeat(64)
        val c1 = WpiosConfig.default().copy(
            featureStates = mapOf(
                FeatureId.HIDE_ONLINE.key to true,
                FeatureId.STATUS_BLUR.key to true,
            ),
            perContactDigestAllowlist = linkedSetOf(digestB, digestA),
        )
        val c2 = WpiosConfig.default().copy(
            featureStates = mapOf(
                FeatureId.STATUS_BLUR.key to true,
                FeatureId.HIDE_ONLINE.key to true,
            ),
            perContactDigestAllowlist = linkedSetOf(digestA, digestB),
        )
        assertEquals(
            ConfigSnapshotContract.computeConfigHash(c1),
            ConfigSnapshotContract.computeConfigHash(c2),
        )
    }

    @Test
    fun validationRejectsOutOfRangeValuesUnknownKeysAndUnackedForwardLimit() {
        val bad = WpiosConfig.default().copy(
            featureStates = mapOf(
                "unknown_flag" to true,
                FeatureId.UNLIMITED_CHATS_FORWARD.key to true,
            ),
            mediaVideoPresetMb = 250,
            mediaBatchPresetCount = 150,
            statusVideoSplitSeconds = 420,
            perContactDigestAllowlist = setOf("not-a-sha256-jid@s.whatsapp.net"),
            forwardLimitAckAccepted = false,
        )
        val issues = bad.validate()
        assertTrue(issues.size >= 5)
    }

    @Test
    fun diffDetectsChangedFeaturesAndFields() {
        val a = WpiosConfig.default()
        val b = a.copy(
            masterEnabled = true,
            locale = SupportedLocale.ARABIC,
            featureStates = a.featureStates + (FeatureId.STATUS_BLUR.key to true),
        )
        val diff = WpiosConfig.diff(a, b)
        assertFalse(diff.isEmpty)
        assertEquals(listOf(FeatureId.STATUS_BLUR.key), diff.changedFeatures)
        assertTrue("masterEnabled" in diff.changedFields)
        assertTrue("locale" in diff.changedFields)
    }

    @Test
    fun migratesV0AndRejectsFutureSchemaAndUnknownFields() {
        val v0 = ConfigMigration.migrateFromJson("""{"schemaVersion":0,"masterEnabled":true}""")
        assertTrue(v0 is MigrationResult.Success)
        val ok = v0 as MigrationResult.Success
        assertEquals(0, ok.migratedFromVersion)
        assertEquals(WpiosConfig.CURRENT_SCHEMA_VERSION, ok.config.schemaVersion)
        assertTrue(ok.config.masterEnabled)

        val future = ConfigMigration.migrateFromJson("""{"schemaVersion":99}""")
        assertEquals(ErrorCode.SNAPSHOT_SCHEMA_UNSUPPORTED, (future as MigrationResult.Failure).code)

        val extraSecret = ConfigMigration.migrateFromJson("""{"schemaVersion":0,"pin":"1234"}""")
        assertEquals(ErrorCode.SNAPSHOT_PARSE_ERROR, (extraSecret as MigrationResult.Failure).code)

        // Strict schemaVersion parsing: must reject non-primitives, strings, booleans, floats, null, overflow.
        val badVersions = listOf(
            """{"schemaVersion":{}}""",
            """{"schemaVersion":[]}""",
            """{"schemaVersion":"0"}""",
            """{"schemaVersion":"abc"}""",
            """{"schemaVersion":true}""",
            """{"schemaVersion":null}""",
            """{"schemaVersion":1.5}""",
            """{"schemaVersion":9999999999}""",
        )
        for (raw in badVersions) {
            val res = ConfigMigration.migrateFromJson(raw)
            assertTrue("Expected Failure for $raw", res is MigrationResult.Failure)
            assertEquals(ErrorCode.SNAPSHOT_PARSE_ERROR, (res as MigrationResult.Failure).code)
        }
    }
}
