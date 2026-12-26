package com.mbios.line.automation

import java.security.MessageDigest
import java.util.Locale

enum class AutoReplyMatchMode {
    EXACT,
    CONTAINS,
    STARTS_WITH,
    ENDS_WITH,
    BOUNDED_WILDCARD,
}

enum class AutoReplyChatKind {
    DIRECT_CONTACT,
    GROUP,
    UNKNOWN,
}

data class AutoReplyRule(
    val ruleId: String,
    val matchMode: AutoReplyMatchMode,
    val pattern: String,
    val replyText: String,
    val allowContacts: Boolean = true,
    val allowGroups: Boolean = false,
    val allowUnknown: Boolean = false,
    val cooldownSeconds: Int = 60,
    val enabled: Boolean = true,
)

data class IncomingAutoReplyEvent(
    val senderDigest: String,
    val chatKind: AutoReplyChatKind,
    val bodyText: String,
    val messageTimestampEpochMs: Long,
    val isSelf: Boolean = false,
    val isHiddenChat: Boolean = false,
    val isBlocked: Boolean = false,
    val isMuted: Boolean = false,
    val isBotOrAutomated: Boolean = false,
    val loopDepth: Int = 0,
    val isAeroplaneModeActive: Boolean = false,
)

data class CooldownState(
    val lastReplyBySenderMs: Map<String, Long> = emptyMap(),
    val hourlyTimestampsBySender: Map<String, List<Long>> = emptyMap(),
    val globalHourlyTimestamps: List<Long> = emptyList(),
    val consecutiveCountBySender: Map<String, Int> = emptyMap(),
    val recentSentReplyDigests: Set<String> = emptySet(),
    val pausedLoopSenders: Set<String> = emptySet(),
    val recentSentRepliesBySender: Map<String, Map<String, Long>> = emptyMap(),
)

interface CooldownStateStore {
    fun load(): CooldownState
    fun save(state: CooldownState)
}

class InMemoryCooldownStateStore : CooldownStateStore {
    private var state = CooldownState()
    override fun load(): CooldownState = state
    override fun save(state: CooldownState) {
        this.state = state
    }
}

sealed interface AutoReplyDecision {
    data class Reply(val ruleId: String, val replyText: String) : AutoReplyDecision
    data class Skip(val reason: String) : AutoReplyDecision
    data class TripLoopBreaker(val reason: String) : AutoReplyDecision
}

/**
 * Deterministic, ReDoS-free matcher supporting exact, substring, prefix, suffix, and
 * bounded `*`/`?` wildcards with zero backtracking regex engine.
 */
object SafePatternMatcher {
    const val MAX_PATTERN_LENGTH: Int = 128
    const val MAX_INPUT_LENGTH: Int = 2_048

    fun isPatternSafe(mode: AutoReplyMatchMode, pattern: String): Boolean {
        if (pattern.isBlank() || pattern.length > MAX_PATTERN_LENGTH) return false
        if (pattern.any(Char::isISOControl)) return false
        if (mode == AutoReplyMatchMode.BOUNDED_WILDCARD && pattern.count { it == '*' } > 8) return false
        return true
    }

    fun matches(mode: AutoReplyMatchMode, rawPattern: String, rawInput: String): Boolean {
        if (!isPatternSafe(mode, rawPattern)) return false
        if (rawInput.length > MAX_INPUT_LENGTH) return false
        val pat = rawPattern.trim().lowercase(Locale.ROOT)
        val text = rawInput.trim().lowercase(Locale.ROOT)
        return when (mode) {
            AutoReplyMatchMode.EXACT -> text == pat
            AutoReplyMatchMode.CONTAINS -> text.contains(pat)
            AutoReplyMatchMode.STARTS_WITH -> text.startsWith(pat)
            AutoReplyMatchMode.ENDS_WITH -> text.endsWith(pat)
            AutoReplyMatchMode.BOUNDED_WILDCARD -> matchWildcardExact(collapseStars(pat), text)
        }
    }

    private fun collapseStars(pattern: String): String {
        val sb = StringBuilder(pattern.length)
        var prevStar = false
        for (c in pattern) {
            if (c == '*') {
                if (!prevStar) sb.append(c)
                prevStar = true
            } else {
                sb.append(c)
                prevStar = false
            }
        }
        return sb.toString()
    }

