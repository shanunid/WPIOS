package com.mbios.line.xposed

import android.app.Activity
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import io.github.libxposed.api.XposedInterface

/**
 * Clean-room privacy hooks built on libxposed API 101/102 targeting verified WhatsApp 2.27.1.71
 * classes and R8-merged methods. Reports honest ACTIVE vs UNSUPPORTED status for every surface.
 */
object PrivacyHooks {
    fun install(classLoader: ClassLoader, ctx: HookInstallContext) {
        installReplyTrackerHook(classLoader, ctx)
        installMergedJobReceiptHook(classLoader, ctx)
        installHideOnlineHook(classLoader, ctx)
        installHideTypingHook(classLoader, ctx)
        installAeroplaneModeHook(ctx)
        installCallGuardHook(classLoader, ctx)

        // Honestly report features whose full return/state contract requires further DEX verification.
        ctx.registry.record("privacy.anti_revoke", HookStatus.UNSUPPORTED, "requires_revoke_contract_map")
        ctx.registry.record("privacy.forward_tag", HookStatus.UNSUPPORTED, "requires_dex_mapping")
    }

    private fun installReplyTrackerHook(classLoader: ClassLoader, ctx: HookInstallContext) {
        val clazz = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_JOB_SEND_E2E_MESSAGE)
        // Prefer real Job.onRun() (A0Z()) over ContextAware.setContext() (Cqd(Context)).
        val runMethod = clazz?.let {
            SignatureScanner.findJobOnRunMethod(it) ?: SignatureScanner.findJobRunMethod(it)
        }
        if (runMethod == null) {
            ctx.registry.record("privacy.reply_tracker", HookStatus.UNSUPPORTED, "send_e2e_job_missing")
            return
        }
        val handle = ctx.hookExecutable(
            hookId = "privacy.reply_tracker",
            executable = runMethod,
            hooker = XposedInterface.Hooker { chain ->
                val target = chain.thisObject
                val jid = SignatureScanner.readStringField(target, "jid")
                val recipient = SignatureScanner.readStringField(target, "recipientRawJid")
                ctx.repliedTracker.markReplied(jid)
                if (!recipient.isNullOrBlank()) ctx.repliedTracker.markReplied(recipient)
                chain.proceed()
            },
        )
        if (handle != null) {
            ctx.registry.record("privacy.reply_tracker", HookStatus.ACTIVE, "method=${runMethod.name}")
        }
    }

    /**
     * In stock WhatsApp 2.27.1.71, R8 merged onRun() (`A0Z(): void`) for SendReadReceiptJob,
     * SendPlayedReceiptJobV2, SendNewsletterStatusViewReceiptJob, and SendViewReceiptJob into
     * Lorg/whispersystems/jobqueue/Job.A0Z(). Hooking Cqd(Context) only intercepted DI injection.
     */
    private fun installMergedJobReceiptHook(classLoader: ClassLoader, ctx: HookInstallContext) {
        val jobBase = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_JOB_BASE)
        val onRun = jobBase?.let(SignatureScanner::findJobOnRunMethod)
        if (onRun == null) {
            ctx.registry.record("privacy.read_receipts", HookStatus.UNSUPPORTED, "job_a0z_missing")
            ctx.registry.record("privacy.played_receipts", HookStatus.UNSUPPORTED, "job_a0z_missing")
            ctx.registry.record("privacy.status_view_receipts", HookStatus.UNSUPPORTED, "job_a0z_missing")
            return
        }
        val handle = ctx.hookExecutable(
            hookId = "privacy.job_on_run_receipts",
            executable = onRun,
            hooker = XposedInterface.Hooker { chain ->
                val job = chain.thisObject ?: return@Hooker chain.proceed()
                val clsName = job.javaClass.name
                when (clsName) {
                    SignatureScanner.WA_JOB_SEND_READ_RECEIPT -> {
                        val jid = SignatureScanner.readStringField(job, "jid")
                        val receiptClass = SignatureScanner.readStringField(job, "receiptClass")
                        val forceSelf = SignatureScanner.readBooleanField(job, "shouldForceReadSelfReceipt")
                        val cfg = ctx.config()
                        val replied = ctx.repliedTracker.hasRepliedRecently(jid)
                        if (!forceSelf && ReceiptPolicy.shouldSuppressReadReceipt(
                                config = cfg,
                                rawJid = jid,
                                receiptClass = receiptClass,
                                hasRepliedRecently = replied,
                            )
                        ) {
                            ctx.registry.incrementIntercept("privacy.read_receipts")
                            return@Hooker null
                        }
                    }

                    SignatureScanner.WA_JOB_SEND_PLAYED_RECEIPT -> {
                        val toRawJid = SignatureScanner.readStringField(job, "toRawJid")
                        val selfFromPeer = SignatureScanner.readBooleanField(job, "playedSelfFromPeer")
                        val replied = ctx.repliedTracker.hasRepliedRecently(toRawJid)
                        if (ReceiptPolicy.shouldSuppressPlayedReceipt(
                                config = ctx.config(),
                                toRawJid = toRawJid,
                                hasRepliedRecently = replied,
                                playedSelfFromPeer = selfFromPeer,
                            )
                        ) {
                            ctx.registry.incrementIntercept("privacy.played_receipts")
                            return@Hooker null
                        }
                    }

                    SignatureScanner.WA_JOB_SEND_NEWSLETTER_STATUS_VIEW,
                    SignatureScanner.WA_JOB_SEND_NEWSLETTER_VIEW,
                    -> {
                        if (ReceiptPolicy.shouldSuppressStatusViewReceipt(ctx.config())) {
                            ctx.registry.incrementIntercept("privacy.status_view_receipts")
                            return@Hooker null
                        }
                    }
                }
                chain.proceed()
            },
        )
        if (handle != null) {
            val detail = "Job.${onRun.name}"
            ctx.registry.record("privacy.read_receipts", HookStatus.ACTIVE, detail)
            ctx.registry.record("privacy.played_receipts", HookStatus.ACTIVE, detail)
            ctx.registry.record("privacy.status_view_receipts", HookStatus.ACTIVE, detail)
        } else {
            ctx.registry.record("privacy.read_receipts", HookStatus.ERROR, "hook_failed")
            ctx.registry.record("privacy.played_receipts", HookStatus.ERROR, "hook_failed")
            ctx.registry.record("privacy.status_view_receipts", HookStatus.ERROR, "hook_failed")
        }
    }

    /**
     * Verified in WhatsApp 2.27.1.71 DEX: `X.13u.A00(X.13u, boolean)` transitions
     * PresenceStateManager into `available` ("presencestatemanager/setAvailable/new-state:").
     * Skipping it keeps the user unavailable without blocking `setUnavailable` (`X.13u.A01`).
     */
    private fun installHideOnlineHook(classLoader: ClassLoader, ctx: HookInstallContext) {
        val manager = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_PRESENCE_MANAGER)
        val setAvailable = manager?.let {
            SignatureScanner.findDeclaredMethodOrNull(
                it,
                SignatureScanner.WA_PRESENCE_SET_AVAILABLE,
                it,
                Boolean::class.javaPrimitiveType!!,
            )
        }
        if (setAvailable == null) {
            ctx.registry.record("privacy.hide_online_xmpp", HookStatus.UNSUPPORTED, "presence_mgr_missing")
            return
        }
        val handle = ctx.hookExecutable(
            hookId = "privacy.hide_online_xmpp",
            executable = setAvailable,
            hooker = XposedInterface.Hooker { chain ->
                val cfg = ctx.config().normalized()
                val priv = cfg.privacy
                if (cfg.masterEnabled == true &&
                    (priv?.hideOnline == true || priv?.lastSeenFreezeEnabled == true)
                ) {
                    ctx.registry.incrementIntercept("privacy.hide_online_xmpp")
                    return@Hooker null
                }
                chain.proceed()
            },
        )
        if (handle != null) {
            ctx.registry.record(
                "privacy.hide_online_xmpp",
                HookStatus.ACTIVE,
                "${SignatureScanner.WA_PRESENCE_MANAGER}.${SignatureScanner.WA_PRESENCE_SET_AVAILABLE}",
            )
        }
    }

    /**
     * Verified in WhatsApp 2.27.1.71 DEX: `X.Cj9.A01(X.0CU, UserJid, X.Cj9, int)` emits
     * `<chatstate><composing .../></chatstate>` for typing, audio recording, and sticker states
     * ("HandleMeComposing/sendComposing; toJid="). Returning early leaves `paused` untouched.
     */
    private fun installHideTypingHook(classLoader: ClassLoader, ctx: HookInstallContext) {
        val sender = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_CHATSTATE_SENDER)
        val jidHolder = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_JID_HOLDER)
        val userJid = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_USER_JID)
        val sendComposing = if (sender != null && jidHolder != null && userJid != null) {
            SignatureScanner.findDeclaredMethodOrNull(
                sender,
                SignatureScanner.WA_CHATSTATE_SEND_COMPOSING,
                jidHolder,
                userJid,
                sender,
                Int::class.javaPrimitiveType!!,
            )
        } else {
            null
        }
        if (sendComposing == null) {
            ctx.registry.record("privacy.typing", HookStatus.UNSUPPORTED, "chatstate_sender_missing")
            return
        }
        val handle = ctx.hookExecutable(
            hookId = "privacy.typing",
            executable = sendComposing,
            hooker = XposedInterface.Hooker { chain ->
                val cfg = ctx.config().normalized()
                if (cfg.masterEnabled == true && cfg.privacy?.hideTypingTrigger == true) {
                    ctx.registry.incrementIntercept("privacy.typing")
                    return@Hooker null
                }
                chain.proceed()
            },
        )
        if (handle != null) {
            ctx.registry.record(
                "privacy.typing",
                HookStatus.ACTIVE,
                "${SignatureScanner.WA_CHATSTATE_SENDER}.${SignatureScanner.WA_CHATSTATE_SEND_COMPOSING}",
            )
        }
    }

    private fun installAeroplaneModeHook(ctx: HookInstallContext) {
        val getCaps = SignatureScanner.findDeclaredMethodOrNull(
            ConnectivityManager::class.java,
            "getNetworkCapabilities",
            Network::class.java,
        )
        val hasCap = SignatureScanner.findDeclaredMethodOrNull(
            NetworkCapabilities::class.java,
            "hasCapability",
            Int::class.javaPrimitiveType!!,
        )
        var hooked = 0
        if (getCaps != null) {
            if (ctx.hookExecutable(
                    hookId = "privacy.aeroplane.getCaps",
                    executable = getCaps,
                    hooker = XposedInterface.Hooker { chain ->
                        val cfg = ctx.config().normalized()
                        if (cfg.masterEnabled == true && cfg.privacy?.aeroplaneMode == true) {
                            ctx.registry.incrementIntercept("privacy.aeroplane_mode")
                            return@Hooker null
                        }
                        chain.proceed()
                    },
                ) != null
            ) hooked++
        }
        if (hasCap != null) {
            if (ctx.hookExecutable(
                    hookId = "privacy.aeroplane.hasCap",
                    executable = hasCap,
                    hooker = XposedInterface.Hooker { chain ->
                        val cfg = ctx.config().normalized()
                        if (cfg.masterEnabled == true && cfg.privacy?.aeroplaneMode == true) {
                            val cap = chain.getArg(0) as? Int
                            if (cap == NetworkCapabilities.NET_CAPABILITY_INTERNET ||
                                cap == NetworkCapabilities.NET_CAPABILITY_VALIDATED
                            ) {
                                ctx.registry.incrementIntercept("privacy.aeroplane_mode")
                                return@Hooker false
                            }
                        }
                        chain.proceed()
                    },
                ) != null
            ) hooked++
        }
        if (hooked > 0) {
            ctx.registry.record("privacy.aeroplane_mode", HookStatus.ACTIVE, "hooks=$hooked")
        } else {
            ctx.registry.record("privacy.aeroplane_mode", HookStatus.UNSUPPORTED, "connectivity_api_missing")
        }
    }

    private fun installCallGuardHook(classLoader: ClassLoader, ctx: HookInstallContext) {
        val voipClass = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_VOIP_ACTIVITY)
        val onCreate = voipClass?.let {
            SignatureScanner.findDeclaredMethodOrNull(it, "onCreate", Bundle::class.java)
                ?: runCatching { it.getMethod("onCreate", Bundle::class.java) }.getOrNull()
        }
        if (onCreate == null) {
            ctx.registry.record("privacy.call_guard", HookStatus.UNSUPPORTED, "voip_activity_missing")
            return
        }
        val handle = ctx.hookExecutable(
            hookId = "privacy.call_guard",
            executable = onCreate,
            hooker = XposedInterface.Hooker { chain ->
                val res = chain.proceed()
                val activity = chain.thisObject as? Activity ?: return@Hooker res
                val intent: Intent? = activity.intent
                val isOutgoing = intent?.getBooleanExtra("is_outgoing", false) == true ||
                    intent?.action?.contains("OUTGOING", ignoreCase = true) == true
                if (ReceiptPolicy.shouldBlockIncomingCall(ctx.config(), isOutgoing = isOutgoing)) {
                    ctx.registry.incrementIntercept("privacy.call_guard")
                    activity.finish()
                }
                res
            },
        )
        if (handle != null) {
            ctx.registry.record("privacy.call_guard", HookStatus.ACTIVE, "voip_guard_ready")
        }
    }
}
