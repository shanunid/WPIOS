package com.mbios.line.xposed

import android.app.Activity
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
        installDeliveryReceiptHook(classLoader, ctx)
        installHideOnlineHook(classLoader, ctx)
        installHideTypingHook(classLoader, ctx)
        installAntiRevokeHook(classLoader, ctx)
        installAeroplaneModeHook(ctx)
        installCallGuardHook(classLoader, ctx)

        // Honestly report features whose DEX contract is not yet verified.
        ctx.registry.record("privacy.forward_tag", HookStatus.UNSUPPORTED, "requires_dex_mapping")
    }

    private fun extractJidRawString(jidObj: Any?): String? {
        if (jidObj == null) return null
        return runCatching {
            val m = jidObj.javaClass.getMethod("getRawString")
            m.invoke(jidObj) as? String
        }.getOrNull() ?: runCatching { jidObj.toString() }.getOrNull()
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
     * Verified in WhatsApp 2.27.1.71 DEX: `X.12s.A0e(X.1KM, X.F69, X.EDK, int)` sends normal
     * delivery receipts (2nd grey tick; logs "ReadReceipts/sendDeliveryReceiptIfNotRetry"), and
     * `X.12s.A0f(X.1KM, X.EDK)` sends status/broadcast delivery receipts.
     */
    private fun installDeliveryReceiptHook(classLoader: ClassLoader, ctx: HookInstallContext) {
        val helper = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_DELIVERY_RECEIPT_HELPER)
        val ackable = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_DELIVERY_ARG_ACKABLE)
        val argCtx = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_DELIVERY_ARG_CTX)
        val stanzaClass = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_DELIVERY_ARG_STANZA)
        if (helper == null || ackable == null || stanzaClass == null) {
            ctx.registry.record("privacy.second_tick_delivery", HookStatus.UNSUPPORTED, "delivery_helper_missing")
            return
        }
        var hooked = 0
        val sendMethod = if (argCtx != null) {
            SignatureScanner.findDeclaredMethodOrNull(
                helper,
                SignatureScanner.WA_DELIVERY_SEND_METHOD,
                ackable,
                argCtx,
                stanzaClass,
                Int::class.javaPrimitiveType!!,
            )
        } else {
            null
        }
        if (sendMethod != null) {
            val handle = ctx.hookExecutable(
                hookId = "privacy.second_tick_delivery.send",
                executable = sendMethod,
                hooker = XposedInterface.Hooker { chain ->
                    val stanza = chain.getArg(2)
                    val jidObj = SignatureScanner.readObjectField(stanza, SignatureScanner.WA_DELIVERY_STANZA_JID_FIELD)
                    val rawJid = extractJidRawString(jidObj)
                    if (ReceiptPolicy.shouldSuppressDeliveryReceipt(ctx.config(), rawJid)) {
                        ctx.registry.incrementIntercept("privacy.second_tick_delivery")
                        return@Hooker null
                    }
                    chain.proceed()
                },
            )
            if (handle != null) hooked++
        }
        val statusMethod = SignatureScanner.findDeclaredMethodOrNull(
            helper,
            SignatureScanner.WA_DELIVERY_STATUS_METHOD,
            ackable,
            stanzaClass,
        )
        if (statusMethod != null) {
            val handle = ctx.hookExecutable(
                hookId = "privacy.second_tick_delivery.status",
                executable = statusMethod,
                hooker = XposedInterface.Hooker { chain ->
                    val stanza = chain.getArg(1)
                    val jidObj = SignatureScanner.readObjectField(stanza, SignatureScanner.WA_DELIVERY_STANZA_JID_FIELD)
                    val rawJid = extractJidRawString(jidObj)
                    if (ReceiptPolicy.shouldSuppressDeliveryReceipt(ctx.config(), rawJid)) {
                        ctx.registry.incrementIntercept("privacy.second_tick_delivery")
                        return@Hooker null
                    }
                    chain.proceed()
                },
            )
            if (handle != null) hooked++
        }
        if (hooked > 0) {
            ctx.registry.record(
                "privacy.second_tick_delivery",
                HookStatus.ACTIVE,
                "${SignatureScanner.WA_DELIVERY_RECEIPT_HELPER}:hooks=$hooked",
            )
        } else {
            ctx.registry.record("privacy.second_tick_delivery", HookStatus.UNSUPPORTED, "delivery_methods_missing")
        }
    }

    /**
     * Verified in WhatsApp 2.27.1.71 DEX: `X.13u.A00(X.13u, boolean)` first performs
     * ScreenLockReceiver bookkeeping (`X.0Lx.A0W(locked)`), then checks `X.10T.A00` (1=available,
     * 2=transitioning to unavailable, 3=unavailable) and only dispatches `sendAvailableForChat`
     * when `setIfUnavailable == true`.
     * Passing `false` preserves screen-lock bookkeeping while suppressing `sendAvailableForChat`;
     * when `state == 2`, returning early avoids cancelling the pending unavailable transition.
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
                    val targetMgr = chain.getArg(0) ?: return@Hooker chain.proceed()
                    val provider = SignatureScanner.readObjectField(
                        targetMgr,
                        SignatureScanner.WA_PRESENCE_STATE_PROVIDER_FIELD,
                    )
                    val stateHolder = provider?.let {
                        runCatching { it.javaClass.getMethod("get").invoke(it) }.getOrNull()
                    }
                    val state = SignatureScanner.readIntField(
                        stateHolder,
                        SignatureScanner.WA_PRESENCE_STATE_INT_FIELD,
                    )
                    ctx.registry.incrementIntercept("privacy.hide_online_xmpp")
                    if (state == 2) {
                        return@Hooker null
                    }
                    return@Hooker chain.proceed(arrayOf<Any>(targetMgr, false))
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

    /**
     * Verified in WhatsApp 2.27.1.71 DEX: `X.1CK.A02(X.1CK, X.18K, int, boolean, boolean): X.LEw`
     * processes revoke messages (`X.1xg`, messageType=64). Returning `new X.LEw(X.LtE.A00, false)`
     * matches the method's native failure/no-op path (lines 021-024) without affecting edits or
     * the user's own delete-for-everyone (`fromMe == true`).
     */
    private fun installAntiRevokeHook(classLoader: ClassLoader, ctx: HookInstallContext) {
        val processor = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_REVOKE_PROCESSOR)
        val fMsgBase = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_FMESSAGE_BASE)
        val resultClass = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_REVOKE_RESULT)
        val reasonIface = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_REVOKE_REASON_IFACE)
        val failureUnitClass = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_REVOKE_FAILURE_UNIT)
        val failureUnit = failureUnitClass?.let {
            runCatching { it.getField("A00").get(null) }.getOrNull()
        }
        val resultCtor = if (resultClass != null && reasonIface != null) {
            runCatching {
                resultClass.getDeclaredConstructor(reasonIface, Boolean::class.javaPrimitiveType!!)
                    .apply { isAccessible = true }
            }.getOrNull()
        } else {
            null
        }
        val processMethod = if (processor != null && fMsgBase != null) {
            SignatureScanner.findDeclaredMethodOrNull(
                processor,
                SignatureScanner.WA_REVOKE_PROCESS_METHOD,
                processor,
                fMsgBase,
                Int::class.javaPrimitiveType!!,
                Boolean::class.javaPrimitiveType!!,
                Boolean::class.javaPrimitiveType!!,
            )
        } else {
            null
        }
        if (processMethod == null || resultCtor == null || failureUnit == null) {
            ctx.registry.record("privacy.anti_revoke", HookStatus.UNSUPPORTED, "revoke_processor_missing")
            ctx.registry.record("privacy.anti_delete_status", HookStatus.UNSUPPORTED, "revoke_processor_missing")
            return
        }
        val handle = ctx.hookExecutable(
            hookId = "privacy.anti_revoke",
            executable = processMethod,
            hooker = XposedInterface.Hooker { chain ->
                val msg = chain.getArg(1) ?: return@Hooker chain.proceed()
                val isRevokeMsg = msg.javaClass.name == SignatureScanner.WA_REVOKE_MSG_CLASS ||
                    SignatureScanner.readIntField(msg, SignatureScanner.WA_FMESSAGE_TYPE_FIELD) == 64
                if (!isRevokeMsg) return@Hooker chain.proceed()
                val key = SignatureScanner.readObjectField(msg, SignatureScanner.WA_FMESSAGE_KEY_FIELD)
                    ?: return@Hooker chain.proceed()
                val fromMe = SignatureScanner.readBooleanField(key, SignatureScanner.WA_FMESSAGE_KEY_FROM_ME_FIELD)
                val rawJid = extractJidRawString(
                    SignatureScanner.readObjectField(key, SignatureScanner.WA_FMESSAGE_KEY_JID_FIELD),
                )
                if (ReceiptPolicy.shouldSuppressRevoke(ctx.config(), rawJid, fromMe)) {
                    val hookMetric = if (ReceiptPolicy.classifyJid(rawJid) == ReceiptPolicy.JidKind.STATUS) {
                        "privacy.anti_delete_status"
                    } else {
                        "privacy.anti_revoke"
                    }
                    val noOp = runCatching { resultCtor.newInstance(failureUnit, false) }.getOrNull()
                    if (noOp != null) {
                        ctx.registry.incrementIntercept(hookMetric)
                        return@Hooker noOp
                    }
                }
                chain.proceed()
            },
        )
        if (handle != null) {
            val detail = "${SignatureScanner.WA_REVOKE_PROCESSOR}.${SignatureScanner.WA_REVOKE_PROCESS_METHOD}"
            ctx.registry.record("privacy.anti_revoke", HookStatus.ACTIVE, detail)
            ctx.registry.record("privacy.anti_delete_status", HookStatus.ACTIVE, detail)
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
        val getCallInfo = voipClass?.let {
            SignatureScanner.findDeclaredMethodOrNull(it, SignatureScanner.WA_VOIP_GET_CALL_INFO, it)
        }
        if (onCreate == null || getCallInfo == null) {
            ctx.registry.record("privacy.call_guard", HookStatus.UNSUPPORTED, "voip_callinfo_missing")
            return
        }
        val handle = ctx.hookExecutable(
            hookId = "privacy.call_guard",
            executable = onCreate,
            hooker = XposedInterface.Hooker { chain ->
                val res = chain.proceed()
                val activity = chain.thisObject as? Activity ?: return@Hooker res
                // Verified in WA 2.27.1.71 DEX: VoipActivityV2.A09(activity) returns CallInfo
                // whose `isCaller` boolean distinguishes outgoing vs incoming calls.
                // Fail-open when CallInfo is unavailable so outgoing calls are never killed.
                val callInfo = runCatching { getCallInfo.invoke(null, activity) }.getOrNull()
                    ?: return@Hooker res
                val isCaller = SignatureScanner.readBooleanField(callInfo, "isCaller")
                if (ReceiptPolicy.shouldBlockIncomingCall(ctx.config(), isOutgoing = isCaller)) {
                    ctx.registry.incrementIntercept("privacy.call_guard")
                    activity.finish()
                }
                res
            },
        )
        if (handle != null) {
            ctx.registry.record("privacy.call_guard", HookStatus.ACTIVE, "voip_callinfo_guard")
        }
    }
}
