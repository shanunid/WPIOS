package com.mbios.line.contract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeManifestAndRedactionTest {
    @Test
    fun acceptsValidLocalManifestAndRejectsRemoteUrlOrExecutableAsset() {
        val valid = ThemeManifest(
            id = "ios-dark-clean",
            displayName = "iOS Dark Clean",
            versionCode = 1,
            tokens = mapOf("surface.primary" to "#111214", "accent.tint" to "#0A84FF"),
            assets = listOf(
                ThemeAssetSpec(
                    path = "wallpapers/chat_bg.webp",
                    kind = AllowedThemeAssetKind.WEBP,
                    sha256 = "f".repeat(64),
                    sizeBytes = 2048L,
                ),
            ),
        )
        assertTrue(ThemeManifestContract.validate(valid) is ThemeManifestValidationResult.Valid)

        val remote = valid.copy(remoteCatalogUrl = "https://example.invalid/catalog.json")
        assertEquals(
            ErrorCode.THEME_REMOTE_DISABLED,
            (ThemeManifestContract.validate(remote) as ThemeManifestValidationResult.Invalid).code,
        )

        val zipSlip = valid.copy(
            assets = listOf(
                ThemeAssetSpec("../evil.png", AllowedThemeAssetKind.PNG, "a".repeat(64), 100L),
            ),
        )
        assertEquals(
            ErrorCode.THEME_ZIP_SLIP,
            (ThemeManifestContract.validate(zipSlip) as ThemeManifestValidationResult.Invalid).code,
        )

        val wrongExt = valid.copy(
            assets = listOf(
                ThemeAssetSpec("assets/payload.apk", AllowedThemeAssetKind.PNG, "a".repeat(64), 100L),
            ),
        )
        assertEquals(
            ErrorCode.THEME_ASSET_REJECTED,
            (ThemeManifestContract.validate(wrongExt) as ThemeManifestValidationResult.Invalid).code,
        )

        val doubleSlash = valid.copy(
            assets = listOf(
                ThemeAssetSpec("wallpapers//bg.png", AllowedThemeAssetKind.PNG, "a".repeat(64), 100L),
            ),
        )
        assertEquals(
            ErrorCode.THEME_ZIP_SLIP,
            (ThemeManifestContract.validate(doubleSlash) as ThemeManifestValidationResult.Invalid).code,
        )

        val dotFile = valid.copy(
            assets = listOf(
                ThemeAssetSpec("wallpapers/.png", AllowedThemeAssetKind.PNG, "a".repeat(64), 100L),
            ),
        )
        assertEquals(
            ErrorCode.THEME_ZIP_SLIP,
            (ThemeManifestContract.validate(dotFile) as ThemeManifestValidationResult.Invalid).code,
        )

        val ctrlName = valid.copy(displayName = "iOS\nInjected")
        assertEquals(
            ErrorCode.THEME_MANIFEST_INVALID,
            (ThemeManifestContract.validate(ctrlName) as ThemeManifestValidationResult.Invalid).code,
        )
    }

    @Test
    fun redactsJidsPhonesUrisAndSecrets() {
        val raw = "jid=628123456789@s.whatsapp.net phone=+62 812-3456-7890 uri=content://com.whatsapp/media/1 token=abcd1234"
        val clean = Redaction.redact(raw)
        assertFalse(clean.contains("628123456789"))
        assertFalse(clean.contains("812-3456-7890"))
        assertFalse(clean.contains("com.whatsapp/media/1"))
        assertFalse(clean.contains("abcd1234"))
        assertTrue(clean.contains("[JID]"))
        assertTrue(clean.contains("[PHONE]"))
        assertTrue(clean.contains("content://[REDACTED]"))
        assertTrue(clean.contains("token=[REDACTED]"))

        val jsonAndFile = """{"token": "supersecret123", "pin": "4321"} pass token="my secret value" user@S.WHATSAPP.NET file:///data/user/0/com.whatsapp/status.mp4"""
        val clean2 = Redaction.redact(jsonAndFile)
        assertFalse(clean2.contains("supersecret123"))
        assertFalse(clean2.contains("4321"))
        assertFalse(clean2.contains("my secret value"))
        assertFalse(clean2.contains("S.WHATSAPP.NET"))
        assertFalse(clean2.contains("status.mp4"))
        assertTrue(clean2.contains("[JID]"))
        assertTrue(clean2.contains("file://[REDACTED]"))
    }
}
