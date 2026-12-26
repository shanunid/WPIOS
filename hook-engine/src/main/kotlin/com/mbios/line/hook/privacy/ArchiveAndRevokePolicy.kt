package com.mbios.line.hook.privacy

import com.mbios.line.hook.Clock
import java.util.Locale

enum class RevokeHandlingDecision {
    STORE_NORMAL,
    UPDATE_EXISTING_AS_EDITED,
    PRESERVE_REVOKED_MARKER,
    HONOR_LOCAL_DELETE,
    DO_NOT_RETAIN_VIEW_ONCE,
    BLOCKED_HIDDEN_CHAT_ISOLATION,
}

/**
 * Policy for #11 Anti-revoke messages with strict edit-vs-revoke separation,
 * view-once protection, and zero hidden-chat archive leakage.
 */
object AntiRevokePolicy {
    fun evaluate(
        config: PrivacyConfig,
        eventKind: MessageEventKind,
        isHiddenChat: Boolean,
    ): RevokeHandlingDecision = when (eventKind) {
        MessageEventKind.NEW -> RevokeHandlingDecision.STORE_NORMAL
        MessageEventKind.EDIT -> RevokeHandlingDecision.UPDATE_EXISTING_AS_EDITED
        MessageEventKind.REVOKE_LOCAL -> RevokeHandlingDecision.HONOR_LOCAL_DELETE
        MessageEventKind.VIEW_ONCE -> when {
            isHiddenChat -> RevokeHandlingDecision.BLOCKED_HIDDEN_CHAT_ISOLATION
            config.masterEnabled && config.antiRevokeMessages && config.antiRevokeKeepViewOnce ->
                RevokeHandlingDecision.PRESERVE_REVOKED_MARKER
            else -> RevokeHandlingDecision.DO_NOT_RETAIN_VIEW_ONCE
        }
        MessageEventKind.REVOKE_EVERYONE -> when {
            isHiddenChat -> RevokeHandlingDecision.BLOCKED_HIDDEN_CHAT_ISOLATION
            config.masterEnabled && config.antiRevokeMessages ->
                RevokeHandlingDecision.PRESERVE_REVOKED_MARKER
            else -> RevokeHandlingDecision.HONOR_LOCAL_DELETE
        }
    }
}

data class ArchivedRecord(
    val recordId: String,
    val chatDigest: String,
    val capturedAtEpochMs: Long,
    val sizeBytes: Long,
    val isHiddenChat: Boolean,
)

data class EvictionResult(
    val admitted: Boolean,
    val evictedIds: List<String>,
    val rejectedReason: String? = null,
)

/**
 * Bounded archive quota & TTL enforcer for #11 Anti-revoke and #13 Anti-delete Status.
 *
 * Invariants:
 * - Refuses hidden-chat records outright (never leaks hidden content into general archive).
 * - Evicts expired entries first, then oldest captured records to stay within entry & byte caps.
 */
class ArchiveQuotaPolicy(
    private val maxEntries: Int,
    private val maxTotalBytes: Long,
    private val ttlMs: Long,
    private val clock: Clock = Clock.SYSTEM,
) {
    private val records = linkedMapOf<String, ArchivedRecord>()
    private var totalBytes: Long = 0L

    init {
        require(maxEntries >= 1) { "maxEntries must be >= 1" }
        require(maxTotalBytes >= 1L) { "maxTotalBytes must be >= 1" }
        require(ttlMs >= 1_000L) { "ttlMs must be >= 1000" }
    }

    @Synchronized
    fun admit(record: ArchivedRecord): EvictionResult {
        if (record.isHiddenChat) {
            return EvictionResult(
                admitted = false,
                evictedIds = emptyList(),
                rejectedReason = "Hidden-chat content must not enter general archive",
            )
        }
        if (record.sizeBytes <= 0L) {
            return EvictionResult(
                admitted = false,
                evictedIds = emptyList(),
                rejectedReason = "sizeBytes must be > 0",
            )
        }
        if (record.sizeBytes > maxTotalBytes) {
            return EvictionResult(
                admitted = false,
                evictedIds = emptyList(),
                rejectedReason = "Record exceeds archive maxTotalBytes",
            )
        }
        val evicted = mutableListOf<String>()
        val now = clock.nowEpochMs()
        evicted += pruneExpiredLocked(now)

        records.remove(record.recordId)?.let { replaced ->
            totalBytes -= replaced.sizeBytes
        }

        while (records.size >= maxEntries || record.sizeBytes > maxTotalBytes - totalBytes) {
            val oldest = records.values.minWithOrNull(
                compareBy<ArchivedRecord> { it.capturedAtEpochMs }.thenBy { it.recordId },
            ) ?: break
            records.remove(oldest.recordId)
            totalBytes -= oldest.sizeBytes
            evicted += oldest.recordId
        }

        records[record.recordId] = record
        totalBytes += record.sizeBytes
        return EvictionResult(admitted = true, evictedIds = evicted)
    }

    @Synchronized
    fun pruneExpired(): List<String> = pruneExpiredLocked(clock.nowEpochMs())

    @Synchronized
    fun purgeByChatDigest(chatDigest: String): List<String> {
        val norm = chatDigest.trim().lowercase(Locale.ROOT)
        val removed = mutableListOf<String>()
        val it = records.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (entry.value.chatDigest.equals(norm, ignoreCase = true)) {
                totalBytes -= entry.value.sizeBytes
                removed += entry.key
                it.remove()
            }
        }
        return removed
    }

    @Synchronized
    fun purgeAll(): Int {
        val count = records.size
        records.clear()
        totalBytes = 0L
        return count
    }

    @Synchronized
    fun count(): Int {
        pruneExpiredLocked(clock.nowEpochMs())
        return records.size
    }

    @Synchronized
    fun currentBytes(): Long {
        pruneExpiredLocked(clock.nowEpochMs())
        return totalBytes
    }

    @Synchronized
    fun snapshotIds(): List<String> {
        pruneExpiredLocked(clock.nowEpochMs())
        return records.keys.toList()
    }

    private fun pruneExpiredLocked(nowMs: Long): List<String> {
        val evicted = mutableListOf<String>()
        val it = records.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (nowMs > entry.value.capturedAtEpochMs && nowMs - entry.value.capturedAtEpochMs > ttlMs) {
                totalBytes -= entry.value.sizeBytes
                evicted += entry.key
                it.remove()
            }
        }
        return evicted
    }
}

