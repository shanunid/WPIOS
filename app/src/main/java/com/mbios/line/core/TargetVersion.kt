package com.mbios.line.core

/**
 * Authoritative patch target (stock WhatsApp) and UI/settings reference (MBWhatsApp),
 * both confirmed via APK inspection against APKs in SRC.
 */
object TargetVersion {
    // Stock WhatsApp APK patched at runtime via libxposed API 101/102 (Vector/LSPosed) + Root.
    const val TARGET_PACKAGE = "com.whatsapp"
    const val TARGET_VERSION = "2.27.1.71"
    const val TARGET_VERSION_CODE = 270107149L
    const val TARGET_APP_LABEL = "WhatsApp"

    // MBWhatsApp APK used strictly as the iOS UI, assets, and settings blueprint.
    const val REFERENCE_PACKAGE = "com.whatsamb"
    const val REFERENCE_VERSION = "2.26.42.74"
    const val REFERENCE_VERSION_CODE = 2147483647L
    const val REFERENCE_APP_LABEL = "MBWhatsApp"
    const val REFERENCE_MOD_RELEASE = "3.4.3"

    const val SUPPORTS_BUSINESS_PACKAGE = false
    const val BUSINESS_PACKAGE = "com.whatsapp.w4b"
    const val LSPOSED_MANAGER_PACKAGE = "org.lsposed.manager"
    const val VECTOR_MANAGER_PACKAGE = "org.matrix.vector.manager"

    val HOOK_MANAGER_PACKAGES: List<String> = listOf(
        VECTOR_MANAGER_PACKAGE,
        LSPOSED_MANAGER_PACKAGE,
    )

    enum class MatchResult {
        MATCH,
        MISMATCH,
        NOT_INSTALLED,
        UNREADABLE,
    }

    fun compare(installedVersion: String?, expectedVersion: String = TARGET_VERSION): MatchResult {
        val normalized = installedVersion?.trim().orEmpty()
        if (normalized.isEmpty()) return MatchResult.UNREADABLE
        return if (normalized == expectedVersion.trim()) MatchResult.MATCH else MatchResult.MISMATCH
    }

    fun isCompatible(installedVersion: String?): Boolean = compare(installedVersion) == MatchResult.MATCH
}
