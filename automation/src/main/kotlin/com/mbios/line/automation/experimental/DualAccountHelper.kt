package com.mbios.line.automation.experimental

data class AndroidProfileInfo(
    val userId: Int,
    val isWorkProfile: Boolean = false,
    val isOsCloneProfile: Boolean = false,
    val whatsappInstalled: Boolean = false,
)

enum class DualAccountMode {
    SINGLE_PROFILE_ONLY,
    WORK_PROFILE_AVAILABLE,
    OS_CLONE_PROFILE_AVAILABLE,
    MULTIPLE_PROFILES_ACTIVE,
}

data class DualAccountStatus(
    val currentUserId: Int,
    val mode: DualAccountMode,
    val detectedProfileCount: Int,
    val profilesWithWhatsapp: List<Int>,
    val apkCloningSupported: Boolean,
    val signatureSpoofingSupported: Boolean,
    val userIdScopingDisclosure: String,
    val setupGuidanceSteps: List<String>,
)

/**
 * Multi-user Work Profile / OS Dual-Apps advisor for Feature #27 ("Dual WhatsApp Account").
 *
 * Strictly prohibits APK cloning and signature spoofing; discloses Android userId scoping
 * for LSPosed/Xposed hooks and RemotePreferences, and references native WhatsApp
 * `:account_switching` observed in docs/rea-evidence.md.
 */
object DualAccountHelper {
    const val USER_ID_SCOPING_DISCLOSURE: String =
        "Android isolates app UIDs, RemotePreferences, and Xposed module scope per userId. Each Work Profile or OS Dual-App instance must be managed separately without APK cloning."

    fun detectStatus(
        currentUserId: Int,
        profiles: List<AndroidProfileInfo>,
    ): DualAccountStatus {
        val sortedProfiles = profiles
            .filter { it.userId >= 0 }
            .distinctBy { it.userId }
            .sortedBy { it.userId }
        val waUsers = sortedProfiles.filter { it.whatsappInstalled }.map { it.userId }
        val hasWork = sortedProfiles.any { it.isWorkProfile && it.userId != 0 }
        val hasClone = sortedProfiles.any { it.isOsCloneProfile && it.userId != 0 }

        val mode = when {
            waUsers.size >= 2 -> DualAccountMode.MULTIPLE_PROFILES_ACTIVE
            hasWork -> DualAccountMode.WORK_PROFILE_AVAILABLE
            hasClone -> DualAccountMode.OS_CLONE_PROFILE_AVAILABLE
            else -> DualAccountMode.SINGLE_PROFILE_ONLY
        }

        val steps = buildList {
            add("Use official WhatsApp multi-account switcher (native :account_switching process observed in WA 2.27.1.71) when supported on your account.")
            add("Or create an Android Work Profile / OS Dual-Apps space and install official unmodified com.whatsapp from Play Store.")
            add("Note: if enabling WPIOS in a secondary profile, configure Xposed/Vector scope separately for that userId (do not enable both .debug and release).")
            add("Never install repackaged third-party cloned WhatsApp APKs or spoof package signatures.")
        }

        return DualAccountStatus(
            currentUserId = currentUserId.coerceAtLeast(0),
            mode = mode,
            detectedProfileCount = sortedProfiles.size,
            profilesWithWhatsapp = waUsers,
            apkCloningSupported = false,
            signatureSpoofingSupported = false,
            userIdScopingDisclosure = USER_ID_SCOPING_DISCLOSURE,
            setupGuidanceSteps = steps,
        )
    }
}
