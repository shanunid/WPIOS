package com.mbios.line

import com.mbios.line.core.ErrorCodes
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogLevel
import com.mbios.line.data.schema.ConfigMigration
import com.mbios.line.data.schema.ConfigMigrationException
import com.mbios.line.data.schema.ConfigSchema
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ConfigMigrationTest {
    @Before
    fun setUp() {
        AppLog.configureForTest(directory = null, minimumLevel = LogLevel.VERBOSE)
    }

    @Test
    fun migrateV1ToV2AddsNewSections() {
        val v1 = buildJsonObject {
            put("schemaVersion", 1)
            put("masterEnabled", true)
            put("interface", buildJsonObject { put("iosThemeEnabled", true) })
            put("privacy", buildJsonObject { put("hideBlueTick", true) })
            put("messaging", buildJsonObject { put("schedulerEnabled", false) })
        }
        val v2 = ConfigMigration.migrateV1ToV2(v1)
        assertEquals(2, v2["schemaVersion"]!!.jsonPrimitive.int)
        assertEquals(
            "subtle",
            v2["interface"]!!.jsonObject["editedMessageStyleVariant"]!!.jsonPrimitive.content,
        )
        assertTrue(v2["privacy"]!!.jsonObject["hideMediaFilter"]!!.jsonObject["images"]!!.jsonPrimitive.boolean)
        assertFalse(v2["messaging"]!!.jsonObject["autoReplyContacts"]!!.jsonObject["enabled"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun migrateV2ToV3SplitsLegacyBlueTickAndAddsDefaults() {
        val v2 = buildJsonObject {
            put("schemaVersion", 2)
            put("masterEnabled", false)
            put("interface", buildJsonObject { put("darkThemeEnabled", true) })
            put("privacy", buildJsonObject { put("hideBlueTick", true) })
        }
        val v3 = ConfigMigration.migrateV2ToV3(v2)
        assertEquals(3, v3["schemaVersion"]!!.jsonPrimitive.int)
        assertEquals("default", v3["interface"]!!.jsonObject["profilePictureSource"]!!.jsonPrimitive.content)
        val priv = v3["privacy"]!!.jsonObject
        assertFalse(priv.containsKey("hideBlueTick"))
        assertTrue(priv["hideBlueTickContacts"]!!.jsonPrimitive.boolean)
        assertTrue(priv["hideBlueTickGroups"]!!.jsonPrimitive.boolean)
        assertTrue(priv["hideBlueTickBroadcasts"]!!.jsonPrimitive.boolean)
        assertTrue(v3["account"]!!.jsonObject["antiBanEnabled"]!!.jsonPrimitive.boolean)
        assertTrue(v3["plumbing"]!!.jsonObject["autoApplyOnBoot"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun migrateV1ToCurrentRoundTripsIntoConfigSchema() {
        val v1 = buildJsonObject {
            put("schemaVersion", 1)
            put("masterEnabled", true)
            put("privacy", buildJsonObject { put("hideBlueTick", true) })
        }
        val migrated = ConfigSchema.migrate(v1, fromVersion = 1)
        val decoded = ConfigSchema.decode(migrated.toString())
        assertEquals(3, decoded.schemaVersion)
        assertTrue(decoded.privacy!!.hideBlueTickContacts!!)
    }

    @Test
    fun unsupportedVersionLogsConfigMigrateErrorAndThrows() {
        var threw = false
        try {
            ConfigSchema.migrate(buildJsonObject { put("schemaVersion", 99) }, fromVersion = 99)
        } catch (_: ConfigMigrationException) {
            threw = true
        }
        assertTrue(threw)
        assertTrue(AppLog.snapshot().any { it.code == ErrorCodes.CONFIG_MIGRATE_ERROR })
    }
}
