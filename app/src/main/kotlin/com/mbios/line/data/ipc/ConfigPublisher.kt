package com.mbios.line.data.ipc

import android.content.SharedPreferences
import com.mbios.line.contract.ConfigSnapshotContract
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.SnapshotEncodeResult
import com.mbios.line.contract.WpiosConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.security.SecureRandom

/**
 * Publishes atomic single-key config_snapshot_json to RemotePreferences and waits for a
 * UID/cert/nonce/hash-verified ACK from com.whatsapp before reporting success.
 *
 * Eliminates the legacy optimistic-green bug and CHANNEL_ACK_TIMEOUT blind spots.
 */
class ConfigPublisher(
    private val serviceBridge: RemotePrefsGateway,
    private val ackVerifier: AckVerifier,
    private val prefsProvider: (() -> SharedPreferences)? = null,
    private val revisionStore: RevisionStore = PrefsRevisionStore(prefsProvider),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val nonceGenerator: () -> String = ::generateSecureNonce,
) {
    private val publishMutex = Mutex()

    suspend fun publishAndAwaitAck(
        config: WpiosConfig,
        timeoutMs: Long = DEFAULT_ACK_TIMEOUT_MS,
    ): PublishOutcome = publishMutex.withLock {
        require(timeoutMs > 0L) { "timeoutMs must be > 0" }
        if (!serviceBridge.isBound) {
            return@withLock PublishOutcome.Failed(
                ErrorCode.IPC_SERVICE_UNAVAILABLE,
                "XposedService is not bound",
            )
        }
        if (!serviceBridge.supportsRemotePrefs) {
            return@withLock PublishOutcome.Failed(
                ErrorCode.IPC_REMOTE_PREFS_UNAVAILABLE,
                "Framework does not expose PROP_CAP_REMOTE",
            )
        }

        val revision = revisionStore.nextRevision()
        val nonce = nonceGenerator()
        val now = clockMs()
        val encoded = ConfigSnapshotContract.encode(
            config = config,
            revision = revision,
            nonce = nonce,
            issuedAtEpochMs = now,
        )
        if (encoded is SnapshotEncodeResult.Failure) {
            return@withLock PublishOutcome.Failed(encoded.code, encoded.reason)
        }
        val ok = encoded as SnapshotEncodeResult.Success
        val pending = PendingSnapshot(
            revision = revision,
            nonce = nonce,
            payloadHash = ok.envelope.payloadHash,
            deadlineEpochMs = now + timeoutMs,
        )
        ackVerifier.registerPending(pending)

        val written = withContext(Dispatchers.IO) {
            serviceBridge.writeSnapshotJson(
                group = ConfigSnapshotContract.REMOTE_PREFS_GROUP,
                key = ConfigSnapshotContract.SNAPSHOT_PREFS_KEY,
                value = ok.json,
            )
        }
        if (!written) {
            ackVerifier.clearPendingIfMatches(revision, nonce)
            return@withLock PublishOutcome.Failed(
                ErrorCode.IPC_REMOTE_PREFS_UNAVAILABLE,
                "Failed writing config_snapshot_json to RemotePreferences",
            )
        }

        val ack = withTimeoutOrNull(timeoutMs) {
            ackVerifier.lastVerifiedMainAck
                .filterNotNull()
                .first { it.revision == revision && it.nonce == nonce }
        }
        if (ack == null) {
            ackVerifier.clearPendingIfMatches(revision, nonce)
            return@withLock PublishOutcome.Failed(
                ErrorCode.CHANNEL_ACK_TIMEOUT,
                "Timed out after ${timeoutMs}ms waiting for verified ACK from com.whatsapp",
            )
        }
        PublishOutcome.VerifiedAck(ack)
    }

    private class PrefsRevisionStore(
        private val prefsProvider: (() -> SharedPreferences)?,
    ) : RevisionStore {
        @Volatile
        private var memoryRevision: Long = 0L

        @Synchronized
        override fun nextRevision(): Long {
            val prefs = prefsProvider?.invoke()
            val stored = prefs?.getLong(KEY_REVISION, memoryRevision) ?: memoryRevision
            val next = maxOf(stored, memoryRevision) + 1L
            memoryRevision = next
            prefs?.edit()?.putLong(KEY_REVISION, next)?.apply()
            return next
        }

        companion object {
            private const val KEY_REVISION = "last_published_revision"
        }
    }

    companion object {
        const val DEFAULT_ACK_TIMEOUT_MS: Long = 5_000L
        private val secureRandom = SecureRandom()

        fun generateSecureNonce(): String {
            val bytes = ByteArray(16)
            secureRandom.nextBytes(bytes)
            val hex = "0123456789abcdef"
            val out = CharArray(bytes.size * 2)
            for (i in bytes.indices) {
                val v = bytes[i].toInt() and 0xFF
                out[i * 2] = hex[v ushr 4]
                out[i * 2 + 1] = hex[v and 0x0F]
            }
            return String(out)
        }
    }
}
