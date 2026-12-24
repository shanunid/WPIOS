package com.mbios.line.core

/**
 * Authoritative target package and version extracted from SRC/MBWhatsApp_3.4.3_by_stefanoYG.apk
 * and confirmed via `aapt dump badging` (build-tools 35.0.0).
 */
object TargetVersion {
    const val TARGET_PACKAGE = "com.whatsamb"
    const val TARGET_VERSION = "2.26.42.74"
    const val TARGET_VERSION_CODE = 2147483647L
    const val TARGET_APP_LABEL = "MBWhatsApp"
    const val TARGET_MOD_RELEASE = "3.4.3"
    const val SUPPORTS_BUSINESS_PACKAGE = false
    const val BUSINESS_PACKAGE = "com.whatsapp.w4b"
    const val LSPOSED_MANAGER_PACKAGE = "org.lsposed.manager"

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
