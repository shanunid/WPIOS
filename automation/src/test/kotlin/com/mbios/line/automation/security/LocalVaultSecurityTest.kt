package com.mbios.line.automation.security

import com.mbios.line.automation.AutomationClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.zip.CRC32

class LocalVaultSecurityTest {
    private val testKdf = KdfParams(iterations = KdfParams.MIN_ITERATIONS, saltBytes = 16, keyLengthBits = 256)
    private val digestA = "a".repeat(64)

    @Test
    fun slowKdfNormalizesAndVerifiesPinPatternAndRecoveryAnswerWithoutPlaintextLeak() {
        val cipher = InMemoryTestVaultCipher()
        val storage = InMemoryVaultStorage()
        var now = 1_000_000L
        val store = LockCredentialStore(cipher, storage, testKdf, AutomationClock { now })

        val setup = store.configurePin(
            scope = LockScope.APP_LOCK,
            pinChars = "246810".toCharArray(),
            recoveryQuestion = "Kota lahir?",
            recoveryAnswer = "  Bandung\tBarat  ",
            enableBiometric = true,
        )
        assertEquals(CredentialSetupResult.Configured, setup)

        // Raw encrypted storage must not contain plaintext PIN or recovery answer.
        val raw = storage.readBytes("vault_app_lock.bin")
        assertNotNull(raw)
        val rawStr = raw!!.decodeToString()
        assertFalse(rawStr.contains("246810"))
        assertFalse(rawStr.lowercase().contains("bandung"))

        // toString() must never expose credential hashes or recovery answers.
        val summary = store.getStatusSummary(LockScope.APP_LOCK)
        assertNotNull(summary)
        assertFalse(summary.toString().contains("pbkdf2-hmac-sha256"))
        assertFalse(summary.toString().lowercase().contains("bandung"))

        assertEquals(UnlockResult.Unlocked, store.verifyPin(LockScope.APP_LOCK, "246810".toCharArray()))

        // Recovery normalization ignores case, spacing, and NFKC differences.
        assertEquals(
            RecoveryResult.VerifiedResetRequired,
            store.verifyRecoveryAnswer(LockScope.APP_LOCK, "bandung barat"),
        )
        assertEquals(
            RecoveryResult.VerifiedResetRequired,
            store.verifyRecoveryAnswer(LockScope.APP_LOCK, "ＢＡＮＤＵＮＧ   BARAT"),
        )

        // Pattern configuration + validation
        assertTrue(store.configurePattern(LockScope.HIDE_CHAT, listOf(0, 1, 1, 2)) is CredentialSetupResult.Rejected)
        assertEquals(
            CredentialSetupResult.Configured,
            store.configurePattern(LockScope.HIDE_CHAT, listOf(0, 1, 4, 7)),
        )
        assertEquals(UnlockResult.Unlocked, store.verifyPattern(LockScope.HIDE_CHAT, listOf(0, 1, 4, 7)))
        assertTrue(store.setHiddenChatDigests(setOf(digestA.uppercase())))
        assertEquals(setOf(digestA), store.getHiddenChatDigests())
        assertFalse(store.setHiddenChatDigests(setOf("plaintext@s.whatsapp.net")))
    }

    @Test
    fun exponentialLockoutSurvivesBackwardClockJumpAndCoversRecoveryAnswers() {
        var now = 5_000_000L
        val cipher = InMemoryTestVaultCipher()
        val storage = InMemoryVaultStorage()
        val store = LockCredentialStore(cipher, storage, testKdf, AutomationClock { now })

        store.configurePin(
            scope = LockScope.APP_LOCK,
            pinChars = "1234".toCharArray(),
            recoveryQuestion = "Hewan?",
            recoveryAnswer = "kucing",
        )

        // First 4 failures stay unlocked, 5th triggers 30s lockout, 6th triggers 60s.
        repeat(4) {
            val r = store.verifyPin(LockScope.APP_LOCK, "9999".toCharArray()) as UnlockResult.WrongCredential
            assertEquals(0L, r.lockoutMs)
        }
        val fifth = store.verifyPin(LockScope.APP_LOCK, "9999".toCharArray()) as UnlockResult.WrongCredential
        assertEquals(LockoutPolicy.BASE_LOCKOUT_MS, fifth.lockoutMs)

        // Backward clock jump must NOT clear lockout.
        now -= 100_000L
        assertTrue(store.verifyPin(LockScope.APP_LOCK, "1234".toCharArray()) is UnlockResult.LockedOut)

        // Advance past lockout -> 6th wrong doubles to 60s.
        now += 135_000L
        val sixth = store.verifyPin(LockScope.APP_LOCK, "9999".toCharArray()) as UnlockResult.WrongCredential
        assertEquals(LockoutPolicy.BASE_LOCKOUT_MS * 2L, sixth.lockoutMs)

        // Recovery answer has its own independent lockout counter.
        repeat(5) {
            store.verifyRecoveryAnswer(LockScope.APP_LOCK, "wrong")
        }
        assertTrue(store.verifyRecoveryAnswer(LockScope.APP_LOCK, "kucing") is RecoveryResult.LockedOut)
    }

