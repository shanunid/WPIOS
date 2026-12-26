package com.mbios.line.ui.state

import com.mbios.line.automation.AutoReplyRule
import com.mbios.line.automation.ScheduledMessage
import com.mbios.line.automation.experimental.AndroidProfileInfo
import com.mbios.line.automation.security.LockScope
import com.mbios.line.automation.security.VaultState
import com.mbios.line.contract.ConfigAckPayload
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.FeaturePriority
import com.mbios.line.contract.HookHealthEntry
import com.mbios.line.contract.HookStatus
import com.mbios.line.contract.SupportedLocale
import com.mbios.line.contract.TargetVerificationResult
import com.mbios.line.contract.ThemeManifest
import com.mbios.line.contract.ThemeMode
import com.mbios.line.contract.WpiosConfig
import com.mbios.line.data.ipc.PublishOutcome
import com.mbios.line.data.ipc.XposedServiceStatus
import com.mbios.line.data.log.DiagLogLevel
import com.mbios.line.data.log.RedactedLogEntry
import com.mbios.line.data.platform.SavedWallpaperInfo
import com.mbios.line.data.root.RootCheckResult
import com.mbios.line.hook.ui.LauncherAliasGuard

enum class ControllerTab {
    HOME,
    FEATURES,
    STUDIO,
    TOOLS,
    MORE,
}

enum class MoreDestination {
    MENU,
    DIAGNOSTICS,
    ABOUT,
}

enum class ToolDestination {
    UNSAVED_NUMBER,
    SELF_CHAT,
    SCHEDULER,
    AUTO_REPLY,
    STICKERS,
    AVATAR,
    MEDIA_STATUS,
    VAULT,
    WHO_BLOCKED_ME,
    DUAL_WA,
    ANTI_BAN,
    FORWARD_ADVISOR,
}

enum class FeatureFilter {
    ALL,
    P0,
    P1,
    P2,
    P3,
    ENABLED,
    UNVERIFIED,
}

enum class DiagFilter {
    ALL,
    INFO,
    WARN,
    ERROR,
}

data class OnboardingGateStatus(
    val targetPassed: Boolean = false,
    val rootPassed: Boolean = false,
    val xposedPassed: Boolean = false,
    val ackPassed: Boolean = false,
    val debugStubBypassUsed: Boolean = false,
) {
    val allProductionGatesPassed: Boolean
        get() = targetPassed && rootPassed && xposedPassed && ackPassed
}

data class ControllerFeedback(
    val isError: Boolean,
    val errorCode: ErrorCode? = null,
    val messageKey: String? = null,
    val detail: String = "",
)

