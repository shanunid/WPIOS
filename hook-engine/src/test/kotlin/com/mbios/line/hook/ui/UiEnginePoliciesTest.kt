package com.mbios.line.hook.ui

import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.SupportedLocale
import com.mbios.line.contract.ThemeManifest
import com.mbios.line.contract.ThemeMode
import com.mbios.line.contract.WpiosConfig
import com.mbios.line.hook.AnchorResolver
import com.mbios.line.hook.ClassLookup
import com.mbios.line.hook.ExecutableDescriptor
import com.mbios.line.hook.HookHealthReporter
import com.mbios.line.hook.HookInstallContext
import com.mbios.line.hook.HookLogger
import com.mbios.line.hook.HookRegistry
import com.mbios.line.hook.RateLimiter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiEnginePoliciesTest {
    @Test
    fun defaultPalettesAndEditedBadgeMeetWcagContrastFloor() {
        for (tokens in listOf(ThemePalettePresets.IOS_DARK_DEFAULT, ThemePalettePresets.IOS_LIGHT_DEFAULT)) {
            assertTrue(ContrastGuard.meetsBodyTextContrast(tokens.onSurface, tokens.surface))
            assertTrue(ContrastGuard.meetsBodyTextContrast(tokens.onSurfaceMuted, tokens.surface))
            assertTrue(ContrastGuard.meetsBodyTextContrast(tokens.bubbleOutgoingText, tokens.bubbleOutgoing))
            assertTrue(ContrastGuard.meetsBodyTextContrast(tokens.bubbleIncomingText, tokens.bubbleIncoming))
            assertTrue(ContrastGuard.meetsBodyTextContrast(tokens.editedBadgeText, tokens.editedBadgeBg))
            assertTrue(ContrastGuard.meetsUiComponentContrast(tokens.navBarActive, tokens.navBarBg))
            val edited = EditedMessageStylePolicy.resolve(tokens, MessageBadgeKind.EDITED)
            assertTrue(edited.contrastRatio >= ContrastGuard.MIN_BODY_TEXT_RATIO)
        }
    }

    @Test
    fun invalidOrLowContrastManifestFallsBackCleanly() {
        val lowContrast = ThemeManifest(
            id = "bad-contrast",
            displayName = "Bad",
            versionCode = 1,
            tokens = mapOf(
                "surface" to "#FFFFFF",
                "on_surface" to "#EEEEEE",
            ),
        )
        val res = ThemeTokenApplier.applyManifest(lowContrast, ThemeMode.LIGHT, systemInDarkMode = false)
        assertTrue(res.usedFallback)
        assertEquals(ThemePalettePresets.IOS_LIGHT_DEFAULT.themeId, res.tokens.themeId)

        val remoteDisabled = ThemeManifest(
            id = "remote-pack",
            displayName = "Remote",
            versionCode = 1,
            remoteCatalogUrl = "https://example.invalid/catalog.json",
        )
        val resRemote = ThemeTokenApplier.applyManifest(remoteDisabled, ThemeMode.DARK, systemInDarkMode = true)
        assertTrue(resRemote.usedFallback)
    }

    @Test
    fun statusBlurHandlesApi30FallbackHardwareBitmapAndSecureSurface() {
        val api30 = StatusBlurPolicy.decide(enabled = true, apiLevel = 30, requestedRadiusPx = 20f, isHardwareBitmap = false, isSecureOrHdrSurface = false)
        assertEquals(StatusBlurStrategy.TRANSLUCENT_SCRIM_FALLBACK, api30.strategy)

        val api31 = StatusBlurPolicy.decide(enabled = true, apiLevel = 31, requestedRadiusPx = 99f, isHardwareBitmap = true, isSecureOrHdrSurface = false)
        assertEquals(StatusBlurStrategy.RENDER_EFFECT_BLUR, api31.strategy)
        assertEquals(StatusBlurPolicy.MAX_RADIUS_PX, api31.radiusPx, 0.001f)

        val pixelFallback = StatusBlurPolicy.decide(enabled = true, apiLevel = 35, requestedRadiusPx = 12f, isHardwareBitmap = true, isSecureOrHdrSurface = false, usesPixelBlurFallback = true)
        assertEquals(StatusBlurStrategy.SOFTWARE_COPY_OR_SCRIM, pixelFallback.strategy)
        assertTrue(pixelFallback.requiresSoftwareCopy)

        val secure = StatusBlurPolicy.decide(enabled = true, apiLevel = 37, requestedRadiusPx = 12f, isHardwareBitmap = false, isSecureOrHdrSurface = true)
        assertEquals(StatusBlurStrategy.SCRIM_ONLY_NO_SNAPSHOT, secure.strategy)
    }

    @Test
    fun conversationPreviewNeverBypassesLockHiddenChatOrEmitsPresence() {
        assertTrue(ConversationPreviewPolicy.evaluate(true, isSafeModeActive = false, isAppLocked = true, isChatHidden = false, hasPreviewAnchorVerified = true) is PreviewDecision.Deny)
        assertTrue(ConversationPreviewPolicy.evaluate(true, isSafeModeActive = false, isAppLocked = false, isChatHidden = true, hasPreviewAnchorVerified = true) is PreviewDecision.Deny)
        assertTrue(ConversationPreviewPolicy.evaluate(true, isSafeModeActive = true, isAppLocked = false, isChatHidden = false, hasPreviewAnchorVerified = true) is PreviewDecision.Deny)
        val allow = ConversationPreviewPolicy.evaluate(true, isSafeModeActive = false, isAppLocked = false, isChatHidden = false, hasPreviewAnchorVerified = true) as PreviewDecision.Allow
        assertTrue(allow.suppressReadReceipt && allow.suppressPresence && allow.suppressTyping)
    }

    @Test
    fun launcherAliasGuardNeverDisablesLastAliasAndFontGuardChecksIndicArabic() {
        val unknown = LauncherAliasGuard.planSwitch("com.mbios.line.FakeAlias", setOf(LauncherAliasGuard.DEFAULT_ALIAS))
        assertFalse(unknown.allowed)

        val valid = LauncherAliasGuard.planSwitch("com.mbios.line.LauncherDark", setOf(LauncherAliasGuard.DEFAULT_ALIAS))
        assertTrue(valid.allowed)
        assertEquals(listOf("com.mbios.line.LauncherDark"), valid.enableAliases)
        assertEquals(listOf(LauncherAliasGuard.DEFAULT_ALIAS), valid.disableAliases)

        val recovery = LauncherAliasGuard.ensureAtLeastOneEnabled(emptySet())
        assertEquals(listOf(LauncherAliasGuard.DEFAULT_ALIAS), recovery.enableAliases)

        val latinOnlyFont = FontGlyphGuard.evaluate("custom-latin", SupportedLocale.HINDI) { cp -> cp < 0x0100 }
        assertTrue(latinOnlyFont.usedSystemFallback)
        assertEquals(FontGlyphGuard.SYSTEM_FONT_ID, latinOnlyFont.effectiveFontId)

        val arabicFont = FontGlyphGuard.evaluate("custom-ar", SupportedLocale.ARABIC) { true }
        assertFalse(arabicFont.usedSystemFallback)
    }

    @Test
    fun localeHelperAndLayoutPolicyHandleRtlBidiSixArabicPluralsAndSw600dp() {
        assertEquals("in", LocaleHelper.androidResourceQualifier(SupportedLocale.INDONESIAN))
        assertTrue(LocaleHelper.isRtl(SupportedLocale.ARABIC))
        assertEquals("\u2066+6281234567890\u2069", LocaleHelper.isolateLtr("+6281234567890", SupportedLocale.ARABIC))
        assertEquals("+6281234567890", LocaleHelper.isolateLtr("+6281234567890", SupportedLocale.ENGLISH))

        assertEquals(PluralCategory.ZERO, LocaleHelper.pluralCategory(SupportedLocale.ARABIC, 0))
        assertEquals(PluralCategory.ONE, LocaleHelper.pluralCategory(SupportedLocale.ARABIC, 1))
        assertEquals(PluralCategory.TWO, LocaleHelper.pluralCategory(SupportedLocale.ARABIC, 2))
        assertEquals(PluralCategory.FEW, LocaleHelper.pluralCategory(SupportedLocale.ARABIC, 3))
        assertEquals(PluralCategory.FEW, LocaleHelper.pluralCategory(SupportedLocale.ARABIC, 10))
        assertEquals(PluralCategory.MANY, LocaleHelper.pluralCategory(SupportedLocale.ARABIC, 11))
        assertEquals(PluralCategory.MANY, LocaleHelper.pluralCategory(SupportedLocale.ARABIC, 99))
        assertEquals(PluralCategory.OTHER, LocaleHelper.pluralCategory(SupportedLocale.ARABIC, 100))
        assertEquals(PluralCategory.OTHER, LocaleHelper.pluralCategory(SupportedLocale.INDONESIAN, 1))

        val expanded = UiLayoutPolicy.compute(
            smallestWidthDp = 640,
            insets = ScreenInsetsDp(24, 16, 240, 8, 20),
            config = UiLayoutConfig(),
            isRtl = true,
        )
        assertTrue(expanded.isExpandedWidth && expanded.useNavigationRail)
        assertEquals(20, expanded.contentPaddingStartDp)
        assertEquals(8, expanded.contentPaddingEndDp)
        assertEquals(240, expanded.contentPaddingBottomDp)
        assertEquals(0f, expanded.fullScreenDimOverlayAlpha, 0f)
        assertFalse(expanded.allowToastSpam)
    }

    @Test
    fun uiHookModulesStayCosmeticAndNeverClaimActiveWithoutVerifiedMethodAnchors() {
        val features = listOf(
            FeatureId.IOS_UI_STYLE,
            FeatureId.STATUS_BLUR,
            FeatureId.CONVERSATION_PREVIEW,
            FeatureId.EDITED_MESSAGE_STYLING,
            FeatureId.APPEARANCE_MODE,
            FeatureId.CUSTOM_STYLE_AND_ICONS,
            FeatureId.HOME_CHAT_LAYOUT,
        ).associate { it.key to true }
        val config = WpiosConfig.default().copy(masterEnabled = true, featureStates = features)
        val reporter = HookHealthReporter()
        val registry = HookRegistry(UiHookModules.createAll())
        registry.installAll(
            context = HookInstallContext(
                config = config,
                processName = "com.whatsapp",
                classLookup = object : ClassLookup {
                    override fun findClass(name: String): Class<*>? = null
                    override fun declaredExecutables(className: String): List<ExecutableDescriptor> = emptyList()
                },
                anchorResolver = AnchorResolver(),
                healthReporter = reporter,
                rateLimiter = RateLimiter(10, 10, 1000L),
                logger = object : HookLogger {
                    override fun log(level: Int, tag: String, message: String, error: Throwable?) = Unit
                },
            ),
            safeModeActive = false,
        )
        assertEquals(0, registry.activeHandleCount())
        assertEquals(7, reporter.snapshotEntries().size)
        assertFalse(reporter.hasPrivacyAlert())
    }

    @Test
    fun regressionChecksForHexSignsTranslucentSurfaceNanBlurCustomAliasAndLocalePrimarySubtag() {
        assertEquals(null, ContrastGuard.parseHexColor("#-12345"))
        assertEquals(null, ContrastGuard.parseHexColor("#+12345"))
        assertEquals(null, ContrastGuard.parseHexColor("#-1234567"))

        val transparentSurface = ThemeManifest(
            id = "alpha-spoof",
            displayName = "Alpha Spoof",
            versionCode = 1,
            tokens = mapOf(
                "background" to "#000000",
                "surface" to "#00FFFFFF",
                "on_surface" to "#111111",
            ),
        )
        val alphaRes = ThemeTokenApplier.applyManifest(transparentSurface, ThemeMode.DARK, systemInDarkMode = true)
        assertTrue(alphaRes.usedFallback)

        val nanBlur = StatusBlurPolicy.decide(enabled = true, apiLevel = 35, requestedRadiusPx = Float.NaN, isHardwareBitmap = false, isSecureOrHdrSurface = false)
        assertEquals(StatusBlurPolicy.MIN_RADIUS_PX, nanBlur.radiusPx, 0.001f)

        val customKnown = setOf("com.mbios.line.AltA", "com.mbios.line.AltB")
        val customRecovery = LauncherAliasGuard.ensureAtLeastOneEnabled(emptySet(), customKnown)
        assertTrue(customRecovery.allowed)
        assertTrue(customRecovery.enableAliases.single() in customKnown)
        assertFalse(LauncherAliasGuard.ensureAtLeastOneEnabled(emptySet(), emptySet()).allowed)

        assertEquals(SupportedLocale.ENGLISH, LocaleHelper.fromTag("invalid"))
        assertEquals(SupportedLocale.ENGLISH, LocaleHelper.fromTag("estimate"))
        assertEquals(SupportedLocale.ENGLISH, LocaleHelper.fromTag("high"))
        assertEquals(SupportedLocale.ENGLISH, LocaleHelper.fromTag("archive"))
        assertEquals(SupportedLocale.INDONESIAN, LocaleHelper.fromTag("id-ID"))
        assertEquals(SupportedLocale.INDONESIAN, LocaleHelper.fromTag("in_ID"))
    }
}
