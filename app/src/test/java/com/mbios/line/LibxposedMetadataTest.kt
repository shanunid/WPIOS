package com.mbios.line

import com.mbios.line.core.TargetVersion
import com.mbios.line.data.schema.ConfigSchema
import com.mbios.line.data.schema.PresetCatalog
import com.mbios.line.xposed.HookHealthParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibxposedMetadataTest {
    @Test
    fun metaInfXposedFilesDeclareApi101To102EntryAndScope() {
        val loader = requireNotNull(javaClass.classLoader)
        val moduleProp = loader.getResourceAsStream("META-INF/xposed/module.prop")
            ?.bufferedReader()?.readText()
        assertNotNull("Missing META-INF/xposed/module.prop", moduleProp)
        assertTrue(moduleProp!!.contains("minApiVersion=101"))
        assertTrue(moduleProp.contains("targetApiVersion=102"))
        assertTrue(moduleProp.contains("autoHotReload=true"))

        val javaInit = loader.getResourceAsStream("META-INF/xposed/java_init.list")
            ?.bufferedReader()?.readText()?.trim()
        assertEquals("com.mbios.line.xposed.WpiosXposedEntry", javaInit)

        val scope = loader.getResourceAsStream("META-INF/xposed/scope.list")
            ?.bufferedReader()?.readText()?.trim()
        assertEquals(TargetVersion.TARGET_PACKAGE, scope)
    }

    @Test
    fun presetCatalogIdsAreUniqueAndProduceValidConfigs() {
        val ids = PresetCatalog.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        val base = ConfigSchema.default()
        PresetCatalog.ALL.forEach { preset ->
            val applied = preset.apply(base).normalized()
            assertEquals(ConfigSchema.CURRENT_SCHEMA_VERSION, applied.schemaVersion)
            assertTrue("Preset ${preset.id} should enable master switch", applied.masterEnabled == true)
        }
    }

    @Test
    fun hookHealthParserHandlesEmptyAndPartialPayloads() {
        val empty = HookHealthParser.parse("")
        assertEquals(0, empty.totalReported)
        val partial = HookHealthParser.parse("active=7 blocked=5")
        assertEquals(7, partial.active)
        assertEquals(5L, partial.intercepted)
    }
}
