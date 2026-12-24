package com.mbios.line

import com.mbios.line.xposed.HookConfigReader
import com.mbios.line.xposed.HookHealthParser
import com.mbios.line.xposed.HookRegistry
import com.mbios.line.xposed.HookStatus
import com.mbios.line.xposed.ModuleBridge
import com.mbios.line.xposed.SignatureScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XposedModuleTest {
    @Test
    fun hookRegistryTracksStatusesInterceptsAndSummary() {
        val reg = HookRegistry()
        reg.record("interface.chrome", HookStatus.ACTIVE, "activities=5")
        reg.record("privacy.read_receipts", HookStatus.ACTIVE, "method=Cqd")
        reg.record("privacy.typing", HookStatus.UNSUPPORTED, "requires_dex_mapping")
        reg.record("privacy.aeroplane_mode", HookStatus.ERROR, "test_err")
        reg.incrementIntercept("privacy.read_receipts")
        reg.incrementIntercept("privacy.read_receipts")

        assertEquals(2, reg.countByStatus(HookStatus.ACTIVE))
        assertEquals(1, reg.countByStatus(HookStatus.UNSUPPORTED))
        assertEquals(1, reg.countByStatus(HookStatus.ERROR))
        assertEquals(2L, reg.totalIntercepts())

        val summary = reg.summaryLine(apiVersion = 102, configRevision = 42L)
        assertEquals("active=2 unsupported=1 errors=1 intercepted=2 api=102 rev=42", summary)

        val parsed = HookHealthParser.parse(summary)
        assertEquals(2, parsed.active)
        assertEquals(1, parsed.unsupported)
        assertEquals(1, parsed.errors)
        assertEquals(2L, parsed.intercepted)
        assertEquals(102, parsed.apiVersion)
        assertEquals(42L, parsed.configRevision)
    }

    @Test
    fun hookConfigReaderFallsBackSafelyOnBadJson() {
        val broken = HookConfigReader.parseJsonSafely("{not-json")
        assertFalse(broken.masterEnabled!!)
        val migrated = HookConfigReader.parseJsonSafely("""{"schemaVersion":1,"masterEnabled":true}""")
        assertTrue(migrated.masterEnabled!!)
        assertEquals(3, migrated.schemaVersion)
    }

    @Test
    fun signatureScannerRecognizesVerifiedWhatsAppClasses() {
        assertTrue(SignatureScanner.matchesAnyActivity(SignatureScanner.WA_HOME_ACTIVITY))
        assertTrue(SignatureScanner.matchesAnyActivity(SignatureScanner.WA_STATUS_PLAYBACK_ACTIVITY))
        assertTrue(SignatureScanner.matchesAnyActivity(SignatureScanner.WA_VOIP_ACTIVITY))
        assertFalse(SignatureScanner.matchesAnyActivity("com.example.Unknown"))

        assertTrue(SignatureScanner.matchesAnyJobClass(SignatureScanner.WA_JOB_SEND_READ_RECEIPT))
        assertTrue(SignatureScanner.matchesAnyJobClass(SignatureScanner.WA_JOB_SEND_PLAYED_RECEIPT))
        assertTrue(SignatureScanner.matchesAnyJobClass(SignatureScanner.WA_JOB_SEND_NEWSLETTER_STATUS_VIEW))
        assertTrue(SignatureScanner.matchesAnyJobClass(SignatureScanner.WA_JOB_SEND_E2E_MESSAGE))
        assertFalse(SignatureScanner.matchesAnyJobClass("com.example.FakeJob"))

        ModuleBridge.updateFromService(active = true, apiVersion = 102, frameworkName = "Vector")
        assertTrue(ModuleBridge.isXposedActive())
        assertEquals("Vector API 102", ModuleBridge.frameworkLabel())
        ModuleBridge.updateFromService(active = false, apiVersion = 0, frameworkName = "")
        assertFalse(ModuleBridge.isXposedActive())
        assertEquals("inactive", ModuleBridge.frameworkLabel())
    }
}