    /**
     * Exact greedy segment-split wildcard matcher for `*`/`?`.
     * Avoids both regex backtracking (ReDoS) and step-cap false negatives on long inputs.
     */
    private fun matchWildcardExact(pattern: String, text: String): Boolean {
        val parts = pattern.split('*')
        if (parts.size == 1) {
            return text.length == pattern.length && segmentMatchesAt(pattern, text, 0)
        }
        val prefix = parts.first()
        val suffix = parts.last()
        if (prefix.length > text.length || !segmentMatchesAt(prefix, text, 0)) return false
        val endLimit = text.length - suffix.length
        if (endLimit < prefix.length || !segmentMatchesAt(suffix, text, endLimit)) return false

        var cursor = prefix.length
        for (idx in 1 until parts.lastIndex) {
            val part = parts[idx]
            val maxStart = endLimit - part.length
            var matchedAt = -1
            var pos = cursor
            while (pos <= maxStart) {
                if (segmentMatchesAt(part, text, pos)) {
                    matchedAt = pos
                    break
                }
                pos++
            }
            if (matchedAt == -1) return false
            cursor = matchedAt + part.length
        }
        return true
    }

    private fun segmentMatchesAt(segment: String, text: String, start: Int): Boolean {
        for (i in segment.indices) {
            val p = segment[i]
            if (p != '?' && p != text[start + i]) return false
        }
        return true
    }
}

/**
 * Policy engine for #25 Auto Reply with persistent cooldowns, per-contact + global caps,
 * reconnect-storm guard, ReDoS-safe matching, and automatic bot-loop circuit breaker.
 */
