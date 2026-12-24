package com.mbios.line

import com.mbios.line.data.schema.ConfigSchema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigSchemaTest {
    @Test
    fun defaultIsDeterministic() {
        val a = ConfigSchema.default()
        val b = ConfigSchema.default()
        assertEquals(a, b)
        assertEquals(ConfigSchema.CURRENT_SCHEMA_VERSION, a.schemaVersion)
        assertEquals(ConfigSchema.encode(a), ConfigSchema.encode(b))
    }

    @Test
    fun jsonRoundTripPreservesConfiguredFields() {
        val original = ConfigSchema.default().copy(
            masterEnabled = true,
            interfaceConfig = ConfigSchema.default().interfaceConfig!!.copy(
                statusViewBlurEnabled = true,
                statusViewBlurIntensity = 75,
                profilePictureSource = "emoji",
                languageTag = "in",
            ),
            privacy = ConfigSchema.default().privacy!!.copy(
                hideOnline = true,
                hideBlueTickContacts = true,
                whoCanCallMe = "contacts",
            ),
        )
        val encoded = ConfigSchema.encode(original)
        val decoded = ConfigSchema.decode(encoded)
        assertEquals(original.normalized(), decoded)
        assertTrue(decoded.masterEnabled == true)
        assertEquals(75, decoded.interfaceConfig?.statusViewBlurIntensity)
        assertEquals("emoji", decoded.interfaceConfig?.profilePictureSource)
    }

    @Test
    fun missingAndNullFieldsDeserializeToDefaults() {
        val sparse = """{"schemaVersion":3,"masterEnabled":null,"privacy":{"hideOnline":null}}"""
        val decoded = ConfigSchema.decode(sparse)
        assertFalse(decoded.masterEnabled!!)
        assertFalse(decoded.privacy!!.hideOnline!!)
        assertEquals("default", decoded.interfaceConfig!!.profilePictureSource)
        assertEquals(50, decoded.messaging!!.mediaMaxVideoMb)
    }
}
