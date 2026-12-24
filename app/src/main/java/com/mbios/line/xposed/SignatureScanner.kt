package com.mbios.line.xposed

import java.lang.reflect.Method

/**
 * Clean-room runtime target catalog grounded in observed stock WhatsApp 2.27.1.71 manifest classes.
 */
object SignatureScanner {
    const val WA_APP_SHELL = "com.whatsapp.AppShell"
    const val WA_MAIN = "com.whatsapp.Main"
    const val WA_HOME_ACTIVITY = "com.whatsapp.home.ui.HomeActivity"
    const val WA_CONVERSATION = "com.whatsapp.Conversation"
    const val WA_SETTINGS_TAB = "com.whatsapp.settings.ui.main.SettingsTabActivity"
    const val WA_SETTINGS_NOTIF = "com.whatsapp.settings.ui.SettingsNotifications"
    const val WA_CHAT_LOCK = "com.whatsapp.chatlock.ui.ChatLockSettingsActivity"
    const val WA_CALL_SPAM = "com.whatsapp.calling.ui.spam.CallSpamActivity"

    val OBSERVED_ACTIVITIES = listOf(
        WA_HOME_ACTIVITY,
        WA_CONVERSATION,
        WA_SETTINGS_TAB,
        WA_SETTINGS_NOTIF,
        WA_CHAT_LOCK,
        WA_CALL_SPAM,
    )

    fun loadClassOrNull(classLoader: ClassLoader, name: String): Class<*>? = runCatching {
        classLoader.loadClass(name)
    }.getOrNull()

    fun findMethodByKeywords(clazz: Class<*>, keywords: List<String>): Method? = runCatching {
        val lowered = keywords.map { it.lowercase() }
        clazz.declaredMethods.firstOrNull { method ->
            val mName = method.name.lowercase()
            lowered.any { kw -> mName.contains(kw) }
        }
    }.getOrNull()

    fun matchesAnyActivity(className: String?): Boolean =
        !className.isNullOrBlank() && className in OBSERVED_ACTIVITIES
}