class AutoReplyEngine(
    private val store: CooldownStateStore = InMemoryCooldownStateStore(),
    private val clock: AutomationClock = AutomationClock.SYSTEM,
    private val maxPerContactPerHour: Int = 3,
    private val maxGlobalPerHour: Int = 20,
    private val maxBurstPerMinute: Int = 5,
    private val maxMessageAgeMs: Long = 2L * 60L * 1_000L,
    private val maxConsecutiveRepliesPerSender: Int = 4,
) {
    @Synchronized
    fun evaluateAndRecord(
        rules: List<AutoReplyRule>,
        event: IncomingAutoReplyEvent,
    ): AutoReplyDecision {
        // Hard exclusion gates evaluated first.
        when {
            !DIGEST_REGEX.matches(event.senderDigest) -> return AutoReplyDecision.Skip("Invalid sender digest")
            event.isSelf -> return AutoReplyDecision.Skip("Excluded: self message")
            event.isHiddenChat -> return AutoReplyDecision.Skip("Excluded: hidden chat vault isolation")
            event.isBlocked -> return AutoReplyDecision.Skip("Excluded: blocked sender")
            event.isMuted -> return AutoReplyDecision.Skip("Excluded: muted chat")
            event.isAeroplaneModeActive -> return AutoReplyDecision.Skip("Paused: #17 Aeroplane Mode active")
            event.isBotOrAutomated || event.loopDepth >= 1 ->
                return AutoReplyDecision.Skip("Excluded: automated/looping sender")
        }

        val now = clock.nowEpochMs()
        val isStale = event.messageTimestampEpochMs < now && now - event.messageTimestampEpochMs > maxMessageAgeMs
        val isFutureSkew = event.messageTimestampEpochMs > now && event.messageTimestampEpochMs - now > MAX_FUTURE_SKEW_MS
        if (event.messageTimestampEpochMs <= 0L || isStale || isFutureSkew) {
            return AutoReplyDecision.Skip("Excluded: stale or skewed message timestamp (reconnect-storm guard)")
        }

        val state = pruneState(store.load(), now)
        if (event.senderDigest in state.pausedLoopSenders) {
            return AutoReplyDecision.Skip("Paused: loop circuit breaker active for sender")
        }

        // Sender-scoped, TTL-bounded self-echo detection prevents short replies like "ok" from
        // permanently blocking unrelated senders while still catching 1:1 bot-echo loops.
        val bodyDigest = sha256(event.bodyText.trim().lowercase(Locale.ROOT))
        val senderRecentReplies = state.recentSentRepliesBySender[event.senderDigest].orEmpty()
        if (bodyDigest in senderRecentReplies) {
            val nextPaused = state.pausedLoopSenders + event.senderDigest
            store.save(state.copy(pausedLoopSenders = nextPaused))
            return AutoReplyDecision.TripLoopBreaker("Incoming text echoes recent auto-reply; circuit breaker tripped")
        }

        val matchedRule = rules.firstOrNull { rule ->
            rule.enabled &&
                rule.replyText.isNotBlank() &&
                isChatKindAllowed(rule, event.chatKind) &&
                SafePatternMatcher.matches(rule.matchMode, rule.pattern, event.bodyText)
        } ?: return AutoReplyDecision.Skip("No matching rule")

        // Per-sender cooldown.
        val cooldownMs = matchedRule.cooldownSeconds.coerceIn(10, 3600) * 1_000L
        val lastReply = state.lastReplyBySenderMs[event.senderDigest]
        if (lastReply != null && now - lastReply < cooldownMs) {
            return AutoReplyDecision.Skip("Cooldown active for sender")
        }

        // Consecutive reply loop breaker.
        val consecutive = (state.consecutiveCountBySender[event.senderDigest] ?: 0) + 1
        if (consecutive > maxConsecutiveRepliesPerSender) {
            store.save(state.copy(pausedLoopSenders = state.pausedLoopSenders + event.senderDigest))
            return AutoReplyDecision.TripLoopBreaker("Exceeded max consecutive auto-replies ($maxConsecutiveRepliesPerSender)")
        }

        // Per-contact hourly cap.
        val senderHistory = state.hourlyTimestampsBySender[event.senderDigest].orEmpty()
        if (senderHistory.size >= maxPerContactPerHour) {
            return AutoReplyDecision.Skip("Per-contact hourly cap reached")
        }

        // Global hourly cap & reconnect-storm burst cap.
        if (state.globalHourlyTimestamps.size >= maxGlobalPerHour) {
            return AutoReplyDecision.Skip("Global hourly cap reached")
        }
        val recentBurst = state.globalHourlyTimestamps.count { now - it <= ONE_MINUTE_MS }
        if (recentBurst >= maxBurstPerMinute) {
            return AutoReplyDecision.Skip("Global burst throttle active")
        }

        // Commit persistent cooldown & rate state before emitting reply.
        val replyDigest = sha256(matchedRule.replyText.trim().lowercase(Locale.ROOT))
        val updatedSenderReplies = (senderRecentReplies + (replyDigest to now))
            .entries
            .sortedBy { it.value }
            .takeLast(MAX_RECENT_REPLY_DIGESTS)
            .associate { it.key to it.value }
        val updatedState = state.copy(
            lastReplyBySenderMs = state.lastReplyBySenderMs + (event.senderDigest to now),
            hourlyTimestampsBySender = state.hourlyTimestampsBySender + (event.senderDigest to (senderHistory + now)),
            globalHourlyTimestamps = state.globalHourlyTimestamps + now,
            consecutiveCountBySender = state.consecutiveCountBySender + (event.senderDigest to consecutive),
            recentSentRepliesBySender = state.recentSentRepliesBySender + (event.senderDigest to updatedSenderReplies),
        )
        store.save(updatedState)
        return AutoReplyDecision.Reply(matchedRule.ruleId, matchedRule.replyText)
    }

    /** Clears loop breaker for a sender after explicit user review. */
    @Synchronized
    fun resetSenderCircuitBreaker(senderDigest: String) {
        if (!DIGEST_REGEX.matches(senderDigest)) return
        val state = store.load()
        store.save(
            state.copy(
                pausedLoopSenders = state.pausedLoopSenders - senderDigest,
                consecutiveCountBySender = state.consecutiveCountBySender - senderDigest,
                recentSentRepliesBySender = state.recentSentRepliesBySender - senderDigest,
            ),
        )
    }

    private fun isChatKindAllowed(rule: AutoReplyRule, kind: AutoReplyChatKind): Boolean = when (kind) {
        AutoReplyChatKind.DIRECT_CONTACT -> rule.allowContacts
        AutoReplyChatKind.GROUP -> rule.allowGroups
        AutoReplyChatKind.UNKNOWN -> rule.allowUnknown
    }

    private fun pruneState(state: CooldownState, now: Long): CooldownState {
        val prunedSenderHours = state.hourlyTimestampsBySender
            .mapValues { (_, list) -> list.filter { now - it <= ONE_HOUR_MS } }
            .filterValues { it.isNotEmpty() }
        val prunedGlobal = state.globalHourlyTimestamps.filter { now - it <= ONE_HOUR_MS }
        val activeConsecutive = state.consecutiveCountBySender.filter { (sender, _) ->
            val last = state.lastReplyBySenderMs[sender]
            last != null && now - last <= ONE_HOUR_MS
        }
        val prunedRepliesBySender = state.recentSentRepliesBySender
            .mapValues { (_, map) -> map.filterValues { ts -> now >= ts && now - ts <= ECHO_WINDOW_MS } }
            .filterValues { it.isNotEmpty() }
        return state.copy(
            hourlyTimestampsBySender = prunedSenderHours,
            globalHourlyTimestamps = prunedGlobal,
            consecutiveCountBySender = activeConsecutive,
            recentSentReplyDigests = emptySet(),
            recentSentRepliesBySender = prunedRepliesBySender,
        )
    }

    private fun sha256(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray())
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            sb.append(HEX[(b.toInt() ushr 4) and 0xF])
            sb.append(HEX[b.toInt() and 0xF])
        }
        return sb.toString()
    }

    companion object {
        private const val ONE_MINUTE_MS = 60_000L
        private const val ONE_HOUR_MS = 60L * 60_000L
        private const val ECHO_WINDOW_MS = 10L * 60_000L
        private const val MAX_FUTURE_SKEW_MS = 5L * 60_000L
        private const val MAX_RECENT_REPLY_DIGESTS = 32
        private val DIGEST_REGEX = Regex("^[0-9a-f]{64}$")
        private val HEX = "0123456789abcdef".toCharArray()
    }
}
