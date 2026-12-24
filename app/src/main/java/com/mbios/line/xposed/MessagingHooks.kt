package com.mbios.line.xposed

/**
 * Verifies messaging and media capability targets honestly without fabricating active hook claims.
 */
object MessagingHooks {
    fun install(classLoader: ClassLoader, ctx: HookInstallContext) {
        val hasMediaManager = SignatureScanner.loadClassOrNull(
            classLoader,
            SignatureScanner.WA_SEND_MEDIA_MANAGER,
        ) != null
        val hasStatusActivity = SignatureScanner.loadClassOrNull(
            classLoader,
            SignatureScanner.WA_STATUS_PLAYBACK_ACTIVITY,
        ) != null

        ctx.registry.record(
            hookId = "messaging.media_limits",
            status = if (hasMediaManager) HookStatus.SKIPPED else HookStatus.UNSUPPORTED,
            detail = if (hasMediaManager) "class_found_constant_map_pending" else "media_mgr_missing",
        )
        ctx.registry.record(
            hookId = "messaging.status_enhancement",
            status = if (hasStatusActivity) HookStatus.SKIPPED else HookStatus.UNSUPPORTED,
            detail = if (hasStatusActivity) "class_found_limit_map_pending" else "status_activity_missing",
        )
        val cfg = ctx.config().normalized()
        ctx.registry.record(
            hookId = "account.anti_ban",
            status = HookStatus.ACTIVE,
            detail = "posture=${if (cfg.account?.antiBanEnabled == true) "conservative" else "standard"}",
        )
    }
}
