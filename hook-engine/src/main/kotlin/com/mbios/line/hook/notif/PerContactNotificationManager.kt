package com.mbios.line.hook.notif

import com.mbios.line.hook.Clock
import java.util.Locale

data class ContactNotificationSpec(
    val contactDigest: String,
    val importanceLevel: Int,
    val vibrateEnabled: Boolean,
    val lightsEnabled: Boolean,
    val verifiedCopiedSoundId: String? = null,
    val customViewBitmapBytes: Int = 0,
    val customViewWidthPx: Int = 0,
    val customViewHeightPx: Int = 0,
)

data class VersionedChannelDescriptor(
    val channelId: String,
    val contactDigest: String,
    val version: Int,
    val specSignature: String,
    val useLightweightStandardLayout: Boolean,
    val soundId: String?,
    val lastUsedEpochMs: Long,
)

data class ChannelUpdateResult(
    val activeChannel: VersionedChannelDescriptor,
    val retiredChannelIdsToDelete: List<String>,
    val fellBackToLightweightLayout: Boolean,
    val evictedContactDigests: List<String>,
    val rejectedReason: String? = null,
)

/**
 * Pure-JVM manager for immutable versioned per-contact NotificationChannels (#33).
 *
 * Android NotificationChannel audio/vibration/importance settings are immutable once created.
 * Changing settings creates a new versioned ID (`wpios_c_<digest12>_v<n>`), tracks retired IDs
 * for OS deletion, enforces an LRU cap to respect OS channel limits, and enforces Android 17
 * custom-view bitmap memory discipline.
 */
class PerContactNotificationManager(
    private val maxActiveChannels: Int = DEFAULT_MAX_CHANNELS,
    private val clock: Clock = Clock.SYSTEM,
) {
    private val activeByDigest = linkedMapOf<String, VersionedChannelDescriptor>()
    private val nextVersionByDigest = mutableMapOf<String, Int>()
    private val retiredChannelIds = mutableListOf<String>()

    init {
        require(maxActiveChannels in 1..HARD_OS_SAFE_CAP) { "maxActiveChannels out of safe bounds" }
    }

    @Synchronized
    fun upsertChannel(rawSpec: ContactNotificationSpec): ChannelUpdateResult? {
        val digest = rawSpec.contactDigest.trim().lowercase(Locale.ROOT)
        if (!SHA256_REGEX.matches(digest)) return null

        val safeImportance = rawSpec.importanceLevel.coerceIn(1, 4)
        val rawSound = rawSpec.verifiedCopiedSoundId?.trim()
        val soundId = rawSound?.takeIf { SOUND_ID_REGEX.matches(it) }
        val rejectedSound = !rawSound.isNullOrEmpty() && soundId == null
        val exceedsAndroid17Memory =
            rawSpec.customViewBitmapBytes < 0 ||
                rawSpec.customViewWidthPx < 0 ||
                rawSpec.customViewHeightPx < 0 ||
                rawSpec.customViewBitmapBytes > MAX_CUSTOM_VIEW_BITMAP_BYTES ||
                rawSpec.customViewWidthPx.toLong() * rawSpec.customViewHeightPx.toLong() > MAX_CUSTOM_VIEW_PIXELS
        val rejectionReasons = buildList {
            if (exceedsAndroid17Memory) {
                add("Custom notification bitmap exceeded Android 17 memory cap; using lightweight standard layout")
            }
            if (rejectedSound) {
                add("Custom notification soundId failed allowlist validation; using default sound")
            }
        }.takeIf { it.isNotEmpty() }?.joinToString("; ")
        val signature = "$safeImportance|${rawSpec.vibrateEnabled}|${rawSpec.lightsEnabled}|${soundId.orEmpty()}|${!exceedsAndroid17Memory}"
        val now = clock.nowEpochMs()

        val existing = activeByDigest[digest]
        if (existing != null && existing.specSignature == signature) {
            val refreshed = existing.copy(lastUsedEpochMs = now)
            activeByDigest[digest] = refreshed
            return ChannelUpdateResult(
                activeChannel = refreshed,
                retiredChannelIdsToDelete = emptyList(),
                fellBackToLightweightLayout = refreshed.useLightweightStandardLayout,
                evictedContactDigests = emptyList(),
                rejectedReason = rejectionReasons,
            )
        }

        val retiredNow = mutableListOf<String>()
        val evictedDigests = mutableListOf<String>()
        val nextVer = (nextVersionByDigest[digest] ?: 0) + 1
        nextVersionByDigest[digest] = nextVer
        val channelId = "wpios_c_${digest.substring(0, 12)}_v$nextVer"

        if (existing != null) {
            retiredNow += existing.channelId
            retiredChannelIds += existing.channelId
        } else {
            // LRU eviction when at OS-safe active channel cap.
            while (activeByDigest.size >= maxActiveChannels) {
                val oldest = activeByDigest.entries.minByOrNull { it.value.lastUsedEpochMs } ?: break
                activeByDigest.remove(oldest.key)
                evictedDigests += oldest.key
                retiredNow += oldest.value.channelId
                retiredChannelIds += oldest.value.channelId
            }
        }

        val descriptor = VersionedChannelDescriptor(
            channelId = channelId,
            contactDigest = digest,
            version = nextVer,
            specSignature = signature,
            useLightweightStandardLayout = exceedsAndroid17Memory,
            soundId = soundId,
            lastUsedEpochMs = now,
        )
        activeByDigest[digest] = descriptor

        return ChannelUpdateResult(
            activeChannel = descriptor,
            retiredChannelIdsToDelete = retiredNow,
            fellBackToLightweightLayout = exceedsAndroid17Memory,
            evictedContactDigests = evictedDigests,
            rejectedReason = rejectionReasons,
        )
    }

    @Synchronized
    fun activeChannelFor(contactDigest: String): VersionedChannelDescriptor? =
        activeByDigest[contactDigest.trim().lowercase(Locale.ROOT)]

    @Synchronized
    fun activeCount(): Int = activeByDigest.size

    @Synchronized
    fun drainRetiredChannelIds(): List<String> {
        val copy = retiredChannelIds.toList()
        retiredChannelIds.clear()
        return copy
    }

    companion object {
        const val DEFAULT_MAX_CHANNELS: Int = 40
        const val HARD_OS_SAFE_CAP: Int = 64
        const val MAX_CUSTOM_VIEW_BITMAP_BYTES: Int = 1 * 1024 * 1024
        const val MAX_CUSTOM_VIEW_PIXELS: Long = 512L * 512L
        private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")
        private val SOUND_ID_REGEX = Regex("^[a-z0-9][a-z0-9._-]{0,47}$")
    }
}
