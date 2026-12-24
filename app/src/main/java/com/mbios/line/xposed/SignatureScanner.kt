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
    const val WA_JOB_RUN_METHOD = "Cqd"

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
     * Resolves a WhatsApp JobQueue run method: prefers verified `Cqd(Context): void`,
     * and gracefully falls back to any unique declared `void(Context)` method if renamed in a patch release.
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

    fun matchesAnyActivity(className: String?): Boolean =
        !className.isNullOrBlank() && className in OBSERVED_ACTIVITIES

    fun matchesAnyJobClass(className: String?): Boolean =
        !className.isNullOrBlank() && className in OBSERVED_JOB_CLASSES
}
