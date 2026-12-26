package com.mbios.line.contract

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM,
}

@Serializable
enum class SupportedLocale(val bcp47Tag: String, val isRtl: Boolean) {
    INDONESIAN("id", false),
    ENGLISH("en", false),
    SPANISH("es", false),
    HINDI("hi", false),
    ARABIC("ar", true),
}

/**
 * Cross-UID configuration snapshot published atomically to RemotePreferences.
 *
 * Security invariant: NEVER place plaintext PINs, patterns, recovery answers, or plaintext JIDs
 * inside this payload. Per-contact rules use SHA-256 hex digests only; Keystore secrets remain
 * strictly inside com.mbios.line's UID.
 */
@Serializable
data class WpiosConfig(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val masterEnabled: Boolean = false,
    val featureStates: Map<String, Boolean> = defaultFeatureStates(),
    val themeMode: ThemeMode = ThemeMode.DARK,
    val locale: SupportedLocale = SupportedLocale.INDONESIAN,
    val activeThemeId: String = DEFAULT_THEME_ID,
    val antiRevokeTtlDays: Int = 7,
    val autoReplyCooldownSeconds: Int = 60,
    val mediaVideoPresetMb: Int = 50,
    val mediaBatchPresetCount: Int = 90,
    val statusSplitterEnabled: Boolean = false,
    val statusVideoSplitSeconds: Int = 90,
    val perContactDigestAllowlist: Set<String> = emptySet(),
    val forwardLimitAckAccepted: Boolean = false,
) {
    fun isFeatureEnabled(featureId: FeatureId): Boolean =
        masterEnabled && (featureStates[featureId.key] == true)

    /**
     * Returns a deterministic canonical copy with sorted map keys and sorted digest sets
     * so SHA-256 payload hashes stay stable across processes and JVM map implementations.
     */
    fun canonicalized(): WpiosConfig {
        val sortedFeatures = linkedMapOf<String, Boolean>()
        FeatureId.entries.sortedBy(FeatureId::key).forEach { id ->
            sortedFeatures[id.key] = featureStates[id.key] ?: false
        }
        val sortedDigests = perContactDigestAllowlist
            .map { it.trim().lowercase(Locale.ROOT) }
            .toSortedSet()
        return copy(
            featureStates = sortedFeatures,
            activeThemeId = activeThemeId.trim(),
            perContactDigestAllowlist = sortedDigests,
        )
    }

    fun validate(): List<ConfigValidationIssue> {
        val issues = mutableListOf<ConfigValidationIssue>()
        if (schemaVersion != CURRENT_SCHEMA_VERSION) {
            issues += ConfigValidationIssue(
                ErrorCode.SNAPSHOT_SCHEMA_UNSUPPORTED,
                "Unsupported schemaVersion=$schemaVersion",
            )
        }
        val unknownKeys = featureStates.keys - FeatureId.allKeys()
        if (unknownKeys.isNotEmpty()) {
            issues += ConfigValidationIssue(
                ErrorCode.VALIDATION_ERROR,
                "Unknown feature keys: ${unknownKeys.sorted().take(5).joinToString(",")}",
            )
        }
        if (activeThemeId.isBlank() || activeThemeId.length > MAX_THEME_ID_LENGTH ||
            !THEME_ID_REGEX.matches(activeThemeId)
        ) {
            issues += ConfigValidationIssue(
                ErrorCode.THEME_MANIFEST_INVALID,
                "Invalid activeThemeId format",
            )
        }
        if (antiRevokeTtlDays !in MIN_TTL_DAYS..MAX_TTL_DAYS) {
            issues += ConfigValidationIssue(
                ErrorCode.VALIDATION_ERROR,
                "antiRevokeTtlDays out of range $MIN_TTL_DAYS..$MAX_TTL_DAYS",
            )
        }
        if (autoReplyCooldownSeconds !in MIN_COOLDOWN_SEC..MAX_COOLDOWN_SEC) {
            issues += ConfigValidationIssue(
                ErrorCode.VALIDATION_ERROR,
                "autoReplyCooldownSeconds out of range $MIN_COOLDOWN_SEC..$MAX_COOLDOWN_SEC",
            )
        }
        if (mediaVideoPresetMb !in MIN_VIDEO_MB..MAX_VIDEO_MB) {
            issues += ConfigValidationIssue(
                ErrorCode.VALIDATION_ERROR,
                "mediaVideoPresetMb out of range $MIN_VIDEO_MB..$MAX_VIDEO_MB",
            )
        }
        if (mediaBatchPresetCount !in MIN_BATCH_COUNT..MAX_BATCH_COUNT) {
            issues += ConfigValidationIssue(
                ErrorCode.VALIDATION_ERROR,
                "mediaBatchPresetCount out of range $MIN_BATCH_COUNT..$MAX_BATCH_COUNT",
            )
        }
        if (statusVideoSplitSeconds !in MIN_SPLIT_SEC..MAX_SPLIT_SEC) {
            issues += ConfigValidationIssue(
                ErrorCode.VALIDATION_ERROR,
                "statusVideoSplitSeconds out of range $MIN_SPLIT_SEC..$MAX_SPLIT_SEC",
            )
        }
        if (perContactDigestAllowlist.size > MAX_PER_CONTACT_DIGESTS) {
            issues += ConfigValidationIssue(
                ErrorCode.VALIDATION_ERROR,
                "perContactDigestAllowlist exceeds $MAX_PER_CONTACT_DIGESTS entries",
            )
        }
        val badDigest = perContactDigestAllowlist.firstOrNull { !DIGEST_REGEX.matches(it.trim().lowercase(Locale.ROOT)) }
        if (badDigest != null) {
            issues += ConfigValidationIssue(
                ErrorCode.VALIDATION_ERROR,
                "perContactDigestAllowlist must contain lowercase 64-char SHA-256 hex digests only",
            )
        }
        if (featureStates[FeatureId.UNLIMITED_CHATS_FORWARD.key] == true && !forwardLimitAckAccepted) {
            issues += ConfigValidationIssue(
                ErrorCode.VALIDATION_ERROR,
                "unlimited_chats_forward requires explicit forwardLimitAckAccepted=true",
            )
        }
        return issues
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 1
        const val DEFAULT_THEME_ID: String = "ios-dark-default"
        const val MAX_THEME_ID_LENGTH: Int = 64
        const val MIN_TTL_DAYS: Int = 1
        const val MAX_TTL_DAYS: Int = 30
        const val MIN_COOLDOWN_SEC: Int = 10
        const val MAX_COOLDOWN_SEC: Int = 3600
        const val MIN_VIDEO_MB: Int = 16
        // Official WhatsApp baseline (faq.whatsapp.com, 2026-12-25): 100 MB (720p) video chat limit.
        const val MAX_VIDEO_MB: Int = 100
        const val MIN_BATCH_COUNT: Int = 1
        // Official WhatsApp baseline (faq.whatsapp.com, 2026-12-25): 100 images/videos per batch.
        const val MAX_BATCH_COUNT: Int = 100
        const val MIN_SPLIT_SEC: Int = 30
        // Official WhatsApp baseline (faq.whatsapp.com, 2026-12-25): 90s status video cap.
        const val MAX_SPLIT_SEC: Int = 90
        const val MAX_PER_CONTACT_DIGESTS: Int = 200

        private val THEME_ID_REGEX = Regex("^[a-z0-9][a-z0-9._-]{0,63}$")
        private val DIGEST_REGEX = Regex("^[0-9a-f]{64}$")

        fun defaultFeatureStates(): Map<String, Boolean> {
            val map = linkedMapOf<String, Boolean>()
            FeatureId.entries.sortedBy(FeatureId::key).forEach { id ->
                map[id.key] = false
            }
            return map
        }

        fun default(): WpiosConfig = WpiosConfig()

        fun diff(previous: WpiosConfig, next: WpiosConfig): ConfigDiff {
            val oldNorm = previous.canonicalized()
            val newNorm = next.canonicalized()
            val changedFeatures = FeatureId.entries
                .filter { oldNorm.featureStates[it.key] != newNorm.featureStates[it.key] }
                .map(FeatureId::key)
                .sorted()
            val changedFields = mutableListOf<String>()
            if (oldNorm.masterEnabled != newNorm.masterEnabled) changedFields += "masterEnabled"
            if (oldNorm.themeMode != newNorm.themeMode) changedFields += "themeMode"
            if (oldNorm.locale != newNorm.locale) changedFields += "locale"
            if (oldNorm.activeThemeId != newNorm.activeThemeId) changedFields += "activeThemeId"
            if (oldNorm.antiRevokeTtlDays != newNorm.antiRevokeTtlDays) changedFields += "antiRevokeTtlDays"
            if (oldNorm.autoReplyCooldownSeconds != newNorm.autoReplyCooldownSeconds) changedFields += "autoReplyCooldownSeconds"
            if (oldNorm.mediaVideoPresetMb != newNorm.mediaVideoPresetMb) changedFields += "mediaVideoPresetMb"
            if (oldNorm.mediaBatchPresetCount != newNorm.mediaBatchPresetCount) changedFields += "mediaBatchPresetCount"
            if (oldNorm.statusSplitterEnabled != newNorm.statusSplitterEnabled) changedFields += "statusSplitterEnabled"
            if (oldNorm.statusVideoSplitSeconds != newNorm.statusVideoSplitSeconds) changedFields += "statusVideoSplitSeconds"
            if (oldNorm.perContactDigestAllowlist != newNorm.perContactDigestAllowlist) changedFields += "perContactDigestAllowlist"
            if (oldNorm.forwardLimitAckAccepted != newNorm.forwardLimitAckAccepted) changedFields += "forwardLimitAckAccepted"
            return ConfigDiff(
                changedFeatures = changedFeatures,
                changedFields = changedFields,
            )
        }
    }
}

data class ConfigValidationIssue(
    val code: ErrorCode,
    val message: String,
)

data class ConfigDiff(
    val changedFeatures: List<String>,
    val changedFields: List<String>,
) {
    val isEmpty: Boolean get() = changedFeatures.isEmpty() && changedFields.isEmpty()
}