data class ControllerUiState(
    val onboardingCompleted: Boolean = false,
    val gates: OnboardingGateStatus = OnboardingGateStatus(),
    val targetVerification: TargetVerificationResult = TargetVerificationResult.Rejected(
        ErrorCode.VERSION_MISMATCH,
        "Not yet checked",
    ),
    val rootStatus: RootCheckResult = RootCheckResult.Denied(
        ErrorCode.ROOT_NOT_GRANTED,
        "Not yet checked",
    ),
    val rootFallbackLspDirFound: Boolean = false,
    val xposedStatus: XposedServiceStatus = XposedServiceStatus(),
    val committedConfig: WpiosConfig = WpiosConfig.default(),
    val pendingFeatureKeys: Set<String> = emptySet(),
    val masterPendingAck: Boolean = false,
    val lastVerifiedAck: ConfigAckPayload? = null,
    val lastAckFailure: PublishOutcome.Failed? = null,
    val hookHealthByFeature: Map<String, HookHealthEntry> = emptyMap(),
    val safeModeActive: Boolean = false,
    val hasPrivacyAlert: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val reduceMotion: Boolean = false,
    val locale: SupportedLocale = SupportedLocale.INDONESIAN,
    val availableThemes: List<ThemeManifest> = emptyList(),
    val activeThemeId: String = WpiosConfig.DEFAULT_THEME_ID,
    val activeAlias: String = LauncherAliasGuard.DEFAULT_ALIAS,
    val wallpaperSavedInfo: SavedWallpaperInfo? = null,
    val appLockVaultState: VaultState = VaultState.NOT_CONFIGURED,
    val hideChatVaultState: VaultState = VaultState.NOT_CONFIGURED,
    val appLockLocked: Boolean = false,
    val hideChatLocked: Boolean = false,
    val appLockRecoveryQuestion: String? = null,
    val hideChatRecoveryQuestion: String? = null,
    val recoveryVerifiedScopes: Set<LockScope> = emptySet(),
    val biometricEnabledAppLock: Boolean = false,
    val biometricEnabledHideChat: Boolean = false,
    val biometricFallbackRequiredAppLock: Boolean = false,
    val biometricFallbackRequiredHideChat: Boolean = false,
    val currentUserId: Int = 0,
    val detectedProfiles: List<AndroidProfileInfo> = listOf(AndroidProfileInfo(userId = 0)),
    val scheduledMessages: List<ScheduledMessage> = emptyList(),
    val autoReplyRules: List<AutoReplyRule> = emptyList(),
    val logs: List<RedactedLogEntry> = emptyList(),
    val selectedTab: ControllerTab = ControllerTab.HOME,
    val selectedFeature: FeatureId? = null,
    val featureSearchQuery: String = "",
    val featureFilter: FeatureFilter = FeatureFilter.ALL,
    val selectedTool: ToolDestination = ToolDestination.UNSAVED_NUMBER,
    val moreDestination: MoreDestination = MoreDestination.MENU,
    val diagFilter: DiagFilter = DiagFilter.ALL,
    val feedback: ControllerFeedback? = null,
) {
    fun filteredFeatures(): List<FeatureId> {
        val q = featureSearchQuery.trim().lowercase()
        return FeatureId.entries.filter { id ->
            val filterMatch = when (featureFilter) {
                FeatureFilter.ALL -> true
                FeatureFilter.P0 -> id.priority == FeaturePriority.P0
                FeatureFilter.P1 -> id.priority == FeaturePriority.P1
                FeatureFilter.P2 -> id.priority == FeaturePriority.P2
                FeatureFilter.P3 -> id.priority == FeaturePriority.P3
                FeatureFilter.ENABLED -> committedConfig.isFeatureEnabled(id)
                FeatureFilter.UNVERIFIED -> {
                    val status = hookHealthByFeature[id.key]?.status
                    status == null || status == HookStatus.UNVERIFIED_ANCHOR || status == HookStatus.MISSING
                }
            }
            val queryMatch = q.isEmpty() ||
                id.key.contains(q) ||
                id.number.toString() == q ||
                id.ownerModule.lowercase().contains(q) ||
                id.category.name.lowercase().contains(q)
            filterMatch && queryMatch
        }
    }

    fun filteredLogs(): List<RedactedLogEntry> = when (diagFilter) {
        DiagFilter.ALL -> logs
        DiagFilter.INFO -> logs.filter { it.level == DiagLogLevel.INFO }
        DiagFilter.WARN -> logs.filter { it.level == DiagLogLevel.WARN }
        DiagFilter.ERROR -> logs.filter { it.level == DiagLogLevel.ERROR }
    }

    fun isVaultLocked(scope: LockScope): Boolean =
        if (scope == LockScope.APP_LOCK) appLockLocked else hideChatLocked

    fun vaultStateFor(scope: LockScope): VaultState =
        if (scope == LockScope.APP_LOCK) appLockVaultState else hideChatVaultState

    fun recoveryQuestionFor(scope: LockScope): String? =
        if (scope == LockScope.APP_LOCK) appLockRecoveryQuestion else hideChatRecoveryQuestion
}