    @Test
    fun biometricInvalidationForcesCredentialFallbackAndForgotBothRequiresConfirmation() {
        var now = 10_000L
        val cipher = InMemoryTestVaultCipher()
        val storage = InMemoryVaultStorage()
        val store = LockCredentialStore(cipher, storage, testKdf, AutomationClock { now })
        val controller = LockChallengeController(store, idleTimeoutMs = 30_000L, clock = AutomationClock { now })

        store.configurePin(LockScope.APP_LOCK, "5566".toCharArray(), enableBiometric = true)
        assertTrue(controller.isLocked(LockScope.APP_LOCK))
        assertTrue(controller.shouldSetFlagSecure(ProtectedScreen.APP_LOCK_PROMPT))
        assertTrue(controller.shouldSetFlagSecure(ProtectedScreen.HIDE_CHAT_LIST))
        assertTrue(controller.shouldSetFlagSecure(ProtectedScreen.PIN_OR_PATTERN_ENTRY))
        assertTrue(controller.shouldSetFlagSecure(ProtectedScreen.HOME))

        // Biometric enrollment change fails closed.
        val inv = controller.onBiometricPromptSucceeded(LockScope.APP_LOCK, keyValid = false)
        assertTrue(inv is UnlockResult.BiometricKeyInvalidated)
        assertTrue(controller.isLocked(LockScope.APP_LOCK))
        assertTrue(controller.onBiometricPromptSucceeded(LockScope.APP_LOCK, keyValid = true) is UnlockResult.BiometricKeyInvalidated)

        // Bypass vectors denied while locked (incoming call allowed without exposing chat list).
        assertFalse(controller.canEnterVector(LockScope.APP_LOCK, BypassVector.DIRECT_REPLY))
        assertFalse(controller.canEnterVector(LockScope.APP_LOCK, BypassVector.DEEP_LINKS))
        assertFalse(controller.canEnterVector(LockScope.APP_LOCK, BypassVector.SHARE_SHEET))
        assertFalse(controller.canEnterVector(LockScope.APP_LOCK, BypassVector.SPLIT_SCREEN))
        assertTrue(controller.canEnterVector(LockScope.APP_LOCK, BypassVector.INCOMING_CALL))

        // Correct PIN unlocks and idle timeout relocks.
        assertEquals(UnlockResult.Unlocked, controller.unlockWithPin(LockScope.APP_LOCK, "5566".toCharArray()))
        assertFalse(controller.isLocked(LockScope.APP_LOCK))
        assertFalse(controller.shouldSetFlagSecure(ProtectedScreen.HOME))
        now += 31_000L
        assertTrue(controller.isLocked(LockScope.APP_LOCK))

        // Forgot-both refuses unconfirmed wipe and clears vault cleanly when confirmed.
        assertTrue(store.resetVaultWhenForgotBoth(LockScope.APP_LOCK, confirmedWipe = false) is ForgotBothOutcome.ConfirmationRequired)
        assertTrue(store.isConfigured(LockScope.APP_LOCK))
        assertTrue(store.resetVaultWhenForgotBoth(LockScope.APP_LOCK, confirmedWipe = true) is ForgotBothOutcome.VaultResetComplete)
        assertFalse(store.isConfigured(LockScope.APP_LOCK))
    }

    @Test
    fun bypassRegistryAndHideChatSideChannelsCoverAllRequiredVectors() {
        val vectors = AppLockBypassGuard.evaluateAll()
        assertEquals(7, vectors.size)
        assertTrue(vectors.all { it.guarded })

        val channels = HideChatSideChannelGuard.disclosures()
        assertEquals(10, channels.size)
        assertTrue(channels.any { it.channel == HideChatSideChannel.LINKED_DEVICES_WA_WEB && !it.locallySuppressed })
        assertTrue(channels.any { it.channel == HideChatSideChannel.WEAR_AUTO_BT && it.locallySuppressed })
        assertTrue(channels.any { it.channel == HideChatSideChannel.ANTI_REVOKE_AND_AUTO_REPLY_LOGS && it.locallySuppressed })
    }

