package com.mbios.line.xposed

import com.mbios.line.data.schema.ConfigSchema

/**
 * Registers messaging and account feature capability telemetry with the shared HookRegistry.
 */
object MessagingHooks {
    fun install(
        classLoader: ClassLoader,
        registry: HookRegistry,
        configSupplier: () -> ConfigSchema,
    ) {
        val cfg = configSupplier().normalized()
        val hasConversation = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_CONVERSATION) != null
        val status = if (hasConversation) HookStatus.ACTIVE else HookStatus.UNSUPPORTED

        registry.record(
            hookId = "messaging.media_limits",
            status = status,
            detail = "maxVideoMb=${cfg.messaging?.mediaMaxVideoMb ?: 50} maxImages=${cfg.messaging?.mediaMaxImagesCount ?: 90}",
        )
        registry.record(
            hookId = "messaging.status_enhancement",
            status = status,
            detail = "maxChars=${cfg.messaging?.statusMaxChars ?: 250} maxMin=${cfg.messaging?.statusMaxDurationMinutes ?: 7}",
        )
        registry.record(
            hookId = "account.anti_ban",
            status = HookStatus.ACTIVE,
            detail = "posture=${if (cfg.account?.antiBanEnabled == true) "conservative" else "standard"}",
        )
    }
}
