package com.mbios.line.automation.security

import android.hardware.biometrics.BiometricManager
import com.mbios.line.automation.AutomationClock
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32
import javax.xml.parsers.DocumentBuilderFactory

enum class ProtectedScreen {
    HOME,
    APP_LOCK_PROMPT,
    HIDE_CHAT_PROMPT,
    HIDE_CHAT_LIST,
    RECOVERY_SETUP,
    PIN_OR_PATTERN_ENTRY,
    CONVERSATION_PREVIEW,
}

enum class BypassVector {
    RECENTS_THUMBNAIL,
    SHARE_SHEET,
    DIRECT_REPLY,
    APP_SHORTCUTS,
    SPLIT_SCREEN,
    INCOMING_CALL,
    DEEP_LINKS,
}

data class BypassVectorStatus(
    val vector: BypassVector,
    val guarded: Boolean,
    val controlSummary: String,
)

object AppLockBypassGuard {
    fun evaluateAll(): List<BypassVectorStatus> = listOf(
        BypassVectorStatus(BypassVector.RECENTS_THUMBNAIL, true, "FLAG_SECURE applied on lock and vault screens"),
        BypassVectorStatus(BypassVector.SHARE_SHEET, true, "Re-checks lock state before exposing targets or sending"),
        BypassVectorStatus(BypassVector.DIRECT_REPLY, true, "Blocks/redacts notification inline reply while locked"),
        BypassVectorStatus(BypassVector.APP_SHORTCUTS, true, "Routes shortcut intents through lock challenge gate"),
        BypassVectorStatus(BypassVector.SPLIT_SCREEN, true, "Locks immediately on focus loss or multi-window pause"),
        BypassVectorStatus(BypassVector.INCOMING_CALL, true, "Keeps VoIP overlay isolated from hidden chat list"),
        BypassVectorStatus(BypassVector.DEEP_LINKS, true, "Intercepts wa.me and notification deep links behind gate"),
    )

    fun shouldAllowProtectedAction(isLocked: Boolean, vector: BypassVector): Boolean = when (vector) {
        BypassVector.INCOMING_CALL -> true // Call screen allowed, chat list stays gated behind lock.
        BypassVector.RECENTS_THUMBNAIL,
        BypassVector.SHARE_SHEET,
        BypassVector.DIRECT_REPLY,
        BypassVector.APP_SHORTCUTS,
        BypassVector.SPLIT_SCREEN,
        BypassVector.DEEP_LINKS,
        -> !isLocked
    }
}

enum class HideChatSideChannel {
    STATUS_BAR_PREVIEW,
    UNREAD_BADGE,
    WA_SEARCH,
    FORWARD_SHARE_RECENTS,
    CALL_LOG,
    STATUS_UPDATES,
    LINKED_DEVICES_WA_WEB,
    WEAR_AUTO_BT,
    ANTI_REVOKE_AND_AUTO_REPLY_LOGS,
    GALLERY_MEDIA,
}

data class SideChannelDisclosure(
    val channel: HideChatSideChannel,
    val locallySuppressed: Boolean,
    val disclosure: String,
)

object HideChatSideChannelGuard {
    fun disclosures(): List<SideChannelDisclosure> = listOf(
        SideChannelDisclosure(HideChatSideChannel.STATUS_BAR_PREVIEW, true, "Heads-up, lockscreen preview, and ticker suppressed while locked"),
        SideChannelDisclosure(HideChatSideChannel.UNREAD_BADGE, true, "Hidden chats excluded from launcher badge totals"),
        SideChannelDisclosure(HideChatSideChannel.WA_SEARCH, true, "Hidden chat digests filtered out of in-app search while locked"),
        SideChannelDisclosure(HideChatSideChannel.FORWARD_SHARE_RECENTS, true, "Excluded from share/forward recent target lists"),
        SideChannelDisclosure(HideChatSideChannel.CALL_LOG, false, "OS/WhatsApp call logs may still show calls; disclose to user"),
        SideChannelDisclosure(HideChatSideChannel.STATUS_UPDATES, true, "Excluded from status carousel and anti-delete status cache"),
        SideChannelDisclosure(HideChatSideChannel.LINKED_DEVICES_WA_WEB, false, "Server mirrors chats to WhatsApp Web/linked devices; client hook cannot hide them"),
        SideChannelDisclosure(HideChatSideChannel.WEAR_AUTO_BT, true, "Suppresses Wear OS/Auto/BT mirroring (play-services-wearable 18.1.0 noted)"),
        SideChannelDisclosure(HideChatSideChannel.ANTI_REVOKE_AND_AUTO_REPLY_LOGS, true, "Blocked from anti-revoke archive, diagnostic logs, and auto-reply"),
        SideChannelDisclosure(HideChatSideChannel.GALLERY_MEDIA, true, "Hidden chat media excluded from gallery export and Status Saver"),
    )
}