    @Test
    fun copiedWallpaperStoreValidatesMagicBytesAndBackupRulesExcludeEverything() {
        val tempDir = Files.createTempDirectory("wpios-wallpaper-test").toFile()
        try {
            val wallpaperStore = CopiedWallpaperStore(tempDir)
            assertTrue(wallpaperStore.storeFromBytes("not-an-image".encodeToByteArray()) is WallpaperCopyResult.Rejected)

            val png = makeMinimalPng(32, 32)
            assertTrue(wallpaperStore.storeFromBytes(png + "PK\u0003\u0004evil".encodeToByteArray()) is WallpaperCopyResult.Rejected)
            val badCrcPng = png.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
            assertTrue(wallpaperStore.storeFromBytes(badCrcPng) is WallpaperCopyResult.Rejected)
            val fctlPng = makeMinimalPng(32, 32, includeFctl = true)
            assertTrue(wallpaperStore.storeFromBytes(fctlPng) is WallpaperCopyResult.Rejected)
            val saved = wallpaperStore.storeFromBytes(png)
            assertTrue(saved is WallpaperCopyResult.Stored)
            assertTrue((saved as WallpaperCopyResult.Stored).file.exists())
            assertTrue(wallpaperStore.clear())
            assertFalse(saved.file.exists())
        } finally {
            tempDir.deleteRecursively()
        }

        // Verify actual :app XML files enforce allowBackup=false and full exclusions.
        val appRoot = File("../app/src/main")
        val manifest = File(appRoot, "AndroidManifest.xml").readText(Charsets.UTF_8)
        val backupRules = File(appRoot, "res/xml/backup_rules.xml").readText(Charsets.UTF_8)
        val dataExtraction = File(appRoot, "res/xml/data_extraction_rules.xml").readText(Charsets.UTF_8)
        assertTrue(BackupRulesVerifier.hasAllowBackupFalse(manifest))
        assertTrue(BackupRulesVerifier.excludesAllDomainsInFullBackup(backupRules))
        assertTrue(BackupRulesVerifier.excludesAllDomainsInDataExtraction(dataExtraction))

        // Negative controls: allowBackup=true, wrong root tag, and overriding <include> fail verifier.
        assertFalse(BackupRulesVerifier.hasAllowBackupFalse("""<manifest><application android:allowBackup="true"/></manifest>"""))
        assertFalse(
            BackupRulesVerifier.excludesAllDomainsInFullBackup(
                """<full-backup-content><exclude domain="root" path="."/><exclude domain="file" path="."/><exclude domain="database" path="."/><exclude domain="sharedpref" path="."/><exclude domain="external" path="."/><include domain="file" path="vault"/></full-backup-content>""",
            ),
        )
        assertFalse(
            BackupRulesVerifier.excludesAllDomainsInDataExtraction(
                """<data-extraction-rules><cloud-backup><exclude domain="root" path="."/><exclude domain="file" path="."/><exclude domain="database" path="."/><exclude domain="sharedpref" path="."/><exclude domain="external" path="."/><include domain="file" path="vault"/></cloud-backup><device-transfer><exclude domain="root" path="."/><exclude domain="file" path="."/><exclude domain="database" path="."/><exclude domain="sharedpref" path="."/><exclude domain="external" path="."/></device-transfer></data-extraction-rules>""",
            ),
        )
    }

