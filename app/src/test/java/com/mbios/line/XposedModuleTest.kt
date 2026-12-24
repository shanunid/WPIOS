package com.mbios.line

import com.mbios.line.data.schema.ConfigSchema
import com.mbios.line.xposed.EditedBadgeMatcher
import com.mbios.line.xposed.HookConfigReader
import com.mbios.line.xposed.HookHealthParser
import com.mbios.line.xposed.HookRegistry
import com.mbios.line.xposed.HookStatus
import com.mbios.line.xposed.ModuleBridge
import com.mbios.line.xposed.ReceiptPolicy
import com.mbios.line.xposed.SignatureScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

        assertEquals("A0Z", SignatureScanner.WA_JOB_BASE_RUN_METHOD)
        assertEquals("X.13u", SignatureScanner.WA_PRESENCE_MANAGER)
        assertEquals("X.Cj9", SignatureScanner.WA_CHATSTATE_SENDER)
        assertEquals("X.12s", SignatureScanner.WA_DELIVERY_RECEIPT_HELPER)
        assertEquals("X.1CK", SignatureScanner.WA_REVOKE_PROCESSOR)
        assertEquals("A09", SignatureScanner.WA_VOIP_GET_CALL_INFO)
        assertEquals("com.whatsapp.ui.wds.components.bottombar.WDSBottomBar", SignatureScanner.WA_BOTTOM_BAR)
    }

    @Test
    fun receiptPolicyHandlesStatusClassDeliveryAndRevokeRules() {
        val base = ConfigSchema.default().normalized()
        val hideStatusOnly = base.copy(
            masterEnabled = true,
            privacy = base.privacy!!.copy(
                hideViewStatus = true,
                hideBlueTickContacts = false,
            ),
        )
        assertTrue(
            ReceiptPolicy.shouldSuppressReadReceipt(
                config = hideStatusOnly,
                rawJid = "12345@s.whatsapp.net",
                receiptClass = "status",
                hasRepliedRecently = false,
            ),
        )
        assertFalse(
            ReceiptPolicy.shouldSuppressReadReceipt(
                config = hideStatusOnly,
                rawJid = "12345@s.whatsapp.net",
                receiptClass = "read",
                hasRepliedRecently = false,
            ),
        )

        val hideSecond = base.copy(
            masterEnabled = true,
            privacy = base.privacy!!.copy(
                hideSecondTickContacts = true,
                hideSecondTickGroups = false,
                hideSecondTickBroadcasts = true,
            ),
        )
        assertTrue(ReceiptPolicy.shouldSuppressDeliveryReceipt(hideSecond, "12345@s.whatsapp.net"))
        assertTrue(ReceiptPolicy.shouldSuppressDeliveryReceipt(hideSecond, "12345@lid"))
        assertFalse(ReceiptPolicy.shouldSuppressDeliveryReceipt(hideSecond, "999@g.us"))
        assertTrue(ReceiptPolicy.shouldSuppressDeliveryReceipt(hideSecond, "status@broadcast"))
        assertFalse(ReceiptPolicy.shouldSuppressDeliveryReceipt(hideSecond.copy(masterEnabled = false), "12345@s.whatsapp.net"))

        val antiDel = base.copy(
            masterEnabled = true,
            privacy = base.privacy!!.copy(
                antiDeleteMessages = true,
                antiDeleteStatus = false,
            ),
        )
        assertTrue(ReceiptPolicy.shouldSuppressRevoke(antiDel, "12345@s.whatsapp.net", fromMe = false))
        assertFalse(ReceiptPolicy.shouldSuppressRevoke(antiDel, "12345@s.whatsapp.net", fromMe = true))
        assertFalse(ReceiptPolicy.shouldSuppressRevoke(antiDel, "status@broadcast", fromMe = false))

        val antiDelStatus = antiDel.copy(
            privacy = antiDel.privacy!!.copy(
                antiDeleteMessages = false,
                antiDeleteStatus = true,
            ),
        )
        assertTrue(ReceiptPolicy.shouldSuppressRevoke(antiDelStatus, "status@broadcast", fromMe = false))
        assertFalse(ReceiptPolicy.shouldSuppressRevoke(antiDelStatus, "12345@s.whatsapp.net", fromMe = false))
    }

    @Test
    fun editedBadgeMatcherMatchesMetadataTokensWithoutFalsePositives() {
        val idMatch = EditedBadgeMatcher.findMatch("Diedit 20.24")
        assertNotNull(idMatch)
        assertEquals("Diedit 20.24".substring(idMatch!!.start, idMatch.end), "Diedit")

        val enMatch = EditedBadgeMatcher.findMatch("• Edited")
        assertNotNull(enMatch)
        assertEquals("Edited", "• Edited".substring(enMatch!!.start, enMatch.end))

        val esMatch = EditedBadgeMatcher.findMatch("editado")
        assertNotNull(esMatch)

        assertNull(EditedBadgeMatcher.findMatch("credited to you"))
        assertNull(EditedBadgeMatcher.findMatch("This is a very long chat message that says edited somewhere beyond the metadata length cap"))
        assertNull(EditedBadgeMatcher.findMatch("ok"))
        assertNull(EditedBadgeMatcher.findMatch(null))
    }

    @Test
    fun hookConfigReaderStrictParseAndRevisionMergeWork() {
        assertNull(HookConfigReader.parseJsonStrictly(""))
        assertNull(HookConfigReader.parseJsonStrictly("{bad-json"))
        val oversized = "x".repeat(40_000)
        assertNull(HookConfigReader.parseJsonStrictly(oversized))

        val valid = HookConfigReader.parseJsonStrictly("""{"schemaVersion":3,"masterEnabled":true}""")
        assertNotNull(valid)
        assertTrue(valid!!.masterEnabled == true)
        assertTrue(valid.interfaceConfig?.darkThemeEnabled == true)

        val remote = valid.copy(masterEnabled = false) to 100L
        val overrideNewer = valid.copy(masterEnabled = true) to 200L
        val overrideOlder = valid.copy(masterEnabled = true) to 50L
        val overrideTie = valid.copy(masterEnabled = true) to 100L

        assertEquals(overrideNewer, HookConfigReader.selectEffectiveConfig(remote, overrideNewer))
        assertEquals(remote, HookConfigReader.selectEffectiveConfig(remote, overrideOlder))
        assertEquals(remote, HookConfigReader.selectEffectiveConfig(remote, overrideTie))
        assertEquals(remote, HookConfigReader.selectEffectiveConfig(remote, null))
        assertEquals(overrideNewer, HookConfigReader.selectEffectiveConfig(null, overrideNewer))
        assertFalse(HookConfigReader.selectEffectiveConfig(null, null).first.masterEnabled!!)
    }
}
