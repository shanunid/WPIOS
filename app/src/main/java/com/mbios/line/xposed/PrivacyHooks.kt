package com.mbios.line.xposed

import android.app.Activity
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import io.github.libxposed.api.XposedInterface

/**
 * Clean-room privacy hooks built on libxposed API 101/102 targeting verified WhatsApp 2.27.1.71 classes.
 * Reports honest ACTIVE vs UNSUPPORTED status for every hook surface.
 */
object PrivacyHooks {
    fun install(classLoader: ClassLoader, ctx: HookInstallContext) {
        installReplyTrackerHook(classLoader, ctx)
        installReadReceiptHook(classLoader, ctx)
        installPlayedReceiptHook(classLoader, ctx)
        installNewsletterStatusViewHook(classLoader, ctx)
        installAeroplaneModeHook(ctx)
        installCallGuardHook(classLoader, ctx)

        // Honestly report features whose internal obfuscated XMPP/SQLite methods require version-specific DEX maps.
        ctx.registry.record("privacy.typing", HookStatus.UNSUPPORTED, "requires_dex_mapping")
        ctx.registry.record("privacy.anti_revoke", HookStatus.UNSUPPORTED, "requires_dex_mapping")
        ctx.registry.record("privacy.forward_tag", HookStatus.UNSUPPORTED, "requires_dex_mapping")
        ctx.registry.record("privacy.hide_online_xmpp", HookStatus.UNSUPPORTED, "requires_dex_mapping")
    }

    private fun installReplyTrackerHook(classLoader: ClassLoader, ctx: HookInstallContext) {
        val clazz = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_JOB_SEND_E2E_MESSAGE)
        val runMethod = clazz?.let(SignatureScanner::findJobRunMethod)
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

    private fun installReadReceiptHook(classLoader: ClassLoader, ctx: HookInstallContext) {
        val clazz = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_JOB_SEND_READ_RECEIPT)
        val runMethod = clazz?.let(SignatureScanner::findJobRunMethod)
        if (runMethod == null) {
            ctx.registry.record("privacy.read_receipts", HookStatus.UNSUPPORTED, "read_receipt_job_missing")
            return
        }
        val handle = ctx.hookExecutable(
            hookId = "privacy.read_receipts",
            executable = runMethod,
            hooker = XposedInterface.Hooker { chain ->
                val job = chain.thisObject
                val jid = SignatureScanner.readStringField(job, "jid")
                val receiptClass = SignatureScanner.readStringField(job, "receiptClass")
                val cfg = ctx.config()
                val replied = ctx.repliedTracker.hasRepliedRecently(jid)
                val suppress = ReceiptPolicy.shouldSuppressReadReceipt(
                    config = cfg,
                    rawJid = jid,
                    receiptClass = receiptClass,
                    hasRepliedRecently = replied,
                )
                if (suppress) {
                    ctx.registry.incrementIntercept("privacy.read_receipts")
                    return@Hooker null
                }
                chain.proceed()
            },
        )
        if (handle != null) {
            ctx.registry.record("privacy.read_receipts", HookStatus.ACTIVE, "method=${runMethod.name}")
        }
    }

    private fun installPlayedReceiptHook(classLoader: ClassLoader, ctx: HookInstallContext) {
        val clazz = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_JOB_SEND_PLAYED_RECEIPT)
        val runMethod = clazz?.let(SignatureScanner::findJobRunMethod)
        if (runMethod == null) {
            ctx.registry.record("privacy.played_receipts", HookStatus.UNSUPPORTED, "played_receipt_job_missing")
            return
        }
        val handle = ctx.hookExecutable(
            hookId = "privacy.played_receipts",
            executable = runMethod,
            hooker = XposedInterface.Hooker { chain ->
                val job = chain.thisObject
                val toRawJid = SignatureScanner.readStringField(job, "toRawJid")
                val selfFromPeer = SignatureScanner.readBooleanField(job, "playedSelfFromPeer")
                val replied = ctx.repliedTracker.hasRepliedRecently(toRawJid)
                if (ReceiptPolicy.shouldSuppressPlayedReceipt(ctx.config(), toRawJid, replied, selfFromPeer)) {
                    ctx.registry.incrementIntercept("privacy.played_receipts")
                    return@Hooker null
                }
                chain.proceed()
            },
        )
        if (handle != null) {
            ctx.registry.record("privacy.played_receipts", HookStatus.ACTIVE, "method=${runMethod.name}")
        }
    }

    private fun installNewsletterStatusViewHook(classLoader: ClassLoader, ctx: HookInstallContext) {
        val jobNames = listOf(
            SignatureScanner.WA_JOB_SEND_NEWSLETTER_STATUS_VIEW,
            SignatureScanner.WA_JOB_SEND_NEWSLETTER_VIEW,
        )
        var hooked = 0
        jobNames.forEach { name ->
            val clazz = SignatureScanner.loadClassOrNull(classLoader, name) ?: return@forEach
            val runMethod = SignatureScanner.findJobRunMethod(clazz) ?: return@forEach
            val handle = ctx.hookExecutable(
                hookId = "privacy.status_view.$name",
                executable = runMethod,
                hooker = XposedInterface.Hooker { chain ->
                    if (ReceiptPolicy.shouldSuppressStatusViewReceipt(ctx.config())) {
                        ctx.registry.incrementIntercept("privacy.status_view_receipts")
                        return@Hooker null
                    }
                    chain.proceed()
                },
            )
            if (handle != null) hooked++
        }
        if (hooked > 0) {
            ctx.registry.record("privacy.status_view_receipts", HookStatus.ACTIVE, "jobs=$hooked")
        } else {
            ctx.registry.record("privacy.status_view_receipts", HookStatus.UNSUPPORTED, "status_jobs_missing")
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
