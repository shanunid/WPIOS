package com.mbios.line.hook.media

import com.mbios.line.contract.FeatureId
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
import org.junit.Test

class MediaHookModulesTest {
    @Test
    fun mediaHookModulesStayUnverifiedUntilDecompilation() {
        val cfg = WpiosConfig.default().copy(
            masterEnabled = true,
            featureStates = mapOf(
                FeatureId.DELETE_AFTER_SEND.key to true,
                FeatureId.ADVANCED_MEDIA_SEND.key to true,
                FeatureId.STATUS_ENHANCEMENT.key to true,
            ),
        )
        val reporter = HookHealthReporter()
        val registry = HookRegistry(MediaHookModules.createAll())
        registry.installAll(
            context = HookInstallContext(
                config = cfg,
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
        assertEquals(3, reporter.snapshotEntries().size)
    }
}
