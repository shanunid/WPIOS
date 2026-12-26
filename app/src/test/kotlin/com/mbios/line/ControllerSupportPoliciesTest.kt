package com.mbios.line

import com.mbios.line.automation.security.BackupRulesVerifier
import com.mbios.line.contract.SupportedLocale
import com.mbios.line.data.log.DiagLogLevel
import com.mbios.line.data.log.RedactedLogStore
import com.mbios.line.data.platform.BidiUtils
import com.mbios.line.data.platform.DualProfileProbe
import com.mbios.line.data.platform.WallpaperSampleSizer
import com.mbios.line.data.platform.WallpaperTranscoder
import com.mbios.line.data.storage.ControllerPreferences
import com.mbios.line.ui.strings.StringLookups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File

class ControllerSupportPoliciesTest {
    @Test
    fun wallpaperSampleSizerPreventsOomAndRejectsInvalidDims() {
        assertEquals(1, WallpaperSampleSizer.computeSafeSampleSize(1920, 1080))
        assertEquals(1, WallpaperSampleSizer.computeSafeSampleSize(4096, 4096))
        assertEquals(2, WallpaperSampleSizer.computeSafeSampleSize(6000, 4000))
        assertEquals(4, WallpaperSampleSizer.computeSafeSampleSize(12000, 9000))
        assertEquals(-1, WallpaperSampleSizer.computeSafeSampleSize(0, 100))
        assertEquals(-1, WallpaperSampleSizer.computeSafeSampleSize(100, -1))
    }

    @Test
    fun wallpaperBoundedReaderRejectsEmptyAndOversizedStreams() {
        assertNull(WallpaperTranscoder.readBoundedStream(ByteArrayInputStream(ByteArray(0)), 64))
        assertNull(WallpaperTranscoder.readBoundedStream(ByteArrayInputStream(ByteArray(65)), 64))
        val ok = WallpaperTranscoder.readBoundedStream(ByteArrayInputStream(ByteArray(64)), 64)
        assertNotNull(ok)
        assertEquals(64, ok?.size)
    }

    @Test
    fun bidiIsolateWrapsWithUnicodeLriPdi() {
        val isolated = BidiUtils.isolateLtr("com.whatsapp")
        assertTrue(isolated.startsWith("\u2066"))
        assertTrue(isolated.endsWith("\u2069"))
        assertTrue(isolated.contains("com.whatsapp"))
    }

    @Test
    fun redactedLogStoreScrubsPiiAndSecretsOnWriteAndExport() {
        val store = RedactedLogStore(maxEntries = 3, clockMs = { 1_700_000_000_000L })
        store.record(
            level = DiagLogLevel.INFO,
            category = "ipc",
            message = "msg from 6281234567890@s.whatsapp.net phone=+62 812-3456-7890 token=secret123 uri=content://media/123",
        )
        val exported = store.exportJsonl()
        assertFalse(exported.contains("6281234567890"))
        assertFalse(exported.contains("secret123"))
        assertFalse(exported.contains("media/123"))
        assertTrue(exported.contains("[JID]"))
        assertTrue(exported.contains("[REDACTED]"))
    }

    @Test
    fun localeTagFallbackMapsAndroidLegacyAndBcp47Cleanly() {
        assertEquals(SupportedLocale.INDONESIAN, ControllerPreferences.fromBcp47Tag("id"))
        assertEquals(SupportedLocale.INDONESIAN, ControllerPreferences.fromBcp47Tag("in-ID"))
        assertEquals(SupportedLocale.SPANISH, ControllerPreferences.fromBcp47Tag("es-US"))
        assertEquals(SupportedLocale.HINDI, ControllerPreferences.fromBcp47Tag("hi_IN"))
        assertEquals(SupportedLocale.ARABIC, ControllerPreferences.fromBcp47Tag("ar-SA"))
        assertEquals(SupportedLocale.ENGLISH, ControllerPreferences.fromBcp47Tag("en-GB"))
        assertEquals(SupportedLocale.ENGLISH, ControllerPreferences.fromBcp47Tag("fr-FR"))
        assertEquals(SupportedLocale.ENGLISH, ControllerPreferences.fromBcp47Tag(null))
    }

    @Test
    fun dualProfileProbeParsesUserHandleSafely() {
        assertEquals(0, DualProfileProbe.parseUserIdFromHandleString("UserHandle{0}"))
        assertEquals(10, DualProfileProbe.parseUserIdFromHandleString("UserHandle{10}"))
        assertEquals(0, DualProfileProbe.parseUserIdFromHandleString("unexpected"))
    }

    @Test
    fun feedbackMessageKeysAllResolveToNonNullStringResources() {
        val keys = listOf(
            "ack_ok",
            "onboarding_blocked",
            "force_stop_done",
            "alias_ok",
            "alias_fail",
            "theme_selected",
            "theme_imported",
            "theme_exported",
            "theme_deleted",
            "wallpaper_ok",
            "wallpaper_removed",
            "wallpaper_fail",
            "vault_unlocked",
            "vault_configured",
            "vault_corrupted",
            "vault_auth_required",
            "vault_wrong_pin",
            "vault_locked_out",
            "recovery_verified",
            "recovery_wrong",
            "recovery_missing",
            "bio_invalidated",
            "bio_unavailable",
            "bio_enabled",
            "bio_failed",
            "diag_copied",
            "diag_exported",
            "diag_export_failed",
        )
        for (k in keys) {
            assertNotNull("Missing feedbackMessage mapping for '$k'", StringLookups.feedbackMessage(k))
        }
    }

    @Test
    fun hostJvmBackupRulesVerifierAcceptsAppManifestAndBackupXml() {
        val manifestFile = resolveProjectFile("src/main/AndroidManifest.xml")
        val backupFile = resolveProjectFile("src/main/res/xml/backup_rules.xml")
        val extractFile = resolveProjectFile("src/main/res/xml/data_extraction_rules.xml")

        assertTrue(BackupRulesVerifier.hasAllowBackupFalse(manifestFile.readText(Charsets.UTF_8)))
        assertTrue(BackupRulesVerifier.excludesAllDomainsInFullBackup(backupFile.readText(Charsets.UTF_8)))
        assertTrue(BackupRulesVerifier.excludesAllDomainsInDataExtraction(extractFile.readText(Charsets.UTF_8)))
    }

    private fun resolveProjectFile(relativeFromApp: String): File {
        val direct = File(relativeFromApp)
        if (direct.exists()) return direct
        return File("app/$relativeFromApp")
    }
}
