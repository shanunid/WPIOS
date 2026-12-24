package com.mbios.line

import com.mbios.line.xposed.HookConfigReader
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
    fun hookRegistryTracksStatusesAndSummary() {
        val reg = HookRegistry()
        reg.record("interface.chrome", HookStatus.ACTIVE, "activities=3")
        reg.record("privacy.blue_ticks", HookStatus.UNSUPPORTED, "needs_mapping")
        reg.record("privacy.aeroplane_mode", HookStatus.ERROR, "test_err")

        assertEquals(1, reg.countByStatus(HookStatus.ACTIVE))
        assertEquals(1, reg.countByStatus(HookStatus.UNSUPPORTED))
        assertEquals(1, reg.countByStatus(HookStatus.ERROR))
        assertEquals("active=1 unsupported=1 errors=1", reg.summaryLine())
        assertEquals(3, reg.snapshot().size)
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
    fun signatureScannerRecognizesObservedWhatsAppActivities() {
        assertTrue(SignatureScanner.matchesAnyActivity(SignatureScanner.WA_HOME_ACTIVITY))
        assertTrue(SignatureScanner.matchesAnyActivity(SignatureScanner.WA_CONVERSATION))
        assertFalse(SignatureScanner.matchesAnyActivity("com.example.Unknown"))
        assertFalse(ModuleBridge.isXposedActive())
    }
}
