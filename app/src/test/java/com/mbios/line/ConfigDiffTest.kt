package com.mbios.line

import com.mbios.line.data.schema.ConfigChange
import com.mbios.line.data.schema.ConfigDiff
import com.mbios.line.data.schema.ConfigSchema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigDiffTest {
    @Test
    fun computesExactPendingChangeSet() {
        val before = ConfigSchema.default()
        val after = before.copy(
            masterEnabled = true,
            privacy = before.privacy!!.copy(hideOnline = true),
            interfaceConfig = before.interfaceConfig!!.copy(statusViewBlurIntensity = 80),
        )
        val diff = ConfigDiff.compute(before, after)
        val expected = listOf(
            ConfigChange("interface.statusViewBlurIntensity", "40", "80"),
            ConfigChange("masterEnabled", "false", "true"),
            ConfigChange("privacy.hideOnline", "false", "true"),
        )
        assertEquals(expected, diff)
        assertTrue(diff.last().toLogLine() == "privacy.hideOnline: false → true")
    }

    @Test
    fun identicalConfigsProduceEmptyDiff() {
        val cfg = ConfigSchema.default()
        assertTrue(ConfigDiff.compute(cfg, cfg).isEmpty())
    }
}
