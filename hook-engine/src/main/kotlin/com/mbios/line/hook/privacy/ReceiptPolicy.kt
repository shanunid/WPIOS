package com.mbios.line.hook.privacy

import com.mbios.line.hook.Clock
import java.util.Locale

enum class ReceiptDecision {
    ALLOW,
    ALLOW_AFTER_REPLY,
    SUPPRESS_BLUE_TICK,
    SUPPRESS_SECOND_TICK_RETRY_RISK,
    SUPPRESS_STATUS_VIEW,
}

enum class PresenceDecision {
    ALLOW,
    SUPPRESS_ONLINE,
    FREEZE_LAST_SEEN,
    SUPPRESS_TYPING_OR_RECORDING,
}

data class ForwardTagDecision(
    val stripClientTag: Boolean,
    val serverMayRestamp: Boolean,
    val disclosure: String,
)

data class LastSeenDecision(
    val suppressOutgoingUpdate: Boolean,
    val keepViewingOthers: Boolean,
    val reciprocalServerCaveat: String,
)

/**
 * Bounded, restart-persistable tracker of chats the user has replied to (feature #9).
 * Keys are strictly SHA-256 hex digests — never plaintext JIDs.
 */
class RepliedJidTracker(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val clock: Clock = Clock.SYSTEM,
) {
    private val entries = linkedMapOf<String, Long>()

    init {
        require(maxEntries >= 1) { "maxEntries must be >= 1" }
        require(ttlMs >= 1_000L) { "ttlMs must be >= 1000" }
    }

    @Synchronized
    fun markRepliedDigest(chatDigest: String) {
        val normalized = normalizeDigest(chatDigest) ?: return
        val now = clock.nowEpochMs()
        pruneLocked(now)
        entries.remove(normalized)
        entries[normalized] = now
        while (entries.size > maxEntries) {
            val eldestKey = entries.entries.first().key
            entries.remove(eldestKey)
        }
    }

    @Synchronized
    fun markRepliedRawJid(rawJid: String) {
        if (rawJid.isBlank()) return
        markRepliedDigest(PrivacyConfig.digestJid(rawJid))
    }

    @Synchronized
    fun hasRepliedDigest(chatDigest: String): Boolean {
        val normalized = normalizeDigest(chatDigest) ?: return false
        val now = clock.nowEpochMs()
        pruneLocked(now)
        val ts = entries[normalized] ?: return false
        return now - ts <= ttlMs
    }

    @Synchronized
    fun removeDigest(chatDigest: String) {
        val normalized = normalizeDigest(chatDigest) ?: return
        entries.remove(normalized)
    }

    @Synchronized
    fun size(): Int {
        pruneLocked(clock.nowEpochMs())
        return entries.size
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    /** Serializes to compact newline-delimited `digest:epochMs` lines for local persistence. */
    @Synchronized
    fun serialize(): String {
        pruneLocked(clock.nowEpochMs())
        return entries.entries.joinToString("\n") { (digest, ts) -> "$digest:$ts" }
    }

    /** Restores persisted state defensively, dropping malformed, expired, or excessive rows. */
    @Synchronized
    fun restore(serialized: String) {
        entries.clear()
        if (serialized.isBlank() || serialized.length > MAX_RESTORE_CHARS) return
        val now = clock.nowEpochMs()
        val parsed = mutableListOf<Pair<String, Long>>()
        val maxLines = maxEntries * 4
        var linesRead = 0
        for (line in serialized.lineSequence()) {
            if (++linesRead > maxLines) break
            val sep = line.indexOf(':')
            if (sep <= 0 || sep >= line.lastIndex) continue
            val digest = normalizeDigest(line.substring(0, sep)) ?: continue
            val ts = line.substring(sep + 1).trim().toLongOrNull() ?: continue
            // Reject expired entries and implausible far-future timestamps (> 5 min skew), overflow-safe.
            val expired = ts < now && now - ts > ttlMs
            val tooFarInFuture = ts > now && ts - now > MAX_FUTURE_SKEW_MS
            if (ts <= 0L || expired || tooFarInFuture) continue
            parsed += digest to ts
        }
        parsed.sortBy { it.second }
        for ((digest, ts) in parsed) {
            entries.remove(digest)
            entries[digest] = ts
        }
        while (entries.size > maxEntries) {
            entries.remove(entries.entries.first().key)
        }
    }

    private fun pruneLocked(nowMs: Long) {
        val it = entries.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (nowMs > entry.value && nowMs - entry.value > ttlMs) {
                it.remove()
            }
        }
    }

    private fun normalizeDigest(raw: String): String? {
        val norm = raw.trim().lowercase(Locale.ROOT)
        return if (DIGEST_REGEX.matches(norm)) norm else null
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES: Int = 500
        const val DEFAULT_TTL_MS: Long = 7L * 24L * 60L * 60L * 1_000L
        private const val MAX_FUTURE_SKEW_MS: Long = 5L * 60L * 1_000L
        private const val MAX_RESTORE_CHARS: Int = 256 * 1024
        private val DIGEST_REGEX = Regex("^[0-9a-f]{64}$")
    }
}

