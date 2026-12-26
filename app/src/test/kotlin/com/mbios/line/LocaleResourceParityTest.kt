package com.mbios.line

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LocaleResourceParityTest {
    private val requiredArabicQuantities = setOf("zero", "one", "two", "few", "many", "other")
    private val localizedDirs = listOf("values-in", "values-es", "values-hi", "values-ar")
    private val formatRegex = Regex("""%\d+\$[sd]""")
    private val unescapedApostropheRegex = Regex("""(?<!\\)'""")

    @Test
    fun appResourcesHaveZeroMissingTranslationsAndFullArabicPlurals() {
        assertModuleParity(resolveModuleResDir("app"))
    }

    @Test
    fun hookEngineResourcesHaveZeroMissingTranslationsAndFullArabicPlurals() {
        assertModuleParity(resolveModuleResDir("hook-engine"))
    }

    private fun assertModuleParity(resDir: File) {
        val baseParsed = parseStrings(File(resDir, "values/strings.xml"))
        val translatableStrings = baseParsed.strings.filterValues { it.translatable }
        for (dir in localizedDirs) {
            val file = File(resDir, "$dir/strings.xml")
            assertTrue("Missing locale file: ${file.path}", file.exists())
            val locParsed = parseStrings(file)
            assertEquals(
                "Missing/extra string keys in ${resDir.parentFile.parentFile.name}/$dir",
                translatableStrings.keys,
                locParsed.strings.keys,
            )
            assertEquals(
                "Missing/extra plural keys in ${resDir.parentFile.parentFile.name}/$dir",
                baseParsed.plurals.keys,
                locParsed.plurals.keys,
            )
            for ((key, baseEntry) in translatableStrings) {
                assertTrue(
                    "Unescaped apostrophe in values/$key",
                    !unescapedApostropheRegex.containsMatchIn(baseEntry.text),
                )
                val locEntry = locParsed.strings.getValue(key)
                assertTrue(
                    "Localized string $dir/$key must not declare translatable=false",
                    locEntry.translatable,
                )
                assertTrue(
                    "Unescaped apostrophe in $dir/$key",
                    !unescapedApostropheRegex.containsMatchIn(locEntry.text),
                )
                val baseArgs = formatRegex.findAll(baseEntry.text).map { it.value }.toSet()
                val locArgs = formatRegex.findAll(locEntry.text).map { it.value }.toSet()
                assertEquals("Format args mismatch for $dir/$key", baseArgs, locArgs)
            }
            if (dir == "values-ar") {
                for ((pluralKey, items) in locParsed.plurals) {
                    assertEquals(
                        "Arabic plural $pluralKey must define all 6 CLDR forms",
                        requiredArabicQuantities,
                        items.keys,
                    )
                }
            }
        }
    }

    private data class StringEntry(val text: String, val translatable: Boolean)
    private data class ParsedRes(
        val strings: Map<String, StringEntry>,
        val plurals: Map<String, Map<String, String>>,
    )

    private fun parseStrings(file: File): ParsedRes {
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        }
        val doc = factory.newDocumentBuilder().parse(file)
        val strings = linkedMapOf<String, StringEntry>()
        val sNodes = doc.getElementsByTagName("string")
        for (i in 0 until sNodes.length) {
            val node = sNodes.item(i)
            val name = node.attributes.getNamedItem("name").nodeValue
            val translatable = node.attributes.getNamedItem("translatable")?.nodeValue != "false"
            strings[name] = StringEntry(node.textContent.orEmpty(), translatable)
        }
        val plurals = linkedMapOf<String, Map<String, String>>()
        val pNodes = doc.getElementsByTagName("plurals")
        for (i in 0 until pNodes.length) {
            val pNode = pNodes.item(i)
            val name = pNode.attributes.getNamedItem("name").nodeValue
            val items = linkedMapOf<String, String>()
            val children = pNode.childNodes
            for (j in 0 until children.length) {
                val c = children.item(j)
                if (c.nodeName == "item") {
                    val qty = c.attributes.getNamedItem("quantity").nodeValue
                    items[qty] = c.textContent.orEmpty()
                }
            }
            plurals[name] = items
        }
        return ParsedRes(strings, plurals)
    }

    private fun resolveModuleResDir(moduleName: String): File {
        val sibling = File("../$moduleName/src/main/res")
        if (sibling.exists()) return sibling
        val direct = File("src/main/res")
        if (moduleName == "app" && direct.exists()) return direct
        return File("$moduleName/src/main/res")
    }
}