    @Test
    fun corruptedOrKeyWipedVaultFailsClosedAndCipherBindsAadToAlias() {
        val cipher = InMemoryTestVaultCipher()
        val storage = InMemoryVaultStorage()
        val store = LockCredentialStore(cipher, storage, testKdf)
        val controller = LockChallengeController(store)

        val ct = cipher.encrypt("alias-a", "secret".encodeToByteArray())!!
        assertTrue(cipher.decrypt("alias-b", ct) is DecryptResult.KeyInvalidated || cipher.decrypt("alias-b", ct) is DecryptResult.Failed)
        cipher.encrypt("alias-b", "other".encodeToByteArray())
        assertTrue(cipher.decrypt("alias-b", ct) is DecryptResult.Failed)

        store.configurePin(LockScope.APP_LOCK, "2468".toCharArray(), "Q?", "answer")
        assertEquals(VaultState.CONFIGURED, store.vaultState(LockScope.APP_LOCK))

        // Corrupt ciphertext -> fail-closed: vault stays locked instead of silently unconfigured.
        storage.writeBytes("vault_app_lock.bin", byteArrayOf(12, 1, 2, 3, 4))
        assertEquals(VaultState.CORRUPTED_LOCKED, store.vaultState(LockScope.APP_LOCK))
        assertTrue(store.isConfigured(LockScope.APP_LOCK))
        assertTrue(controller.isLocked(LockScope.APP_LOCK))
        assertTrue(controller.shouldSetFlagSecure(ProtectedScreen.HOME))
        assertFalse(controller.canEnterVector(LockScope.APP_LOCK, BypassVector.DEEP_LINKS))
        assertTrue(store.verifyPin(LockScope.APP_LOCK, "2468".toCharArray()) is UnlockResult.VaultCorrupted)
        assertTrue(store.verifyRecoveryAnswer(LockScope.APP_LOCK, "answer") is RecoveryResult.VaultCorrupted)
        assertTrue(controller.onBiometricPromptSucceeded(LockScope.APP_LOCK, keyValid = true) is UnlockResult.VaultCorrupted)

        // Confirmed forgot-both reset cleanly restores NOT_CONFIGURED.
        assertTrue(store.resetVaultWhenForgotBoth(LockScope.APP_LOCK, confirmedWipe = true) is ForgotBothOutcome.VaultResetComplete)
        assertEquals(VaultState.NOT_CONFIGURED, store.vaultState(LockScope.APP_LOCK))
    }

    @Test
    fun fileVaultStorageRejectsTraversalSlotsAndFailsClosedOnOversizedFile() {
        val tempDir = Files.createTempDirectory("wpios-vault-dir").toFile()
        try {
            val storage = FileVaultStorage(tempDir)
            assertFalse(storage.writeBytes("../escape.bin", byteArrayOf(1, 2, 3)))
            assertNull(storage.readBytes("../escape.bin"))
            assertTrue(storage.writeBytes("vault_app_lock.bin", byteArrayOf(9, 8, 7)))
            assertEquals(3, storage.readBytes("vault_app_lock.bin")?.size)

            File(tempDir, "vault_app_lock.bin").writeBytes(ByteArray(FileVaultStorage.MAX_VAULT_RECORD_BYTES + 1))
            val sentinel = storage.readBytes("vault_app_lock.bin")
            assertNotNull(sentinel)
            assertEquals(0, sentinel!!.size)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun setBiometricEnabledPersistsFlagAndRejectsUnconfiguredScope() {
        val cipher = InMemoryTestVaultCipher()
        val storage = InMemoryVaultStorage()
        val store = LockCredentialStore(cipher, storage, testKdf)
        assertFalse(store.setBiometricEnabled(LockScope.APP_LOCK, true))
        assertEquals(
            CredentialSetupResult.Configured,
            store.configurePin(LockScope.APP_LOCK, "2468".toCharArray(), enableBiometric = false),
        )
        assertFalse(store.getStatusSummary(LockScope.APP_LOCK)!!.biometricEnabled)
        assertTrue(store.setBiometricEnabled(LockScope.APP_LOCK, true))
        assertTrue(store.getStatusSummary(LockScope.APP_LOCK)!!.biometricEnabled)
        assertTrue(store.setBiometricEnabled(LockScope.APP_LOCK, false))
        assertFalse(store.getStatusSummary(LockScope.APP_LOCK)!!.biometricEnabled)
    }

    private fun makeMinimalPng(width: Int, height: Int, includeFctl: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val ihdr = ByteBuffer.allocate(13).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(width)
            putInt(height)
            put(8)
            put(2)
            put(0)
            put(0)
            put(0)
        }.array()
        writePngChunk(out, "IHDR", ihdr)
        if (includeFctl) {
            writePngChunk(out, "fcTL", ByteArray(26))
        }
        writePngChunk(out, "IDAT", byteArrayOf(0x78, 0x9C.toByte(), 0x03, 0x00, 0x00, 0x00, 0x00, 0x01))
        writePngChunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun writePngChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        val crc = CRC32().apply { update(typeBytes); update(data) }.value.toInt()
        out.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(data.size).array())
        out.write(typeBytes)
        out.write(data)
        out.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(crc).array())
    }
}