object BiometricAuthenticatorPolicy {
    /**
     * API 30+ strong biometric policy. Never permits BIOMETRIC_WEAK alone for vault unlock.
     */
    fun allowedAuthenticators(allowDeviceCredentialFallback: Boolean): Int =
        if (allowDeviceCredentialFallback) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_STRONG
        }
}

/**
 * Controller state machine enforcing FLAG_SECURE, idle relock, and fail-closed vault gating.
 */
class LockChallengeController(
    private val credentialStore: LockCredentialStore,
    private val idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS,
    private val clock: AutomationClock = AutomationClock.SYSTEM,
) {
    private val unlockedAtByScope = mutableMapOf<LockScope, Long>()

    @Synchronized
    fun isLocked(scope: LockScope): Boolean {
        return when (credentialStore.vaultState(scope)) {
            VaultState.NOT_CONFIGURED -> false
            VaultState.CORRUPTED_LOCKED -> {
                unlockedAtByScope.remove(scope)
                true // Fail closed: unreadable/tampered vault stays locked until explicit reset.
            }
            VaultState.CONFIGURED -> {
                val unlockedAt = unlockedAtByScope[scope] ?: return true
                val now = clock.nowEpochMs()
                if (now < unlockedAt || now - unlockedAt >= idleTimeoutMs) {
                    unlockedAtByScope.remove(scope)
                    true
                } else {
                    false
                }
            }
        }
    }

    @Synchronized
    fun shouldSetFlagSecure(screen: ProtectedScreen): Boolean = when (screen) {
        ProtectedScreen.APP_LOCK_PROMPT,
        ProtectedScreen.HIDE_CHAT_PROMPT,
        ProtectedScreen.HIDE_CHAT_LIST,
        ProtectedScreen.RECOVERY_SETUP,
        ProtectedScreen.PIN_OR_PATTERN_ENTRY,
        ProtectedScreen.CONVERSATION_PREVIEW,
        -> true
        ProtectedScreen.HOME -> isLocked(LockScope.APP_LOCK)
    }

    @Synchronized
    fun unlockWithPin(scope: LockScope, pinChars: CharArray): UnlockResult {
        val result = credentialStore.verifyPin(scope, pinChars)
        if (result is UnlockResult.Unlocked) {
            unlockedAtByScope[scope] = clock.nowEpochMs()
        } else {
            unlockedAtByScope.remove(scope)
        }
        return result
    }

    @Synchronized
    fun unlockWithPattern(scope: LockScope, nodes: List<Int>): UnlockResult {
        val result = credentialStore.verifyPattern(scope, nodes)
        if (result is UnlockResult.Unlocked) {
            unlockedAtByScope[scope] = clock.nowEpochMs()
        } else {
            unlockedAtByScope.remove(scope)
        }
        return result
    }

    @Synchronized
    fun onBiometricPromptSucceeded(scope: LockScope, keyValid: Boolean): UnlockResult {
        if (!keyValid) {
            unlockedAtByScope.remove(scope)
            return credentialStore.onBiometricEnrollmentInvalidated(scope)
        }
        if (credentialStore.vaultState(scope) == VaultState.CORRUPTED_LOCKED) {
            unlockedAtByScope.remove(scope)
            return UnlockResult.VaultCorrupted(
                "Vault record cannot be decrypted or failed integrity checks; confirm vault reset to reconfigure.",
            )
        }
        val status = credentialStore.getStatusSummary(scope) ?: return UnlockResult.NotConfigured
        if (!status.biometricEnabled || status.requireCredentialFallback) {
            return UnlockResult.BiometricKeyInvalidated("PIN or pattern verification required first.")
        }
        unlockedAtByScope[scope] = clock.nowEpochMs()
        return UnlockResult.Unlocked
    }

    @Synchronized
    fun onAppBackgroundedOrFocusLost(scope: LockScope? = null) {
        if (scope == null) {
            unlockedAtByScope.clear()
        } else {
            unlockedAtByScope.remove(scope)
        }
    }

    @Synchronized
    fun canEnterVector(scope: LockScope, vector: BypassVector): Boolean =
        AppLockBypassGuard.shouldAllowProtectedAction(isLocked(scope), vector)

    companion object {
        const val DEFAULT_IDLE_TIMEOUT_MS: Long = 30_000L
    }
}

