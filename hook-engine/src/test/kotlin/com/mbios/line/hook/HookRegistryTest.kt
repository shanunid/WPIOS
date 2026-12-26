package com.mbios.line.hook

import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.HookStatus
import com.mbios.line.contract.WpiosConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HookRegistryTest {
    private class CountingHandle(override val executableKey: String) : HookHandleAdapter {
        var unhookCalls = 0
        override fun unhook() {
            unhookCalls++
        }
    }

    private fun testContext(reporter: HookHealthReporter): HookInstallContext {
        val lookup = object : ClassLookup {
            override fun findClass(name: String): Class<*>? = null
            override fun declaredExecutables(className: String): List<ExecutableDescriptor> = emptyList()
        }
        val logger = object : HookLogger {
            override fun log(level: Int, tag: String, message: String, error: Throwable?) = Unit
        }
        return HookInstallContext(
            config = WpiosConfig.default().copy(masterEnabled = true),
            processName = "com.whatsapp",
            classLookup = lookup,
            anchorResolver = AnchorResolver(),
            healthReporter = reporter,
            rateLimiter = RateLimiter(10, 10, 1000L),
            logger = logger,
        )
    }

    @Test
    fun deduplicatesHandlesAndPreventsReinstall() {
        val h1 = CountingHandle("Class#method")
        val h2 = CountingHandle("Class#method")
        var installs = 0
        val module = object : HookModule {
            override val hookId = "ui.sample"
            override val featureId = FeatureId.IOS_UI_STYLE
            override val category = HookFailureCategory.COSMETIC
            override val requiredAnchorIds = emptyList<String>()
            override fun install(context: HookInstallContext): HookInstallResult {
                installs++
                return HookInstallResult.Installed(listOf(h1, h2))
            }
            override fun teardown() = Unit
        }

        val reporter = HookHealthReporter()
        val registry = HookRegistry(listOf(module))
        val ctx = testContext(reporter)

        registry.installAll(ctx, safeModeActive = false)
        registry.installAll(ctx, safeModeActive = false)

        assertEquals(1, installs)
        assertEquals(1, registry.activeHandleCount())
        assertEquals(1, h2.unhookCalls)

        registry.uninstallAll()
        registry.uninstallAll()
        assertEquals(1, h1.unhookCalls)
        assertEquals(0, registry.activeHandleCount())
    }

    @Test
    fun distinguishesCosmeticDisableFromPrivacyDegradedAndSkipsNonCoreInSafeMode() {
        val cosmeticMiss = object : HookModule {
            override val hookId = "ui.missing"
            override val featureId = FeatureId.HOME_CHAT_LAYOUT
            override val category = HookFailureCategory.COSMETIC
            override val requiredAnchorIds = listOf("ui.home_nav_controls")
            override fun install(context: HookInstallContext) =
                HookInstallResult.AnchorMissing("ui.home_nav_controls", "nav not found (0/4)")
            override fun teardown() = Unit
        }
        val privacyMiss = object : HookModule {
            override val hookId = "privacy.blue_tick"
            override val featureId = FeatureId.HIDE_BLUE_TICK
            override val category = HookFailureCategory.PRIVACY_SECURITY
            override val requiredAnchorIds = listOf("privacy.read_receipt_send")
            override fun install(context: HookInstallContext) =
                HookInstallResult.AnchorMissing("privacy.read_receipt_send", "receipt anchor missing")
            override fun teardown() = Unit
        }

        val reporter = HookHealthReporter()
        HookRegistry(listOf(cosmeticMiss, privacyMiss)).installAll(testContext(reporter), safeModeActive = false)

        val entries = reporter.snapshotEntries().associateBy { it.hookId }
        assertEquals(HookStatus.MISSING, entries["ui.missing"]?.status)
        assertEquals(HookStatus.DEGRADED, entries["privacy.blue_tick"]?.status)
        assertTrue(reporter.hasPrivacyAlert())

        val safeReporter = HookHealthReporter()
        HookRegistry(listOf(cosmeticMiss, privacyMiss)).installAll(testContext(safeReporter), safeModeActive = true)
        assertTrue(safeReporter.snapshotEntries().all { it.status == HookStatus.SAFE_MODE_DISABLED })
        assertFalse(safeReporter.hasPrivacyAlert())
    }

    @Test
    fun healthReporterDeduplicatesRepeatedStatusEvents() {
        val logs = mutableListOf<String>()
        val logger = object : HookLogger {
            override fun log(level: Int, tag: String, message: String, error: Throwable?) {
                logs += message
            }
        }
        val reporter = HookHealthReporter(logger = logger)
        reporter.reportAnchorMiss("ui.nav", FeatureId.HOME_CHAT_LAYOUT, HookFailureCategory.COSMETIC, "0/4")
        reporter.reportAnchorMiss("ui.nav", FeatureId.HOME_CHAT_LAYOUT, HookFailureCategory.COSMETIC, "0/4")

        assertEquals(1, logs.size)
        assertEquals(2, reporter.totalFailureCount())
    }

    @Test
    fun emptyInstalledHandleListNeverReportsActive() {
        val emptyModule = object : HookModule {
            override val hookId = "privacy.empty"
            override val featureId = FeatureId.HIDE_ONLINE
            override val category = HookFailureCategory.PRIVACY_SECURITY
            override val requiredAnchorIds = emptyList<String>()
            override fun install(context: HookInstallContext) =
                HookInstallResult.Installed(emptyList())
            override fun teardown() = Unit
        }

        val reporter = HookHealthReporter()
        val registry = HookRegistry(listOf(emptyModule))
        registry.installAll(testContext(reporter), safeModeActive = false)

        val entry = reporter.snapshotEntries().single()
        assertEquals(HookStatus.FAILED, entry.status)
        assertTrue(reporter.hasPrivacyAlert())
        assertEquals(0, registry.activeHandleCount())
    }
}
