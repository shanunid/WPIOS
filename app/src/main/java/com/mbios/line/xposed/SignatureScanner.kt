package com.mbios.line.xposed

import android.content.Context
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Clean-room runtime target catalog grounded in class names verified inside stock WhatsApp 2.27.1.71.
 */
object SignatureScanner {
    const val WA_HOME_ACTIVITY = "com.whatsapp.home.ui.HomeActivity"
    const val WA_CONVERSATION = "com.whatsapp.Conversation"
    const val WA_CONVERSATIONS_FRAGMENT = "com.whatsapp.conversationslist.ConversationsFragment"
    const val WA_CHAT_PEEK_FRAGMENT = "com.whatsapp.conversationslist.chatpeek.ChatPeekFragment"
    const val WA_SETTINGS_TAB = "com.whatsapp.settings.ui.main.SettingsTabActivity"
    const val WA_SETTINGS_NOTIF = "com.whatsapp.settings.ui.SettingsNotifications"
    const val WA_STATUS_PLAYBACK_ACTIVITY = "com.whatsapp.status.playback.StatusPlaybackActivity"
    const val WA_PRESENCE_PRIVACY = "com.whatsapp.lastseen.PresencePrivacyActivity"
    const val WA_CHAT_LOCK = "com.whatsapp.chatlock.ui.ChatLockSettingsActivity"
    const val WA_CALL_SPAM = "com.whatsapp.calling.ui.spam.CallSpamActivity"
    const val WA_VOIP_ACTIVITY = "com.whatsapp.calling.ui.VoipActivityV2"

    // JobQueue classes verified in WhatsApp 2.27.1.71 DEX
    const val WA_JOB_BASE = "org.whispersystems.jobqueue.Job"
    const val WA_JOB_SEND_READ_RECEIPT = "com.whatsapp.messaging.receipts.jobqueue.job.SendReadReceiptJob"
    const val WA_JOB_SEND_PLAYED_RECEIPT = "com.whatsapp.messaging.receipts.jobqueue.job.SendPlayedReceiptJobV2"
    const val WA_JOB_SEND_NEWSLETTER_STATUS_VIEW = "com.whatsapp.status.api.SendNewsletterStatusViewReceiptJob"
    const val WA_JOB_SEND_NEWSLETTER_VIEW = "com.whatsapp.newsletter.messages.job.SendViewReceiptJob"
    const val WA_JOB_SEND_E2E_MESSAGE = "com.whatsapp.jobqueue.job.SendE2EMessageJob"
    const val WA_SEND_MEDIA_MANAGER = "com.whatsapp.media.SendMediaMessageManager"
    // In WA 2.27.1.71 DEX: Cqd(Context) is ContextAware.setContext DI injection; A0Z() is Job.onRun().
    const val WA_JOB_RUN_METHOD = "Cqd"
    const val WA_JOB_BASE_RUN_METHOD = "A0Z"

    // Bottom navigation views verified in WhatsApp 2.27.1.71 DEX
    const val WA_BOTTOM_BAR = "com.whatsapp.ui.wds.components.bottombar.WDSBottomBar"
    const val WA_LEGACY_BOTTOM_NAV = "com.whatsapp.home.ui.HomeLegacyBottomNavigationView"
    const val WA_BOTTOM_BAR_BASE_1 = "X.1N4"
    const val WA_BOTTOM_BAR_BASE_2 = "X.1N2"
    const val WA_MENU_VIEW_ITEMS_FIELD = "A0J"