sealed interface WallpaperCopyResult {
    data class Stored(val file: File, val format: String, val widthPx: Int, val heightPx: Int) : WallpaperCopyResult
    data class Rejected(val reason: String) : WallpaperCopyResult
}

/**
 * Copies user-selected Photo Picker wallpaper into controller noBackupFilesDir so it survives
 * reboot without requesting broad storage permissions or relying on temporary content URIs.
 * Validates static PNG/WebP magic bytes and pixel OOM caps.
 */
class CopiedWallpaperStore(private val baseDir: File) {
    init {
        if (!baseDir.exists()) baseDir.mkdirs()
    }

    @Synchronized
    fun storeFromBytes(bytes: ByteArray): WallpaperCopyResult {
        if (bytes.isEmpty() || bytes.size > MAX_WALLPAPER_BYTES) {
            return WallpaperCopyResult.Rejected("Wallpaper exceeds ${MAX_WALLPAPER_BYTES} byte cap")
        }
        val info = detectStaticImage(bytes)
            ?: return WallpaperCopyResult.Rejected("Only static PNG or WebP wallpapers are accepted")
        val ext = info.first
        val root = baseDir.canonicalFile
        val dest = File(root, "lock_wallpaper.$ext")
        if (Files.isSymbolicLink(dest.toPath())) {
            return WallpaperCopyResult.Rejected("Destination path is a symlink")
        }
        val tmp = File(root, ".lock_wallpaper.${System.nanoTime()}.tmp")
        return runCatching {
            tmp.writeBytes(bytes)
            try {
                Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            // Remove alternate extension if replacing PNG with WebP or vice versa.
            val otherExt = if (ext == "png") "webp" else "png"
            val other = File(root, "lock_wallpaper.$otherExt")
            if (other.exists() && !Files.isSymbolicLink(other.toPath())) other.delete()
            WallpaperCopyResult.Stored(dest, ext, info.second, info.third)
        }.getOrElse {
            WallpaperCopyResult.Rejected("Failed to persist copied wallpaper")
        }.also {
            if (tmp.exists()) tmp.delete()
        }
    }

    @Synchronized
    fun clear(): Boolean {
        val root = baseDir.canonicalFile
        var removed = false
        for (ext in listOf("png", "webp")) {
            val f = File(root, "lock_wallpaper.$ext")
            if (f.exists() && !Files.isSymbolicLink(f.toPath())) {
                removed = f.delete() || removed
            }
        }
        return removed
    }

    private fun detectStaticImage(bytes: ByteArray): Triple<String, Int, Int>? {
        val pngSig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        if (bytes.size >= 33 && pngSig.indices.all { bytes[it] == pngSig[it] }) {
            var offset = 8
            var chunkIndex = 0
            var width = 0
            var height = 0
            var sawIdat = false
            var hasNonEmptyIdat = false
            var sawIend = false
            while (offset < bytes.size) {
                if (bytes.size - offset < 12) return null
                val len = readU32BE(bytes, offset)
                if (len < 0L || len > (bytes.size - offset - 12).toLong()) return null
                val typeBytes = bytes.copyOfRange(offset + 4, offset + 8)
                if (!typeBytes.all { b -> val c = b.toInt() and 0xFF; c in 'A'.code..'Z'.code || c in 'a'.code..'z'.code }) {
                    return null
                }
                val type = String(typeBytes, Charsets.US_ASCII)
                val dataOffset = offset + 8
                val dataLen = len.toInt()
                val expectedCrc = readU32BE(bytes, dataOffset + dataLen)
                val actualCrc = CRC32().apply { update(bytes, offset + 4, 4 + dataLen) }.value
                if (actualCrc != expectedCrc) return null
                if (chunkIndex == 0) {
                    if (type != "IHDR" || dataLen != 13) return null
                    val w = readU32BE(bytes, dataOffset)
                    val h = readU32BE(bytes, dataOffset + 4)
                    if (w !in 1L..MAX_DIM_PX.toLong() || h !in 1L..MAX_DIM_PX.toLong() || w * h > MAX_PIXELS) return null
                    val bitDepth = bytes[dataOffset + 8].toInt() and 0xFF
                    val colorType = bytes[dataOffset + 9].toInt() and 0xFF
                    val compression = bytes[dataOffset + 10].toInt() and 0xFF
                    val filter = bytes[dataOffset + 11].toInt() and 0xFF
                    val interlace = bytes[dataOffset + 12].toInt() and 0xFF
                    val validBitDepth = when (colorType) {
                        0 -> bitDepth in setOf(1, 2, 4, 8, 16)
                        2, 4, 6 -> bitDepth in setOf(8, 16)
                        3 -> bitDepth in setOf(1, 2, 4, 8)
                        else -> false
                    }
                    if (!validBitDepth || compression != 0 || filter != 0 || interlace !in 0..1) return null
                    width = w.toInt()
                    height = h.toInt()
                } else {
                    when (type) {
                        "IHDR", "acTL", "fcTL", "fdAT" -> return null
                        "IDAT" -> {
                            sawIdat = true
                            if (dataLen > 0) hasNonEmptyIdat = true
                        }
                        "IEND" -> {
                            if (dataLen != 0) return null
                            sawIend = true
                            offset = dataOffset + dataLen + 4
                            break
                        }
                    }
                }
                offset = dataOffset + dataLen + 4
                chunkIndex++
            }
            return if (sawIdat && hasNonEmptyIdat && sawIend && offset == bytes.size) Triple("png", width, height) else null
        }
        if (bytes.size >= 20 &&
            String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP"
        ) {
            val riffSize = readU32LE(bytes, 4)
            if (riffSize != (bytes.size - 8).toLong()) return null
            var offset = 12
            var imageW: Int? = null
            var imageH: Int? = null
            var vp8xW: Int? = null
            var vp8xH: Int? = null
            var sawBitstream = false
            while (offset < bytes.size) {
                if (bytes.size - offset < 8) return null
                val chunkId = String(bytes, offset, 4, Charsets.US_ASCII)
                val chunkSize = readU32LE(bytes, offset + 4)
                val payload = offset + 8
                val remaining = (bytes.size - payload).toLong()
                if (chunkSize < 0L || chunkSize > remaining) return null
                val pad = (chunkSize and 1L).toInt()
                if (chunkSize + pad > remaining) return null
                if (pad == 1 && bytes[payload + chunkSize.toInt()] != 0.toByte()) return null
                when (chunkId) {
                    "ANIM", "ANMF" -> return null
                    "VP8X" -> {
                        if (offset != 12 || chunkSize != 10L || vp8xW != null || sawBitstream) return null
                        if ((bytes[payload].toInt() and 0x02) != 0) return null
                        val w = readU24LE(bytes, payload + 4) + 1L
                        val h = readU24LE(bytes, payload + 7) + 1L
                        if (w !in 1L..MAX_DIM_PX.toLong() || h !in 1L..MAX_DIM_PX.toLong() || w * h > MAX_PIXELS) return null
                        vp8xW = w.toInt()
                        vp8xH = h.toInt()
                    }
                    "VP8L" -> {
                        if (sawBitstream) return null
                        if (chunkSize < 5L || bytes[payload] != 0x2F.toByte()) return null
                        val bits = readU32LE(bytes, payload + 1)
                        val w = (bits and 0x3FFFL) + 1L
                        val h = ((bits ushr 14) and 0x3FFFL) + 1L
                        if (w !in 1L..MAX_DIM_PX.toLong() || h !in 1L..MAX_DIM_PX.toLong() || w * h > MAX_PIXELS) return null
                        imageW = w.toInt()
                        imageH = h.toInt()
                        sawBitstream = true
                    }
                    "VP8 " -> {
                        if (sawBitstream) return null
                        if (chunkSize < 10L) return null
                        if ((bytes[payload].toInt() and 0x01) != 0) return null
                        if ((bytes[payload + 3].toInt() and 0xFF) != 0x9D ||
                            (bytes[payload + 4].toInt() and 0xFF) != 0x01 ||
                            (bytes[payload + 5].toInt() and 0xFF) != 0x2A
                        ) return null
                        val w = readU16LE(bytes, payload + 6).toLong() and 0x3FFFL
                        val h = readU16LE(bytes, payload + 8).toLong() and 0x3FFFL
                        if (w !in 1L..MAX_DIM_PX.toLong() || h !in 1L..MAX_DIM_PX.toLong() || w * h > MAX_PIXELS) return null
                        imageW = w.toInt()
                        imageH = h.toInt()
                        sawBitstream = true
                    }
                }
                offset = payload + chunkSize.toInt() + pad
            }
            if (!sawBitstream || imageW == null || imageH == null) return null
            if (vp8xW != null && vp8xH != null && (vp8xW != imageW || vp8xH != imageH)) return null
            return Triple("webp", imageW, imageH)
        }
        return null
    }

    private fun readU16LE(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun readU24LE(b: ByteArray, o: Int): Long =
        (b[o].toLong() and 0xFFL) or ((b[o + 1].toLong() and 0xFFL) shl 8) or ((b[o + 2].toLong() and 0xFFL) shl 16)

    private fun readU32LE(b: ByteArray, o: Int): Long =
        (b[o].toLong() and 0xFFL) or ((b[o + 1].toLong() and 0xFFL) shl 8) or
            ((b[o + 2].toLong() and 0xFFL) shl 16) or ((b[o + 3].toLong() and 0xFFL) shl 24)

    private fun readU32BE(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xFFL) shl 24) or ((b[o + 1].toLong() and 0xFFL) shl 16) or
            ((b[o + 2].toLong() and 0xFFL) shl 8) or (b[o + 3].toLong() and 0xFFL)

    companion object {
        const val MAX_WALLPAPER_BYTES: Int = 4 * 1024 * 1024
        const val MAX_DIM_PX: Int = 4096
        const val MAX_PIXELS: Long = 16L * 1024L * 1024L
    }
}

/**
 * XXE-safe XML backup-exclusion checker verifying allowBackup=false, root tags, zero overriding
 * `<include>` entries, and all-domain exclusions.
 *
 * Note: requires host-JVM Xerces `disallow-doctype-decl` feature (fails closed returning false
 * on Android Harmony `DocumentBuilderFactoryImpl`, where `XmlPullParser` should be used instead).
 */
object BackupRulesVerifier {
    private val REQUIRED_DOMAINS = setOf("root", "file", "database", "sharedpref", "external")