sealed interface StatusExportPlan {
    data class Allowed(
        val relativeCollectionDir: String,
        val safeFileName: String,
        val mimeType: String,
    ) : StatusExportPlan

    data class Rejected(val reason: String, val state: StatusExportState) : StatusExportPlan
}

/**
 * Safe export validator for #14 Status Saver (SAF / MediaStore contract via controller).
 */
object StatusSaverExportPolicy {
    private val MIME_TO_EXT = mapOf(
        "image/jpeg" to ("jpg" to "Pictures/WPIOS/Status"),
        "image/png" to ("png" to "Pictures/WPIOS/Status"),
        "image/webp" to ("webp" to "Pictures/WPIOS/Status"),
        "video/mp4" to ("mp4" to "Movies/WPIOS/Status"),
    )
    private const val MAX_IMAGE_BYTES = 25L * 1024L * 1024L
    private const val MAX_VIDEO_BYTES = 100L * 1024L * 1024L
    private val HEX_DIGEST_REGEX = Regex("^[0-9a-f]{12,64}$")
    private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")

    fun planExport(
        metadata: StatusArchiveMetadata,
        explicitVaultUnlocked: Boolean = false,
    ): StatusExportPlan {
        if (metadata.recordId.isBlank() || metadata.recordId.length > 64 || metadata.recordId.any(Char::isISOControl)) {
            return StatusExportPlan.Rejected(
                reason = "Invalid status recordId",
                state = StatusExportState.REJECTED_POLICY,
            )
        }
        val normAuthor = metadata.authorDigest.trim().lowercase(Locale.ROOT)
        if (!SHA256_HEX_REGEX.matches(normAuthor)) {
            return StatusExportPlan.Rejected(
                reason = "authorDigest must be a lowercase 64-char SHA-256 hex digest",
                state = StatusExportState.REJECTED_POLICY,
            )
        }
        if (metadata.isHiddenChat && !explicitVaultUnlocked) {
            return StatusExportPlan.Rejected(
                reason = "Hidden-chat status requires explicit vault unlock before export",
                state = StatusExportState.BLOCKED_HIDDEN_CHAT,
            )
        }
        val normMime = metadata.mimeType.trim().lowercase(Locale.ROOT)
        val spec = MIME_TO_EXT[normMime]
            ?: return StatusExportPlan.Rejected(
                reason = "Disallowed status MIME type",
                state = StatusExportState.REJECTED_POLICY,
            )
        val maxBytes = if (normMime.startsWith("video/")) MAX_VIDEO_BYTES else MAX_IMAGE_BYTES
        if (metadata.sizeBytes <= 0L || metadata.sizeBytes > maxBytes) {
            return StatusExportPlan.Rejected(
                reason = "Status media size out of allowed bounds",
                state = StatusExportState.REJECTED_POLICY,
            )
        }
        val normId = metadata.statusIdDigest.trim().lowercase(Locale.ROOT)
        if (!HEX_DIGEST_REGEX.matches(normId)) {
            return StatusExportPlan.Rejected(
                reason = "Invalid statusIdDigest format",
                state = StatusExportState.REJECTED_POLICY,
            )
        }
        return StatusExportPlan.Allowed(
            relativeCollectionDir = spec.second,
            safeFileName = "wpios_status_${normId.take(16)}.${spec.first}",
            mimeType = normMime,
        )
    }
}
