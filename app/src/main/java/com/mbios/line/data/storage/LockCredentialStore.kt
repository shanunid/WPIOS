package com.mbios.line.data.storage

import android.content.Context
import android.net.Uri
import android.util.Base64
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class LockScope(val key: String) {
    HIDE_CHAT("hide_chat"),
    APP_LOCK("app_lock"),
}

/**
 * Stores salted PBKDF2 verifiers for App Lock and Hide Chat credentials and recovery answers.
 * Never persists or logs plaintext PINs, patterns, recovery answers, or source wallpaper URIs.
 */
class LockCredentialStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("lock_verifiers", Context.MODE_PRIVATE)
    private val random = SecureRandom()

    fun saveCredential(scope: LockScope, secret: String, recoveryQuestion: String, recoveryAnswer: String) {
        val credHash = hashSecret(secret)
        val recHash = hashSecret(recoveryAnswer.trim().lowercase())
        prefs.edit()
            .putString("${scope.key}_cred", credHash)
            .putString("${scope.key}_rec_q", recoveryQuestion.trim())
            .putString("${scope.key}_rec_a", recHash)
            .putInt("${scope.key}_attempts", 0)
            .apply()
    }

    fun verifyCredential(scope: LockScope, candidate: String): Boolean {
        val stored = prefs.getString("${scope.key}_cred", null) ?: return recordFailure(scope)
        return if (matches(candidate, stored)) {
            prefs.edit().putInt("${scope.key}_attempts", 0).apply()
            true
        } else {
            recordFailure(scope)
        }
    }

    fun verifyRecovery(scope: LockScope, answer: String): Boolean {
        val stored = prefs.getString("${scope.key}_rec_a", null) ?: return false
        return matches(answer.trim().lowercase(), stored)
    }

    fun getRecoveryQuestion(scope: LockScope): String =
        prefs.getString("${scope.key}_rec_q", "").orEmpty()

    fun getFailedAttempts(scope: LockScope): Int =
        prefs.getInt("${scope.key}_attempts", 0)

    fun hasCredential(scope: LockScope): Boolean =
        !prefs.getString("${scope.key}_cred", null).isNullOrEmpty()

    fun clearScope(scope: LockScope) {
        prefs.edit()
            .remove("${scope.key}_cred")
            .remove("${scope.key}_rec_q")
            .remove("${scope.key}_rec_a")
            .remove("${scope.key}_attempts")
            .apply()
    }

    fun saveWallpaperFromPicker(uri: Uri): Boolean = runCatching {
        val dir = File(context.filesDir, "wallpapers").apply { mkdirs() }
        val dst = File(dir, "app_lock_wallpaper.img")
        context.contentResolver.openInputStream(uri)?.use { input ->
            dst.outputStream().use { output -> input.copyTo(output) }
        } ?: return@runCatching false
        true
    }.getOrDefault(false)

    fun hasWallpaper(): Boolean =
        File(context.filesDir, "wallpapers/app_lock_wallpaper.img").let { it.exists() && it.length() > 0L }

    private fun recordFailure(scope: LockScope): Boolean {
        val next = getFailedAttempts(scope) + 1
        prefs.edit().putInt("${scope.key}_attempts", next).apply()
        return false
    }

    private fun hashSecret(raw: String): String {
        val salt = ByteArray(16).also(random::nextBytes)
        val spec = PBEKeySpec(raw.toCharArray(), salt, ITERATIONS, 256)
        val derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return "${Base64.encodeToString(salt, Base64.NO_WRAP)}:${Base64.encodeToString(derived, Base64.NO_WRAP)}"
    }

    private fun matches(candidate: String, stored: String): Boolean {
        val parts = stored.split(':')
        if (parts.size != 2) return false
        val salt = runCatching { Base64.decode(parts[0], Base64.NO_WRAP) }.getOrNull() ?: return false
        val expected = runCatching { Base64.decode(parts[1], Base64.NO_WRAP) }.getOrNull() ?: return false
        val spec = PBEKeySpec(candidate.toCharArray(), salt, ITERATIONS, 256)
        val actual = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return MessageDigest.isEqual(expected, actual)
    }

    private companion object {
        const val ITERATIONS = 100_000
    }
}