/**
 * Pure policy engine for #5 Hide online, #6 Freeze Last Seen, #7 Hide Blue Tick,
 * #8 Hide Second Tick, #9 Blue Tick After Reply, #10 Hide Typing/Recording,
 * #12 Hide View Status, and #15 Disable Forward Tag.
 */
object ReceiptPolicy {
    const val FORWARD_TAG_DISCLOSURE: String =
        "Client-side tag removal cannot guarantee recipient omission if WhatsApp servers stamp forward metadata."
    const val SECOND_TICK_RETRY_DISCLOSURE: String =
        "Suppressing delivery acknowledgements can delay message delivery and trigger server retry bursts."

    fun evaluateReadReceipt(
        config: PrivacyConfig,
        scope: ChatScope,
        chatDigest: String,
        repliedTracker: RepliedJidTracker? = null,
    ): ReceiptDecision {
        if (!config.masterEnabled) return ReceiptDecision.ALLOW
        if (scope == ChatScope.STATUS) {
            return if (config.hideViewStatus) {
                ReceiptDecision.SUPPRESS_STATUS_VIEW
            } else {
                ReceiptDecision.ALLOW
            }
        }
        if (config.blueTickAfterReply && scope != ChatScope.BROADCAST) {
            return if (repliedTracker?.hasRepliedDigest(chatDigest) == true) {
                ReceiptDecision.ALLOW_AFTER_REPLY
            } else {
                ReceiptDecision.SUPPRESS_BLUE_TICK
            }
        }
        if (scope !in config.hideBlueTickScopes) {
            return ReceiptDecision.ALLOW
        }
        return ReceiptDecision.SUPPRESS_BLUE_TICK
    }

    fun evaluateDeliveryReceipt(
        config: PrivacyConfig,
        scope: ChatScope,
    ): ReceiptDecision {
        if (!config.masterEnabled || scope == ChatScope.STATUS) return ReceiptDecision.ALLOW
        return if (scope in config.hideSecondTickScopes) {
            ReceiptDecision.SUPPRESS_SECOND_TICK_RETRY_RISK
        } else {
            ReceiptDecision.ALLOW
        }
    }

    fun evaluatePresence(
        config: PrivacyConfig,
        signal: PresenceSignalKind,
        peerDigest: String? = null,
    ): PresenceDecision {
        if (!config.masterEnabled) return PresenceDecision.ALLOW
        return when (signal) {
            PresenceSignalKind.ONLINE ->
                if (config.hideOnline) PresenceDecision.SUPPRESS_ONLINE else PresenceDecision.ALLOW
            PresenceSignalKind.OFFLINE -> PresenceDecision.ALLOW
            PresenceSignalKind.LAST_SEEN ->
                if (LastSeenPolicy.evaluate(config, peerDigest).suppressOutgoingUpdate) {
                    PresenceDecision.FREEZE_LAST_SEEN
                } else {
                    PresenceDecision.ALLOW
                }
            PresenceSignalKind.COMPOSING_TEXT, PresenceSignalKind.RECORDING_AUDIO ->
                if (config.hideTypingAndRecording) {
                    PresenceDecision.SUPPRESS_TYPING_OR_RECORDING
                } else {
                    PresenceDecision.ALLOW
                }
        }
    }

    fun evaluateForwardTag(config: PrivacyConfig): ForwardTagDecision {
        val strip = config.masterEnabled && config.disableForwardTag
        return ForwardTagDecision(
            stripClientTag = strip,
            serverMayRestamp = true,
            disclosure = FORWARD_TAG_DISCLOSURE,
        )
    }
}

object LastSeenPolicy {
    const val RECIPROCAL_CAVEAT: String =
        "WhatsApp servers enforce reciprocal Last Seen visibility; freezing yours may hide others' Last Seen."

    fun evaluate(config: PrivacyConfig, peerDigest: String?): LastSeenDecision {
        if (!config.masterEnabled || !config.freezeLastSeen) {
            return LastSeenDecision(
                suppressOutgoingUpdate = false,
                keepViewingOthers = true,
                reciprocalServerCaveat = RECIPROCAL_CAVEAT,
            )
        }
        val normalized = peerDigest?.trim()?.lowercase(Locale.ROOT)
        val inList = normalized != null &&
            config.perContactDigestAllowlist.any { it.trim().equals(normalized, ignoreCase = true) }
        val suppress = when (config.lastSeenMode) {
            LastSeenMode.FREEZE_ALL -> true
            LastSeenMode.ALLOW_ONLY_ALLOWLISTED -> !inList
            LastSeenMode.FREEZE_ONLY_ALLOWLISTED -> inList
        }
        return LastSeenDecision(
            suppressOutgoingUpdate = suppress,
            keepViewingOthers = true,
            reciprocalServerCaveat = RECIPROCAL_CAVEAT,
        )
    }
}
