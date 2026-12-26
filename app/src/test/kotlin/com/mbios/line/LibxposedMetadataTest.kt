package com.mbios.line

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.util.Properties

class LibxposedMetadataTest {
    private fun xposedDir(): File {
        val candidates = listOf(
            File("src/main/resources/META-INF/xposed"),
            File("app/src/main/resources/META-INF/xposed"),
        )
        return candidates.firstOrNull(File::isDirectory)
            ?: error("META-INF/xposed directory not found")
    }

    @Test
    fun modulePropMatchesApprovedApi102SafeDefaults() {
        val props = Properties()
        File(xposedDir(), "module.prop").inputStream().use(props::load)

        assertEquals("102", props.getProperty("minApiVersion"))
        assertEquals("102", props.getProperty("targetApiVersion"))
        assertEquals("false", props.getProperty("staticScope"))
        assertEquals("protective", props.getProperty("exceptionMode"))
        assertEquals("false", props.getProperty("autoHotReload"))
    }

    @Test
    fun scopeAndInitListMatchSinglePackageAndHookEngineEntry() {
        val scope = File(xposedDir(), "scope.list").readLines().map(String::trim).filter(String::isNotEmpty)
        val initList = File(xposedDir(), "java_init.list").readLines().map(String::trim).filter(String::isNotEmpty)

        assertEquals(listOf("com.whatsapp"), scope)
        assertEquals(listOf("com.mbios.line.hook.WpiosXposedEntry"), initList)
    }
}