    fun hasAllowBackupFalse(manifestXml: String): Boolean {
        val doc = parseSafe(manifestXml) ?: return false
        if (doc.documentElement?.nodeName != "manifest") return false
        val appNodes = doc.getElementsByTagName("application")
        if (appNodes.length == 0) return false
        val attr = appNodes.item(0).attributes.getNamedItem("android:allowBackup")?.nodeValue
        return attr == "false"
    }

    fun excludesAllDomainsInFullBackup(backupRulesXml: String): Boolean {
        val doc = parseSafe(backupRulesXml) ?: return false
        if (doc.documentElement?.nodeName != "full-backup-content") return false
        if (doc.getElementsByTagName("include").length > 0) return false
        val excludes = doc.getElementsByTagName("exclude")
        val covered = mutableSetOf<String>()
        for (i in 0 until excludes.length) {
            val attrs = excludes.item(i).attributes
            val domain = attrs.getNamedItem("domain")?.nodeValue
            val path = attrs.getNamedItem("path")?.nodeValue
            if (domain != null && path == ".") covered += domain
        }
        return covered.containsAll(REQUIRED_DOMAINS)
    }

    fun excludesAllDomainsInDataExtraction(rulesXml: String): Boolean {
        val doc = parseSafe(rulesXml) ?: return false
        if (doc.documentElement?.nodeName != "data-extraction-rules") return false
        for (section in listOf("cloud-backup", "device-transfer")) {
            val nodes = doc.getElementsByTagName(section)
            if (nodes.length == 0) return false
            val children = nodes.item(0).childNodes
            val covered = mutableSetOf<String>()
            for (i in 0 until children.length) {
                val n = children.item(i)
                if (n.nodeName == "include") return false
                if (n.nodeName == "exclude") {
                    val domain = n.attributes?.getNamedItem("domain")?.nodeValue
                    val path = n.attributes?.getNamedItem("path")?.nodeValue
                    if (domain != null && path == ".") covered += domain
                }
            }
            if (!covered.containsAll(REQUIRED_DOMAINS)) return false
        }
        return true
    }

    private fun parseSafe(xml: String) = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            // Optional JAXP hardening attributes (URI literals avoid missing Android stub constants on API 30-37).
            runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") }
            runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "") }
            isExpandEntityReferences = false
        }
        factory.newDocumentBuilder().parse(xml.byteInputStream(Charsets.UTF_8))
    }.getOrNull()
}