    // Presence & chatstate obfuscated targets verified in WhatsApp 2.27.1.71 DEX
    // X.13u.A00(X.13u, boolean): logs "presencestatemanager/setAvailable/new-state:"
    const val WA_PRESENCE_MANAGER = "X.13u"
    const val WA_PRESENCE_SET_AVAILABLE = "A00"
    const val WA_PRESENCE_STATE_PROVIDER_FIELD = "A03"
    const val WA_PRESENCE_STATE_INT_FIELD = "A00"
    // X.Cj9.A01(X.0CU, UserJid, X.Cj9, int): logs "HandleMeComposing/sendComposing; toJid="
    const val WA_CHATSTATE_SENDER = "X.Cj9"
    const val WA_CHATSTATE_SEND_COMPOSING = "A01"
    const val WA_JID_HOLDER = "X.0CU"
    const val WA_USER_JID = "com.whatsapp.infra.core.jid.UserJid"

    // Delivery receipt (2nd tick) targets verified in WhatsApp 2.27.1.71 DEX
    // X.12s.A0e(X.1KM, X.F69, X.EDK, int): logs "ReadReceipts/sendDeliveryReceiptIfNotRetry"
    // X.12s.A0f(X.1KM, X.EDK): status/broadcast delivery receipt path
    const val WA_DELIVERY_RECEIPT_HELPER = "X.12s"
    const val WA_DELIVERY_SEND_METHOD = "A0e"
    const val WA_DELIVERY_STATUS_METHOD = "A0f"
    const val WA_DELIVERY_ARG_ACKABLE = "X.1KM"
    const val WA_DELIVERY_ARG_CTX = "X.F69"
    const val WA_DELIVERY_ARG_STANZA = "X.EDK"
    const val WA_DELIVERY_STANZA_JID_FIELD = "A07"

    // Revoke (anti-delete messages & status) targets verified in WhatsApp 2.27.1.71 DEX
    // X.1CK.A02(X.1CK, X.18K, int, boolean, boolean): X.LEw
    const val WA_REVOKE_PROCESSOR = "X.1CK"
    const val WA_REVOKE_PROCESS_METHOD = "A02"
    const val WA_FMESSAGE_BASE = "X.18K"
    const val WA_FMESSAGE_KEY_FIELD = "A0j"
    const val WA_FMESSAGE_TYPE_FIELD = "A0i"
    const val WA_FMESSAGE_KEY_JID_FIELD = "A00"
    const val WA_FMESSAGE_KEY_FROM_ME_FIELD = "A02"
    const val WA_REVOKE_MSG_CLASS = "X.1xg"
    const val WA_REVOKE_RESULT = "X.LEw"
    const val WA_REVOKE_REASON_IFACE = "X.MFI"
    const val WA_REVOKE_FAILURE_UNIT = "X.LtE"
    const val WA_REVOKE_MSG_STORE = "X.EkC"
    const val WA_REVOKE_MSG_FACTORY = "X.1Cc"

    // VoIP call info accessor verified in WhatsApp 2.27.1.71 DEX
    const val WA_VOIP_GET_CALL_INFO = "A09"

    val OBSERVED_ACTIVITIES = listOf(
        WA_HOME_ACTIVITY,
        WA_CONVERSATION,
        WA_SETTINGS_TAB,
        WA_SETTINGS_NOTIF,
        WA_STATUS_PLAYBACK_ACTIVITY,
        WA_PRESENCE_PRIVACY,
        WA_CHAT_LOCK,
        WA_CALL_SPAM,
        WA_VOIP_ACTIVITY,
    )

    val OBSERVED_JOB_CLASSES = listOf(
        WA_JOB_SEND_READ_RECEIPT,
        WA_JOB_SEND_PLAYED_RECEIPT,
        WA_JOB_SEND_NEWSLETTER_STATUS_VIEW,
        WA_JOB_SEND_NEWSLETTER_VIEW,
        WA_JOB_SEND_E2E_MESSAGE,
    )

    fun loadClassOrNull(classLoader: ClassLoader, name: String): Class<*>? = runCatching {
        classLoader.loadClass(name)
    }.getOrNull()

    fun findDeclaredMethodOrNull(
        clazz: Class<*>,
        name: String,
        vararg paramTypes: Class<*>,
    ): Method? = runCatching {
        clazz.getDeclaredMethod(name, *paramTypes).apply { isAccessible = true }
    }.getOrNull()

    /**
     * Resolves a WhatsApp JobQueue Context injection method (`Cqd(Context): void`).
     */
    fun findJobRunMethod(clazz: Class<*>): Method? {
        findDeclaredMethodOrNull(clazz, WA_JOB_RUN_METHOD, Context::class.java)?.let { return it }
        findDeclaredMethodOrNull(clazz, "onRun", Context::class.java)?.let { return it }
        val candidates = runCatching {
            clazz.declaredMethods.filter { method ->
                method.returnType == Void.TYPE &&
                    method.parameterTypes.size == 1 &&
                    method.parameterTypes[0] == Context::class.java &&
                    !method.name.startsWith("read") &&
                    !method.name.startsWith("write")
            }
        }.getOrDefault(emptyList())
        return candidates.singleOrNull()?.apply { isAccessible = true }
    }

    /**
     * Resolves the real Job.onRun() method (`A0Z(): void` in WA 2.27.1.71, where R8 merged
     * receipt jobs into Lorg/whispersystems/jobqueue/Job.A0Z()).
     */
    fun findJobOnRunMethod(clazz: Class<*>): Method? {
        findDeclaredMethodOrNull(clazz, WA_JOB_BASE_RUN_METHOD)?.let { m ->
            if (m.returnType == Void.TYPE && m.parameterTypes.isEmpty()) return m
        }
        findDeclaredMethodOrNull(clazz, "onRun")?.let { m ->
            if (m.returnType == Void.TYPE && m.parameterTypes.isEmpty()) return m
        }
        return null
    }

    fun isBottomBarViewClass(clazz: Class<*>?): Boolean {
        var cur: Class<*>? = clazz
        var hops = 0
        while (cur != null && hops <= 4) {
            val name = cur.name
            if (name == WA_BOTTOM_BAR ||
                name == WA_LEGACY_BOTTOM_NAV ||
                name == WA_BOTTOM_BAR_BASE_1 ||
                name == WA_BOTTOM_BAR_BASE_2
            ) {
                return true
            }
            cur = cur.superclass
            hops++
        }
        return false
    }

    fun findFieldOrNull(clazz: Class<*>, fieldName: String): Field? = runCatching {
        var cur: Class<*>? = clazz
        while (cur != null) {
            val field = runCatching { cur.getDeclaredField(fieldName) }.getOrNull()
            if (field != null) {
                field.isAccessible = true
                return@runCatching field
            }
            cur = cur.superclass
        }
        null
    }.getOrNull()

    fun readStringField(target: Any?, fieldName: String): String? {
        if (target == null) return null
        val field = findFieldOrNull(target.javaClass, fieldName) ?: return null
        return runCatching { field.get(target)?.toString() }.getOrNull()
    }

    fun readBooleanField(target: Any?, fieldName: String): Boolean {
        if (target == null) return false
        val field = findFieldOrNull(target.javaClass, fieldName) ?: return false
        return runCatching { field.getBoolean(target) }.getOrDefault(false)
    }

    fun readIntField(target: Any?, fieldName: String): Int? {
        if (target == null) return null
        val field = findFieldOrNull(target.javaClass, fieldName) ?: return null
        return runCatching { field.getInt(target) }.getOrNull()
    }

    fun readObjectField(target: Any?, fieldName: String): Any? {
        if (target == null) return null
        val field = findFieldOrNull(target.javaClass, fieldName) ?: return null
        return runCatching { field.get(target) }.getOrNull()
    }

    fun matchesAnyActivity(className: String?): Boolean =
        !className.isNullOrBlank() && className in OBSERVED_ACTIVITIES

    fun matchesAnyJobClass(className: String?): Boolean =
        !className.isNullOrBlank() && className in OBSERVED_JOB_CLASSES
}
